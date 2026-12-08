package com.boyamakitabim.sunucu

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

class ServerActivity : ComponentActivity() {
    private var shared by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        shared = if (savedInstanceState == null) sharedImage(intent)
            else savedInstanceState.getString("shared")?.let(Uri::parse)
        setContent { MaterialTheme { ServerScreen(shared, { shared = null }) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        shared = sharedImage(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("shared", shared?.toString())
        super.onSaveInstanceState(outState)
    }

    private fun sharedImage(intent: Intent): Uri? {
        if (intent.action != Intent.ACTION_SEND || intent.type?.startsWith("image/") != true) return null
        return (IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri)?.takeIf { it.scheme == "content" }
    }
}

internal data class HostUi(val preview: Bitmap? = null, val busy: Boolean = false, val error: Int? = null)

internal class ServerModel(application: Application) : AndroidViewModel(application) {
    private val store = PageStore(application)
    private val mutable = MutableStateFlow(HostUi())
    val state = mutable.asStateFlow()

    init { refresh() }

    fun refresh() = run(R.string.host_error) {}

    fun select(uri: Uri) = run(R.string.import_error) {
        if (uri.scheme != "content") throw IOException("Expected picked content")
        val resolver = getApplication<Application>().contentResolver
        resolver.openInputStream(uri)?.use { store.replace(it) } ?: throw IOException("Cannot read picked image")
    }

    fun remove() = run(R.string.remove_error) { store.remove() }

    private fun run(error: Int, action: () -> Unit) {
        if (mutable.value.busy) return
        mutable.value = mutable.value.copy(busy = true, error = null)
        viewModelScope.launch {
            try {
                val preview = withContext(Dispatchers.IO) {
                    PhoneHost.start(getApplication())
                    action()
                    if (store.page.isFile) BitmapFactory.decodeFile(store.page.path,
                        BitmapFactory.Options().apply { inSampleSize = 4 }) else null
                }
                mutable.value = HostUi(preview)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { mutable.value = mutable.value.copy(busy = false, error = error) }
        }
    }
}

@Composable
private fun ServerScreen(shared: Uri?, dismissShared: () -> Unit, model: ServerModel = viewModel()) {
    val ui by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val prompt = stringResource(R.string.prompt)
    val label = stringResource(R.string.prompt_label)
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(model::select)
    }
    val canShare = remember(context) { geminiIntent("image/jpeg").resolveActivity(context.packageManager) != null }
    val pickPortrait = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                val send = geminiDraft(uri, context.contentResolver.getType(uri) ?: "image/*", prompt)
                copyPrompt(context, label, prompt)
                context.startActivity(send)
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(context, R.string.gemini_unavailable, Toast.LENGTH_LONG).show()
            } catch (_: SecurityException) {
                Toast.makeText(context, R.string.gemini_unavailable, Toast.LENGTH_LONG).show()
            }
        }
    }
    if (shared != null) AlertDialog(
        onDismissRequest = dismissShared,
        title = { Text(stringResource(R.string.share_title)) },
        text = { Text(stringResource(R.string.share_body)) },
        confirmButton = { Button({ model.select(shared); dismissShared() }, enabled = !ui.busy) { Text(stringResource(R.string.share_accept)) } },
        dismissButton = { TextButton(dismissShared) { Text(stringResource(R.string.share_cancel)) } },
    )
    Surface(modifier = Modifier.fillMaxSize()) {
        Box(Modifier.safeDrawingPadding().fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 520.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(stringResource(R.string.title), style = MaterialTheme.typography.headlineLarge)
                Text(stringResource(R.string.description), style = MaterialTheme.typography.bodyLarge)
                val preview = ui.preview
                if (ui.busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(stringResource(R.string.busy))
                } else {
                    Text(stringResource(if (preview == null) R.string.empty else R.string.page_ready),
                        style = MaterialTheme.typography.titleMedium)
                }
                if (preview != null) Image(preview.asImageBitmap(), stringResource(R.string.page_ready),
                    Modifier.fillMaxWidth().heightIn(max = 280.dp), contentScale = ContentScale.Fit)
                ui.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                if (ui.error == R.string.host_error) {
                    Button(model::refresh, enabled = !ui.busy) { Text(stringResource(R.string.retry)) }
                } else {
                    Button({ pick.launch(arrayOf("image/png", "image/jpeg", "image/webp")) },
                        Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !ui.busy) {
                        Text(stringResource(if (preview == null) R.string.image_picker else R.string.replace))
                    }
                    if (preview != null) TextButton(model::remove, enabled = !ui.busy) {
                        Text(stringResource(R.string.remove))
                    }
                }
                if (canShare) {
                    Text(stringResource(R.string.gemini_help))
                    OutlinedButton({ pickPortrait.launch(arrayOf("image/jpeg", "image/png", "image/webp")) },
                        Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !ui.busy) {
                        Text(stringResource(R.string.gemini_prepare))
                    }
                }
                TextButton({
                    copyPrompt(context, label, prompt)
                    if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, R.string.prompt_copied, Toast.LENGTH_SHORT).show()
                }) { Text(stringResource(R.string.prompt_copy)) }
            }
        }
    }
}

internal fun geminiIntent(mime: String) = Intent(Intent.ACTION_SEND)
    .setPackage("com.google.android.apps.bard").setType(mime)

internal fun geminiDraft(uri: Uri, mime: String, prompt: String): Intent = geminiIntent(mime).apply {
    putExtra(Intent.EXTRA_STREAM, uri)
    putExtra(Intent.EXTRA_TEXT, prompt)
    clipData = ClipData("image", arrayOf(mime), ClipData.Item(uri))
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}

private fun copyPrompt(context: Context, label: String, prompt: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, prompt))
}
