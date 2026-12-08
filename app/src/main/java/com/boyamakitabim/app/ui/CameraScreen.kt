package com.boyamakitabim.app.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.view.Choreographer
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.boyamakitabim.app.R
import com.boyamakitabim.app.camera.LiveCamera
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext

private object GalleryPicker : ActivityResultContracts.PickVisualMedia() {
    override fun createIntent(context: Context, input: PickVisualMediaRequest): Intent =
        super.createIntent(context, input).putExtra(Intent.EXTRA_LOCAL_ONLY, true)
}

@Composable
internal fun CameraScreen(book: BookViewModel, onConvert: () -> Unit, onTemplates: () -> Unit) {
    val state by book.camera.collectAsStateWithLifecycle()
    var about by rememberSaveable { mutableStateOf(false) }
    if (about) AboutModels { about = false }
    val picker = rememberLauncherForActivityResult(GalleryPicker) { uri -> uri?.let(book::importPhoto) }
    val choosePhoto = {
        try {
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        } catch (_: ActivityNotFoundException) { book.pickerUnavailable() }
    }
    var front by rememberSaveable { mutableStateOf(false) }
    val photo = state.photo
    if (photo != null) {
        BackHandler(onBack = book::discardPhoto)
        PhotoReview(photo, state, book::photoUnavailable, if (state.fromGallery) choosePhoto else book::discardPhoto, onConvert, onTemplates)
    } else if (rememberCameraPermission()) {
        Box(Modifier.fillMaxSize()) {
            ImmersiveCamera()
            LiveCamera(front, state.capturing, onSwitch = { front = !front }, onCapture = book::capture)
            if (com.boyamakitabim.app.BuildConfig.ON_DEVICE) FilledTonalButton({ about = true },
                Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(12.dp)) { Text(stringResource(R.string.about_models)) }
            Column(Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GalleryButton(choosePhoto, state.capturing)
                TemplateButton(onTemplates, !state.capturing)
                PhotoNotice(state.error)
            }
        }
    } else {
        CameraAccessScreen(choosePhoto, onTemplates, state) { about = true }
    }
}

@Composable
private fun rememberCameraPermission(): Boolean {
    val context = LocalContext.current
    fun hasPermission() = context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(hasPermission()) }
    val permissions = remember(context) { context.getSharedPreferences("permissions", Context.MODE_PRIVATE) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) {
        if (!hasPermission() && !permissions.getBoolean("camera_requested", false)) {
            permissions.edit { putBoolean("camera_requested", true) }
            launcher.launch(Manifest.permission.CAMERA)
        }
    }
    LifecycleResumeEffect(context) {
        granted = hasPermission()
        onPauseOrDispose { }
    }
    return granted
}

@Composable
private fun CameraAccessScreen(choosePhoto: () -> Unit, onTemplates: () -> Unit, state: CameraUiState, onAbout: () -> Unit) {
    val context = LocalContext.current
    Surface(Modifier.fillMaxSize()) {
        Box(Modifier.safeDrawingPadding(), contentAlignment = Alignment.Center) {
            Column(
                Modifier.widthIn(max = 480.dp).verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Icon(painterResource(R.drawable.ic_camera), null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.permission_title), style = MaterialTheme.typography.headlineMedium)
                Text(stringResource(R.string.permission_explanation))
                TemplateButton(onTemplates, !state.capturing)
                GalleryButton(choosePhoto, state.capturing)
                OutlinedButton(onClick = {
                    val uri = Uri.fromParts("package", context.packageName, null)
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri))
                }) { Text(stringResource(R.string.open_settings)) }
                if (com.boyamakitabim.app.BuildConfig.ON_DEVICE) TextButton(onAbout) { Text(stringResource(R.string.about_models)) }
                PhotoNotice(state.error)
            }
        }
    }
}

@Composable
private fun GalleryButton(onClick: () -> Unit, busy: Boolean) {
    Button(onClick, modifier = Modifier.heightIn(min = 52.dp), enabled = !busy) {
        if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        else Icon(painterResource(R.drawable.ic_gallery), null, Modifier.size(22.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.pick_from_gallery))
    }
}

@Composable
private fun PhotoNotice(message: Int?) {
    if (message == null) return
    Surface(modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        shape = MaterialTheme.shapes.medium, color = Color.Black.copy(alpha = .8f)) {
        Text(stringResource(message), Modifier.padding(12.dp), color = Color.White)
    }
}

@Composable
private fun ImmersiveCamera() {
    val window = LocalActivity.current?.window ?: return
    val view = LocalView.current
    DisposableEffect(window, view) {
        val bars = WindowCompat.getInsetsController(window, view)
        val previousBehavior = bars.systemBarsBehavior
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            bars.show(WindowInsetsCompat.Type.systemBars())
            bars.systemBarsBehavior = previousBehavior
        }
    }
}

@Composable
internal fun rememberPhotoBitmap(file: File, onUnavailable: (File) -> Unit): ImageBitmap? {
    val reportFailure by rememberUpdatedState(onUnavailable)
    return key(file) {
        val bitmap by produceState<ImageBitmap?>(initialValue = null, file) {
            var owned: Bitmap? = null
            try {
                withContext(Dispatchers.IO) {
                    owned = file.inputStream().buffered().use { BitmapFactory.decodeStream(it) }
                }
                val decoded = owned
                if (decoded == null) reportFailure(file) else {
                    value = decoded.asImageBitmap()
                    awaitCancellation()
                }
            } catch (_: IOException) {
                reportFailure(file)
            } finally {
                // Dispose after Compose removes the outgoing image from its display list.
                owned?.let { image -> Choreographer.getInstance().postFrameCallback { image.recycle() } }
            }
        }
        bitmap
    }
}

@Composable
private fun PhotoReview(file: File, state: CameraUiState, onUnavailable: (File) -> Unit,
    onReplace: () -> Unit, onConvert: () -> Unit, onTemplates: () -> Unit) {
    val bitmap = rememberPhotoBitmap(file, onUnavailable)
    Column(
        modifier = Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().padding(start = 12.dp, top = 4.dp)) { TemplateButton(onTemplates, !state.capturing) }
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            if (bitmap != null) {
                Image(bitmap, stringResource(if (state.fromGallery) R.string.picked_photo_preview else R.string.photo_preview),
                    Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            } else {
                CircularProgressIndicator(color = Color.White)
            }
        }
        PhotoNotice(state.error)
        Row(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(
                onClick = onReplace,
                enabled = !state.capturing,
                modifier = Modifier.weight(0.9f).heightIn(min = 52.dp),
                border = BorderStroke(1.dp, Color.White),
            ) { Text(stringResource(if (state.fromGallery) R.string.pick_another_photo else R.string.retake), color = Color.White) }
            Button(
                onClick = onConvert,
                enabled = bitmap != null && !state.capturing,
                modifier = Modifier.weight(1.2f).heightIn(min = 52.dp),
            ) { Text(stringResource(R.string.convert_photo)) }
        }
    }
}
