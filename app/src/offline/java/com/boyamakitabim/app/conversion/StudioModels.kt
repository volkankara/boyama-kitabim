package com.boyamakitabim.app.conversion

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.res.AssetManager
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.ConcurrentHashMap
import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.gpu.CompatibilityList
import org.tensorflow.lite.gpu.GpuDelegate

/** A delegate and interpreter are always created, invoked and closed on the same worker thread. */
internal object LocalLiteModel {
    private val cpuOnly = ConcurrentHashMap.newKeySet<String>()
    private val gpuAvailable by lazy {
        try {
            CompatibilityList().use { it.isDelegateSupportedOnThisDevice }
        } catch (_: LinkageError) {
            false
        } catch (_: RuntimeException) {
            false
        }
    }

    fun run(name: String, weights: MappedByteBuffer, invoke: (Interpreter) -> Unit) {
        if (gpuAvailable && name !in cpuOnly) {
            try {
                GpuDelegate().use { delegate ->
                    Interpreter(weights, Interpreter.Options().addDelegate(delegate)).use(invoke)
                }
                return
            } catch (_: RuntimeException) {
                cpuOnly.add(name)
            } catch (_: LinkageError) {
                cpuOnly.add(name)
            }
        }
        Interpreter(weights, Interpreter.Options().setNumThreads(4).setUseXNNPACK(true)).use(invoke)
    }
}

internal fun AssetManager.modelWeights(name: String): MappedByteBuffer =
    openFd("models/$name.tflite").use { fd ->
        fd.createInputStream().channel.use {
            it.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
        }
    }

internal class ColorModel(path: String, private val side: Int) : AutoCloseable {
    private val environment = OrtEnvironment.getEnvironment().also { it.setTelemetry(false) }
    private val session = localSession(environment, path)

    fun render(paper: Mat, mask: Mat, images: NativeImages): Mat =
        with(images) {
            val target = Rect(side / 8, 0, side * 3 / 4, side)
            val square = keep(Mat(side, side, CvType.CV_8UC3, WHITE))
            resized(paper, target.size(), Imgproc.INTER_AREA).copyTo(keep(square.submat(target)))
            Imgproc.cvtColor(square, square, Imgproc.COLOR_BGR2RGB)
            val bytes = ByteArray(side * side * 3)
            square.get(0, 0, bytes)
            val buffer =
                ByteBuffer.allocateDirect(bytes.size * 4)
                    .order(ByteOrder.nativeOrder())
                    .asFloatBuffer()
            for (b in bytes) buffer.put((b.toInt() and 255) / 127.5f - 1f)
            buffer.rewind()
            OnnxTensor.createTensor(
                    environment,
                    buffer,
                    longArrayOf(1, side.toLong(), side.toLong(), 3),
                )
                .use { tensor ->
                    session.run(mapOf(session.inputNames.first() to tensor)).use { result ->
                        val output = (result[0] as OnnxTensor).floatBuffer
                        for (i in bytes.indices) bytes[i] =
                            ((output.get() + 1f) * 127.5f + .5f).toInt().coerceIn(0, 255).toByte()
                    }
                }
            square.put(0, 0, bytes)
            Imgproc.cvtColor(square, square, Imgproc.COLOR_RGB2BGR)
            val color = resized(keep(square.submat(target)), PAPER, Imgproc.INTER_CUBIC)
            val smooth = mat()
            Imgproc.bilateralFilter(color, smooth, 7, 32.0, 6.0)
            // Retain the subject's pigmentation and clothing contrast through the style transfer.
            val broadColor = mat()
            Imgproc.bilateralFilter(paper, broadColor, 11, 64.0, 8.0)
            Imgproc.bilateralFilter(broadColor, color, 9, 50.0, 7.0)
            Core.addWeighted(smooth, .64, color, .36, 0.0, smooth)
            smooth.setTo(WHITE, mat().also { Core.bitwise_not(mask, it) })
            smooth
        }

    override fun close() = session.close()
}

private fun localSession(environment: OrtEnvironment, path: String) =
    OrtSession.SessionOptions().use {
        it.setIntraOpNumThreads(4)
        it.setInterOpNumThreads(1)
        environment.createSession(path, it)
    }

/** Official contour-style weights, NCHW RGB in [0,1], white output means paper. */
internal class ContourModel(path: String, private val size: Size) : AutoCloseable {
    private val environment = OrtEnvironment.getEnvironment().also { it.setTelemetry(false) }
    private val session = localSession(environment, path)

    fun light(cartoon: Mat, images: NativeImages): Mat =
        with(images) {
            val w = size.width.toInt()
            val h = size.height.toInt()
            val count = w * h
            val small = resized(cartoon, size, Imgproc.INTER_AREA)
            val samples = ByteArray(count * 3)
            small.get(0, 0, samples)
            val input =
                ByteBuffer.allocateDirect(count * 12).order(ByteOrder.nativeOrder()).asFloatBuffer()
            for (c in 2 downTo 0) for (i in 0 until count) input.put(
                (samples[i * 3 + c].toInt() and 255) / 255f
            )
            input.rewind()
            val gray = keep(Mat(h, w, CvType.CV_32F))
            OnnxTensor.createTensor(environment, input, longArrayOf(1, 3, h.toLong(), w.toLong()))
                .use { tensor ->
                    session.run(mapOf(session.inputNames.first() to tensor)).use { result ->
                        val light = FloatArray(count)
                        (result[0] as OnnxTensor).floatBuffer.get(light)
                        gray.put(0, 0, light)
                    }
                }
            val scaled = mat()
            gray.convertTo(scaled, CvType.CV_8U, 255.0)
            resized(scaled, PAPER, Imgproc.INTER_CUBIC)
        }

    override fun close() = session.close()
}
