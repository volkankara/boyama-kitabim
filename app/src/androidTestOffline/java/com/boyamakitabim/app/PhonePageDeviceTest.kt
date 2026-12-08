package com.boyamakitabim.app

import android.Manifest
import android.content.Context
import android.content.ContextWrapper
import android.content.ClipData
import android.content.ComponentName
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.boyamakitabim.app.painting.PaintDocument
import com.boyamakitabim.app.painting.PaintEdit
import com.boyamakitabim.app.templates.PhonePage
import com.boyamakitabim.app.templates.TemplateSessions
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.nio.file.Files
import java.io.FileNotFoundException

class PhonePageDeviceTest {
    // Opt-in because this test opens the adult companion UI on the attached phone.
    @Test fun signedHostPageIsEditableAndTheDraftSurvivesReopening() = runBlocking {
        assumeTrue(Build.VERSION.SDK_INT >= 29 && InstrumentationRegistry.getArguments().getString("phonePageFixture") == "true")
        val runner = InstrumentationRegistry.getInstrumentation()
        val device = UiDevice.getInstance(runner)
        val app = runner.targetContext
        assertTrue(PhonePage.isAvailable(app))
        val pageUri = Uri.parse("content://com.boyamakitabim.sunucu.pages/v1/page")
        val occupied = try { app.contentResolver.openInputStream(pageUri)?.use { true } ?: false }
            catch (_: FileNotFoundException) { false }
        assumeTrue("Keep existing adult selection", !occupied)
        val fixture = requireNotNull(app.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "Boyama-test-${System.nanoTime()}.png")
            put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }))
        val work = Files.createTempDirectory(app.cacheDir.toPath(), "server-paint-").toFile()
        val ctx = object : ContextWrapper(app) {
            override fun getFilesDir() = work
            override fun getSharedPreferences(name: String, mode: Int) = app.getSharedPreferences(work.name, Context.MODE_PRIVATE)
        }
        val host = ComponentName("com.boyamakitabim.sunucu", "com.boyamakitabim.sunucu.ServerActivity")
        var published = false
        try {
            val fixtureBitmap = Bitmap.createBitmap(480, 640, Bitmap.Config.ARGB_8888)
            try {
                fixtureBitmap.eraseColor(Color.WHITE)
                Canvas(fixtureBitmap).drawRoundRect(100f, 130f, 380f, 510f, 45f, 45f,
                    Paint().apply { color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = 10f })
                app.contentResolver.openOutputStream(fixture)!!.use {
                    assertTrue(fixtureBitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
            } finally { fixtureBitmap.recycle() }
            app.contentResolver.update(fixture, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            app.startActivity(Intent(Intent.ACTION_SEND).apply {
                component = host
                type = "image/png"
                clipData = ClipData.newUri(app.contentResolver, "test", fixture)
                putExtra(Intent.EXTRA_STREAM, fixture)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
            val publishButton = By.text("Çizimi kullan")
            assertTrue(device.wait(Until.hasObject(publishButton.enabled(true)), 8000))
            device.findObject(publishButton).click()
            published = true
            assertTrue(device.wait(Until.hasObject(By.text("Boyamaya hazır")), 8000))
            device.pressHome()
            device.waitForIdle()
            device.executeShellCommand("am kill --user current com.boyamakitabim.sunucu")
            assertEquals(PackageManager.PERMISSION_DENIED, app.checkSelfPermission(Manifest.permission.INTERNET))
            assertTrue(PhonePage.isAvailable(ctx))
            val sessions = TemplateSessions(ctx)
            sessions.open(null)
            val session = checkNotNull(sessions.active.value)
            assertNull(session.page)
            val document = PaintDocument.open(session.file)
            try {
                assertEquals(480, document.width)
                assertEquals(640, document.height)
                document.edit(PaintEdit.Fill(240, 320, Color.GREEN))
            } finally { document.close() }
            sessions.showFinish(true)
            val restoredSessions = TemplateSessions(ctx)
            val restored = checkNotNull(restoredSessions.active.value)
            assertEquals(session.copy(atFinish = true), restored)
            val reopened = PaintDocument.open(restored.file)
            try {
                assertTrue(reopened.canUndo)
                val image = reopened.merged()
                try {
                    assertEquals(Color.GREEN, image.getPixel(240, 320))
                    assertEquals(Color.WHITE, image.getPixel(20, 20))
                    assertEquals(Color.BLACK, image.getPixel(100, 320))
                } finally { image.recycle() }
            } finally { reopened.close() }
            restoredSessions.close()
            assertFalse(session.file.exists())
            if (InstrumentationRegistry.getArguments().getString("phoneBookUi") == "true") {
                exerciseLibraryOnCleanDevice(app, device)
            }
        } finally {
            try {
                if (published) {
                    app.startActivity(Intent(Intent.ACTION_MAIN).setComponent(host).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    val button = device.wait(Until.findObject(By.text("Çizimi kaldır")), 8000)
                    checkNotNull(button).click()
                    assertTrue(device.wait(Until.hasObject(By.text("Henüz çizim seçilmedi")), 8000))
                    device.pressBack()
                }
            } finally {
                app.contentResolver.delete(fixture, null, null)
                app.deleteSharedPreferences(work.name)
                work.deleteRecursively()
            }
        }
    }

    private fun exerciseLibraryOnCleanDevice(app: Context, device: UiDevice) {
        check(TemplateSessions(app).active.value == null &&
            !app.getSharedPreferences("active_painting", Context.MODE_PRIVATE).contains("camera_photo"))
        app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        fun button(label: String) = checkNotNull(device.wait(Until.findObject(By.text(label)), 8000)) { label }
        device.wait(Until.findObject(By.text("Onayla ve başla")), 2000)?.click()
        val fullscreenHint = By.pkg("com.android.systemui").text(java.util.regex.Pattern.compile("Got it|Anladım|Tamam"))
        device.wait(Until.findObject(fullscreenHint), 2200)?.click()
        button("Hazır boyamalar").click()
        button("Sunucudaki çizimi boya").click()
        button("Bitti").click()
        button("Galeriye kaydet")
        button("Kaydetmeden devam et").click()
        button("Hazır boyamalar")
        assertNull(TemplateSessions(app).active.value)
        device.pressHome()
    }
}
