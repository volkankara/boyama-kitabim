package com.boyamakitabim.app.conversion

import android.graphics.Bitmap
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.boyamakitabim.app.painting.paintingDirectory
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

internal sealed interface ConversionState {
    data object Loading : ConversionState

    data class Ready(
        val file: File,
        val stages: File? = null,
    ) : ConversionState

    data class Failed(val problem: ConversionProblem) : ConversionState
}

private const val ATTEMPTED_PHOTO = "attempted_photo"
private const val DRAWING_REVISION = "partition-182"

internal class ConversionViewModel(
    private val converter: CartoonConverter,
    private val savedState: SavedStateHandle,
    private val timeoutMs: Long = CONVERSION_TIMEOUT_MS,
) : ViewModel() {
    private val mutableState = MutableStateFlow<ConversionState>(ConversionState.Loading)
    val state = mutableState.asStateFlow()
    private var source: File? = null
    private var job: Job? = null

    fun open(photo: File) {
        if (source == photo) return
        cancel()
        source = photo
        val page = coloringPageFile(photo)
        val stages = stagesDirectory(photo)
        val hasPainting = paintingDirectory(photo).isDirectory
        when {
            !photo.isFile ->
                mutableState.value = ConversionState.Failed(ConversionProblem.MISSING_PHOTO)
            converter is StagedCartoonConverter &&
                (hasPainting || File(stages, DRAWING_REVISION).isFile) &&
                DrawingDetail.MEDIUM.page(stages).length() > 0 ->
                mutableState.value =
                    ConversionState.Ready(DrawingDetail.MEDIUM.page(stages), stages)
            page.isFile &&
                page.length() > 0 &&
                (converter !is StagedCartoonConverter || hasPainting) ->
                mutableState.value = ConversionState.Ready(page)
            savedState.get<String>(ATTEMPTED_PHOTO) == attemptKey(photo) ->
                mutableState.value = ConversionState.Failed(ConversionProblem.INTERRUPTED)
            else -> convert(photo)
        }
    }

    fun retry() {
        if (state.value is ConversionState.Failed) source?.let(::convert)
    }

    fun startPainting(onReady: () -> Unit) {
        if (job?.isActive == true) return
        val ready = state.value as? ConversionState.Ready ?: return
        val photo = source ?: return
        if (ready.stages == null) {
            onReady()
            return
        }
        job =
            viewModelScope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        val temp = File.createTempFile("selected-", ".part", photo.parentFile)
                        try {
                            ready.file.copyTo(temp, overwrite = true)
                            ensureActive()
                            if (!photo.isFile) throw IOException("Session closed")
                            publish(temp, coloringPageFile(photo))
                            bindPaintLayers(photo, PortraitVersion.NATURAL, DrawingDetail.MEDIUM)
                            // Legacy 1.9.0 marker; ColoringScreen still reads it until PR 3 removes the reader.
                            File(stagesDirectory(photo), "reference-character").delete()
                        } finally {
                            temp.delete()
                        }
                    }
                    onReady()
                } catch (_: IOException) {
                    mutableState.value = ConversionState.Failed(ConversionProblem.STORAGE)
                }
            }
    }

    fun resultUnavailable(file: File) {
        if ((state.value as? ConversionState.Ready)?.file == file) {
            file.delete()
            mutableState.value = ConversionState.Failed(ConversionProblem.STORAGE)
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
    }

    private fun attemptKey(photo: File) =
        if (converter is StagedCartoonConverter) "${photo.name}/$DRAWING_REVISION" else photo.name

    private fun convert(photo: File) {
        if (job?.isActive == true) return
        savedState[ATTEMPTED_PHOTO] = attemptKey(photo)
        mutableState.value = ConversionState.Loading
        job =
            viewModelScope.launch {
                val temp =
                    File(
                        photo.parentFile,
                        "${photo.nameWithoutExtension}.${UUID.randomUUID()}.part",
                    )
                val page = coloringPageFile(photo)
                try {
                    withTimeout(timeoutMs) {
                        if (!photo.isFile)
                            throw ConversionException(ConversionProblem.MISSING_PHOTO)
                        if (converter is StagedCartoonConverter) {
                            val directory = stagesDirectory(photo)
                            val work =
                                Files.createTempDirectory(
                                        photo.parentFile!!.toPath(),
                                        "${photo.nameWithoutExtension}-work-",
                                    )
                                    .toFile()
                            try {
                                converter.prepare(photo, work)
                                withContext(Dispatchers.IO) {
                                    DrawingDetail.MEDIUM.page(work).copyTo(temp, overwrite = true)
                                    File(work, DRAWING_REVISION).createNewFile()
                                    ensureActive()
                                    if (!photo.isFile)
                                        throw ConversionException(ConversionProblem.MISSING_PHOTO)
                                    if (directory.exists()) directory.deleteRecursively()
                                    publish(work, directory)
                                    publish(temp, page)
                                    bindPaintLayers(photo,PortraitVersion.NATURAL,DrawingDetail.MEDIUM)
                                }
                            } finally {
                                work.deleteRecursively()
                            }
                            mutableState.value =
                                ConversionState.Ready(DrawingDetail.MEDIUM.page(directory), directory)
                            return@withTimeout
                        }
                        val incoming = converter.convert(photo)
                        try {
                            withContext(Dispatchers.Default) { writePage(incoming, temp) }
                        } finally {
                            incoming.recycle()
                        }
                        ensureActive()
                        if (!photo.isFile)
                            throw ConversionException(ConversionProblem.MISSING_PHOTO)
                        Files.move(
                            temp.toPath(),
                            page.toPath(),
                            StandardCopyOption.ATOMIC_MOVE,
                            StandardCopyOption.REPLACE_EXISTING,
                        )
                    }
                    if (converter !is StagedCartoonConverter)
                        mutableState.value = ConversionState.Ready(page)
                } catch (_: TimeoutCancellationException) {
                    mutableState.value = ConversionState.Failed(ConversionProblem.TIMEOUT)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: ConversionException) {
                    mutableState.value = ConversionState.Failed(error.problem)
                } catch (_: IOException) {
                    mutableState.value = ConversionState.Failed(ConversionProblem.STORAGE)
                } catch (_: IllegalArgumentException) {
                    mutableState.value = ConversionState.Failed(ConversionProblem.INVALID_IMAGE)
                } finally {
                    temp.delete()
                }
            }
    }

    private fun publish(from: File, to: File) {
        Files.move(
            from.toPath(),
            to.toPath(),
            StandardCopyOption.ATOMIC_MOVE,
            StandardCopyOption.REPLACE_EXISTING,
        )
    }

    private suspend fun writePage(incoming: Bitmap, file: File) {
        val page = ColoringPageProcessor.blackAndWhite(incoming)
        try {
            file.outputStream().buffered().use {
                if (!page.compress(Bitmap.CompressFormat.PNG, 100, it))
                    throw IOException("PNG encoding failed")
            }
        } finally {
            page.recycle()
        }
    }
}
