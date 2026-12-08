package com.boyamakitabim.app.conversion

import android.content.Context
import android.graphics.RectF
import com.boyamakitabim.app.camera.GuideDetector
import com.boyamakitabim.app.camera.PlatformGuideDetector
import org.opencv.android.OpenCVLoader
import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import org.opencv.objdetect.FaceDetectorYN

internal fun cameraGuideFaces(context: Context): GuideDetector {
    if (!OpenCVLoader.initLocal()) return PlatformGuideDetector()
    val bytes = context.assets.open("models/face.onnx").use { it.readBytes() }
    val model = MatOfByte(*bytes)
    val config = MatOfByte()
    val detector =
        try {
            FaceDetectorYN.create("onnx", model, config, Size(384.0, 384.0), .64f)
        } finally {
            model.release()
            config.release()
        }
    return object : GuideDetector {
        override fun locate(gray: ByteArray, w: Int, h: Int): RectF? =
            NativeImages().use { m ->
                val small = m.keep(Mat(h, w, CvType.CV_8U)).apply { put(0, 0, gray) }
                val padded = m.mat()
                Core.copyMakeBorder(
                    small,
                    padded,
                    0,
                    (32 - h % 32) % 32,
                    0,
                    (32 - w % 32) % 32,
                    Core.BORDER_REPLICATE,
                )
                val rgb = m.mat()
                Imgproc.cvtColor(padded, rgb, Imgproc.COLOR_GRAY2BGR)
                detector.setInputSize(rgb.size())
                val out = m.mat()
                detector.detect(rgb, out)
                var largest = 0f
                var found: RectF? = null
                val row = FloatArray(15)
                for (i in 0 until out.rows()) {
                    out.get(i, 0, row)
                    if (row[2] * row[3] > largest) {
                        largest = row[2] * row[3]
                        found =
                            RectF(
                                row[0] / w,
                                row[1] / h,
                                (row[0] + row[2]) / w,
                                (row[1] + row[3]) / h,
                            )
                    }
                }
                found
            }
    }
}
