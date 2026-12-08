package com.boyamakitabim.app

import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.boyamakitabim.app.painting.scanlineFill
import com.boyamakitabim.app.painting.GalleryStore
import com.boyamakitabim.app.painting.PaintDocument
import com.boyamakitabim.app.painting.PaintEdit
import com.boyamakitabim.app.painting.paintingDirectory
import com.boyamakitabim.app.painting.writePng
import com.boyamakitabim.app.templates.ColoringTemplate
import com.boyamakitabim.app.templates.TemplateCategory
import java.io.File
import java.security.MessageDigest
import java.util.BitSet
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TemplatePagesTest {
    @Test @SdkSuppress(minSdkVersion = 29)
    fun dinosaurFillSurvivesReopenAndExportsToPictures() = runBlocking {
        verifyPersistentFillAndExport(ColoringTemplate.LONG_NECK, 384, 615)
    }

    @Test @SdkSuppress(minSdkVersion = 29)
    fun spaceAndVehicleFillsSurviveReopenAndExportToPictures() = runBlocking {
        verifyPersistentFillAndExport(ColoringTemplate.ROCKET, 402, 438)
        verifyPersistentFillAndExport(ColoringTemplate.TRACTOR, 462, 518)
    }

    private suspend fun verifyPersistentFillAndExport(page: ColoringTemplate, x: Int, y: Int) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("template-export-", ".page.png", context.cacheDir)
        var uri: Uri? = null
        try {
            page.writePage(context, file)
            val original = PaintDocument.open(file)
            try {
                original.edit(PaintEdit.Fill(x, y, Color.RED))
                assertTrue(original.canUndo)
            } finally { original.close() }
            val restored = PaintDocument.open(file)
            val preview = File(restored.directory, "preview.png")
            try {
                assertTrue(restored.canUndo)
                val image = restored.merged()
                try { writePng(preview, image) } finally { image.recycle() }
            } finally { restored.close() }
            val saved = GalleryStore.save(context, preview, file)
            uri = saved
            val resolver = context.contentResolver
            resolver.query(saved, arrayOf(MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.MIME_TYPE),
                null, null, null)!!.use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Pictures/BoyamaKitabim/", cursor.getString(0))
                assertEquals("image/png", cursor.getString(1))
            }
            val exported = resolver.openInputStream(saved)!!.use { checkNotNull(BitmapFactory.decodeStream(it)) }
            try {
                assertEquals(Color.RED, exported.getPixel(x, y))
                assertEquals(Color.WHITE, exported.getPixel(0, 0))
            } finally { exported.recycle() }
        } finally {
            uri?.let { context.contentResolver.delete(it, null, null) }
            paintingDirectory(file).deleteRecursively()
            file.delete()
        }
    }

    @Test fun everyTemplateHasLargeClosedRegionsAndAWhiteMargin() = runBlocking {
        val runner = InstrumentationRegistry.getInstrumentation()
        val context = runner.targetContext
        val counts = mutableMapOf<ColoringTemplate, Int>()
        val distinctArt = mutableSetOf<String>()
        val distinctTitles = mutableSetOf<String>()
        assertEquals(5, TemplateCategory.entries.size)
        assertEquals(200, ColoringTemplate.entries.size)
        for (page in ColoringTemplate.entries) {
            val file = File.createTempFile("template-test", ".png", context.cacheDir)
            try {
                page.writePage(context, file)
                val bitmap = checkNotNull(BitmapFactory.decodeFile(file.path))
                val w = bitmap.width
                val h = bitmap.height
                assertEquals(768, w)
                assertEquals(1024, h)
                val pixels = IntArray(w * h)
                try { bitmap.getPixels(pixels, 0, w, 0, 0, w, h) } finally { bitmap.recycle() }
                val ink = BitSet(pixels.size)
                for (i in pixels.indices) when (pixels[i]) {
                    Color.BLACK -> ink.set(i)
                    Color.WHITE -> Unit
                    else -> fail("Non-binary pixel in ${page.name}")
                }
                val digest = MessageDigest.getInstance("SHA-256").digest(ink.toByteArray())
                assertTrue("Duplicate drawing: ${page.name}", distinctArt.add(Base64.encodeToString(digest, Base64.NO_WRAP)))
                assertTrue("Duplicate title: ${page.name}", distinctTitles.add(context.getString(page.title)))
                val regions = IntArray(w * h)
                assertTrue(scanlineFill(regions, ink, w, h, 0, 0, 1))
                assertTrue((0 until w).all { regions[it] == 1 && regions[(h - 1) * w + it] == 1 })
                assertTrue((0 until h).all { regions[it * w] == 1 && regions[it * w + w - 1] == 1 })
                var last = 1
                for (i in regions.indices) if (regions[i] == 0 && !ink[i]) {
                    assertTrue(scanlineFill(regions, ink, w, h, i % w, i / w, ++last))
                }
                val areas = IntArray(last + 1)
                for (label in regions) areas[label]++
                val interiors = areas.drop(2)
                val large = interiors.filter { it >= 2400 }
                assertTrue("${page.name} contains too many small fragments", large.sum() >= interiors.sum() * .80)
                counts[page] = large.size
                runner.sendStatus(2, Bundle().apply {
                    putString("template", page.name)
                    putInt("largeRegions", large.size)
                    if (InstrumentationRegistry.getArguments().getString("templateProof") == "true") {
                        putString("drawing", Base64.encodeToString(file.readBytes(), Base64.NO_WRAP))
                    }
                })
            } finally { file.delete() }
        }
        for (category in TemplateCategory.entries) {
            val (detailed, simple) = category.pages.partition { it.detailed }
            assertEquals("${category.name} simple pages", 20, simple.size)
            assertEquals("${category.name} detailed pages", 20, detailed.size)
            for (page in simple) assertTrue("${page.name}: ${counts[page]} large regions", counts.getValue(page) in 4..7)
            for (page in detailed) assertTrue("${page.name}: ${counts[page]} large regions", counts.getValue(page) >= 8)
            assertTrue("${category.name}: $counts", detailed.minOf(counts::getValue) > simple.maxOf(counts::getValue))
        }
    }
}
