package com.boyamakitabim.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.boyamakitabim.app.R
import com.boyamakitabim.app.painting.PaintExit
import com.boyamakitabim.app.painting.PaintingViewModel
import java.io.File

@Composable
internal fun FinishScreen(photo: File, model: PaintingViewModel, onBack: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var denied by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        denied = !granted
        if (granted) model.finish(PaintExit.SAVED)
    }
    LaunchedEffect(photo) { model.open(photo) }
    LaunchedEffect(state.document) { if (state.document != null) model.preparePreview() }
    BackHandler { if (!state.busy) onBack() }
    val bitmap = state.preview?.let { rememberPhotoBitmap(it) { model.previewUnavailable() } }
    val actions: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (denied) {
                Text(stringResource(R.string.gallery_permission))
                TextButton({
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                }) { Text(stringResource(R.string.open_settings)) }
            }
            state.error?.let {
                Text(stringResource(it), color = MaterialTheme.colorScheme.error)
                if (bitmap == null) TextButton({ if (state.document == null) model.retryOpen(photo) else model.preparePreview() }) {
                    Text(stringResource(R.string.try_again))
                }
            }
            Button(onClick = {
                if (Build.VERSION.SDK_INT < 29 && context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                    permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                } else {
                    denied = false
                    model.finish(PaintExit.SAVED)
                }
            }, enabled = bitmap != null && !state.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Icon(painterResource(R.drawable.ic_gallery), null, Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.save_to_gallery))
            }
            OutlinedButton({ model.finish(PaintExit.SKIPPED) }, enabled = !state.busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) { Text(stringResource(R.string.skip_save)) }
        }
    }
    val preview: @Composable (Modifier) -> Unit = { modifier ->
        Box(modifier.background(Color.White), contentAlignment = Alignment.Center) {
            if (bitmap != null) Image(bitmap, stringResource(R.string.finished_art), Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            else if (state.error == null) CircularProgressIndicator()
        }
    }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onBack, enabled = !state.busy) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.go_back)) }
                Text(stringResource(R.string.finish_title), style = MaterialTheme.typography.titleLarge)
            }
            BoxWithConstraints(Modifier.fillMaxSize()) {
                if (maxWidth > maxHeight && maxHeight < 480.dp) {
                    Row {
                        preview(Modifier.weight(1f).fillMaxHeight())
                        Column(Modifier.width(240.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.Center) { actions() }
                    }
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        preview(Modifier.weight(1f).fillMaxWidth())
                        Box(Modifier.widthIn(max = 520.dp)) { actions() }
                    }
                }
            }
        }
    }
}
