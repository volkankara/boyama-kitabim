package com.boyamakitabim.app.painting

import android.app.Application
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.boyamakitabim.app.R
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class PaintExit { BACK, SAVED, SKIPPED }
internal data class PaintUiState(
    val document: PaintDocument? = null, val busy: Boolean = false, val editing: Boolean = false,
    val canUndo: Boolean = false, val canRedo: Boolean = false, val revision: Long = 0,
    val preview: File? = null, @param:StringRes val error: Int? = null, val exit: PaintExit? = null,
)

internal class PaintingViewModel(app: Application) : AndroidViewModel(app) {
    private val mutableState = MutableStateFlow(PaintUiState())
    val state = mutableState.asStateFlow()
    private var photo: File? = null
    private var task: Job? = null
    private val pendingEdits = ArrayDeque<suspend (PaintDocument) -> Unit>()

    fun open(file: File) {
        if (photo == file || state.value.exit != null) return
        photo = file
        pendingEdits.clear()
        val previous = task
        val old = state.value.document
        mutableState.value = PaintUiState(busy = true)
        task = viewModelScope.launch {
            previous?.cancelAndJoin()
            old?.close()
            var loaded: PaintDocument? = null
            try {
                withContext(Dispatchers.IO) { loaded = PaintDocument.open(file) }
                val doc = checkNotNull(loaded)
                mutableState.value = PaintUiState(document = doc, canUndo = doc.canUndo, canRedo = doc.canRedo)
                loaded = null
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { mutableState.value = PaintUiState(error = R.string.paint_open_error) }
            finally { loaded?.close() }
        }
    }

    fun retryOpen(file: File) { if (!state.value.busy) { photo = null; open(file) } }
    fun edit(action: PaintEdit) = change { it.edit(action) }
    fun lockWhites(value:Boolean)=change{it.lockWhites(value)}
    fun undo() = change { it.step(-1) }
    fun redo() = change { it.step(1) }

    private fun change(operation: suspend (PaintDocument) -> Unit) {
        val before = state.value
        val doc = before.document ?: return
        if (before.busy && !before.editing) return
        pendingEdits.addLast(operation)
        if (before.editing) return
        mutableState.value = before.copy(busy = true, editing = true, error = null)
        task = viewModelScope.launch {
            try {
                while (pendingEdits.isNotEmpty()) {
                    val edit = pendingEdits.removeFirst()
                    withContext(Dispatchers.IO) { edit(doc) }
                    val more = pendingEdits.isNotEmpty()
                    val current = state.value
                    mutableState.value = current.copy(busy = more, editing = more, canUndo = doc.canUndo,
                        canRedo = doc.canRedo, revision = current.revision + 1, preview = null, error = null)
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                pendingEdits.clear()
                mutableState.value = state.value.copy(busy = false, editing = false, error = R.string.paint_write_error)
            }
        }
    }

    fun preparePreview() {
        val before = state.value
        val doc = before.document ?: return
        if (before.busy || before.preview?.isFile == true) return
        mutableState.value = before.copy(busy = true, error = null)
        task = viewModelScope.launch {
            val temp = File(doc.directory, "preview.tmp")
            try {
                val result = File(doc.directory, "preview.png")
                withContext(Dispatchers.IO) {
                    val merged = doc.merged()
                    try { writePng(temp, merged) } finally { merged.recycle() }
                    ensureActive()
                    Files.move(temp.toPath(), result.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                }
                mutableState.value = before.copy(preview = result, error = null)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { mutableState.value = before.copy(preview = null, error = R.string.paint_write_error) }
            finally { temp.delete() }
        }
    }

    fun previewUnavailable() {
        mutableState.value = state.value.copy(preview = null, error = R.string.paint_write_error)
    }

    fun finish(exit: PaintExit) {
        val current = state.value
        val source = photo ?: return
        if (current.busy || current.exit != null) return
        if (exit == PaintExit.SAVED && current.preview == null) return
        mutableState.value = current.copy(busy = true, error = null)
        task = viewModelScope.launch {
            try {
                if (exit == PaintExit.SAVED) withContext(Dispatchers.IO) {
                    GalleryStore.save(getApplication(), checkNotNull(current.preview), source)
                }
                current.document?.close()
                withContext(Dispatchers.IO) { paintingDirectory(source).deleteRecursively() }
                photo = null
                mutableState.value = PaintUiState(exit = exit)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { mutableState.value = current.copy(error = R.string.gallery_failed) }
        }
    }

    fun consumeExit() { mutableState.value = PaintUiState() }

    override fun onCleared() {
        task?.cancel()
        pendingEdits.clear()
        state.value.document?.close()
        super.onCleared()
    }
}
