package com.boyamakitabim.app.ui

import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.lifecycle.compose.dropUnlessStarted
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.boyamakitabim.app.conversion.ConversionViewModel
import com.boyamakitabim.app.conversion.createCartoonConverter
import com.boyamakitabim.app.R
import com.boyamakitabim.app.painting.PaintExit
import com.boyamakitabim.app.painting.PaintingViewModel
import com.boyamakitabim.app.templates.TemplateCategory
import com.boyamakitabim.app.templates.ColoringTemplate
import com.boyamakitabim.app.templates.PhonePage
import kotlinx.coroutines.flow.first

private object Routes {
    const val CAMERA = "camera"
    const val LIBRARY = "templates"
    const val CATEGORY = "templates/{category}"
    fun category(value: TemplateCategory) = "templates/${value.name}"
    const val TEMPLATE_PAINT = "template-paint/{page}"
    fun template(page: ColoringTemplate?) = "template-paint/${page?.name ?: PhonePage.KEY}"
    const val TEMPLATE_FINISH = "template-finish"
    const val CONVERSION = "conversion"
    const val COLORING = "coloring"
    const val FINISH = "finish"
}

private const val DETAILED_TEMPLATES = "detailed_templates"

@Composable
internal fun BookNavHost(book: BookViewModel = viewModel(), painter: PaintingViewModel = viewModel()) {
    val navigation = rememberNavController()
    val context = LocalContext.current.applicationContext
    val painting by painter.state.collectAsStateWithLifecycle()
    val template by book.templates.active.collectAsStateWithLifecycle()
    LaunchedEffect(painting.exit) {
        val exit = painting.exit ?: return@LaunchedEffect
        if (book.templates.active.value != null) {
            book.templates.close()
            if (exit == PaintExit.BACK) navigation.popBackStack()
            else navigation.popBackStack(Routes.CAMERA, inclusive = false)
        } else if (exit == PaintExit.BACK) {
            book.forgetDraft()
            navigation.popBackStack(Routes.CONVERSION, inclusive = false)
        } else {
            book.discardPhoto()
            navigation.popBackStack(Routes.CAMERA, inclusive = false)
        }
        if (exit == PaintExit.SAVED) Toast.makeText(context, R.string.saved, Toast.LENGTH_SHORT).show()
        painter.consumeExit()
    }
    NavHost(navController = navigation, startDestination = Routes.CAMERA) {
        composable(Routes.CAMERA) {
            val camera by book.camera.collectAsStateWithLifecycle()
            val resumed = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.RESUMED)
            // The camera only shows while there is no photo; a photo that appears here is a fresh shot or pick.
            LaunchedEffect(camera.photo, resumed) {
                if (camera.photo != null && resumed && book.draftScreen() !in setOf(Routes.COLORING, Routes.FINISH))
                    navigation.navigate(Routes.CONVERSION) { launchSingleTop = true }
            }
            if (template == null) CameraScreen(
                book = book,
                onTemplates = dropUnlessResumed { navigation.navigate(Routes.LIBRARY) },
            )
        }
        composable(Routes.LIBRARY) {
            TemplateLibraryScreen(null, onBack = { navigation.popBackStack() },
                onCategory = { navigation.navigate(Routes.category(it)) { launchSingleTop = true } }, onPage = {},
                onServerPage = { navigation.navigate(Routes.template(null)) { launchSingleTop = true } })
        }
        composable(Routes.CATEGORY) { entry ->
            val category = TemplateCategory.entries.find { it.name == entry.arguments?.getString("category") }
            if (category == null) LaunchedEffect(Unit) { navigation.popBackStack() }
            else {
                val detailed by entry.savedStateHandle.getStateFlow(DETAILED_TEMPLATES, false).collectAsStateWithLifecycle()
                TemplateLibraryScreen(category, onBack = { navigation.popBackStack() }, onCategory = {},
                    onPage = { page -> navigation.navigate(Routes.template(page)) { launchSingleTop = true } },
                    detailed = detailed, onLevelChange = { entry.savedStateHandle[DETAILED_TEMPLATES] = it })
            }
        }
        composable(Routes.TEMPLATE_PAINT) { entry ->
            val visible by navigation.currentBackStackEntryAsState()
            if (visible != entry) return@composable
            val key = entry.arguments?.getString("page")
            val page = ColoringTemplate.entries.find { it.name == key }
            if (page == null && key != PhonePage.KEY) LaunchedEffect(Unit) { navigation.popBackStack() }
            else TemplatePainting(page, book.templates, painter, onBack = { navigation.popBackStack() },
                onFinish = dropUnlessResumed {
                    book.templates.showFinish(true)
                    navigation.navigate(Routes.TEMPLATE_FINISH)
                })
        }
        composable(Routes.TEMPLATE_FINISH) { entry ->
            val visible by navigation.currentBackStackEntryAsState()
            if (visible != entry) return@composable
            val current = template
            if (current != null) FinishScreen(current.file, painter, dropUnlessResumed {
                book.templates.showFinish(false)
                navigation.popBackStack()
            }) else LaunchedEffect(Unit) { navigation.popBackStack(Routes.CAMERA, false) }
        }
        composable(Routes.CONVERSION) {
            val camera by book.camera.collectAsStateWithLifecycle()
            val photo = camera.photo
            if (photo == null) {
                LaunchedEffect(Unit) { navigation.popBackStack(Routes.CAMERA, inclusive = false) }
            } else {
                val model = viewModel<ConversionViewModel> {
                    ConversionViewModel(createCartoonConverter(context), createSavedStateHandle())
                }
                val back = dropUnlessStarted {
                    book.clearError()
                    model.cancel()
                    book.discardPhoto()
                    navigation.popBackStack(Routes.CAMERA, inclusive = false)
                }
                BackHandler(onBack = back)
                val picker = rememberLauncherForActivityResult(GalleryPicker) { uri ->
                    if (uri != null) {
                        model.cancel()
                        book.importPhoto(uri)
                    }
                }
                val newPhoto = if (camera.fromGallery) dropUnlessStarted {
                    book.clearError()
                    try {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    } catch (_: ActivityNotFoundException) { book.pickerUnavailable() }
                } else back
                LaunchedEffect(photo) { model.open(photo) }
                ConversionScreen(model = model, photo = photo, fromGallery = camera.fromGallery,
                    replacing = camera.capturing, notice = camera.error, onBack = back,
                    onRetry = { book.clearError(); model.retry() }, onNewPhoto = newPhoto,
                    onContinue = dropUnlessStarted {
                        book.clearError()
                        book.rememberDraft(Routes.COLORING)
                        navigation.navigate(Routes.COLORING) { launchSingleTop = true }
                    })
            }
        }
        composable(Routes.COLORING) {
            val camera by book.camera.collectAsStateWithLifecycle()
            val photo = camera.photo
            if (photo != null) ColoringScreen(photo, painter, dropUnlessResumed {
                book.rememberDraft(Routes.FINISH)
                navigation.navigate(Routes.FINISH)
            })
            else LaunchedEffect(Unit) { navigation.popBackStack(Routes.CAMERA, false) }
        }
        composable(Routes.FINISH) {
            val camera by book.camera.collectAsStateWithLifecycle()
            val photo = camera.photo
            if (photo != null) FinishScreen(photo, painter, dropUnlessResumed {
                book.rememberDraft(Routes.COLORING)
                navigation.popBackStack()
            })
            else LaunchedEffect(Unit) { navigation.popBackStack(Routes.CAMERA, false) }
        }
    }
    LaunchedEffect(navigation) {
        // A launcher start can recreate the Activity without supplying its old saved instance state.
        val draft = book.draftScreen()
        val firstEntry = navigation.currentBackStackEntry ?: navigation.currentBackStackEntryFlow.first()
        if (firstEntry.destination.route == Routes.CAMERA) {
            val session = book.templates.active.value
            if (session != null) {
                navigation.navigate(Routes.LIBRARY)
                session.page?.let { page ->
                    navigation.navigate(Routes.category(page.category))
                    navigation.currentBackStackEntry?.savedStateHandle?.set(DETAILED_TEMPLATES, page.detailed)
                }
                navigation.navigate(Routes.template(session.page))
                if (session.atFinish) navigation.navigate(Routes.TEMPLATE_FINISH)
            } else if (draft == Routes.COLORING || draft == Routes.FINISH) {
                navigation.navigate(Routes.CONVERSION)
                navigation.navigate(Routes.COLORING)
                if (draft == Routes.FINISH) navigation.navigate(Routes.FINISH)
            }
        }
    }
}
