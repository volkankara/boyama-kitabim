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
        val detail: DrawingDetail = DrawingDetail.MEDIUM,
        val version: PortraitVersion = PortraitVersion.NATURAL,
        val versions: Boolean = false,
        val preparingVariant: Boolean = false,
        val variantProblem: ConversionProblem? = null,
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
                DrawingDetail.entries.all { it.page(stages).length() > 0 } -> {
                val detail =
                    DrawingDetail.entries.getOrNull(savedState.get<Int>("detail") ?: 1)
                        ?: DrawingDetail.MEDIUM
                val versions =
                    converter is ComparableCartoonConverter && File(stages, DRAWING_REVISION).isFile
                val version =
                    if (
                        versions &&
                            savedState.get<Boolean>("character") == true &&
                            detail.page(PortraitVersion.CHARACTER.inRoot(stages)).isFile
                    )
                        PortraitVersion.CHARACTER
                    else PortraitVersion.NATURAL
                mutableState.value =
                    ConversionState.Ready(
                        detail.page(version.inRoot(stages)),
                        stages,
                        detail,
                        version,
                        versions,
                    )
            }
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

    fun selectDetail(detail: DrawingDetail) {
        val ready = state.value as? ConversionState.Ready ?: return
        val directory = ready.stages ?: return
        savedState["detail"] = detail.ordinal
        mutableState.value =
            ready.copy(file = detail.page(ready.version.inRoot(directory)), detail = detail)
    }

    fun prepareVariants(character: Boolean? = null) {
        val render = converter as? ComparableCartoonConverter ?: return
        val ready = state.value as? ConversionState.Ready ?: return
        val root = ready.stages ?: return
        val photo = source ?: return
        if (!ready.versions || job?.isActive == true) return
        val selected =
            when (character) {
                true -> PortraitVersion.CHARACTER
                false -> PortraitVersion.NATURAL
                null -> ready.version
            }
        val requested =
            if (character == null && File(root, "no-face").isFile) listOf(PortraitVersion.PREVIOUS)
            else if (character == null) listOf(PortraitVersion.PREVIOUS, PortraitVersion.CHARACTER)
            else listOf(selected)
        mutableState.value = ready.copy(preparingVariant = true, variantProblem = null)
        job =
            viewModelScope.launch {
                try {
                    withTimeout(timeoutMs) {
                        withContext(Dispatchers.IO) {
                            for (version in requested) {
                                val target = version.inRoot(root)
                                if (DrawingDetail.entries.all { it.page(target).length() > 0 })
                                    continue
                                if (version == PortraitVersion.NATURAL)
                                    throw ConversionException(ConversionProblem.INVALID_IMAGE)
                                val work =
                                    Files.createTempDirectory(root.toPath(), "variant-").toFile()
                                try {
                                    render.prepareVersion(photo, work, version)
                                    ensureActive()
                                    if (!photo.isFile || !root.isDirectory)
                                        throw IOException("Session ended")
                                    if (target.exists() && !target.deleteRecursively())
                                        throw IOException("Variant cache")
                                    publish(work, target)
                                } finally {
                                    work.deleteRecursively()
                                }
                            }
                        }
                    }
                    val latest = state.value as? ConversionState.Ready ?: return@launch
                    savedState["character"] = selected == PortraitVersion.CHARACTER
                    mutableState.value =
                        latest.copy(
                            file = latest.detail.page(selected.inRoot(root)),
                            version = selected,
                            preparingVariant = false,
                        )
                } catch (e: TimeoutCancellationException) {
                    variantFailed(ConversionProblem.TIMEOUT)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ConversionException) {
                    variantFailed(e.problem)
                } catch (e: IOException) {
                    variantFailed(ConversionProblem.STORAGE)
                }
            }
    }

    private fun variantFailed(problem: ConversionProblem) {
        val latest = state.value as? ConversionState.Ready ?: return
        mutableState.value = latest.copy(preparingVariant = false, variantProblem = problem)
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
                            bindPaintLayers(photo,ready.version,ready.detail)
                            val marker = File(ready.stages, "reference-character")
                            if (ready.version == PortraitVersion.CHARACTER) marker.createNewFile()
                            else marker.delete()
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
            mutableState.value = ConversionState.Failed(ConversionProblem.INVALID_IMAGE)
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
                            savedState["detail"] = DrawingDetail.MEDIUM.ordinal
                            savedState["character"] = false
                            mutableState.value =
                                ConversionState.Ready(
                                    DrawingDetail.MEDIUM.page(directory),
                                    directory,
                                    versions = converter is ComparableCartoonConverter,
                                )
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
