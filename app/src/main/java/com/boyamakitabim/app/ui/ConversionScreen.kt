package com.boyamakitabim.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.boyamakitabim.app.R
import com.boyamakitabim.app.conversion.ConversionProblem
import com.boyamakitabim.app.conversion.ConversionState
import com.boyamakitabim.app.conversion.ConversionViewModel
import com.boyamakitabim.app.conversion.PortraitVersion
import java.io.File

@Composable
internal fun ConversionScreen(
    model: ConversionViewModel,
    photo: File,
    fromGallery: Boolean,
    onContinue: () -> Unit,
    onNewPhoto: () -> Unit,
    onBack: () -> Unit,
) {
    val state by model.state.collectAsStateWithLifecycle()
    val result = state
    if (result is ConversionState.Ready) {
        var inspect by rememberSaveable(photo.path) { mutableStateOf(false) }
        var compare by rememberSaveable(photo.path) { mutableStateOf(false) }
        val drawing = rememberPhotoBitmap(result.file, model::resultUnavailable)
        // A finished page can still open if its source preview is evicted from the cache.
        val original = rememberPhotoBitmap(photo) {}
        ConversionPreview(
            original = original,
            hasOriginal = photo.isFile,
            originalDescription =
                if (fromGallery) R.string.picked_photo_preview else R.string.photo_preview,
            drawing = drawing,
            onContinue = { model.startPainting(onContinue) },
            onBack = onBack,
            detail = result.detail.takeIf { result.stages != null },
            onDetail = model::selectDetail,
            onInspect = { inspect = true },
            onNewPhoto = onNewPhoto,
            canPaint = !result.preparingVariant,
            extra =
                if (result.versions) {
                    {
                        val proportionsLabel = stringResource(R.string.character_proportions)
                        val hasHead = result.stages?.let { !File(it, "no-face").isFile } == true
                        Row(
                            Modifier.fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .semantics { contentDescription = proportionsLabel }
                                .toggleable(
                                    value = result.version == PortraitVersion.CHARACTER,
                                    enabled = hasHead && !result.preparingVariant,
                                    role = Role.Switch,
                                    onValueChange = { model.prepareVariants(it) },
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                stringResource(R.string.character_proportions),
                                Modifier.weight(1f),
                            )
                            Switch(
                                checked = result.version == PortraitVersion.CHARACTER,
                                onCheckedChange = null,
                                enabled = hasHead && !result.preparingVariant,
                            )
                        }
                        if (!hasHead) Text(stringResource(R.string.no_head_scale))
                        if (result.preparingVariant)
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        if (result.variantProblem != null)
                            Text(stringResource(R.string.variant_error))
                        OutlinedButton(
                            {
                                compare = true
                                model.prepareVariants()
                            },
                            Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            enabled = !result.preparingVariant,
                        ) {
                            Text(stringResource(R.string.compare_versions))
                        }
                    }
                } else null,
        )
        if (inspect && result.stages != null)
            StageScreen(photo, result.version.inRoot(result.stages), result.detail) {
                inspect = false
            }
        if (compare && result.stages != null && result.versions)
            VersionComparison(result, { model.prepareVariants() }) { compare = false }
        return
    }
    Scaffold(topBar = { BookTopBar(onBack) }, contentWindowInsets = WindowInsets.safeDrawing) {
        padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
            Column(
                Modifier.widthIn(max = 440.dp).verticalScroll(rememberScrollState()).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Text(
                    stringResource(R.string.conversion_title),
                    style = MaterialTheme.typography.headlineMedium,
                )
                if (result is ConversionState.Failed) {
                    val message =
                        when (result.problem) {
                            ConversionProblem.OFFLINE -> R.string.conversion_offline
                            ConversionProblem.TIMEOUT -> R.string.conversion_timeout
                            ConversionProblem.SERVER -> R.string.conversion_server
                            ConversionProblem.CONNECTION -> R.string.conversion_connection
                            ConversionProblem.NO_PERSON -> R.string.conversion_no_person
                            ConversionProblem.BUSY -> R.string.conversion_busy
                            ConversionProblem.INVALID_IMAGE -> R.string.conversion_image
                            ConversionProblem.CONFIGURATION -> R.string.conversion_config
                            ConversionProblem.MISSING_PHOTO -> R.string.photo_missing
                            ConversionProblem.INTERRUPTED -> R.string.conversion_interrupted
                            ConversionProblem.STORAGE -> R.string.conversion_storage
                            ConversionProblem.DEVICE -> R.string.conversion_device_error
                        }
                    Text(stringResource(message), style = MaterialTheme.typography.bodyLarge)
                    Button(model::retry, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        Text(stringResource(R.string.try_again))
                    }
                    OutlinedButton(onNewPhoto, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        Text(
                            stringResource(
                                if (fromGallery) R.string.back_to_photo_selection
                                else R.string.new_photo
                            )
                        )
                    }
                } else {
                    CircularProgressIndicator(Modifier.size(52.dp))
                    Text(
                        stringResource(R.string.conversion_loading),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        }
    }
}
