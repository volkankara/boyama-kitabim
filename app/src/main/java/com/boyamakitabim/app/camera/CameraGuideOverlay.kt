package com.boyamakitabim.app.camera

import android.media.AudioManager
import android.media.ToneGenerator
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.boyamakitabim.app.R

@Composable
internal fun CameraGuideOverlay(hint: GuideHint) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("camera-guide", 0) }
    var audible by remember { mutableStateOf(prefs.getBoolean("spoken", false)) }
    var voice by remember { mutableStateOf<TextToSpeech?>(null) }
    var initialized by remember { mutableStateOf(false) }
    var hasLocalVoice by remember { mutableStateOf(false) }
    var tone by remember { mutableStateOf<ToneGenerator?>(null) }
    DisposableEffect(audible, ctx) {
        var alive = true
        var engine: TextToSpeech? = null
        if (audible) {
            tone = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 50) }.getOrNull()
            engine =
                TextToSpeech(ctx.applicationContext) { status ->
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        if (alive) {
                            val tr =
                                if (status == TextToSpeech.SUCCESS)
                                    engine?.voices?.firstOrNull {
                                        it.locale.language == "tr" &&
                                            !it.isNetworkConnectionRequired &&
                                            "notInstalled" !in it.features.orEmpty()
                                    }
                                else null
                            hasLocalVoice =
                                tr != null && engine?.setVoice(tr) == TextToSpeech.SUCCESS
                            voice = engine
                            initialized = true
                        }
                    }
                }
        }
        onDispose {
            alive = false
            engine?.stop()
            engine?.shutdown()
            tone?.release()
            tone = null
            voice = null
            initialized = false
            hasLocalVoice = false
        }
    }
    val message = stringResource(hint.label)
    LaunchedEffect(hint, audible, initialized) {
        if (audible && initialized) {
            if (
                !hasLocalVoice ||
                    voice?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "camera-guide") ==
                        TextToSpeech.ERROR
            )
                tone?.startTone(
                    if (hint == GuideHint.READY) ToneGenerator.TONE_PROP_ACK
                    else ToneGenerator.TONE_PROP_BEEP,
                    125,
                )
        }
    }
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val width = minOf(size.width * .58f, size.height * .43f)
            val height = width * 1.30f
            val top = Offset((size.width - width) / 2, size.height * .44f - height / 2)
            drawOval(
                Color.Black.copy(alpha = .45f),
                top,
                Size(width, height),
                style = Stroke(4.dp.toPx()),
            )
            drawOval(
                if (hint == GuideHint.READY) Color(0xffb5f7a7) else Color.White,
                top,
                Size(width, height),
                style = Stroke(2.dp.toPx()),
            )
        }
        Row(
            Modifier.align(Alignment.BottomCenter)
                .safeDrawingPadding()
                .padding(bottom = 116.dp)
                .background(Color.Black.copy(.76f), RoundedCornerShape(24.dp))
                .padding(start = 13.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(hint.symbol, color = Color.White, modifier = Modifier.clearAndSetSemantics {})
            Text(
                message,
                color = Color.White,
                modifier =
                    Modifier.padding(horizontal = 8.dp).semantics {
                        liveRegion = LiveRegionMode.Polite
                    },
            )
            TextButton(
                onClick = {
                    audible = !audible
                    prefs.edit().putBoolean("spoken", audible).apply()
                }
            ) {
                Text(
                    stringResource(
                        if (audible) R.string.guide_sound_on else R.string.guide_sound_off
                    ),
                    color = Color.White,
                )
            }
        }
    }
}
