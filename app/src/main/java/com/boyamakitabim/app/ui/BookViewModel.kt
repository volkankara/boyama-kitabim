package com.boyamakitabim.app.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.StringRes
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.boyamakitabim.app.R
import com.boyamakitabim.app.camera.PhotoProcessor
import com.boyamakitabim.app.conversion.coloringPageFile
import com.boyamakitabim.app.painting.paintingDirectory
import com.boyamakitabim.app.templates.TemplateSessions
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PHOTO_NAME = "camera_photo"
private const val GALLERY_PREFIX = "gallery-"

internal data class CameraUiState(
    val photo: File? = null,
    val capturing: Boolean = false,
    @param:StringRes val error: Int? = null,
) {
    val fromGallery: Boolean get() = photo?.name?.startsWith(GALLERY_PREFIX) == true
}

internal class BookViewModel(application: Application, private val savedState: SavedStateHandle) :
    AndroidViewModel(application) {
    private val directory = File(application.cacheDir, "camera")
    private val draft = application.getSharedPreferences("active_painting", Context.MODE_PRIVATE)
    private val restoredName = draft.getString(PHOTO_NAME, null) ?: savedState.get<String>(PHOTO_NAME)
    private val restoredPhoto = restoredName?.let { File(directory, it) }?.takeIf { it.isFile }
    private val mutableCamera = MutableStateFlow(
        CameraUiState(
            photo = restoredPhoto,
            error = if (restoredName != null && restoredPhoto == null) R.string.photo_missing else null,
        ),
    )
    val camera = mutableCamera.asStateFlow()
    val templates = TemplateSessions(application)
    private var preparation: Job? = null

    init {
        if (restoredName != null && restoredPhoto == null) {
            savedState.remove<String>(PHOTO_NAME)
            forgetDraft()
        }
    }

    fun draftScreen(): String? {
        val photo = camera.value.photo ?: return null
        if (photo.name != draft.getString(PHOTO_NAME, null)) return null
        return draft.getString("screen", null)
    }

    fun rememberDraft(screen: String) {
        val photo = camera.value.photo ?: return
        draft.edit { putString(PHOTO_NAME, photo.name); putString("screen", screen) }
    }

    fun forgetDraft() = draft.edit { clear() }

    fun capture(takePicture: suspend (File) -> Unit) {
        preparePhoto(fromGallery = false) { result ->
            val raw = File(directory, result.nameWithoutExtension + ".capture")
            try {
                takePicture(raw)
                withContext(Dispatchers.IO) { PhotoProcessor.writeJpeg(raw, result) }
            } finally { raw.delete() }
        }
    }

    fun importPhoto(uri: Uri) {
        preparePhoto(fromGallery = true) { result ->
            withContext(Dispatchers.IO) {
                PhotoProcessor.writePickedJpeg(getApplication<Application>().contentResolver, uri, result)
            }
        }
    }

    fun pickerUnavailable() {
        mutableCamera.value = camera.value.copy(error = R.string.gallery_picker_unavailable)
    }

    private fun preparePhoto(fromGallery: Boolean, write: suspend (File) -> Unit) {
        val previous = camera.value
        if (previous.capturing || (previous.photo != null && !(fromGallery && previous.fromGallery))) return
        mutableCamera.value = previous.copy(capturing = true, error = null)
        preparation = viewModelScope.launch {
            val prefix = if (fromGallery) GALLERY_PREFIX else ""
            val result = File(directory, prefix + UUID.randomUUID() + ".jpg")
            var published = false
            try {
                withContext(Dispatchers.IO) {
                    if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) {
                        throw IOException("Cannot create camera cache")
                    }
                }
                write(result)
                ensureActive()
                if (previous.photo != null) forgetDraft()
                savedState[PHOTO_NAME] = result.name
                mutableCamera.value = CameraUiState(photo = result)
                published = true
                previous.photo?.let(::deletePhotoFiles)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ensureActive()
                Log.w("BookCamera", "Photo preparation failed", error)
                mutableCamera.value = previous.copy(error = if (fromGallery) R.string.gallery_import_failed else R.string.capture_failed)
            } finally {
                if (!published) result.delete()
            }
        }
    }

    fun discardPhoto() {
        preparation?.cancel()
        val photo = camera.value.photo
        forgetDraft()
        savedState.remove<String>(PHOTO_NAME)
        mutableCamera.value = CameraUiState()
        photo?.let(::deletePhotoFiles)
    }

    fun photoUnavailable(file: File) {
        if (camera.value.photo == file) {
            discardPhoto()
            mutableCamera.value = CameraUiState(error = R.string.photo_missing)
        }
    }

    override fun onCleared() {
        camera.value.photo?.takeUnless { it.name == draft.getString(PHOTO_NAME, null) }?.let(::deletePhotoFiles)
        super.onCleared()
    }

    private fun deletePhotoFiles(photo: File) {
        paintingDirectory(photo).deleteRecursively()
        com.boyamakitabim.app.conversion.stagesDirectory(photo).deleteRecursively()
        coloringPageFile(photo).delete()
        photo.delete()
    }
}
