package com.boyamakitabim.app.conversion

import ai.onnxruntime.OrtException
import android.app.ActivityManager
import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.opencv.android.OpenCVLoader
import org.opencv.core.Core
import org.opencv.core.CvException
import org.opencv.core.Size
import org.opencv.objdetect.FaceDetectorYN

internal fun createCartoonConverter(context: Context): CartoonConverter =
    PhoneConverter.get(context)

private class PhoneConverter(private val app: Application) :
    ComparableCartoonConverter, ComponentCallbacks2 {
    private val inference = Mutex()
    @Volatile private var engine: PhoneDrawingEngine? = null

    init {
        app.registerComponentCallbacks(this)
    }

    override suspend fun prepareVersion(photo: File, directory: File, version: PortraitVersion) =
        inference.withLock {
            val job = currentCoroutineContext()
            withContext(Dispatchers.Default) {
                if (!photo.isFile) throw ConversionException(ConversionProblem.MISSING_PHOTO)
                try {
                    val model = engine ?: loadModels().also { engine = it }
                    job.ensureActive()
                    model.drawVector(photo, directory, version, job::ensureActive)
                } catch (error: CvException) {
                    throw ConversionException(ConversionProblem.DEVICE, error)
                } catch (error: OrtException) {
                    throw ConversionException(ConversionProblem.DEVICE, error)
                } catch (error: IllegalStateException) {
                    throw ConversionException(ConversionProblem.DEVICE, error)
                } catch (error: UnsatisfiedLinkError) {
                    throw ConversionException(ConversionProblem.DEVICE, error)
                }
            }
        }

    private fun loadModels(): PhoneDrawingEngine {
        if (!OpenCVLoader.initLocal()) throw ConversionException(ConversionProblem.DEVICE)
        val logical = Runtime.getRuntime().availableProcessors()
        // Android can restrict the process to a smaller CPU set than the device-wide count.
        val available =
            runCatching {
                    File("/proc/thread-self/status").useLines { lines ->
                        lines
                            .first { it.startsWith("Cpus_allowed_list:") }
                            .substringAfter(':')
                            .trim()
                            .split(',')
                            .sumOf { range ->
                                range.substringAfter('-').toInt() -
                                    range.substringBefore('-').toInt() + 1
                            }
                    }
                }
                .getOrDefault(logical)
                .coerceIn(1, logical)
        Core.setNumThreads(available.coerceAtMost(4))
        val manager = app.getSystemService(ActivityManager::class.java)
        val memory = ActivityManager.MemoryInfo().also { manager.getMemoryInfo(it) }
        val lowMemory = manager.isLowRamDevice || memory.totalMem < 7_000_000_000L || available <= 4
        val faces =
            FaceDetectorYN.create(
                modelFile("face", "8f2383e4", 232589),
                "",
                Size(576.0, 768.0),
                .64f,
            )
        val size =
            when {
                available <= 2 -> Size(216.0, 288.0)
                lowMemory -> Size(264.0, 352.0)
                else -> Size(336.0, 448.0)
            }
        val color =
            ColorModel(
                modelFile("cartoon", "ad950eab", 6971598),
                if (available <= 2) 256 else if (lowMemory) 320 else 448,
            )
        try {
            return PhoneDrawingEngine(
                app.assets,
                color,
                ContourModel(modelFile("contour", "ad2afcd1", 17185981), size),
                faces,
                useCloseUpModel = available > 2,
            )
        } catch (failure: Throwable) {
            color.close()
            throw failure
        }
    }

    // Streaming the bundled weights to codeCache avoids a second, full-sized Java heap copy.
    private fun modelFile(name: String, revision: String, size: Long): String {
        val directory = File(app.codeCacheDir, "drawing-models")
        if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory)
            throw IOException("Model cache")
        val target = File(directory, "$name-$revision.onnx")
        if (target.length() != size) {
            val temp = File.createTempFile(name, ".part", directory)
            try {
                app.assets.open("models/$name.onnx").use { source ->
                    temp.outputStream().use { source.copyTo(it) }
                }
                if (temp.length() != size) throw IOException("Incomplete model")
                Files.move(
                    temp.toPath(),
                    target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
            } finally {
                temp.delete()
            }
        }
        return target.absolutePath
    }

    @Deprecated("Android memory callback")
    override fun onTrimMemory(level: Int) {
        if (
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
        )
            releaseIdle()
    }

    @Deprecated("Android memory callback") override fun onLowMemory() = releaseIdle()

    private fun releaseIdle() {
        if (inference.tryLock()) {
            try {
                engine?.close()
                engine = null
            } finally {
                inference.unlock()
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) = Unit

    companion object {
        private var instance: PhoneConverter? = null

        @Synchronized
        fun get(context: Context): PhoneConverter =
            instance
                ?: PhoneConverter(context.applicationContext as Application).also { instance = it }
    }
}
