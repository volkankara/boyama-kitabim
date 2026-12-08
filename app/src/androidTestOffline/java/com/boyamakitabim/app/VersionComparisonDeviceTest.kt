package com.boyamakitabim.app

import android.Manifest
import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.boyamakitabim.app.conversion.*
import com.boyamakitabim.app.ui.BookViewModel
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class VersionComparisonDeviceTest {
    @Test
    fun compareBothProportionsReopenAndPaintSelectedPage() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        check(
            !ctx.getSharedPreferences("active_painting", Context.MODE_PRIVATE)
                .contains("camera_photo")
        )
        val args = InstrumentationRegistry.getArguments()
        val device = UiDevice.getInstance(inst)
        val prefs = ctx.getSharedPreferences("photo_consent", Context.MODE_PRIVATE)
        val accepted = prefs.getBoolean("device.v1", false)
        inst.uiAutomation.grantRuntimePermission(ctx.packageName, Manifest.permission.CAMERA)
        fun text(id: Int) = By.pkg(ctx.packageName).text(ctx.getString(id))
        fun find(id: Int) =
            checkNotNull(device.wait(Until.findObject(text(id).enabled(true)), 30000)) {
                ctx.getString(id)
            }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                if (!accepted) find(R.string.consent_accept).click()
                find(R.string.pick_from_gallery)
                val data = inst.context.assets.open("astronaut.jpg").use { it.readBytes() }
                scenario.onActivity {
                    ViewModelProvider(it)[BookViewModel::class.java].capture { f ->
                        f.writeBytes(data)
                    }
                }
                find(R.string.convert_photo)
                lateinit var input: File
                scenario.onActivity {
                    input =
                        checkNotNull(
                            ViewModelProvider(it)[BookViewModel::class.java].camera.value.photo
                        )
                }
                // Optional exact, already EXIF-normalized input for local acceptance on an isolated
                // test installation.
                if (args.containsKey("count")) {
                    input.outputStream().use { out ->
                        repeat(args.getString("count")!!.toInt()) { i ->
                            out.write(
                                android.util.Base64.decode(
                                    args.getString("c" + i),
                                    android.util.Base64.DEFAULT,
                                )
                            )
                        }
                    }
                }
                args.getString("sourceSha")?.let { expected ->
                    val actual =
                        java.security.MessageDigest.getInstance("SHA-256").digest(input.readBytes())
                    assertEquals(expected, actual.joinToString("") { "%02x".format(it) })
                }
                find(R.string.convert_photo).click()
                val root = stagesDirectory(input)
                find(R.string.compare_versions).click()
                val desc = By.pkg(ctx.packageName).desc(ctx.getString(R.string.character_drawing))
                checkNotNull(device.wait(Until.findObject(desc), 45000))
                assertTrue(
                    PortraitVersion.entries.all {
                        DrawingDetail.MEDIUM.page(it.inRoot(root)).length() > 0
                    }
                )
                for (version in PortraitVersion.entries) {
                    val page = DrawingDetail.MEDIUM.page(version.inRoot(root))
                    val bounds =
                        android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    android.graphics.BitmapFactory.decodeFile(page.path, bounds)
                    assertEquals(1152, bounds.outWidth)
                    assertEquals(1536, bounds.outHeight)
                }
                assertFalse(
                    DrawingDetail.MEDIUM.page(root)
                        .readBytes()
                        .contentEquals(
                            DrawingDetail.MEDIUM.page(PortraitVersion.CHARACTER.inRoot(root))
                                .readBytes()
                        )
                )
                if (args.getString("screenshot") == "true") {
                    val dir =
                        File(ctx.getExternalFilesDir(null), "comparison-proof").apply { mkdirs() }
                    device.waitForIdle()
                    assertTrue(device.takeScreenshot(File(dir, "comparison.png")))
                }
                find(R.string.previous_drawing).click()
                check(device.wait(Until.gone(desc), 6000))
                find(R.string.close_panel).click()
                checkNotNull(device.wait(Until.findObject(desc), 6000))
                find(R.string.close_panel).click()
                find(R.string.comparison_ready)
                fun toggle(): androidx.test.uiautomator.UiObject2 {
                    val node = find(R.string.character_proportions)
                    return generateSequence(node) { it.parent }.first { it.isCheckable }
                }

                assertFalse(toggle().isChecked)
                toggle().click()
                val deadline = SystemClock.elapsedRealtime() + 12000
                while (!toggle().isChecked && SystemClock.elapsedRealtime() < deadline) SystemClock
                    .sleep(150)
                assertTrue(toggle().isChecked)
                scenario.recreate()
                assertTrue(toggle().isChecked)
                find(R.string.open_coloring).click()
                find(R.string.done)
                assertArrayEquals(
                    DrawingDetail.MEDIUM.page(PortraitVersion.CHARACTER.inRoot(root)).readBytes(),
                    coloringPageFile(input).readBytes(),
                )
                // The label is already present while its button is disabled during document
                // loading, preview creation or a navigation transition.
                fun proceed(action: Int, destination: Int) {
                    val until = SystemClock.elapsedRealtime() + 30000
                    while (
                        !device.hasObject(text(destination)) &&
                            SystemClock.elapsedRealtime() < until
                    ) {
                        val label = device.findObject(text(action))
                        if (label != null)
                            generateSequence(label) { it.parent }
                                .firstOrNull { it.isEnabled && it.isClickable }
                                ?.click()
                        device.wait(Until.hasObject(text(destination)), 500)
                    }
                    find(destination)
                }
                proceed(R.string.done, R.string.skip_save)
                proceed(R.string.skip_save, R.string.pick_from_gallery)
                assertFalse(root.exists())
            }
        } finally {
            if (!accepted) prefs.edit().remove("device.v1").commit()
        }
    }
}
