package com.boyamakitabim.app.ui

import android.content.Context
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import com.boyamakitabim.app.BuildConfig
import com.boyamakitabim.app.R

@Composable
internal fun ConsentGate(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val prefs = remember { context.getSharedPreferences("photo_consent", Context.MODE_PRIVATE) }
    val demo = BuildConfig.DEMO_MODE
    val onDevice = BuildConfig.ON_DEVICE
    val local = BuildConfig.LOCAL_SERVER
    val consentKey = if (demo) "demo.v1" else if (onDevice) "device.v1" else if (local) "local.v1" else "server.v2"
    var accepted by remember(consentKey) { mutableStateOf(prefs.getBoolean(consentKey, false)) }
    if (accepted) {
        content()
        return
    }
    Surface(Modifier.fillMaxSize()) {
        Box(Modifier.safeDrawingPadding(), contentAlignment = Alignment.Center) {
            Column(
                Modifier.widthIn(max = 440.dp).verticalScroll(rememberScrollState()).padding(28.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primary) {
                    Image(painterResource(R.drawable.ic_book), null, Modifier.size(80.dp))
                }
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineLarge)
                val notice = if (demo) R.string.consent_demo else if (onDevice) R.string.consent_device
                    else if (local) R.string.consent_local else R.string.consent_server
                Text(stringResource(notice),
                    style = MaterialTheme.typography.bodyLarge)
                Button(onClick = {
                    prefs.edit { putBoolean(consentKey, true) }
                    accepted = true
                }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text(stringResource(R.string.consent_accept))
                }
                TextButton(onClick = { activity?.finish() }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text(stringResource(R.string.consent_later))
                }
            }
        }
    }
}
