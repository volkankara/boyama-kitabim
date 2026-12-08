package com.boyamakitabim.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.boyamakitabim.app.R
import com.boyamakitabim.app.painting.*
import java.io.File

private val palette = intArrayOf(
    0xE63743, 0xFF6B60, 0xFF821A, 0xFFAA66, 0xFFCB28, 0xE1E92F, 0x97D737, 0x41AA50,
    0x19774D, 0x67D9AB, 0x16BDB8, 0x007E99, 0x48B9F3, 0x3479ED, 0x233B85, 0x544EC9,
    0x923DCC, 0xBD8FE4, 0xDC359B, 0xF789B6, 0xC77984, 0x902E51, 0xFF9E00, 0x71C900,
    0x004EFF, 0xAD28EC, 0x855432, 0x849396,
    0x171C20, 0xFFFFFF, 0xFFEBDB, 0xFBD4B5, 0xEDBE9D, 0xD5A176, 0xBE865F, 0xA36F4E,
    0x80543D, 0x50352D,
).map { it or 0xFF000000.toInt() }

@Composable
internal fun ColoringScreen(photo: File, model: PaintingViewModel, onFinish: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    var tool by rememberSaveable { mutableStateOf(PaintTool.FILL) }
    var tone by rememberSaveable { mutableIntStateOf(0) }
    var thickness by rememberSaveable { mutableIntStateOf(1) }
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(photo) { model.open(photo) }
    BackHandler { dialog = "leave" }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                PaintIcon(R.drawable.ic_back, R.string.go_back, true) { dialog = "leave" }
                val example = remember(photo) {
                    val root = com.boyamakitabim.app.conversion.stagesDirectory(photo)
                    val dir = if (java.io.File(root,"reference-character").isFile)
                        com.boyamakitabim.app.conversion.PortraitVersion.CHARACTER.inRoot(root) else root
                    com.boyamakitabim.app.conversion.DrawingStage.CARTOON.file(dir).takeIf { it.isFile }
                }
                if (example != null) ExampleImage(example)
                Spacer(Modifier.weight(1f))
                PaintIcon(R.drawable.ic_undo, R.string.undo, state.canUndo && !state.busy, model::undo)
                PaintIcon(R.drawable.ic_redo, R.string.redo, state.canRedo && !state.busy, model::redo)
                PaintIcon(R.drawable.ic_clear, R.string.clear, state.document != null && !state.busy) { dialog = "clear" }
                Button(onFinish, enabled = state.document != null && !state.busy, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.done))
                }
            }
            state.error?.let { message ->
                Text(stringResource(message), Modifier.padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.error)
                if (state.document == null) TextButton({ model.retryOpen(photo) }) { Text(stringResource(R.string.try_again)) }
            }
            val whiteLabel=stringResource(R.string.white_features)
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val controls: @Composable () -> Unit = {
                    Column {
                        val doc=state.document
                        if(doc?.hasWhiteFeatures==true) Row(Modifier.fillMaxWidth().heightIn(min=48.dp).padding(horizontal=14.dp),
                            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
                            Text(stringResource(R.string.white_features),Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
                            Switch(doc.whitesLocked,{model.lockWhites(it)},enabled=!state.busy,
                                modifier=Modifier.semantics{contentDescription=whiteLabel})
                        }
                        if(tool==PaintTool.FILL) Text(stringResource(R.string.hold_magnify),
                            Modifier.padding(horizontal=12.dp),style=MaterialTheme.typography.bodySmall)
                        PaintControls(tool, thickness, { tool = it }, { thickness = it })
                    }
                }
                val paper: @Composable (Modifier) -> Unit = { modifier ->
                    Box(modifier, contentAlignment = Alignment.Center) {
                        val doc = state.document
                        if (doc != null) {
                            AndroidView(
                                factory = { PaintViewport(it) }, modifier = Modifier.fillMaxSize(),
                                onRelease = { it.document = null; it.commit = {} },
                                update = { view ->
                                    view.document = doc
                                    view.tool = tool
                                    view.color = palette[tone]
                                    view.thickness = thickness
                                    view.busy = state.busy && !state.editing
                                    view.commit = model::edit
                                    view.invalidate()
                                },
                            )
                        } else if (state.busy) CircularProgressIndicator()
                    }
                }
                val landscape = maxWidth > maxHeight && maxHeight < 480.dp
                Column(Modifier.fillMaxSize()) {
                    if (landscape) {
                        Row(Modifier.fillMaxWidth().weight(1f)) {
                            paper(Modifier.weight(1f).fillMaxHeight())
                            Column(Modifier.width(235.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.Center) { controls() }
                        }
                    } else {
                        paper(Modifier.fillMaxWidth().weight(1f))
                        controls()
                    }
                    PaintPalette(tone) { tone = it }
                }
            }
        }
    }
    if (dialog != null) {
        val clear = dialog == "clear"
        AlertDialog(onDismissRequest = { dialog = null },
            text = { Text(stringResource(if (clear) R.string.confirm_clear else R.string.confirm_leave)) },
            confirmButton = { TextButton({
                dialog = null
                if (clear) model.edit(PaintEdit.Clear) else model.finish(PaintExit.BACK)
            }, enabled = !state.busy) { Text(stringResource(if (clear) R.string.clear else R.string.delete_painting)) } },
            dismissButton = { TextButton({ dialog = null }) { Text(stringResource(R.string.cancel)) } })
    }
}

