package com.boyamakitabim.app

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import com.boyamakitabim.app.conversion.DrawingDetail
import com.boyamakitabim.app.conversion.StagedCartoonConverter
import com.boyamakitabim.app.conversion.createCartoonConverter
import com.boyamakitabim.app.painting.PaintRegions
import com.boyamakitabim.app.painting.scanlineFill
import com.boyamakitabim.app.painting.sealInkGaps
import java.io.File
import java.security.MessageDigest
import java.util.BitSet
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Side-load the same seven JPEGs into the test package's target-specific external directory. */
class PortraitAcceptanceDeviceTest {
    @Test
    fun prepareDeviceStorage() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val input = File(requireNotNull(ctx.getExternalFilesDir(null)), "portrait-study/input")
        assertTrue(input.isDirectory || input.mkdirs())
    }

    @Test
    fun measureDrawingAndFillEveryCell() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext
        val base = File(app.getExternalFilesDir(null), "portrait-study")
        val inputs = File(base, "input")
        val names = listOf("cocuk", "yetiskin", "profil", "gozluk", "uzunsac", "tamboy", "secilen")
        if (InstrumentationRegistry.getArguments().getString("required") == "true") {
            assertTrue(
                "Missing inputs at ${inputs.absolutePath}",
                File(inputs, "secilen.jpg").isFile,
            )
        } else
            assumeTrue(
                "Optional seven-photo device acceptance set",
                File(inputs, "secilen.jpg").isFile,
            )
        assertEquals(
            PackageManager.PERMISSION_DENIED,
            app.checkSelfPermission(Manifest.permission.INTERNET),
        )
        val converter = createCartoonConverter(app) as StagedCartoonConverter
        val out = File(base, if (InstrumentationRegistry.getArguments().getString("final") == "true") "result-final" else "result").apply { mkdirs() }
        val results = JSONArray()
        for (name in names) {
            val source = File(inputs, "$name.jpg")
            val proof = File(out, name).apply { mkdirs() }
            val work =
                java.nio.file.Files.createTempDirectory(app.cacheDir.toPath(), "accept-").toFile()
            val result =
                JSONObject()
                    .put("name", name)
                    .put(
                        "sha256",
                        MessageDigest.getInstance("SHA-256")
                            .digest(source.readBytes())
                            .joinToString("") { "%02x".format(it) },
                    )
            try {
                val start = SystemClock.elapsedRealtime()
                runBlocking { converter.prepare(source, work) }
                result.put("ms", SystemClock.elapsedRealtime() - start)
                val stems =
                    listOf(
                        "page-medium",
                        "subject",
                        "mask",
                        "classes",
                        "hair",
                        "expression-guide",
                        "contours",
                        "clothes",
                        "boundaries",
                        "ornament-medium",
                        "feature-regions",
                        "parsed-face",
                    )
                for (stem in stems) File(work, "$stem.png")
                    .takeIf { it.isFile }
                    ?.copyTo(File(proof, "$stem.png"), true)
                val partition = File(work, "partition.bin")
                if (partition.isFile) {
                    partition.copyTo(File(proof, "partition.bin"), true)
                    val map = PaintRegions.load(partition, 1152, 1536)
                    val density = app.resources.displayMetrics.density
                    val w = app.resources.displayMetrics.widthPixels
                    // The fitted portrait uses at most the device width. Check the actual paint
                    // viewport fit separately in the interaction test.
                    val scale = w / 1152f
                    val diam = 48 * density / scale
                    val snap = 14 * density / scale
                    val marks = JSONArray()
                    val outside = map.labels[0]
                    val painted = IntArray(map.width * map.height)
                    for ((id, r) in map.regions.withIndex()) {
                        if (id == outside || r.anchor < 0) continue
                        val x = r.anchor % map.width
                        val y = r.anchor / map.width
                        val locked = map.hit(x, y, diam, snap, true) < 0
                        assertEquals(r.white, locked)
                        assertEquals(id, map.hit(x, y, diam, 0f, false))
                        assertTrue(map.fill(painted, id, id + 1) {})
                        var miss = false
                        if (2 * r.radius < diam && !locked) {
                            val range = snap.toInt()
                            loop@ for (d in 1..range) for ((dx, dy) in
                                listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
                                val xx = x + dx * d
                                val yy = y + dy * d
                                if (xx !in 0 until map.width || yy !in 0 until map.height) continue
                                if (
                                    map.labels[yy * map.width + xx] != id &&
                                        map.hit(xx, yy, diam, snap, true) == id
                                ) {
                                    miss = true
                                    break@loop
                                }
                            }
                        }
                        marks.put(
                            JSONObject()
                                .put("id", id)
                                .put("x", x)
                                .put("y", y)
                                .put("feature", r.feature)
                                .put("diameter", 2 * r.radius.toDouble())
                                .put("locked", locked)
                                .put("snapFromOutside", miss)
                        )
                    }
                    for (i in painted.indices) check(
                        painted[i] == if (map.labels[i] == outside) 0 else map.labels[i] + 1
                    )
                    result
                        .put("fields", marks)
                        .put("screenWidth", w)
                        .put("density", density.toDouble())
                        .put("minimumPx", diam.toDouble())
                }
                result.put("mesh", !File(work, "no-face").exists())
                val bitmap = BitmapFactory.decodeFile(DrawingDetail.MEDIUM.page(work).path)
                try {
                    val w = bitmap.width
                    val h = bitmap.height
                    assertEquals(1152, w)
                    assertEquals(1536, h)
                    val pixels = IntArray(w * h)
                    bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
                    val walls = BitSet(pixels.size)
                    for (i in pixels.indices) if ((pixels[i] and 255) <= 111) walls.set(i)
                    val ink = sealInkGaps(walls, w, h)
                    pixels.fill(0)
                    var count = 0
                    // A real application flood fill from one touch in every four-connected white
                    // region.
                    for (i in pixels.indices) if (pixels[i] == 0 && !ink[i]) {
                        assertTrue(scanlineFill(pixels, ink, w, h, i % w, i / w, ++count))
                    }
                    val area = IntArray(count + 1)
                    for (i in pixels.indices) area[pixels[i]]++
                    assertEquals(ink.cardinality(), area[0])
                    assertTrue((0 until w).all { pixels[it] == 1 && pixels[(h - 1) * w + it] == 1 })
                    assertTrue(
                        (0 until h).all { pixels[it * w] == 1 && pixels[it * w + w - 1] == 1 }
                    )
                    val probeFile = File(inputs, "taps.json")
                    if (probeFile.isFile) {
                        val points = JSONObject(probeFile.readText()).getJSONObject(name)
                        val hits = JSONObject()
                        for (key in points.keys()) {
                            val xy = points.getJSONArray(key)
                            val x = xy.getInt(0)
                            val y = xy.getInt(1)
                            hits.put(key, pixels[y * w + x])
                        }
                        result.put("tapLabels", hits)
                    }
                    result.put("regionAreas", JSONArray(area.drop(2))).put("outside", area[1])
                    result
                        .put("ink", area[0])
                        .put("sealedPixels", ink.cardinality() - walls.cardinality())
                } finally {
                    bitmap.recycle()
                }
            } catch (failure: Exception) {
                result.put("error", failure.toString())
            } finally {
                work.deleteRecursively()
                results.put(result)
                File(out, "results.json").writeText(results.toString(2))
            }
        }
        assertTrue(
            results.toString(),
            (0 until results.length()).none { results.getJSONObject(it).has("error") },
        )
    }
}
