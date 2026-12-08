package com.boyamakitabim.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.boyamakitabim.app.R
import com.boyamakitabim.app.templates.ColoringTemplate
import com.boyamakitabim.app.templates.PhonePage
import com.boyamakitabim.app.templates.TemplateCategory
import com.boyamakitabim.app.templates.TemplateSessions
import com.boyamakitabim.app.painting.PaintingViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.CancellationException

@Composable
internal fun TemplateButton(onClick: () -> Unit, enabled: Boolean) {
    FilledTonalButton(onClick, enabled = enabled, modifier = Modifier.heightIn(min = 52.dp)) {
        Icon(painterResource(R.drawable.ic_template_book), null, Modifier.size(24.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.template_library))
    }
}

@Composable
internal fun TemplateLibraryScreen(
    category: TemplateCategory?, onBack: () -> Unit, onCategory: (TemplateCategory) -> Unit,
    onPage: (ColoringTemplate) -> Unit,
    detailed: Boolean = false, onLevelChange: (Boolean) -> Unit = {},
    onServerPage: (() -> Unit)? = null,
) {
    val simpleGrid = rememberLazyGridState()
    val detailedGrid = rememberLazyGridState()
    val pages = remember(category, detailed) { category?.pages.orEmpty().filter { it.detailed == detailed } }
    Surface(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 850.dp).fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onBack, modifier = Modifier.size(52.dp)) {
                        Icon(painterResource(R.drawable.ic_back), stringResource(R.string.go_back))
                    }
                    Text(stringResource(category?.title ?: R.string.template_library),
                        Modifier.padding(start = 4.dp).semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                }
                if (category == null && onServerPage != null) {
                    val context = LocalContext.current
                    var installed by remember { mutableStateOf(false) }
                    LifecycleResumeEffect(context) {
                        installed = PhonePage.isAvailable(context)
                        onPauseOrDispose {}
                    }
                    if (installed) FilledTonalButton(onServerPage,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 52.dp)) {
                        Text(stringResource(R.string.phone_page))
                    }
                }
                if (category != null) {
                    PrimaryTabRow(selectedTabIndex = if (detailed) 1 else 0) {
                        for (level in listOf(false, true)) {
                            Tab(
                                selected = detailed == level, onClick = { onLevelChange(level) },
                                modifier = Modifier.heightIn(min = 52.dp),
                                text = { Text(stringResource(if (level) R.string.template_detailed else R.string.template_simple)) },
                            )
                        }
                    }
                }
                LazyVerticalGrid(
                    state = if (detailed) detailedGrid else simpleGrid,
                    columns = GridCells.Adaptive(if (category == null) 254.dp else 148.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (category == null) {
                        items(TemplateCategory.entries, key = { it.name }) { item -> CategoryCard(item) { onCategory(item) } }
                    } else {
                        items(pages, key = { it.name }) { page ->
                            PageCard(page) { onPage(page) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryCard(category: TemplateCategory, onClick: () -> Unit) {
    val cover = when (category) {
        TemplateCategory.ANIMALS -> Color(0xFFD8EFF7)
        TemplateCategory.NATURE -> Color(0xFFFFE7BA)
        TemplateCategory.DINOSAURS -> Color(0xFFD4EEDC)
        TemplateCategory.SPACE -> Color(0xFFE7E1FA)
        TemplateCategory.VEHICLES -> Color(0xFFFFDECF)
    }
    Surface(onClick = onClick, shape = RoundedCornerShape(20.dp), color = cover, contentColor = Color(0xFF213931)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 112.dp).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(15.dp)) {
            Image(painterResource(category.pages.first().drawing), null,
                Modifier.size(92.dp).clip(RoundedCornerShape(14.dp)).background(Color.White), contentScale = ContentScale.Crop)
            Column(Modifier.weight(1f)) {
                Text(stringResource(category.title), style = MaterialTheme.typography.titleLarge)
                Text(pluralStringResource(R.plurals.template_page_count, category.pages.size, category.pages.size),
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun PageCard(page: ColoringTemplate, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column {
            Box(Modifier.fillMaxWidth().aspectRatio(0.94f).background(Color.White), contentAlignment = Alignment.Center) {
                Image(painterResource(page.drawing), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
            Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow)
                .heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 8.dp), contentAlignment = Alignment.CenterStart) {
                Text(stringResource(page.title), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
internal fun TemplatePainting(page: ColoringTemplate?, sessions: TemplateSessions, painter: PaintingViewModel,
    onBack: () -> Unit, onFinish: () -> Unit) {
    val session by sessions.active.collectAsStateWithLifecycle()
    val current = session
    var failed by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(page, attempt, leaving) {
        if (!leaving && sessions.active.value == null) {
            try { sessions.open(page) } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { failed = true }
        }
    }
    if (current != null) {
        ColoringScreen(current.file, painter, onFinish)
        return
    }
    val leave = {
        leaving = true
        if (sessions.active.value?.page == page) sessions.close()
        onBack()
    }
    BackHandler(onBack = leave)
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally) {
            if (failed) {
                Text(stringResource(if (page == null) R.string.phone_page_unavailable else R.string.template_open_failed))
                Button({ failed = false; attempt++ }) { Text(stringResource(R.string.try_again)) }
            } else CircularProgressIndicator()
            TextButton(leave) { Text(stringResource(R.string.go_back)) }
        }
    }
}
