package com.boyamakitabim.app

import androidx.annotation.StringRes
import androidx.compose.ui.platform.ComposeView
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.boyamakitabim.app.ui.ConversionPreview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ConversionPreviewLayoutTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun text(@StringRes id: Int) =
        compose.onNodeWithText(compose.activity.getString(id))

    private class Bounds(val heading: DpRect, val image: DpRect, val go: DpRect, val retake: DpRect, val scrollMax: Float)

    private fun measure(@StringRes notice: Int? = null): Bounds {
        compose.runOnUiThread {
            compose.activity.setContentView(ComposeView(compose.activity).apply {
                setContent {
                    MaterialTheme {
                        ConversionPreview(ImageBitmap(100, 100), {}, {}, R.string.retake, {}, notice, null)
                    }
                }
            })
        }
        compose.waitForIdle()
        val context = compose.activity
        val range = compose.onNode(hasScrollAction()).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        return Bounds(
            text(R.string.comparison_ready).getUnclippedBoundsInRoot(),
            compose.onNode(hasContentDescription(context.getString(R.string.line_art))).getUnclippedBoundsInRoot(),
            text(R.string.open_coloring).getUnclippedBoundsInRoot(),
            text(R.string.retake).getUnclippedBoundsInRoot(),
            range.maxValue(),
        )
    }

    private fun assertStackedAndScrollable(b: Bounds) {
        assertTrue("heading overlaps drawing", b.heading.bottom <= b.image.top)
        assertTrue("drawing overlaps Boyayalım", b.image.bottom <= b.go.top)
        assertTrue("buttons overlap", b.go.bottom <= b.retake.top)
        assertTrue("drawing too short: ${b.image.height}", b.image.height >= 192.dp /* 200dp frame minus 4dp inset */)
        assertTrue("column does not scroll", b.scrollMax > 0f)
        text(R.string.retake).performScrollTo().assertIsDisplayed()
    }

    @Test @Config(qualifiers = "tr-rTR-w800dp-h360dp-land")
    fun landscapeKeepsTheDrawingClearOfTheButtonsAndScrolls() = assertStackedAndScrollable(measure())

    @Test @Config(qualifiers = "tr-rTR-w800dp-h360dp-land")
    fun landscapeWithNoticeStaysClearToo() = assertStackedAndScrollable(measure(R.string.gallery_import_failed))

    @Test @Config(qualifiers = "tr-rTR-w411dp-h891dp-port", fontScale = 2.0f)
    fun largeFontPortraitKeepsTheDrawingClearOfTheButtonsAndScrolls() {
        // At 2x font the fixed content may or may not fill the screen; either way nothing overlaps.
        val b = measure()
        assertTrue(b.heading.bottom <= b.image.top)
        assertTrue(b.image.bottom <= b.go.top)
        assertTrue(b.go.bottom <= b.retake.top)
        assertTrue(b.image.height >= 192.dp /* 200dp frame minus 4dp inset */)
        text(R.string.retake).performScrollTo().assertIsDisplayed()
    }

    @Test @Config(qualifiers = "tr-rTR-w411dp-h360dp-land", fontScale = 2.0f)
    fun largeFontLandscapeScrolls() = assertStackedAndScrollable(measure())

    @Test @Config(qualifiers = "tr-rTR-w411dp-h891dp-port")
    fun portraitDrawingFillsTheRemainingHeightWithoutScrolling() {
        val b = measure()
        assertEquals(0f, b.scrollMax, 0f)
        assertEquals(16f, (b.go.top - b.image.bottom).value, 0.6f) // 12dp gap + 4dp image inset
        assertTrue(b.image.height > 400.dp)
    }
}
