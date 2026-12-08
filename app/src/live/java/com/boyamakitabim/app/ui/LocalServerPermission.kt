package com.boyamakitabim.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.boyamakitabim.app.BuildConfig
import com.boyamakitabim.app.R

@Composable
internal fun LocalServerPermission(
    needsNetwork: Boolean, onBack: () -> Unit, onNewPhoto: () -> Unit, content: @Composable () -> Unit,
) {
    if (!BuildConfig.LOCAL_SERVER || Build.VERSION.SDK_INT < 37 || !needsNetwork) {
        content()
        return
    }
    val context = LocalContext.current
    val activity = LocalActivity.current
    val permission = Manifest.permission.ACCESS_LOCAL_NETWORK
    fun hasAccess() = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(hasAccess()) }
    var asked by rememberSaveable { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) {
        if (!granted && !asked) {
            asked = true
            request.launch(permission)
        }
    }
    LifecycleResumeEffect(context) { granted = hasAccess(); onPauseOrDispose { } }
    if (granted) {
        content()
        return
    }
    Scaffold(topBar = { BookTopBar(onBack) }, contentWindowInsets = WindowInsets.safeDrawing) { insets ->
        Box(Modifier.fillMaxSize().padding(insets), contentAlignment = Alignment.Center) {
            Column(Modifier.widthIn(max = 440.dp).verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.lan_permission_title), style = MaterialTheme.typography.headlineMedium)
                Text(stringResource(R.string.lan_permission_info))
                val settings = asked && activity?.shouldShowRequestPermissionRationale(permission) == false
                Button({
                    if (settings) {
                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null)))
                    } else request.launch(permission)
                }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text(stringResource(if (settings) R.string.open_settings else R.string.allow_lan))
                }
                OutlinedButton(onNewPhoto, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.new_photo)) }
            }
        }
    }
}
