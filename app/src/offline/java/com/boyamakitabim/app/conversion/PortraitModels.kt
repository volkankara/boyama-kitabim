package com.boyamakitabim.app.conversion

import android.content.res.AssetManager
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.atan2
import kotlin.math.max
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.geometry.Geometry
import org.opencv.imgproc.Imgproc

/** Only model weights are mapped. Each inference owns and closes its native interpreter. */
internal class PortraitModels(private val assets: AssetManager) {
    private fun run(name: String, bgr: Mat, centered: Boolean, outputs: List<FloatArray>) {
        val input = ByteBuffer.allocateDirect(256 * 256 * 3 * 4).order(ByteOrder.nativeOrder())
        NativeImages().use { images ->
            val rgb = images.mat()
            Imgproc.cvtColor(
                images.resized(bgr, Size(256.0, 256.0), Imgproc.INTER_AREA),
                rgb,
                Imgproc.COLOR_BGR2RGB,
            )
            val bytes = ByteArray(256 * 256 * 3)
            rgb.get(0, 0, bytes)
            val offset = if (centered) 127.5f else 0f
            val scale = if (centered) 127.5f else 255f
            val values = input.asFloatBuffer()
            for (b in bytes) values.put(((b.toInt() and 255) - offset) / scale)
        }
        val buffers =
            outputs.map { ByteBuffer.allocateDirect(it.size * 4).order(ByteOrder.nativeOrder()) }
        LocalLiteModel.run(name, assets.modelWeights(name)) { interpreter ->
            input.rewind()
            buffers.forEach { it.clear() }
            interpreter.runForMultipleInputsOutputs(
                arrayOf(input),
                buffers.withIndex().associate { it.index to it.value },
            )
        }
        buffers.forEachIndexed { i, buffer ->
            buffer.rewind()
            buffer.asFloatBuffer().get(outputs[i])
        }
    }

    fun partScores(source: Mat): FloatArray =
        FloatArray(256 * 256 * 6).also { run("parts", source, true, listOf(it)) }

    // Interpolate all class scores before choosing a label so narrow spectacle rims survive.
    fun parts(
        scores: FloatArray,
        source: Mat,
        box: org.opencv.core.Rect,
        frame: org.opencv.core.Rect,
    ): ByteArray {
        val labels = ByteArray(PAGE_WIDTH * PAGE_HEIGHT)
        val xScale = box.width * 256.0 / (frame.width * source.cols())
        val yScale = box.height * 256.0 / (frame.height * source.rows())
        for (y in 0 until frame.height) {
            val sy = ((y + .5) * yScale + box.y * 256.0 / source.rows() - .5).coerceIn(0.0, 255.0)
            val y0 = sy.toInt()
            val y1 = minOf(y0 + 1, 255)
            val fy = (sy - y0).toFloat()
            for (x in 0 until frame.width) {
                val sx =
                    ((x + .5) * xScale + box.x * 256.0 / source.cols() - .5).coerceIn(0.0, 255.0)
                val x0 = sx.toInt()
                val x1 = minOf(x0 + 1, 255)
                val fx = (sx - x0).toFloat()
                val a = 6 * (256 * y0 + x0)
                val b = 6 * (256 * y0 + x1)
                val c = 6 * (256 * y1 + x0)
                val d = 6 * (256 * y1 + x1)
                var best = -Float.MAX_VALUE
                var label = 0
                for (k in 0..5) {
                    val top = scores[a + k] + fx * (scores[b + k] - scores[a + k])
                    val bottom = scores[c + k] + fx * (scores[d + k] - scores[c + k])
                    val value = top + fy * (bottom - top)
                    if (value > best) {
                        best = value
                        label = k
                    }
                }
                labels[(y + frame.y) * PAGE_WIDTH + x + frame.x] = label.toByte()
            }
        }
        return labels
    }

    fun landmarks(
        source: Mat,
        face: FloatArray,
        box: org.opencv.core.Rect,
        frame: org.opencv.core.Rect,
    ): List<Point>? =
        NativeImages().use { images ->
            val sx = frame.width.toDouble() / box.width
            val sy = frame.height.toDouble() / box.height
            fun sourceX(x: Float) = (x - frame.x) / sx + box.x
            fun sourceY(y: Float) = (y - frame.y) / sy + box.y
            val center = Point(sourceX(face[0] + face[2] * .5f), sourceY(face[1] + face[3] * .5f))
            val angle = atan2((face[7] - face[5]) / sy, (face[6] - face[4]) / sx)
            val size = max(face[2] * 1.55 / sx, face[3] * 1.35 / sy)
            val affine =
                images.keep(
                    Geometry.getRotationMatrix2D(center, Math.toDegrees(angle), 256.0 / size)
                )
            val m = DoubleArray(6)
            affine.get(0, 0, m)
            m[2] += 128 - center.x
            m[5] += 128 - center.y
            affine.put(0, 0, *m)
            val chip = images.mat()
            Imgproc.warpAffine(
                source,
                chip,
                affine,
                Size(256.0, 256.0),
                Imgproc.INTER_LINEAR,
                Core.BORDER_REPLICATE,
            )
            val xyz = FloatArray(478 * 3)
            val presence = FloatArray(1)
            run("landmarks", chip, false, listOf(xyz, presence, FloatArray(1)))
            if (presence[0] < 0.4f || xyz.any { !it.isFinite() }) return@use null
            val inv = images.mat()
            Geometry.invertAffineTransform(affine, inv)
            inv.get(0, 0, m)
            List(478) {
                val x = xyz[3 * it].toDouble()
                val y = xyz[3 * it + 1].toDouble()
                Point(
                    (m[0] * x + m[1] * y + m[2] - box.x) * sx + frame.x,
                    (m[3] * x + m[4] * y + m[5] - box.y) * sy + frame.y,
                )
            }
        }
}
