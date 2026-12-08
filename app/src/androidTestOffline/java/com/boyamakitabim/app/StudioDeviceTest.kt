package com.boyamakitabim.app

import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.boyamakitabim.app.conversion.*
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StudioDeviceTest {
    @Test
    fun personWithHiddenFaceStillProducesAColoringPage() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val app = inst.targetContext
        val dir = Files.createTempDirectory(app.cacheDir.toPath(), "hidden-face").toFile()
        try {
            val original =
                inst.context.assets.open("grace-hopper.jpg").use(BitmapFactory::decodeStream)
            val torso =
                android.graphics.Bitmap.createBitmap(
                    original,
                    0,
                    original.height * 3 / 5,
                    original.width,
                    original.height - original.height * 3 / 5,
                )
            val input = File(dir, "torso.jpg")
            try {
                input.outputStream().use {
                    assertTrue(torso.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it))
                }
            } finally {
                torso.recycle()
                original.recycle()
            }
            runBlocking {
                (createCartoonConverter(app) as StagedCartoonConverter).prepare(input, dir)
            }
            assertTrue(File(dir, "no-face").isFile)
            assertTrue(DrawingDetail.MEDIUM.page(dir).length() > 1000)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun budgetOnTwoCores() {
        org.junit.Assume.assumeTrue(
            InstrumentationRegistry.getArguments().getString("twoCores") == "true"
        )
        val inst = InstrumentationRegistry.getInstrumentation()
        val app = inst.targetContext
        val allowed =
            File("/proc/self/status").useLines { lines ->
                lines
                    .first { it.startsWith("Cpus_allowed_list:") }
                    .substringAfter(':')
                    .trim()
                    .split(',')
                    .flatMap { range ->
                        (range.substringBefore('-').toInt()..range.substringAfter('-').toInt())
                            .toList()
                    }
            }
        org.junit.Assume.assumeTrue(allowed.size >= 2)
        val mask = allowed.take(2).fold(0L) { bits, core -> bits or (1L shl core) }.toString(16)
        // Enumerate our task IDs from inside the process; Android may hide /proc/<pid>/task
        // from a spawned command. Each new inference worker inherits the parent's CPU mask.
        val tids = File("/proc/self/task").list().orEmpty().mapNotNull(String::toIntOrNull)
        for (tid in tids) {
            val task = File("/proc/self/task/$tid")
            if (!task.isDirectory) continue
            val proc = ProcessBuilder("/system/bin/taskset", "-p", mask, tid.toString()).redirectErrorStream(true).start()
            val message = proc.inputStream.bufferedReader().use { it.readText() }
            val code = proc.waitFor()
            if (task.isDirectory) assertEquals(message, 0, code)
        }
        val actual = File("/proc/thread-self/status").readLines().first { it.startsWith("Cpus_allowed_list:") }
        check(actual.substringAfter(':').trim() == allowed.take(2).joinToString(",") ||
            actual.substringAfter(':').trim() == "${allowed[0]}-${allowed[1]}")
        val dir = Files.createTempDirectory(app.cacheDir.toPath(), "limited-").toFile()
        try {
            val source = File(dir, "photo.jpg")
            inst.context.assets.open("grace-hopper.jpg").use { s ->
                source.outputStream().use { s.copyTo(it) }
            }
            val start = SystemClock.elapsedRealtime()
            runBlocking {
                (createCartoonConverter(app) as StagedCartoonConverter).prepare(source, dir)
            }
            val ms = SystemClock.elapsedRealtime() - start
            inst.sendStatus(
                2,
                Bundle().apply {
                    putLong("twoCoreMs", ms)
                    putString("affinity", mask)
                },
            )
            assertTrue("Two-core conversion took $ms ms", ms < 10_000)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun allStagesAndDetailLevelsAreProducedOffline() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val app = inst.targetContext
        val engine = createCartoonConverter(app) as StagedCartoonConverter
        for (name in listOf("grace-hopper", "astronaut", "ginsburg", "hadfield", "jemison")) {
            val dir = Files.createTempDirectory(app.cacheDir.toPath(), "studio-test").toFile()
            try {
                val photo = File(dir, "photo.jpg")
                inst.context.assets.open("$name.jpg").use { src ->
                    photo.outputStream().use { src.copyTo(it) }
                }
                val start = SystemClock.elapsedRealtime()
                runBlocking { engine.prepare(photo, dir) }
                val elapsed = SystemClock.elapsedRealtime() - start
                for (level in DrawingDetail.entries) for (stage in DrawingStage.entries) {
                    assertTrue("$name $level $stage", stage.file(dir, level).length() > 0)
                }
                assertFalse(
                    DrawingDetail.LOW.page(dir)
                        .readBytes()
                        .contentEquals(DrawingDetail.HIGH.page(dir).readBytes())
                )
                val page = BitmapFactory.decodeFile(DrawingDetail.MEDIUM.page(dir).path)
                try {
                    assertEquals(1152, page.width)
                    assertEquals(1536, page.height)
                    assertEquals(Color.WHITE, page.getPixel(0, 0))
                    val pixels = IntArray(page.width * page.height)
                    page.getPixels(pixels, 0, page.width, 0, 0, page.width, page.height)
                    assertTrue(pixels.any { Color.red(it) in 1..254 })
                    assertTrue(
                        pixels.all {
                            Color.red(it) == Color.green(it) && Color.green(it) == Color.blue(it)
                        }
                    )
                } finally {
                    page.recycle()
                }
                if (InstrumentationRegistry.getArguments().getString("proof") == "true") {
                    val export = File(app.getExternalFilesDir(null), "studio-test/$name")
                    export.mkdirs()
                    dir.listFiles()!!
                        .filter { it.extension == "png" }
                        .forEach { it.copyTo(File(export, it.name), true) }
                }
                inst.sendStatus(
                    2,
                    Bundle().apply {
                        putString("portrait", name)
                        putLong("conversionMs", elapsed)
                    },
                )
            } finally {
                dir.deleteRecursively()
            }
        }
    }
}
