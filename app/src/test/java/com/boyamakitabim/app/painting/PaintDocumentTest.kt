package com.boyamakitabim.app.painting

import android.graphics.Bitmap
import android.graphics.Color
import android.view.MotionEvent
import com.boyamakitabim.app.conversion.coloringPageFile
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28, 35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PaintDocumentTest {
    @get:Rule val folder = TemporaryFolder()

    private fun photo(): File {
        val source = folder.newFile("test.jpg")
        val page = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888)
        page.eraseColor(Color.WHITE)
        for (y in 0 until page.height) page.setPixel(10, y, Color.BLACK)
        try { writePng(coloringPageFile(source), page) } finally { page.recycle() }
        return source
    }

    private fun PaintDocument.pixel(x: Int, y: Int): Int {
        val image = merged()
        try { return image.getPixel(x, y) } finally { image.recycle() }
    }

    @Test fun mergeUsesWhiteBaseAndPreservesBlackInkAcrossBrushAndEraser() = runBlocking {
        val doc = PaintDocument.open(photo())
        try {
            doc.edit(PaintEdit.Fill(0, 0, Color.MAGENTA))
            assertEquals(Color.MAGENTA, doc.pixel(9, 19))
            assertEquals(Color.WHITE, doc.pixel(11, 19))
            val path = listOf(PenPoint(2f, 10f), PenPoint(18f, 10f))
            doc.edit(PaintEdit.Stroke(path, 4f, Color.BLUE, false))
            assertEquals(Color.BLUE, doc.pixel(9, 10))
            assertEquals(Color.BLACK, doc.pixel(10, 10))
            assertEquals(Color.BLUE, doc.pixel(11, 10))
            doc.edit(PaintEdit.Stroke(path, 4f, Color.BLUE, true))
            assertEquals(Color.WHITE, doc.pixel(9, 10))
            assertEquals(Color.BLACK, doc.pixel(10, 10))
            assertEquals(Color.MAGENTA, doc.pixel(9, 19))
            doc.edit(PaintEdit.Clear)
            assertEquals(Color.WHITE, doc.pixel(9, 19))
            doc.step(-1)
            assertEquals(Color.MAGENTA, doc.pixel(9, 19))
        } finally { doc.close() }
    }

    @Test fun thirtyTwoStepsSurviveReopenAndRedoIsDiscardedAfterANewEdit() = runBlocking {
        val source = photo()
        var doc = PaintDocument.open(source)
        try {
            for (i in 1..35) doc.edit(PaintEdit.Fill(1, 1, Color.rgb(i, 20, 30)))
            repeat(UNDO_LIMIT) { assertTrue(doc.canUndo); doc.step(-1) }
            assertFalse(doc.canUndo)
            assertEquals(Color.rgb(3, 20, 30), doc.pixel(0, 0))
            doc.close()
            doc = PaintDocument.open(source)
            assertTrue(doc.canRedo)
            repeat(UNDO_LIMIT) { doc.step(1) }
            assertEquals(Color.rgb(35, 20, 30), doc.pixel(9, 19))
            assertFalse(doc.canRedo)
            doc.step(-1)
            doc.edit(PaintEdit.Fill(1, 1, Color.GREEN))
            assertFalse(doc.canRedo)
            assertTrue(doc.directory.listFiles()!!.count { it.extension == "png" } <= UNDO_LIMIT + 1)
        } finally { doc.close() }
    }

    @Test fun pinchAndPanCancelPaintingAndKeepTheAnchorUnderTheFingers() {
        val doc = PaintDocument.open(photo())
        try {
            val edits = mutableListOf<PaintEdit>()
            val view = PaintViewport(RuntimeEnvironment.getApplication()).apply {
                layout(0, 0, 200, 200)
                document = doc
                commit = { edits.add(it) }
            }
            var time = 1L
            fun event(action: Int, vararg xy: Pair<Float, Float>) {
                val properties = Array(xy.size) { MotionEvent.PointerProperties().apply { id = it; toolType = MotionEvent.TOOL_TYPE_FINGER } }
                val coords = Array(xy.size) { MotionEvent.PointerCoords().apply { x = xy[it].first; y = xy[it].second; pressure = 1f; size = 1f } }
                val e = MotionEvent.obtain(1, time++, action, xy.size, properties, coords, 0, 0, 1f, 1f, 0, 0, 0, 0)
                try { view.onTouchEvent(e) } finally { e.recycle() }
            }
            view.tool = PaintTool.BRUSH
            event(MotionEvent.ACTION_DOWN, 60f to 100f)
            event(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 60f to 100f, 140f to 100f)
            event(MotionEvent.ACTION_MOVE, 20f to 100f, 180f to 100f)
            event(MotionEvent.ACTION_MOVE, 0f to 80f, 160f to 80f)
            event(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 0f to 80f, 160f to 80f)
            event(MotionEvent.ACTION_UP, 0f to 80f)
            assertTrue(edits.isEmpty())
            view.tool = PaintTool.FILL
            event(MotionEvent.ACTION_DOWN, 80f to 80f)
            event(MotionEvent.ACTION_UP, 80f to 80f)
            assertEquals(PaintEdit.Fill(10, 10, Color.RED), edits.single())
        } finally { doc.close() }
    }
}
