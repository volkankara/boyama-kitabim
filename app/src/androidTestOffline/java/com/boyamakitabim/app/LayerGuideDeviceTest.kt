package com.boyamakitabim.app

import android.Manifest
import android.graphics.*
import android.os.SystemClock
import android.view.*
import androidx.activity.compose.setContent
import androidx.camera.view.PreviewView
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.boyamakitabim.app.camera.*
import com.boyamakitabim.app.conversion.*
import com.boyamakitabim.app.painting.*
import com.boyamakitabim.app.ui.ColoringScreen
import java.io.File
import java.nio.file.Files
import kotlin.math.*
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class LayerGuideDeviceTest {
    private val inst
        get() = InstrumentationRegistry.getInstrumentation()

    private val ctx
        get() = inst.targetContext

    private val resultsName get() = if (InstrumentationRegistry.getArguments().getString("final") == "true") "result-final" else "result"
    private val study
        get() = File(ctx.getExternalFilesDir(null), "portrait-study")

    private val names =
        listOf("cocuk", "yetiskin", "profil", "gozluk", "uzunsac", "tamboy", "secilen")

    private fun descendants(v: View): Sequence<View> = sequence {
        yield(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) yieldAll(descendants(v.getChildAt(i)))
    }

    private fun waitFor(check: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 25000
        while (!check() && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(70)
        assertTrue("Screen did not become ready", check())
    }

    @Test
    fun precisePaintingOnTheSevenPages() {
        val src = File(study, resultsName)
        assumeTrue(File(src, "secilen/partition.bin").isFile)
        val tmp = Files.createTempDirectory(ctx.cacheDir.toPath(), "gesture-test").toFile()
        val rows = JSONArray()
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                for (name in names) {
                    val source = File(tmp, "$name.jpg")
                    File(study, "input/$name.jpg").copyTo(source)
                    val dir = stagesDirectory(source).apply { mkdirs() }
                    val folder = File(src, name)
                    listOf("partition.bin", "ornament-medium.png", "boundaries.png").forEach {
                        File(folder, it).copyTo(File(dir, it))
                    }
                    File(folder, "page-medium.png").copyTo(coloringPageFile(source))
                    bindPaintLayers(source, PortraitVersion.NATURAL, DrawingDetail.MEDIUM)
                    scenario.onActivity { act ->
                        val model =
                            ViewModelProvider(act)["gesture-$name", PaintingViewModel::class.java]
                        act.setContent { ColoringScreen(source, model) {} }
                    }
                    lateinit var view: PaintViewport
                    waitFor {
                        var good = false
                        scenario.onActivity { act ->
                            descendants(act.window.decorView)
                                .filterIsInstance<PaintViewport>()
                                .firstOrNull {
                                    it.document?.directory == paintingDirectory(source) &&
                                        it.width > 0 &&
                                        it.height > 0
                                }
                                ?.let {
                                    view = it
                                    good = true
                                }
                        }
                        good
                    }
                    val doc = requireNotNull(view.document)
                    val map = requireNotNull(doc.regions)
                    assertTrue(doc.whitesLocked)
                    val density = view.resources.displayMetrics.density
                    val scale =
                        minOf(view.width.toFloat() / map.width, view.height.toFloat() / map.height)
                    val threshold = 48 * density / scale
                    val left = (view.width - scale * map.width) / 2
                    val top = (view.height - scale * map.height) / 2
                    var action: PaintEdit.Fill? = null
                    var commits = 0
                    scenario.onActivity {
                        view.commit = {
                            action = it as PaintEdit.Fill
                            commits++
                        }
                    }
                    fun event(time: Long, type: Int, x: Float, y: Float) {
                        scenario.onActivity {
                            MotionEvent.obtain(time, SystemClock.uptimeMillis(), type, x, y, 0)
                                .also {
                                    view.dispatchTouchEvent(it)
                                    it.recycle()
                                }
                        }
                    }
                    val reached = JSONArray()
                    for ((id, r) in map.regions.withIndex()) {
                        if (id == map.labels[0] || r.anchor < 0 || r.radius * 2 > threshold)
                            continue
                        if (r.white) doc.lockWhites(false)
                        val x = left + (r.anchor % map.width + .5f) * scale
                        val y = top + (r.anchor / map.width + .5f) * scale
                        // Start away from the target. After a real long-press deadline a 4x finger
                        // displacement positions the precision cursor on the intended artwork
                        // pixel.
                        val offset = if (x > view.width / 2) -6 * density else 6 * density
                        val start = x - offset
                        val time = SystemClock.uptimeMillis()
                        val before = commits
                        action = null
                        event(time, MotionEvent.ACTION_DOWN, start, y)
                        SystemClock.sleep(ViewConfiguration.getLongPressTimeout() + 100L)
                        event(time, MotionEvent.ACTION_MOVE, start + 4 * offset, y)
                        if (name == "cocuk" && reached.length() == 0)
                            UiDevice.getInstance(inst).takeScreenshot(File(study, "magnifier.png"))
                        event(time, MotionEvent.ACTION_UP, start + 4 * offset, y)
                        assertEquals("$name $id commits", before + 1, commits)
                        val hit = requireNotNull(action)
                        assertEquals("$name $id loupe", id, map.labels[hit.y * map.width + hit.x])
                        reached.put(id)
                        if (r.white) doc.lockWhites(true)
                    }
                    var checkedWhites = 0
                    val paper = BitmapFactory.decodeFile(File(folder, "page-medium.png").path)
                    try {
                        for ((id, field) in map.regions.withIndex()) {
                            if (field.anchor < 0 || !field.white) continue
                            val protected = requireNotNull(map.labels.indices.firstOrNull { i ->
                                map.labels[i] == id && Color.red(paper.getPixel(i % map.width, i / map.width)) > 247
                            }) { "$name protected field $id must have visible white paper" }
                            val x = protected % map.width
                            val y = protected / map.width
                            assertNull(doc.resolveTap(x, y, 0f, 0f))
                            fun pixel(): Int {
                                val snap = doc.merged()
                                return try {
                                    snap.getPixel(x, y)
                                } finally {
                                    snap.recycle()
                                }
                            }
                            runBlocking {
                                doc.edit(
                                    PaintEdit.Stroke(
                                        listOf(
                                            PenPoint(x.toFloat(), y.toFloat()),
                                            PenPoint(x + 1f, y.toFloat()),
                                        ),
                                        22f,
                                        Color.MAGENTA,
                                        false,
                                    )
                                )
                            }
                            assertTrue(Color.green(pixel()) > 235)
                            doc.lockWhites(false)
                            runBlocking { doc.edit(PaintEdit.Fill(x, y, Color.MAGENTA)) }
                            assertTrue(Color.green(pixel()) < 30)
                            doc.lockWhites(true)
                            assertTrue(Color.green(pixel()) > 235)
                            checkedWhites++
                        }
                    } finally {
                        paper.recycle()
                    }
                    // Pick real visible decorative ink with white paper on opposite sides.
                    // A fill on one side must emerge on the other while preserving the black mark.
                    val ornament =
                        BitmapFactory.decodeFile(File(folder, "ornament-medium.png").path)
                    val walls = BitmapFactory.decodeFile(File(folder, "boundaries.png").path)
                    val width = map.width
                    val height = map.height
                    val overlay = IntArray(width * height)
                    val boundary = IntArray(width * height)
                    try {
                        ornament.getPixels(overlay, 0, width, 0, 0, width, height)
                        walls.getPixels(boundary, 0, width, 0, 0, width, height)
                    } finally {
                        ornament.recycle()
                        walls.recycle()
                    }
                    var crossing = false
                    scan@ for (y in 14 until height - 14 step 2) for (x in
                        14 until width - 14 step 2) {
                        val mid = y * width + x
                        val id = map.labels[mid]
                        if (
                            id == map.labels[0] ||
                                map.regions[id].feature != 0 ||
                                Color.red(overlay[mid]) > 10 ||
                                Color.red(boundary[mid]) < 250
                        )
                            continue
                        for (delta in listOf(12, 12 * width)) {
                            val a = mid - delta
                            val b = mid + delta
                            if (
                                map.labels[a] != id ||
                                    map.labels[b] != id ||
                                    Color.red(overlay[a]) < 250 ||
                                    Color.red(overlay[b]) < 250 ||
                                    Color.red(boundary[a]) < 250 ||
                                    Color.red(boundary[b]) < 250
                            )
                                continue
                            runBlocking {
                                doc.edit(PaintEdit.Fill(a % width, a / width, Color.CYAN))
                            }
                            val merged = doc.merged()
                            try {
                                assertTrue(Color.red(merged.getPixel(b % width, b / width)) < 12)
                                assertTrue(Color.green(merged.getPixel(b % width, b / width)) > 242)
                                assertTrue(Color.green(merged.getPixel(x, y)) < 20)
                                assertEquals(Color.WHITE, merged.getPixel(2, 2))
                            } finally {
                                merged.recycle()
                            }
                            crossing = true
                            break@scan
                        }
                    }
                    assertTrue("$name decorative ink must remain paintable across", crossing)
                    val row =
                        JSONObject()
                            .put("decorationCrossed", crossing)
                            .put("name", name)
                            .put("loupe", reached)
                            .put("whitesTested", checkedWhites)
                            .put("width", view.width)
                            .put("height", view.height)
                            .put("minimumPx", threshold.toDouble())
                    rows.put(row)
                    File(study, "gestures.json").writeText(rows.toString(2))
                    doc.lockWhites(false)
                    PaintDocument.open(source).let { reopened ->
                        try {
                            assertFalse(reopened.whitesLocked)
                        } finally {
                            reopened.close()
                        }
                    }
                }
            }
        } finally {
            tmp.deleteRecursively()
        }
    }

    @Test
    fun actualGuideAndCameraPreviews() {
        inst.uiAutomation.grantRuntimePermission(ctx.packageName, Manifest.permission.CAMERA)
        val evidence = JSONObject()
        val f = File(File(study, resultsName), "cocuk/subject.png")
        assumeTrue(f.isFile)
        val bitmap = BitmapFactory.decodeFile(f.path)
        try {
            cameraGuideFaces(ctx).use { detector ->
                // Use the same child's photo at two distances inside a fixed sensor rectangle.
                val heights = JSONArray()
                fun detect(s: Float): GuideHint {
                    val frame = Bitmap.createBitmap(384, 384, Bitmap.Config.ARGB_8888)
                    return try {
                        val canvas = Canvas(frame)
                        canvas.drawColor(Color.WHITE)
                        val cx = 535f
                        val cy = 371f
                        canvas.drawBitmap(
                            bitmap,
                            null,
                            RectF(
                                192 - cx * s,
                                169 - cy * s,
                                192 + (bitmap.width - cx) * s,
                                169 + (bitmap.height - cy) * s,
                            ),
                            Paint(Paint.FILTER_BITMAP_FLAG),
                        )
                        val px = IntArray(384 * 384)
                        frame.getPixels(px, 0, 384, 0, 0, 384, 384)
                        val gray =
                            ByteArray(px.size) { i ->
                                ((Color.red(px[i]) * 77 +
                                        Color.green(px[i]) * 150 +
                                        Color.blue(px[i]) * 29) / 256)
                                    .toByte()
                            }
                        val faces = detector.locate(gray, 384, 384)
                        heights.put(faces.maxOfOrNull { it.height() }?.toDouble() ?: 0.0)
                        framingHint(faces)
                    } finally {
                        frame.recycle()
                    }
                }
                assertEquals(GuideHint.CLOSER, detect(.145f))
                assertEquals(GuideHint.READY, detect(.42f))
                evidence.put("faceHeights", heights)
            }
        } finally {
            bitmap.recycle()
        }
        val device = UiDevice.getInstance(inst)
        device.wakeUp()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            for (front in listOf(false, true)) {
                scenario.onActivity { it.setContent { LiveCamera(front, false, {}, {}) } }
                waitFor {
                    var live = false
                    scenario.onActivity { act ->
                        live =
                            descendants(act.window.decorView).filterIsInstance<PreviewView>().any {
                                it.previewStreamState.value == PreviewView.StreamState.STREAMING
                            }
                    }
                    live
                }
                if (!front) {
                    val prefs = ctx.getSharedPreferences("camera-guide", 0)
                    val initial = prefs.getBoolean("spoken", false)
                    fun toggle(sound: Boolean) {
                        val label =
                            ctx.getString(
                                if (sound) R.string.guide_sound_on else R.string.guide_sound_off
                            )
                        val button =
                            device.wait(
                                androidx.test.uiautomator.Until.findObject(
                                    androidx.test.uiautomator.By.text(label)
                                ),
                                6000,
                            )
                        assertNotNull("Camera guide sound switch", button)
                        button.click()
                    }
                    try {
                        toggle(initial)
                        toggle(!initial)
                        evidence.put("soundControl", true)
                    } finally {
                        prefs.edit().putBoolean("spoken", initial).commit()
                    }
                }
                evidence.put(if (front) "front" else "back", "STREAMING")
            }
        }
        File(study, "camera-proof.json").writeText(evidence.toString(2))
    }
}
