package com.boyamakitabim.app.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.boyamakitabim.app.R
import com.boyamakitabim.app.conversion.DrawingDetail
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BookTopBar(onBack: (() -> Unit)?) {
    CenterAlignedTopAppBar(
        title = { Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium) },
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(painterResource(R.drawable.ic_back), stringResource(R.string.go_back))
                }
            }
        },
    )
}

@Composable
internal fun ConversionPreview(
    original: ImageBitmap?,
    hasOriginal: Boolean = true,
    @StringRes originalDescription: Int,
    drawing: ImageBitmap?,
    onContinue: () -> Unit,
    onBack: () -> Unit,
    detail: DrawingDetail? = null,
    onDetail: (DrawingDetail) -> Unit = {},
    onInspect: () -> Unit = {},
    onNewPhoto: (() -> Unit)? = null,
    extra: (@Composable () -> Unit)? = null,
    canPaint: Boolean = true,
) {
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { BookTopBar(onBack) },
    ) { insets ->
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().padding(insets),
            contentAlignment = Alignment.Center,
        ) {
            val contentWidth = minOf(maxWidth, 840.dp) - 32.dp
            val panelWidth = if (hasOriginal) (contentWidth - 12.dp) / 2 else contentWidth
            val controlsHeight = if (extra == null) 294.dp else 410.dp
            val panelHeight = minOf(panelWidth * (4f / 3f), (maxHeight - controlsHeight).coerceAtLeast(108.dp), 500.dp)
            Column(
                modifier = Modifier
                    .widthIn(max = 840.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.comparison_ready),
                    modifier = Modifier.semantics { heading() }.then(if (detail != null)
                        Modifier.combinedClickable(onLongClickLabel = stringResource(R.string.drawing_stages),
                            onLongClick = onInspect, onClick = {}) else Modifier),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (hasOriginal) {
                        ComparisonPanel(Modifier.weight(1f), R.string.comparison_original, originalDescription, original, panelHeight)
                    }
                    ComparisonPanel(Modifier.weight(1f), R.string.comparison_drawing, R.string.line_art, drawing, panelHeight)
                }
                if (detail != null) {
                    val label = stringResource(R.string.drawing_detail)
                    val selected = stringResource(detail.label)
                    Text(stringResource(R.string.current_drawing_detail, selected), style = MaterialTheme.typography.titleMedium)
                    Slider(value = detail.ordinal.toFloat(), onValueChange = { onDetail(DrawingDetail.entries[it.roundToInt()]) },
                        steps = 1, valueRange = 0f..2f, modifier = Modifier.fillMaxWidth().semantics {
                            contentDescription = label
                            stateDescription = selected
                        })
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        DrawingDetail.entries.forEach { value ->
                            Box(Modifier.heightIn(min = 48.dp).widthIn(min = 52.dp)
                                .selectable(selected = value == detail, role = Role.RadioButton,
                                    onClick = { onDetail(value) }), contentAlignment = Alignment.Center) {
                                Text(stringResource(value.label),
                                    fontWeight = if (value == detail) FontWeight.Bold else FontWeight.Normal)
                            }
                        }
                    }
                }
                extra?.invoke()
                Button(
                    onClick = onContinue,
                    enabled = drawing != null && canPaint,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Text(stringResource(R.string.open_coloring))
                }
                if (onNewPhoto != null) OutlinedButton(onNewPhoto, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.new_photo))
                }
            }
        }
    }
}

@Composable
private fun ComparisonPanel(
    modifier: Modifier,
    @StringRes caption: Int,
    @StringRes description: Int,
    bitmap: ImageBitmap?,
    height: Dp,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(caption), style = MaterialTheme.typography.titleSmall)
        Surface(
            modifier = Modifier.fillMaxWidth().height(height),
            shape = MaterialTheme.shapes.small,
            color = Color.White,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Box(Modifier.fillMaxSize().padding(4.dp), contentAlignment = Alignment.Center) {
                if (bitmap != null) {
                    Image(bitmap, stringResource(description), Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                } else {
                    CircularProgressIndicator()
                }
            }
        }
    }
}
