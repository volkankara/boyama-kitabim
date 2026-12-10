package com.boyamakitabim.app.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.boyamakitabim.app.R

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
    drawing: ImageBitmap?,
    onContinue: () -> Unit,
    onNewPhoto: () -> Unit,
    @StringRes newPhotoLabel: Int,
    onBack: () -> Unit,
    @StringRes notice: Int?,
    onInspect: (() -> Unit)?,
) {
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { BookTopBar(onBack) },
    ) { insets ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(insets), contentAlignment = Alignment.TopCenter) {
            // The drawing takes the free height; on a short screen it keeps a minimum and the column scrolls.
            Column(
                modifier = Modifier
                    .widthIn(max = 840.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.comparison_ready),
                    modifier = Modifier.semantics { heading() }.then(if (onInspect != null)
                        Modifier.combinedClickable(onLongClickLabel = stringResource(R.string.drawing_stages),
                            onLongClick = onInspect, onClick = {}) else Modifier),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Surface(
                    modifier = Modifier.fillMaxWidth().weight(1f).layout { measurable, constraints ->
                        val height = maxOf(constraints.maxHeight, 200.dp.roundToPx())
                        val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth, height))
                        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                    },
                    shape = MaterialTheme.shapes.small,
                    color = Color.White,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Box(Modifier.fillMaxSize().padding(4.dp), contentAlignment = Alignment.Center) {
                        if (drawing != null) {
                            Image(drawing, stringResource(R.string.line_art), Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                        } else {
                            CircularProgressIndicator()
                        }
                    }
                }
                PhotoNotice(notice)
                Button(
                    onClick = onContinue,
                    enabled = drawing != null,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Text(stringResource(R.string.open_coloring))
                }
                OutlinedButton(onNewPhoto, Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                    Text(stringResource(newPhotoLabel))
                }
            }
        }
    }
}
