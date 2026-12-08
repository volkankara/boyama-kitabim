package com.boyamakitabim.app.camera

import android.util.Log
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.boyamakitabim.app.R
import java.io.File
import java.util.concurrent.Executor
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

@Composable
internal fun LiveCamera(
    front: Boolean,
    capturing: Boolean,
    onSwitch: () -> Unit,
    onCapture: (suspend (File) -> Unit) -> Unit,
) {
    var attempt by remember { mutableIntStateOf(0) }
    key(front, attempt) {
        CameraSession(front, capturing, onCapture, onSwitch = onSwitch, onRetry = { attempt++ })
    }
}

@Composable
private fun CameraSession(
    front: Boolean,
    capturing: Boolean,
    onCapture: (suspend (File) -> Unit) -> Unit,
    onSwitch: () -> Unit,
    onRetry: () -> Unit,
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val main = remember(context) { ContextCompat.getMainExecutor(context) }
    val preview = remember(context) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    val camera = remember(context) {
        LifecycleCameraController(context.applicationContext).apply { setEnabledUseCases(CameraController.IMAGE_CAPTURE or CameraController.IMAGE_ANALYSIS) }
    }
    var hint by remember{mutableStateOf(GuideHint.FIND)}
    var bothLenses by remember { mutableStateOf(false) }
    var streaming by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    DisposableEffect(camera, owner, preview) {
        var attached = true
        val worker=java.util.concurrent.Executors.newSingleThreadExecutor()
        val analyzer=GuideAnalyzer(context.applicationContext){next->main.execute{if(attached)hint=next}}
        camera.setImageAnalysisAnalyzer(worker,analyzer)
        var info: CameraInfo? = null
        val streamObserver = Observer<PreviewView.StreamState> { streaming = it == PreviewView.StreamState.STREAMING }
        val cameraObserver = Observer<CameraState> { failed = it.error != null }
        preview.previewStreamState.observe(owner, streamObserver)
        val initialization = camera.initializationFuture
        initialization.addListener({
            if (attached) {
                try {
                    initialization.get()
                    val back = camera.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
                    val selfie = camera.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
                    check(back || selfie)
                    bothLenses = back && selfie
                    camera.cameraSelector = if (selfie && (front || !back)) {
                        CameraSelector.DEFAULT_FRONT_CAMERA
                    } else {
                        CameraSelector.DEFAULT_BACK_CAMERA
                    }
                    preview.controller = camera
                    try { camera.bindToLifecycle(owner) } catch(unsupported:IllegalStateException){
                        camera.clearImageAnalysisAnalyzer()
                        camera.setEnabledUseCases(CameraController.IMAGE_CAPTURE)
                        camera.bindToLifecycle(owner)
                    }
                    info = camera.cameraInfo
                    info?.cameraState?.observe(owner, cameraObserver)
                } catch (error: Exception) {
                    Log.w("BookCamera", "Camera binding failed", error)
                    failed = true
                }
            }
        }, main)
        onDispose {
            attached = false
            info?.cameraState?.removeObserver(cameraObserver)
            preview.previewStreamState.removeObserver(streamObserver)
            preview.controller = null
            camera.clearImageAnalysisAnalyzer()
            camera.unbind()
            worker.execute{analyzer.close()};worker.shutdown()
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { preview }, modifier = Modifier.fillMaxSize())
        if(streaming && !failed && !capturing)CameraGuideOverlay(hint)
        if (failed) {
            Column(
                Modifier.align(Alignment.Center).safeDrawingPadding().padding(24.dp)
                    .background(Color.Black.copy(alpha = 0.85f), MaterialTheme.shapes.large).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(R.string.camera_unavailable), color = Color.White, textAlign = TextAlign.Center)
                Button(onRetry) { Text(stringResource(R.string.try_again)) }
            }
        } else if (!streaming || capturing) {
            val busyLabel = stringResource(if (capturing) R.string.preparing_photo else R.string.camera_title)
            CircularProgressIndicator(
                Modifier.align(Alignment.Center).semantics { contentDescription = busyLabel },
                color = Color.White,
            )
        }
        val ready = streaming && !capturing && !failed
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().safeDrawingPadding().padding(20.dp)) {
            val shutterLabel = stringResource(R.string.take_photo)
            val ink = if (ready) Color.White else Color.LightGray
            IconButton(
                onClick = { onCapture { file -> camera.writeCapture(file, main) } },
                enabled = ready,
                modifier = Modifier.align(Alignment.Center).size(84.dp).semantics { contentDescription = shutterLabel },
            ) {
                Box(Modifier.fillMaxSize().border(3.dp, ink, CircleShape).padding(7.dp).background(ink, CircleShape))
            }
            if (bothLenses) {
                IconButton(
                    onClick = onSwitch,
                    enabled = !capturing,
                    modifier = Modifier.align(Alignment.CenterEnd).size(52.dp)
                        .background(Color.Black.copy(alpha = 0.65f), CircleShape),
                ) {
                    Icon(
                        painterResource(R.drawable.ic_switch_camera),
                        stringResource(if (front) R.string.switch_to_back else R.string.switch_to_front),
                        tint = Color.White,
                    )
                }
            }
        }
    }
}

private suspend fun LifecycleCameraController.writeCapture(file: File, executor: Executor): Unit =
    suspendCoroutine { result ->
        val output = ImageCapture.OutputFileOptions.Builder(file).build()
        takePicture(output, executor, object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) = result.resume(Unit)
            override fun onError(exception: ImageCaptureException) = result.resumeWithException(exception)
        })
    }
