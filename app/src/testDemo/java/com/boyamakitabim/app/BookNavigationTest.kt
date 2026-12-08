package com.boyamakitabim.app

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.SavedStateHandle
import com.boyamakitabim.app.conversion.coloringPageFile
import com.boyamakitabim.app.painting.PaintEdit
import com.boyamakitabim.app.painting.PaintingViewModel
import com.boyamakitabim.app.ui.BookViewModel
import com.boyamakitabim.app.templates.ColoringTemplate
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35], qualifiers = "tr-rTR")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BookNavigationTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private fun label(@StringRes id: Int) = compose.onNodeWithText(compose.activity.getString(id))

    @Before fun givePhotoConsent() {
        label(R.string.consent_demo).assertIsDisplayed()
        label(R.string.consent_accept).performClick()
    }

    private fun awaitEnabled(@StringRes id: Int) {
        val matcher = hasText(compose.activity.getString(id)) and isEnabled()
        compose.waitUntil(20_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun openColoring() {
        label(R.string.convert_photo).performClick()
        awaitEnabled(R.string.open_coloring)
        val photo = hasContentDescription(compose.activity.getString(R.string.photo_preview))
        val drawing = hasContentDescription(compose.activity.getString(R.string.line_art))
        compose.waitUntil(5_000) { compose.onAllNodes(photo).fetchSemanticsNodes().size == 1 }
        val left = compose.onNode(photo).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val right = compose.onNode(drawing).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(left.right <= right.left && left.center.y == right.center.y)
        label(R.string.open_coloring).performClick()
        awaitEnabled(R.string.done)
    }

    private fun preparePhoto(): File {
        val book = ViewModelProvider(compose.activity)[BookViewModel::class.java]
        compose.runOnIdle {
            book.capture { raw ->
                val photo = Bitmap.createBitmap(40, 25, Bitmap.Config.ARGB_8888)
                try {
                    raw.outputStream().use { check(photo.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
                } finally {
                    photo.recycle()
                }
            }
        }
        val convert = hasText(compose.activity.getString(R.string.convert_photo)) and isEnabled()
        compose.waitUntil(15_000) { compose.onAllNodes(convert).fetchSemanticsNodes().isNotEmpty() }
        return checkNotNull(book.camera.value.photo)
    }

    @Test
    fun templatesOpenWithoutCameraPermissionAndRestoreThePainting() {
        val book = ViewModelProvider(compose.activity)[BookViewModel::class.java]
        label(R.string.template_library).performClick()
        label(R.string.category_dinosaurs).performClick()
        label(R.string.template_longneck).performClick()
        awaitEnabled(R.string.done)
        val template = checkNotNull(book.templates.active.value)
        assertEquals(ColoringTemplate.LONG_NECK, template.page)
        assertEquals(null, book.camera.value.photo)
        val painter = ViewModelProvider(compose.activity)[PaintingViewModel::class.java]
        compose.runOnIdle { painter.edit(PaintEdit.Fill(384, 615, android.graphics.Color.RED)) }
        awaitEnabled(R.string.done)
        assertTrue("The selected dinosaur region can be undone", painter.state.value.canUndo)
        compose.activityRule.scenario.recreate()
        awaitEnabled(R.string.done)
        label(R.string.done).performClick()
        awaitEnabled(R.string.save_to_gallery)
        val restored = BookViewModel(compose.activity.application, SavedStateHandle()).templates.active.value
        assertEquals(template.copy(atFinish = true), restored)
        val image = hasContentDescription(compose.activity.getString(R.string.finished_art))
        compose.waitUntil(10_000) { compose.onAllNodes(image).fetchSemanticsNodes().isNotEmpty() }
        val preview = checkNotNull(painter.state.value.preview).inputStream().buffered().use {
            checkNotNull(android.graphics.BitmapFactory.decodeStream(it))
        }
        try { assertEquals(android.graphics.Color.RED, preview.getPixel(384, 615)) } finally { preview.recycle() }
        label(R.string.skip_save).performClick()
        awaitEnabled(R.string.template_library)
        assertFalse(template.file.exists())
        val directory = com.boyamakitabim.app.painting.paintingDirectory(template.file)
        assertFalse("Remaining template files: ${directory.list()?.toList()}", directory.exists())
        assertEquals(null, book.templates.active.value)
    }

    @Test
    @Config(sdk = [35], qualifiers = "tr-rTR-w320dp-h580dp-port")
    fun readyMadePagesFitSmallPhones() = openPageFromShelf(ColoringTemplate.AIRSHIP_SCENE)

    @Test
    @Config(sdk = [35], qualifiers = "tr-rTR-w720dp-h880dp-port")
    fun readyMadePagesFitUnfoldedPhones() = openPageFromShelf(ColoringTemplate.ASTEROID)

    private fun openPageFromShelf(page: ColoringTemplate) {
        label(R.string.template_library).performClick()
        val categoryTitle = compose.activity.getString(page.category.title)
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(categoryTitle))
        label(page.category.title).assertIsDisplayed().performClick()
        val level = if (page.detailed) R.string.template_detailed else R.string.template_simple
        val other = if (page.detailed) R.string.template_simple else R.string.template_detailed
        label(level).performClick().assertIsSelected()
        val pageTitle = compose.activity.getString(page.title)
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(pageTitle))
        label(other).performClick().assertIsSelected()
        label(level).performClick().assertIsSelected()
        label(page.title).assertIsDisplayed().performClick()
        awaitEnabled(R.string.done)
        val book = ViewModelProvider(compose.activity)[BookViewModel::class.java]
        assertEquals(page, book.templates.active.value?.page)
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        label(R.string.delete_painting).performClick()
        awaitEnabled(page.title)
        label(level).assertIsSelected()
        label(page.title).assertIsDisplayed()
    }

    @Test
    fun leavingATemplateReturnsToItsCategoryAndPreservesTheSelectedPhoto() {
        val photo = preparePhoto()
        label(R.string.template_library).performClick()
        label(R.string.category_animals).performClick()
        label(R.string.template_fish).performClick()
        awaitEnabled(R.string.done)
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        label(R.string.confirm_leave).assertIsDisplayed()
        label(R.string.delete_painting).performClick()
        awaitEnabled(R.string.template_fish)
        label(R.string.template_simple).assertIsSelected()
        repeat(2) { compose.onNodeWithContentDescription(compose.activity.getString(R.string.go_back)).performClick() }
        awaitEnabled(R.string.convert_photo)
        assertTrue(photo.isFile)
        val book = ViewModelProvider(compose.activity)[BookViewModel::class.java]
        assertEquals(photo, book.camera.value.photo)
    }

    @Test
    fun skippingSaveReturnsToCameraAndDeletesTheWholeSession() {
        val photo = preparePhoto()
        openColoring()
        label(R.string.done).performClick()
        label(R.string.finish_title).assertIsDisplayed()
        awaitEnabled(R.string.save_to_gallery)
        label(R.string.skip_save).performClick()
        awaitEnabled(R.string.open_settings)
        assertEquals(emptyList<String>(), photo.parentFile!!.list()!!.toList())

        preparePhoto()
        label(R.string.convert_photo).performClick()
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.go_back)).performClick()
        label(R.string.retake).assertIsDisplayed()
        label(R.string.finish_title).assertDoesNotExist()
    }

    @Test
    fun recreationAndBothBackControlsPreserveTheFlow() {
        val photo = preparePhoto()
        openColoring()
        val coldLaunch = BookViewModel(compose.activity.application, SavedStateHandle())
        assertEquals(photo, coldLaunch.camera.value.photo)
        assertEquals("coloring", coldLaunch.draftScreen())
        val painter = ViewModelProvider(compose.activity)[PaintingViewModel::class.java]
        compose.runOnIdle {
            painter.edit(PaintEdit.Fill(1, 1, android.graphics.Color.RED))
            painter.edit(PaintEdit.Fill(1, 1, android.graphics.Color.BLUE))
            painter.edit(PaintEdit.Fill(1, 1, android.graphics.Color.GREEN))
        }
        awaitEnabled(R.string.done)
        assertEquals(3L, painter.state.value.revision)
        compose.activityRule.scenario.recreate()
        awaitEnabled(R.string.done)

        val merged = painter.state.value.document!!.merged()
        try { assertEquals(android.graphics.Color.GREEN, merged.getPixel(1, 1)) } finally { merged.recycle() }
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        label(R.string.confirm_leave).assertIsDisplayed()
        label(R.string.cancel).performClick()
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.go_back)).performClick()
        label(R.string.delete_painting).performClick()
        awaitEnabled(R.string.open_coloring)
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.go_back)).performClick()
        label(R.string.retake).assertIsDisplayed()
        label(R.string.retake).performClick()
        assertFalse("Discarded photo still exists: $photo", photo.exists())
        label(R.string.convert_photo).assertDoesNotExist()
    }

    @Test
    fun unreadablePageCanBeRetriedOrReplacedWithANewPhoto() {
        val photo = preparePhoto()
        fun openDamagedPage() {
            coloringPageFile(photo).writeText("invalid")
            label(R.string.convert_photo).performClick()
            awaitEnabled(R.string.try_again)
            label(R.string.conversion_image).assertIsDisplayed()
            label(R.string.new_photo).assertIsDisplayed()
        }
        openDamagedPage()
        label(R.string.try_again).performClick()
        awaitEnabled(R.string.open_coloring)
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.go_back)).performClick()
        awaitEnabled(R.string.convert_photo)
        openDamagedPage()
        label(R.string.new_photo).performClick()
        awaitEnabled(R.string.open_settings)
        assertFalse(photo.exists())
        assertFalse(coloringPageFile(photo).exists())
    }

    @Test
    fun failedCaptureCleansItsFilesAndAllowsANewShot() {
        val book = ViewModelProvider(compose.activity)[BookViewModel::class.java]
        lateinit var raw: File
        var cameraCalls = 0
        compose.runOnIdle {
            book.capture {
                cameraCalls++
                raw = it
                it.writeBytes(byteArrayOf(1, 2, 3))
            }
            book.capture { cameraCalls++ }
        }
        val failure = hasText(compose.activity.getString(R.string.capture_failed))
        compose.waitUntil(15_000) { compose.onAllNodes(failure).fetchSemanticsNodes().isNotEmpty() }
        label(R.string.capture_failed).assertIsDisplayed()
        assertEquals(1, cameraCalls)
        assertFalse(raw.exists())
        assertFalse(File(raw.parentFile, raw.nameWithoutExtension + ".jpg").exists())
        val replacement = preparePhoto()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        label(R.string.convert_photo).assertDoesNotExist()
        assertFalse(replacement.exists())
    }
}
