package com.boyamakitabim.app.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PointF
import android.graphics.RectF
import android.media.FaceDetector
import android.os.SystemClock
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.boyamakitabim.app.R
import com.boyamakitabim.app.conversion.cameraGuideFaces
import kotlin.math.*

internal enum class GuideHint(val label: Int, val symbol: String) {
    FIND(R.string.guide_find, "◎"),
    CLOSER(R.string.guide_closer, "＋"),
    CENTER(R.string.guide_center, "◎"),
    READY(R.string.guide_ready, "✓"),
}

internal fun framingHint(faces: List<RectF>): GuideHint =
    when (faces.size) {
        0 -> GuideHint.FIND
        1 -> singleFaceHint(faces[0])
        else ->
            if (faces.all { it.left >= 0f && it.top >= 0f && it.right <= 1f && it.bottom <= 1f })
                GuideHint.READY
            else GuideHint.FIND
    }

private fun singleFaceHint(face: RectF): GuideHint =
    when {
        face.height() < .24f -> GuideHint.CLOSER
        abs(face.centerX() - .50f) > .19f || abs(face.centerY() - .44f) > .18f -> GuideHint.CENTER
        else -> GuideHint.READY
    }

internal interface GuideDetector : AutoCloseable {
    fun locate(gray: ByteArray, w: Int, h: Int): List<RectF>

    override fun close() {}
}

/** Offline Android fallback used by the demo and legacy flavours. */
internal class PlatformGuideDetector : GuideDetector {
    override fun locate(gray: ByteArray, w: Int, h: Int): List<RectF> {
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565)
        try {
            val pixels =
                IntArray(gray.size) { i ->
                    val v = gray[i].toInt() and 255
                    android.graphics.Color.rgb(v, v, v)
                }
            bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
            val faces = arrayOfNulls<FaceDetector.Face>(4)
            FaceDetector(w, h, 4).findFaces(bitmap, faces)
            return faces.filterNotNull().map { face ->
                val pos = PointF()
                face.getMidPoint(pos)
                val d = face.eyesDistance()
                RectF(
                    (pos.x - 1.16f * d) / w,
                    (pos.y - 1.12f * d) / h,
                    (pos.x + 1.16f * d) / w,
                    (pos.y + 1.75f * d) / h,
                )
            }
        } finally {
            bitmap.recycle()
        }
    }
}

internal class GuideAnalyzer(
    private val context: Context,
    private val onHint: (GuideHint) -> Unit,
) : ImageAnalysis.Analyzer, AutoCloseable {
    private var detector: GuideDetector? = null
    private var last = 0L
    private var candidate = GuideHint.FIND
    private var steady = 0
    private var reported: GuideHint? = null

    override fun analyze(image: ImageProxy) {
        try {
            val now = SystemClock.elapsedRealtime()
            if (now - last < 280) return
            last = now
            val crop = image.cropRect
            val rotation = image.imageInfo.rotationDegrees
            val swapped = rotation == 90 || rotation == 270
            val ow = if (swapped) crop.height() else crop.width()
            val oh = if (swapped) crop.width() else crop.height()
            if (minOf(ow, oh) < 2) return
            val scale = minOf(1f, 384f / maxOf(ow, oh))
            val w = maxOf(2, (ow * scale).toInt() and -2)
            val h = maxOf(2, (oh * scale).toInt() and -2)
            val plane = image.planes[0]
            val buffer = plane.buffer.duplicate()
            val base = buffer.position()
            val gray =
                ByteArray(w * h) { i ->
                    val u = (i % w) * ow / w
                    val v = (i / w) * oh / h
                    val x =
                        crop.left +
                            when (rotation) {
                                90 -> v
                                180 -> crop.width() - 1 - u
                                270 -> crop.width() - 1 - v
                                else -> u
                            }
                    val y =
                        crop.top +
                            when (rotation) {
                                90 -> crop.height() - 1 - u
                                180 -> crop.height() - 1 - v
                                270 -> u
                                else -> v
                            }
                    buffer.get(base + y * plane.rowStride + x * plane.pixelStride)
                }
            val engine = detector ?: cameraGuideFaces(context).also { detector = it }
            val next = framingHint(engine.locate(gray, w, h))
            if (next == candidate) steady++
            else {
                candidate = next
                steady = 1
            }
            if (steady >= 2 && reported != next) {
                reported = next
                onHint(next)
            }
        } catch (_: RuntimeException) {
            if (reported != GuideHint.FIND) {
                reported = GuideHint.FIND
                onHint(GuideHint.FIND)
            }
        } finally {
            image.close()
        }
    }

    override fun close() {
        detector?.close()
        detector = null
    }
}
