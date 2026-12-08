package com.boyamakitabim.app.conversion

import kotlin.math.hypot
import org.opencv.core.*
import org.opencv.geometry.Geometry
import org.opencv.imgproc.Imgproc

internal const val PAGE_WIDTH = 576
internal const val PAGE_HEIGHT = 768
internal val PAPER = Size(PAGE_WIDTH.toDouble(), PAGE_HEIGHT.toDouble())
internal val WHITE = Scalar.all(255.0)

internal class NativeImages : AutoCloseable {
    private val owned = ArrayList<Mat>()

    fun <T : Mat> keep(image: T): T = image.also { owned.add(it) }

    fun mat() = keep(Mat())

    fun emptyPage() = keep(Mat.zeros(PAPER, CvType.CV_8UC1))

    fun kernel(size: Int) =
        keep(
            Imgproc.getStructuringElement(
                Imgproc.MORPH_ELLIPSE,
                Size(size.toDouble(), size.toDouble()),
            )
        )

    fun resized(source: Mat, size: Size, interpolation: Int): Mat =
        mat().also { Imgproc.resize(source, it, size, 0.0, 0.0, interpolation) }

    fun equalsLabel(map: Mat, label: Int): Mat =
        mat().also { Core.compare(map, Scalar.all(label.toDouble()), it, Core.CMP_EQ) }

    override fun close() {
        for (index in owned.indices.reversed()) owned[index].release()
    }
}

// Corner cutting preserves the silhouette and removes little zigzags left by pixel classification.
internal fun fillShapes(target: Mat, mask: Mat, label: Int, minArea: Double, tolerance: Double) {
    NativeImages().use { temp ->
        val contours = ArrayList<MatOfPoint>()
        try {
            Imgproc.findContours(
                mask,
                contours,
                temp.mat(),
                Imgproc.RETR_EXTERNAL,
                Imgproc.CHAIN_APPROX_SIMPLE,
            )
            for (contour in contours) {
                if (Geometry.contourArea(contour) < minArea) continue
                NativeImages().use outline@{ path ->
                    val reduced = path.keep(MatOfPoint2f())
                    Geometry.approxPolyDP(
                        path.keep(MatOfPoint2f(*contour.toArray())),
                        reduced,
                        tolerance,
                        true,
                    )
                    var pts = reduced.toArray()
                    if (pts.size < 3) return@outline
                    repeat(2) {
                        val prev = pts
                        pts =
                            Array(2 * prev.size) { i ->
                                val a = prev[i / 2]
                                val b = prev[(i / 2 + 1) % prev.size]
                                val f = if (i % 2 == 0) .19 else .81
                                Point(a.x + f * (b.x - a.x), a.y + f * (b.y - a.y))
                            }
                    }
                    val shape = path.keep(MatOfPoint(*pts))
                    Imgproc.drawContours(
                        target,
                        listOf(shape),
                        0,
                        Scalar.all(label.toDouble()),
                        Imgproc.FILLED,
                    )
                }
            }
        } finally {
            contours.forEach(Mat::release)
        }
    }
}

// Interpolating splines pass through the measured outline, including the corners of the smile.
internal fun faceSpline(vertices: List<Point>, closed: Boolean): MatOfPoint {
    val n = vertices.size
    fun get(i: Int) = vertices[if (closed) (i + n) % n else i.coerceIn(0, n - 1)]
    val path = ArrayList<Point>()
    val segments = if (closed) n else n - 1
    for (i in 0 until segments) {
        val a = get(i - 1)
        val b = get(i)
        val c = get(i + 1)
        val d = get(i + 2)
        val steps = (hypot(c.x - b.x, c.y - b.y) / 2).toInt().coerceIn(4, 32)
        for (j in 0 until steps) {
            val t = j.toDouble() / steps
            fun coord(a: Double, b: Double, c: Double, d: Double) =
                .5 *
                    (2 * b +
                        (-a + c) * t +
                        (2 * a - 5 * b + 4 * c - d) * t * t +
                        (-a + 3 * b - 3 * c + d) * t * t * t)
            path.add(Point(coord(a.x, b.x, c.x, d.x), coord(a.y, b.y, c.y, d.y)))
        }
    }
    if (!closed) path.add(vertices.last())
    return MatOfPoint(*path.toTypedArray())
}