@Composable private fun PaintIcon(icon: Int, label: Int, enabled: Boolean, click: () -> Unit) {
    IconButton(onClick = click, enabled = enabled, modifier = Modifier.size(48.dp)) {
        Icon(painterResource(icon), stringResource(label))
    }
}

@Composable private fun PaintControls(
    tool: PaintTool, width: Int, selectTool: (PaintTool) -> Unit, selectWidth: (Int) -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PaintTool.entries.forEach { item ->
            val name = when (item) { PaintTool.FILL -> R.string.tool_fill; PaintTool.BRUSH -> R.string.tool_brush; PaintTool.ERASER -> R.string.tool_eraser }
            val icon = when (item) { PaintTool.FILL -> R.drawable.ic_fill; PaintTool.BRUSH -> R.drawable.ic_pencil; PaintTool.ERASER -> R.drawable.ic_eraser }
            val selected = tool == item
            val shape = RoundedCornerShape(12.dp)
            Surface(
                modifier = Modifier.weight(1f),
                shape = shape,
                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(Modifier.selectable(selected, role = Role.RadioButton) { selectTool(item) }
                    .heightIn(min = 52.dp).padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Icon(painterResource(icon), null, Modifier.size(20.dp))
                    Text(stringResource(name), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
    if (tool != PaintTool.FILL) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            listOf(R.string.width_thin, R.string.width_medium, R.string.width_thick).forEachIndexed { i, name ->
                FilterChip(width == i, { selectWidth(i) }, { Text(stringResource(name)) }, modifier = Modifier.heightIn(min = 48.dp))
            }
        }
    }
}

@Composable private fun PaintPalette(tone: Int, selectTone: (Int) -> Unit) {
    val labels = stringArrayResource(R.array.palette_names)
    LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 6.dp, vertical = 3.dp)) {
        items(palette.size) { i ->
            Box(Modifier.size(48.dp).selectable(tone == i, role = Role.RadioButton) { selectTone(i) }
                .semantics { contentDescription = labels[i] }, contentAlignment = Alignment.Center) {
                if (tone == i) Box(Modifier.size(44.dp).border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape))
                Box(Modifier.size(34.dp).background(Color(palette[i]), CircleShape)
                    .border(1.dp, Color.Black.copy(alpha = 0.2f), CircleShape))
            }
        }
    }
}
