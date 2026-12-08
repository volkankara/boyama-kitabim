package com.boyamakitabim.sunucu

import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.exifinterface.media.ExifInterface
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files

class PageStoreDeviceTest {
    @Test fun geminiReceivesOnlyTheChosenImageWithThePromptAndReadAccess() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val uri = Uri.parse("content://test.example/picked/one")
        val prompt = context.getString(R.string.prompt)
        val draft = geminiDraft(uri, "image/png", prompt)
        assertEquals("com.google.android.apps.bard", draft.`package`)
        assertEquals(Intent.ACTION_SEND, draft.action)
        assertEquals("image/png", draft.type)
        assertEquals(prompt, draft.getStringExtra(Intent.EXTRA_TEXT))
        assertEquals(uri, androidx.core.content.IntentCompat.getParcelableExtra(draft, Intent.EXTRA_STREAM, Uri::class.java))
        assertEquals(uri, draft.clipData!!.getItemAt(0).uri)
        assertTrue(draft.clipData!!.description.hasMimeType("image/png"))
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, draft.flags)
    }

    @Test fun prepareBoundsWhitePaperRetainsInkAndKeepsPreviousOnFailure() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val work = Files.createTempDirectory(app.cacheDir.toPath(), "page-store-").toFile()
        val store = PageStore(object : ContextWrapper(app) {
            override fun getCacheDir() = work
            override fun getFilesDir() = work
        })
        try {
            val bytes = ByteArrayOutputStream()
            val source = Bitmap.createBitmap(2400, 1200, Bitmap.Config.ARGB_8888)
            try {
                val paint = android.graphics.Paint().apply { color = Color.rgb(40, 40, 40) }
                android.graphics.Canvas(source).drawRect(400f, 220f, 800f, 440f, paint)
                assertTrue(source.compress(Bitmap.CompressFormat.PNG, 100, bytes))
            } finally { source.recycle() }
            store.replace(bytes.toByteArray().inputStream())
            val prepared = BitmapFactory.decodeFile(store.page.path)
            try {
                assertEquals(1536, prepared.width)
                assertEquals(768, prepared.height)
                assertEquals(Color.WHITE, prepared.getPixel(0, 0))
                assertEquals(Color.rgb(40, 40, 40), prepared.getPixel(384, 210))
            } finally { prepared.recycle() }
            val good = store.page.readBytes()
            assertThrows(IOException::class.java) { store.replace(byteArrayOf(12, 19).inputStream()) }
            assertArrayEquals(good, store.page.readBytes())
            val jpeg = File(work, "rotated.jpg")
            val small = Bitmap.createBitmap(80, 120, Bitmap.Config.ARGB_8888)
            try { jpeg.outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 90, it) } }
            finally { small.recycle() }
            ExifInterface(jpeg).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
                saveAttributes()
            }
            jpeg.inputStream().use { store.replace(it) }
            val rotated = BitmapFactory.decodeFile(store.page.path)
            try { assertEquals(120, rotated.width); assertEquals(80, rotated.height) } finally { rotated.recycle() }
            store.remove()
            assertFalse(store.page.exists())
        } finally { work.deleteRecursively() }
    }
}
