package com.boyamakitabim.app

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.os.Bundle
import android.os.SystemClock
import android.provider.MediaStore
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.util.Base64
import androidx.lifecycle.ViewModelProvider
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import com.boyamakitabim.app.conversion.coloringPageFile
import com.boyamakitabim.app.conversion.ConversionException
import com.boyamakitabim.app.conversion.ConversionProblem
import com.boyamakitabim.app.conversion.DrawingDetail
import com.boyamakitabim.app.conversion.stagesDirectory
import com.boyamakitabim.app.conversion.createCartoonConverter
import com.boyamakitabim.app.painting.paintingDirectory
import com.boyamakitabim.app.painting.scanlineFill
import com.boyamakitabim.app.painting.sealInkGaps
import com.boyamakitabim.app.ui.BookViewModel
import java.io.File
import java.net.InetAddress
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.BitSet
import java.util.UUID
import java.util.regex.Pattern
import kotlin.math.roundToInt
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29)
class OfflineDrawingTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private val fixtureDate = LocalDateTime.of(2031, 5, 19, 12, 23, 37).atZone(ZoneId.systemDefault())
    private fun text(id: Int) = By.pkg(context.packageName).text(context.getString(id))
    private fun description(id: Int) = By.pkg(context.packageName).desc(context.getString(id))
    private fun waitFor(selector: BySelector, timeout: Long = 25_000): UiObject2 =
        checkNotNull(device.wait(Until.findObject(selector.enabled(true)), timeout)) { "Missing $selector" }

    @Test fun portraitsHaveLargeIndependentlyFillableRegions() {
        assertEquals(PackageManager.PERMISSION_DENIED, context.checkSelfPermission(Manifest.permission.INTERNET))
        assertSocketBlocked()
        val converter = createCartoonConverter(context)
        for (name in listOf("astronaut", "grace-hopper", "ginsburg", "hadfield", "jemison")) {
            val photo = File.createTempFile("portrait-style-test", ".jpg", context.cacheDir)
            try {
                instrumentation.context.assets.open("$name.jpg").use { src -> photo.outputStream().use { src.copyTo(it) } }
                val start = SystemClock.elapsedRealtime()
                val bitmap = runBlocking { converter.convert(photo) }
                try {
                    val ms = SystemClock.elapsedRealtime() - start
                    val w = bitmap.width
                    val h = bitmap.height
                    assertEquals(1152, w)
                    assertEquals(1536, h)
                    val pixels = IntArray(w*h)
                    bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
                    val black = BitSet(pixels.size)
                    for (i in pixels.indices) {
                        val gray = Color.red(pixels[i])
                        assertEquals(gray, Color.green(pixels[i]))
                        assertEquals(gray, Color.blue(pixels[i]))
                        if (gray <= 111) black.set(i)
                    }
                    black.or(sealInkGaps(black,w,h))
                    val outside = IntArray(w*h)
                    assertTrue(scanlineFill(outside, black, w, h, 0, 0, 1))
                    assertTrue((0 until w).all { outside[it] == 1 && outside[(h-1)*w+it] == 1 })
                    assertTrue((0 until h).all { outside[it*w] == 1 && outside[it*w+w-1] == 1 })
                    var label = 1
                    for (y in 8 until h step 12) for (x in 8 until w step 12) {
                        val i = y*w+x
                        if (outside[i] == 0 && !black[i]) {
                            assertTrue(scanlineFill(outside, black, w, h, x, y, ++label))
                            assertEquals(1, outside[0])
                        }
                    }
                    checkPortraitFills(name, outside, w)
                    val areas = IntArray(label+1)
                    for (value in outside) areas[value]++
                    val large = areas.drop(2).filter { it >= 2400 }
                    val coverage = large.sum().toDouble()/(pixels.size-areas[1]-black.cardinality())
                    assertTrue("$name has only " + large.size + " large areas", large.size >= 5)
                    assertTrue("$name fill coverage $coverage", coverage > .75)
                    val status = Bundle().apply {
                        putString("portrait", name)
                        putLong("conversionMs", ms)
                        putInt("blackPixels", black.cardinality())
                        putInt("largeRegions", large.size)
                        if (InstrumentationRegistry.getArguments().getString("proof") == "true") {
                            val png = java.io.ByteArrayOutputStream()
                            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, png))
                            putString("page", Base64.encodeToString(png.toByteArray(), Base64.NO_WRAP))
                        }
                    }
                    instrumentation.sendStatus(2, status)
                } finally { bitmap.recycle() }
            } finally { photo.delete() }
        }
    }
    // These interior points are well away from the boundaries on the public reference portraits.
    // A sealed silhouette surrounding one undivided white face would otherwise satisfy a pixel-count test.
    private fun checkPortraitFills(name: String, regions: IntArray, width: Int) {
        val probes = when (name) {
            "astronaut" -> listOf(
                "fringe" to (612 to 153), "side of hair" to (756 to 233),
                "cheek" to (605 to 403), "suit" to (420 to 944),
            )
            "grace-hopper" -> listOf(
                "left lens" to (514 to 541), "right lens" to (729 to 531),
                "cheek" to (680 to 607), "cap" to (617 to 257), "jacket" to (416 to 1116),
            )
            "ginsburg" -> listOf(
                "left lens" to (614 to 353), "right lens" to (744 to 352),
                "forehead" to (680 to 260), "robe" to (475 to 808), "hands" to (410 to 1232),
            )
            else -> return
        }
        val distinct = HashSet<Int>()
        for ((feature, point) in probes) {
            val (x, y) = point
            val region = regions[y * width + x]
            assertTrue("$name $feature is not independently fillable", region > 1 && distinct.add(region))
        }
    }
    @Test fun emptyPhotoProducesTheNoPersonMessage() {
        val photo = File.createTempFile("empty-test", ".jpg", context.cacheDir)
        try {
            val empty = Bitmap.createBitmap(96, 128, Bitmap.Config.ARGB_8888)
            try {
                empty.eraseColor(Color.WHITE)
                photo.outputStream().use { check(empty.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
            } finally { empty.recycle() }
            val failure = assertThrows(ConversionException::class.java) {
                runBlocking { createCartoonConverter(context).convert(photo).recycle() }
            }
            assertEquals(ConversionProblem.NO_PERSON, failure.problem)
        } finally { photo.delete() }
    }

    @Test fun cameraAndTwoDifferentOfflinePaintings() {
        assertEquals(PackageManager.PERMISSION_DENIED, context.checkSelfPermission(Manifest.permission.INTERNET))
        assertSocketBlocked()
        // A pre-existing user's unfinished painting must never be replaced by a test session.
        check(!context.getSharedPreferences("active_painting", Context.MODE_PRIVATE).contains("camera_photo"))
        val prefs = context.getSharedPreferences("photo_consent", Context.MODE_PRIVATE)
        val wasAccepted = prefs.getBoolean("device.v1", false)
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.CAMERA)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                if (!wasAccepted) {
                    waitFor(text(R.string.consent_device))
                    waitFor(text(R.string.consent_accept)).click()
                }
                waitFor(text(R.string.about_models)).click()
                waitFor(By.pkg(context.packageName).text("AnimeGANv3")).click()
                waitFor(By.pkg(context.packageName).textContains("non-commercial"))
                waitFor(text(R.string.close_panel)).click()
                if (android.os.Build.VERSION.SDK_INT >= 33) {
                    waitFor(description(R.string.take_photo))
                    waitFor(text(R.string.pick_from_gallery)).click()
                    waitForPickerTab(Pattern.compile("(?iu)Albümler|Albums|Koleksiyonlar|Collections"))
                    device.pressBack()
                }
                waitFor(description(R.string.take_photo)).click()
                waitFor(text(R.string.retake))
                val shot = currentPhoto(scenario)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(shot.path, bounds)
                assertEquals(1536, maxOf(bounds.outWidth, bounds.outHeight))
                waitFor(text(R.string.retake)).click()
                waitFor(description(R.string.take_photo))
                assertFalse(shot.exists())
                val first = portrait(scenario, "astronaut", save = true)
                val second = portrait(scenario, "grace-hopper", save = false)
                assertTrue(first.indices.count { first[it] != second[it] } > 20_000)
            }
        } finally {
            if (!wasAccepted) prefs.edit().remove("device.v1").commit()
        }
    }

    private fun assertSocketBlocked() {
        try {
            // The OS must deny the target UID before any network traffic can be sent.
            val fd = Os.socket(OsConstants.AF_INET, OsConstants.SOCK_DGRAM, 0)
            try { Os.connect(fd, InetAddress.getByAddress(byteArrayOf(192.toByte(), 0, 2, 1)), 9) }
            finally { Os.close(fd) }
            fail("The offline application unexpectedly has socket access")
        } catch (error: ErrnoException) {
            assertTrue("Unexpected errno " + error.errno, error.errno in listOf(OsConstants.EACCES, OsConstants.EPERM))
        }
    }

    private fun currentPhoto(scenario: ActivityScenario<MainActivity>): File {
        lateinit var result: File
        scenario.onActivity { result = checkNotNull(ViewModelProvider(it)[BookViewModel::class.java].camera.value.photo) }
        return result
    }

    @Test @SdkSuppress(minSdkVersion = 33)
    fun systemGallerySelectionCanBeCancelledReselectedAndPaintedOffline() {
        assertEquals(PackageManager.PERMISSION_DENIED, context.checkSelfPermission(Manifest.permission.INTERNET))
        assertEquals(PackageManager.PERMISSION_DENIED, context.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES))
        assertSocketBlocked()
        check(!context.getSharedPreferences("active_painting", Context.MODE_PRIVATE).contains("camera_photo"))
        val consent = context.getSharedPreferences("photo_consent", Context.MODE_PRIVATE)
        val cameraPrefs = context.getSharedPreferences("permissions", Context.MODE_PRIVATE)
        val accepted = consent.getBoolean("device.v1", false)
        val asked = cameraPrefs.contains("camera_requested")
        val wasRequested = cameraPrefs.getBoolean("camera_requested", false)
        val cameraPermission = context.checkSelfPermission(Manifest.permission.CAMERA)
        // Exercise the actual denied-camera screen on a device with no camera grant.
        if (!wasRequested && cameraPermission == PackageManager.PERMISSION_DENIED)
            cameraPrefs.edit().putBoolean("camera_requested", true).commit()
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "BoyamaTest-" + UUID.randomUUID() + ".jpg")
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/")
            put(MediaStore.Images.Media.DATE_TAKEN, fixtureDate.toInstant().toEpochMilli())
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val original = rotatedGalleryPortrait()
        val uri = checkNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
        try {
            checkNotNull(resolver.openOutputStream(uri)).use { it.write(original) }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            assertEquals(1, resolver.update(uri, values, null, null))
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                if (!accepted) waitFor(text(R.string.consent_accept)).click()
                if (cameraPermission == PackageManager.PERMISSION_DENIED) waitFor(text(R.string.open_settings))
                waitFor(text(R.string.pick_from_gallery)).click()
                val albums = Pattern.compile("(?iu)Albümler|Albums|Koleksiyonlar|Collections")
                waitForPickerTab(albums)
                device.pressBack()
                waitFor(text(R.string.pick_from_gallery)).click()
                selectTestPortrait(albums)
                waitFor(description(R.string.picked_photo_preview))
                val selected = currentPhoto(scenario)
                verifyGalleryOrientation(selected)
                waitFor(text(R.string.pick_another_photo)).click()
                waitForPickerTab(albums)
                device.pressBack()
                waitFor(description(R.string.picked_photo_preview))
                assertEquals(selected, currentPhoto(scenario))
                scenario.recreate()
                waitFor(text(R.string.pick_another_photo))
                assertEquals(selected, currentPhoto(scenario))
                waitFor(text(R.string.pick_another_photo)).click()
                selectTestPortrait(albums)
                val limit = SystemClock.elapsedRealtime() + 10_000
                while (selected.exists() && SystemClock.elapsedRealtime() < limit) SystemClock.sleep(100)
                assertFalse("Reselecting must release the first private copy", selected.exists())
                assertNotEquals(selected, currentPhoto(scenario))
                paintSelectedPhoto(scenario, "gallery", save = true)
                assertArrayEquals(original, resolver.openInputStream(uri)!!.use { it.readBytes() })
                assertEquals(cameraPermission, context.checkSelfPermission(Manifest.permission.CAMERA))
            }
        } finally {
            resolver.delete(uri, null, null)
            if (!accepted) consent.edit().remove("device.v1").commit()
            if (!asked) cameraPrefs.edit().remove("camera_requested").commit()
            else if (!wasRequested) cameraPrefs.edit().putBoolean("camera_requested", false).commit()
        }
    }

    private fun waitForPickerTab(names: Pattern): UiObject2 {
        val deadline = SystemClock.elapsedRealtime() + 12_000
        while (SystemClock.elapsedRealtime() < deadline) {
            val tab = device.findObject(By.text(names)) ?: device.findObject(By.desc(names))
            if (tab != null && tab.applicationPackage != context.packageName) return tab
            SystemClock.sleep(130)
        }
        error("System photo picker albums tab missing")
    }

    private fun selectTestPortrait(tabNames: Pattern) {
        val pickerPackage = waitForPickerTab(tabNames).applicationPackage
        // The system announces capture date and time for every thumbnail. Select only our future-dated fixture.
        val stamp = Pattern.compile("(?isu)(?=.*2031)(?=.*12[:.]23)(?=.*(?:fotoğraf|photo|resim|image)).*")
        val media = By.pkg(pickerPackage).desc(stamp)
        val item = waitFor(media, 15_000)
        assertEquals(1, device.findObjects(media).size)
        item.click()
        // Some system picker versions return immediately. Samsung's picker has an explicit Done action.
        val done = By.pkg(pickerPackage).text(Pattern.compile("(?iu)(Bitti|Tamam|Seç|Ekle|Done|Select|Add)(?:\\s*\\(\\d+\\))?"))
        device.wait(Until.findObject(done), 2_000)?.click()
    }

    private fun rotatedGalleryPortrait(): ByteArray {
        val file = File.createTempFile("gallery-exif", ".jpg", context.cacheDir)
        try {
            val portrait = instrumentation.context.assets.open("grace-hopper.jpg").use(BitmapFactory::decodeStream)
            try {
                val scale = 1440f / portrait.height
                val rotate = Matrix().apply { postScale(scale, scale); postRotate(-90f) }
                val sideways = Bitmap.createBitmap(portrait, 0, 0, portrait.width, portrait.height, rotate, true)
                try {
                    file.outputStream().use { check(sideways.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
                } finally { sideways.recycle() }
            } finally { portrait.recycle() }
            ExifInterface(file).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
                setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2031:05:19 12:23:37")
                setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL, fixtureDate.offset.id.replace("Z", "+00:00"))
                saveAttributes()
            }
            return file.readBytes()
        } finally { file.delete() }
    }

    private fun verifyGalleryOrientation(file: File) {
        val expected = instrumentation.context.assets.open("grace-hopper.jpg").use(BitmapFactory::decodeStream)
        val picked = BitmapFactory.decodeFile(file.path)
        try {
            assertEquals(1440, picked.height)
            assertTrue(kotlin.math.abs(picked.width - 1440f * expected.width / expected.height) <= 1)
            var delta = 0
            for (y in 1..7) for (x in 1..7) {
                val a = expected.getPixel(expected.width * x / 8, expected.height * y / 8)
                val b = picked.getPixel(picked.width * x / 8, picked.height * y / 8)
                for (shift in listOf(0, 8, 16)) delta += kotlin.math.abs(((a shr shift) and 255) - ((b shr shift) and 255))
            }
            assertTrue("Portrait colors and orientation must match the fixture", delta < 49 * 3 * 14)
        } finally { picked.recycle(); expected.recycle() }
    }

    private fun portrait(scenario: ActivityScenario<MainActivity>, name: String, save: Boolean): IntArray {
        // Supply a repeatable portrait at the shutter callback. Everything after capture runs in the installed app.
        scenario.onActivity {
            ViewModelProvider(it)[BookViewModel::class.java].capture { raw ->
                instrumentation.context.assets.open("$name.jpg").use { input -> raw.outputStream().use(input::copyTo) }
            }
        }
        return paintSelectedPhoto(scenario, name, save)
    }

    private fun paintSelectedPhoto(scenario: ActivityScenario<MainActivity>, name: String, save: Boolean): IntArray {
        waitFor(text(R.string.convert_photo)).click()
        val start = SystemClock.elapsedRealtime()
        waitFor(text(R.string.open_coloring), 65_000)
        val elapsed = SystemClock.elapsedRealtime() - start
        val photo = currentPhoto(scenario)
        val page = coloringPageFile(photo)
        val stages = stagesDirectory(photo)
        val inspect = name == "astronaut"
        val detail = if (inspect) DrawingDetail.HIGH else DrawingDetail.MEDIUM
        if (inspect) {
            waitFor(description(R.string.line_art))
            device.waitForIdle()
            val slider = waitFor(description(R.string.drawing_detail)).visibleBounds
            fun detailTitle(id: Int) = By.pkg(context.packageName).text(
                context.getString(R.string.current_drawing_detail, context.getString(id)))
            device.swipe(slider.centerX(), slider.centerY(), slider.left + slider.width()/8, slider.centerY(), 20)
            device.waitForIdle()
            waitFor(detailTitle(R.string.detail_low))
            waitFor(text(R.string.detail_high)).click()
            device.waitForIdle()
            waitFor(detailTitle(R.string.detail_high))
            waitFor(text(R.string.comparison_ready)).longClick()
            waitFor(text(R.string.drawing_stages))
            waitFor(text(R.string.stage_mask))
            waitFor(text(R.string.close_panel)).click()
        }
        val selected = detail.page(stages)
        val bitmap = checkNotNull(BitmapFactory.decodeFile(selected.path))
        val w = bitmap.width
        val h = bitmap.height
        val pixels = try {
            assertEquals(1152, w)
            assertEquals(1536, h)
            IntArray(w * h).also { bitmap.getPixels(it, 0, w, 0, 0, w, h) }
        } finally { bitmap.recycle() }
        val black = BitSet(pixels.size)
        for (i in pixels.indices) {
            val gray = Color.red(pixels[i])
            assertEquals(gray, Color.green(pixels[i]))
            assertEquals(gray, Color.blue(pixels[i]))
            if (gray <= 111) black.set(i)
        }
        assertTrue(black.cardinality() in 5_000..300_000)
        for (x in 0 until w) {
            assertFalse(black[x])
            assertFalse(black[(h - 1) * w + x])
        }
        val exterior = IntArray(pixels.size)
        assertTrue(scanlineFill(exterior, black, w, h, 0, 0, 1))
        val inside = pixels.indices.filter { i ->
            i % 8 == 0 && i / w % 8 == 0 && !black[i] && exterior[i] == 0
        }
        assertTrue("The subject must have enclosed, fillable regions", inside.size > 200)
        val point = inside.first { i ->
            val x = i % w
            val y = i / w
            x in 6 until w - 6 && y in 6 until h - 6 &&
                (-5..5).all { dy -> black.nextSetBit((y + dy) * w + x - 5).let { it == -1 || it > (y + dy) * w + x + 5 } }
        }
        val status = Bundle().apply {
            putString("portrait", name)
            putLong("conversionMs", elapsed)
            putInt("blackPixels", black.cardinality())
            if (InstrumentationRegistry.getArguments().getString("proof") == "true")
                putString("page", Base64.encodeToString(page.readBytes(), Base64.NO_WRAP))
        }
        instrumentation.sendStatus(2, status)

        waitFor(text(R.string.open_coloring)).click()
        val bounds = waitFor(description(R.string.paint_area)).visibleBounds
        assertArrayEquals(selected.readBytes(), page.readBytes())
        if (inspect) {
            waitFor(description(R.string.drawing_example)).click()
            waitFor(text(R.string.drawing_example))
            waitFor(text(R.string.close_panel)).click()
        }
        waitFor(text(R.string.done))
        val scale = minOf(bounds.width().toFloat() / w, bounds.height().toFloat() / h)
        device.click((bounds.exactCenterX() + (point % w - w / 2) * scale).roundToInt(),
            (bounds.exactCenterY() + (point / w - h / 2) * scale).roundToInt())
        waitFor(description(R.string.undo))
        waitFor(text(R.string.done)).click()
        waitFor(description(R.string.finished_art))
        val preview = File(paintingDirectory(photo), "preview.png")
        val data = preview.readBytes()
        val painted = checkNotNull(BitmapFactory.decodeByteArray(data, 0, data.size))
        try {
            val colors = IntArray(w * h)
            painted.getPixels(colors, 0, w, 0, 0, w, h)
            assertTrue(colors.indices.any { !black[it] && colors[it] != Color.WHITE })
            assertTrue(colors.indices.all { pixels[it] != Color.BLACK || colors[it] == Color.BLACK })
        } finally { painted.recycle() }
        waitFor(text(if (save) R.string.save_to_gallery else R.string.skip_save)).click()
        waitFor(text(R.string.pick_from_gallery))
        assertFalse(photo.exists() || page.exists() || paintingDirectory(photo).exists())
        assertFalse(stages.exists())
        if (save) verifyGalleryCopyAndRemoveFixture(photo, data)
        return pixels
    }

    private fun verifyGalleryCopyAndRemoveFixture(photo: File, expected: ByteArray) {
        val images = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val resolver = context.contentResolver
        val name = "Boyama-" + photo.nameWithoutExtension + ".png"
        val id = resolver.query(images, arrayOf("_id", "relative_path"), "_display_name = ?", arrayOf(name), null)!!.use {
            assertTrue(it.moveToFirst())
            assertEquals("Pictures/BoyamaKitabim/", it.getString(1))
            it.getLong(0)
        }
        val uri = ContentUris.withAppendedId(images, id)
        try { assertArrayEquals(expected, resolver.openInputStream(uri)!!.use { it.readBytes() }) }
        finally { resolver.delete(uri, null, null) }
    }
}
