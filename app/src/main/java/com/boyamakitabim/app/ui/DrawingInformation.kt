package com.boyamakitabim.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.boyamakitabim.app.R
import com.boyamakitabim.app.conversion.ConversionState
import com.boyamakitabim.app.conversion.DrawingDetail
import com.boyamakitabim.app.conversion.DrawingStage
import com.boyamakitabim.app.conversion.PortraitVersion
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
private fun InformationScreen(title: Int, close: () -> Unit, content: @Composable () -> Unit) {
    Dialog(close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(title),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    TextButton(close) { Text(stringResource(R.string.close_panel)) }
                }
                content()
            }
        }
    }
}

@Composable
internal fun StageScreen(photo: File, directory: File, detail: DrawingDetail, close: () -> Unit) {
    var expanded by rememberSaveable(photo.path) { mutableStateOf<Int?>(null) }
    val steps =
        listOf(R.string.comparison_original to photo) +
            DrawingStage.entries
                .map { it.label to it.file(directory, detail) }
                .filter { it.second.isFile }
    val selected = steps.firstOrNull { it.first == expanded }
    if (selected != null) {
        InformationScreen(selected.first, { expanded = null }) {
            ZoomableDrawing(selected.second, selected.first)
        }
        return
    }
    InformationScreen(R.string.drawing_stages, close) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(steps, key = { it.first }) { (label, file) ->
                Text(stringResource(label), style = MaterialTheme.typography.titleMedium)
                if (label == R.string.stage_face && File(directory, "no-face").isFile)
                    Text(stringResource(R.string.stage_no_face))
                if (label == R.string.stage_beard && File(directory, "no-beard").isFile)
                    Text(stringResource(R.string.stage_no_beard))
                if (label == R.string.stage_hair && File(directory, "no-hair-locks").isFile)
                    Text(stringResource(R.string.stage_no_locks))
                val bitmap = rememberPhotoBitmap(file) {}
                Box(
                    Modifier.fillMaxWidth().height(330.dp).background(Color.White).clickable {
                        expanded = label
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    if (bitmap != null)
                        Image(
                            bitmap,
                            stringResource(label),
                            Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit,
                        )
                }
            }
        }
    }
}

@Composable
private fun ZoomableDrawing(file: File, label: Int) {
    var zoom by remember(file) { mutableFloatStateOf(1f) }
    var x by remember(file) { mutableFloatStateOf(0f) }
    var y by remember(file) { mutableFloatStateOf(0f) }
    val bitmap = rememberPhotoBitmap(file) {}
    Box(
        Modifier.fillMaxSize().background(Color.White).clipToBounds().pointerInput(file) {
            detectTransformGestures { center, pan, factor, _ ->
                val next = (zoom * factor).coerceIn(1f, 8f)
                val ratio = next / zoom
                x =
                    ((x + size.width * .5f - center.x) * ratio + center.x - size.width * .5f +
                            pan.x)
                        .coerceIn(-size.width * (next - 1) / 2, size.width * (next - 1) / 2)
                y =
                    ((y + size.height * .5f - center.y) * ratio + center.y - size.height * .5f +
                            pan.y)
                        .coerceIn(-size.height * (next - 1) / 2, size.height * (next - 1) / 2)
                zoom = next
            }
        }
    ) {
        if (bitmap != null)
            Image(
                bitmap,
                stringResource(label),
                Modifier.fillMaxSize().graphicsLayer {
                    scaleX = zoom
                    scaleY = zoom
                    translationX = x
                    translationY = y
                },
                contentScale = ContentScale.Fit,
            )
    }
}

@Composable
internal fun VersionComparison(ready: ConversionState.Ready, retry: () -> Unit, close: () -> Unit) {
    val root = ready.stages ?: return
    val entries =
        listOf(
                R.string.previous_drawing to PortraitVersion.PREVIOUS,
                R.string.natural_drawing to PortraitVersion.NATURAL,
                R.string.character_drawing to PortraitVersion.CHARACTER,
            )
            .filter { (label, _) ->
                label != R.string.character_drawing || !File(root, "no-face").isFile
            }
    var expanded by rememberSaveable(root.path) { mutableStateOf<Int?>(null) }
    val chosen = entries.firstOrNull { it.first == expanded }
    if (chosen != null) {
        InformationScreen(chosen.first, { expanded = null }) {
            ZoomableDrawing(ready.detail.page(chosen.second.inRoot(root)), chosen.first)
        }
        return
    }
    InformationScreen(R.string.compare_versions, close) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (ready.preparingVariant) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(stringResource(R.string.variant_loading))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                entries.forEach { (label, version) ->
                    val file = ready.detail.page(version.inRoot(root))
                    val available = file.length() > 0
                    Column(
                        Modifier.weight(1f).clickable(enabled = available) { expanded = label }
                    ) {
                        Text(stringResource(label), style = MaterialTheme.typography.labelLarge)
                        Box(
                            Modifier.fillMaxWidth().aspectRatio(.75f).background(Color.White),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (available) {
                                val bmp = rememberPhotoBitmap(file) {}
                                if (bmp != null)
                                    Image(
                                        bmp,
                                        stringResource(label),
                                        Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Fit,
                                    )
                            }
                        }
                    }
                }
            }
            if (
                !ready.preparingVariant &&
                    entries.any { ready.detail.page(it.second.inRoot(root)).length() == 0L }
            ) {
                Text(
                    stringResource(
                        if (ready.variantProblem != null) R.string.variant_error
                        else R.string.variant_loading
                    )
                )
                Button(retry) { Text(stringResource(R.string.try_again)) }
            }
        }
    }
}

@Composable
internal fun ExampleImage(file: File) {
    var expanded by rememberSaveable(file.path) { mutableStateOf(false) }
    val bitmap = rememberPhotoBitmap(file) {} ?: return
    val title = stringResource(R.string.drawing_example)
    Row(
        Modifier.heightIn(min = 48.dp).clickable { expanded = true },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(bitmap, title, Modifier.size(39.dp).background(Color.White))
    }
    if (expanded)
        InformationScreen(R.string.drawing_example, { expanded = false }) {
            Image(
                bitmap,
                title,
                Modifier.fillMaxSize().background(Color.White),
                contentScale = ContentScale.Fit,
            )
        }
}

@Composable
internal fun AboutModels(close: () -> Unit) {
    val assets = LocalContext.current.assets
    val licenses = remember {
        listOf(
            "AnimeGANv3" to "animegan",
            "Informative Drawings" to "informative-drawings",
            "MediaPipe · SelfieMulticlass (256 × 256) / Face Landmarker" to "mediapipe",
            "YuNet" to "yunet",
            "OpenCV" to "opencv",
            "ONNX Runtime" to "onnxruntime",
            "LiteRT" to "litert",
        )
    }
    var active by rememberSaveable { mutableStateOf("") }
    val notice by
        produceState("", active) {
            value =
                if (active.isEmpty()) ""
                else
                    withContext(Dispatchers.IO) {
                        assets.open("notices/$active.txt").bufferedReader().use { it.readText() }
                    }
        }
    InformationScreen(R.string.about_models, close) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.about_description))
            licenses.forEach { (title, name) ->
                OutlinedButton(
                    { active = if (active == name) "" else name },
                    Modifier.fillMaxWidth(),
                ) {
                    Text(title)
                }
                if (active == name) Text(notice, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
