package com.boyamakitabim.app.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.boyamakitabim.app.BuildConfig
import com.boyamakitabim.app.R
import com.boyamakitabim.app.conversion.ConversionProblem
import com.boyamakitabim.app.conversion.ConversionState
import com.boyamakitabim.app.conversion.ConversionViewModel
import com.boyamakitabim.app.conversion.DrawingDetail
import com.boyamakitabim.app.conversion.retryable
import java.io.File

@Composable
internal fun ConversionScreen(
    model: ConversionViewModel,
    photo: File,
    fromGallery: Boolean,
    replacing: Boolean,
    @StringRes notice: Int?,
    onContinue: () -> Unit,
    onNewPhoto: () -> Unit,
    onBack: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        ConversionContent(model, photo, fromGallery, replacing, onContinue, onNewPhoto, onBack)
        Box(Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(16.dp)) { PhotoNotice(notice) }
    }
}

@Composable
private fun ConversionContent(
    model: ConversionViewModel,
    photo: File,
    fromGallery: Boolean,
    replacing: Boolean,
    onContinue: () -> Unit,
    onNewPhoto: () -> Unit,
    onBack: () -> Unit,
) {
    val state by model.state.collectAsStateWithLifecycle()
    // While a replacement photo is being imported the outgoing result must not be actionable.
    val result = if (replacing) ConversionState.Loading else state
    if (result is ConversionState.Ready) {
        var inspect by rememberSaveable(photo.path) { mutableStateOf(false) }
        val drawing = rememberPhotoBitmap(result.file, model::resultUnavailable)
        ConversionPreview(
            drawing = drawing,
            onContinue = { model.startPainting(onContinue) },
            onNewPhoto = onNewPhoto,
            newPhotoLabel = if (fromGallery) R.string.pick_another_photo else R.string.retake,
            onBack = onBack,
            onInspect = if (BuildConfig.DEBUG && result.stages != null) {{ inspect = true }} else null,
        )
        if (inspect && result.stages != null)
            StageScreen(photo, result.stages, DrawingDetail.MEDIUM) { inspect = false }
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
                    val view = failureView(result.problem, fromGallery)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Icon(painterResource(view.icon), null, Modifier.size(56.dp))
                        Text(stringResource(view.message), style = MaterialTheme.typography.bodyLarge)
                    }
                    if (view.canRetry) {
                        Button(model::retry, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                            Text(stringResource(R.string.try_again))
                        }
                        OutlinedButton(onNewPhoto, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                            Text(stringResource(view.replace))
                        }
                    } else {
                        Button(onNewPhoto, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                            Text(stringResource(view.replace))
                        }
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

internal data class FailureView(
    @StringRes val message: Int,
    val canRetry: Boolean,
    @StringRes val replace: Int,
    @DrawableRes val icon: Int,
)

internal fun failureView(problem: ConversionProblem, fromGallery: Boolean): FailureView {
    val message =
        when (problem) {
            ConversionProblem.OFFLINE -> R.string.conversion_offline
            ConversionProblem.TIMEOUT -> R.string.conversion_timeout
            ConversionProblem.SERVER -> R.string.conversion_server
            ConversionProblem.CONNECTION -> R.string.conversion_connection
            ConversionProblem.NO_PERSON -> R.string.conversion_no_person
            ConversionProblem.BUSY -> R.string.conversion_busy
            ConversionProblem.INVALID_IMAGE -> R.string.conversion_small_photo
            ConversionProblem.CONFIGURATION -> R.string.conversion_config
            ConversionProblem.MISSING_PHOTO -> R.string.photo_missing
            ConversionProblem.INTERRUPTED -> R.string.conversion_interrupted
            ConversionProblem.STORAGE -> R.string.conversion_storage
            ConversionProblem.DEVICE -> R.string.conversion_device_error
        }
    return FailureView(
        message = message,
        canRetry = problem.retryable,
        replace = if (fromGallery) R.string.pick_another_photo else R.string.retake,
        icon = if (problem.retryable) R.drawable.ic_conversion else R.drawable.ic_camera,
    )
}
