package com.boyamakitabim.app.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhotoProcessorTest {
    @get:Rule val folder = TemporaryFolder()
    private val colors = listOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW)

    private fun source(width: Int, height: Int): File {
        val file = folder.newFile("source.jpg")
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint()
        colors.forEachIndexed { index, color ->
            val x = (index % 2) * width / 2f
            val y = (index / 2) * height / 2f
            paint.color = color
            canvas.drawRect(x, y, x + width / 2f, y + height / 2f, paint)
        }
        file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 98, it)) }
        bitmap.recycle()
        return file
    }

    @Test fun allEightExifOrientationsProduceUprightJpegPixels() {
        val input = source(2304, 1152)
        val corners = listOf("0123", "1032", "3210", "2301", "0213", "2031", "3120", "1302")
        corners.forEachIndexed { index, expected ->
            val orientation = index + 1
            ExifInterface(input).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
                saveAttributes()
            }
            val output = folder.newFile("result-$orientation.jpg")
            PhotoProcessor.writeJpeg(input, output)
            val options = BitmapFactory.Options()
            val result = BitmapFactory.decodeFile(output.path, options)
            try {
                assertEquals("image/jpeg", options.outMimeType)
                assertEquals(if (orientation <= 4) 1536 else 768, result.width)
                assertEquals(if (orientation <= 4) 768 else 1536, result.height)
                assertEquals(0, ExifInterface(output).rotationDegrees)
                assertTrue(!ExifInterface(output).isFlipped)
                expected.forEachIndexed { corner, colorIndex ->
                    val x = (if (corner % 2 == 0) 1 else 3) * result.width / 4
                    val y = (if (corner < 2) 1 else 3) * result.height / 4
                    val actual = result.getPixel(x, y)
                    val color = colors[colorIndex.digitToInt()]
                    val delta = maxOf(
                        abs(Color.red(actual) - Color.red(color)),
                        abs(Color.green(actual) - Color.green(color)),
                        abs(Color.blue(actual) - Color.blue(color)),
                    )
                    assertTrue("orientation=$orientation corner=$corner", delta < 15)
                }
            } finally {
                result.recycle()
            }
        }
    }

    @Test fun aSmallPhotoKeepsItsOriginalDimensions() {
        val output = folder.newFile("result.jpg")
        PhotoProcessor.writeJpeg(source(80, 45), output)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(output.path, bounds)
        assertEquals(80, bounds.outWidth)
        assertEquals(45, bounds.outHeight)
    }

    @Config(sdk = [26])
    @Test fun documentPickerStreamOnAndroidEightIsScaledAndRotated() {
        val input = source(2400, 1200)
        ExifInterface(input).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }
        val original = input.readBytes()
        val resolver = RuntimeEnvironment.getApplication().contentResolver
        val uri = Uri.parse("content://book-test/rotated")
        shadowOf(resolver).registerInputStreamSupplier(uri) { input.inputStream() }
        val result = folder.newFile("picked.jpg")
        PhotoProcessor.writePickedJpeg(resolver, uri, result)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(result.path, bounds)
        assertEquals(768, bounds.outWidth)
        assertEquals(1536, bounds.outHeight)
        assertEquals(0, ExifInterface(result).rotationDegrees)
        assertTrue(original.contentEquals(input.readBytes()))
    }

    @Config(sdk = [26])
    @Test fun transparentGalleryPixelsUseWhitePaperInJpeg() {
        val input = folder.newFile("portrait.png")
        val bitmap = Bitmap.createBitmap(80, 100, Bitmap.Config.ARGB_8888)
        try {
            Canvas(bitmap).drawRect(20f, 20f, 60f, 80f, Paint().apply { color = Color.RED })
            input.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally { bitmap.recycle() }
        val resolver = RuntimeEnvironment.getApplication().contentResolver
        val uri = Uri.parse("content://book-test/transparent")
        shadowOf(resolver).registerInputStreamSupplier(uri) { input.inputStream() }
        val result = folder.newFile("white-paper.jpg")
        PhotoProcessor.writePickedJpeg(resolver, uri, result)
        val decoded = BitmapFactory.decodeFile(result.path)
        try {
            assertTrue(Color.green(decoded.getPixel(3, 3)) > 245)
            assertTrue(Color.red(decoded.getPixel(40, 50)) > 240)
            assertTrue(Color.green(decoded.getPixel(40, 50)) < 15)
        } finally { decoded.recycle() }
    }
}
