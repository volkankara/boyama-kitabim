package com.boyamakitabim.app.conversion

import kotlin.math.*
import org.opencv.core.*
import org.opencv.geometry.Geometry
import org.opencv.imgproc.Imgproc

internal data class PenCurve(val points: List<Point>, val closed: Boolean, val pair: Int = 0)

internal val BLACK = Scalar.all(0.0)

internal fun distance(a: Point, b: Point) = hypot(a.x - b.x, a.y - b.y)

internal fun mixPoint(a: Point, b: Point, t: Double) =
    Point(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)

/**
 * All knots and tolerances are in final page pixels. Keep fractional coordinates through
 * rasterization.
 */
internal object VectorPaths {
    fun simplify(points: List<Point>, closed: Boolean, epsilon: Double): List<Point> {
        if (points.size < 3) return points
        return NativeImages().use { m ->
            val src = m.keep(MatOfPoint2f(*points.toTypedArray()))
            val out = m.keep(MatOfPoint2f())
            Geometry.approxPolyDP(src, out, epsilon, closed)
            out.toArray().toList()
        }
    }

    fun smooth(knots: List<Point>, closed: Boolean): List<Point> {
        if (knots.size < 3) return knots
        val p = ArrayList<Point>()
        fun knot(i: Int) =
            knots[if (closed) (i + knots.size) % knots.size else i.coerceIn(0, knots.lastIndex)]
        for (i in 0 until if (closed) knots.size else knots.lastIndex) {
            val a = knot(i - 1)
            val b = knot(i)
            val c = knot(i + 1)
            val d = knot(i + 2)
            val length = distance(b, c)
            val steps = ceil(length / 2.0).toInt().coerceIn(2, 250)
            val t1 = .36 * length / (distance(a, b) + length).coerceAtLeast(.01)
            val t2 = .36 * length / (length + distance(c, d)).coerceAtLeast(.01)
            val u = Point(b.x + (c.x - a.x) * t1, b.y + (c.y - a.y) * t1)
            val v = Point(c.x - (d.x - b.x) * t2, c.y - (d.y - b.y) * t2)
            for (j in 0 until steps) {
                val t = j.toDouble() / steps
                val s = 1 - t
                p +=
                    Point(
                        s * s * s * b.x +
                            3 * s * s * t * u.x +
                            3 * s * t * t * v.x +
                            t * t * t * c.x,
                        s * s * s * b.y +
                            3 * s * s * t * u.y +
                            3 * s * t * t * v.y +
                            t * t * t * c.y,
                    )
            }
        }
        if (!closed) p += knots.last()
        return p
    }

    private fun subpixel(path: List<Point>) =
        MatOfPoint(*path.map { Point(round(it.x * 16), round(it.y * 16)) }.toTypedArray())

    fun stroke(target: Mat, path: PenCurve, width: Double, color: Scalar = BLACK) {
        if (path.points.size < 2) return
        val p = subpixel(smooth(path.points, path.closed))
        try {
            Imgproc.polylines(
                target,
                listOf(p),
                path.closed,
                color,
                width.roundToInt().coerceAtLeast(1),
                Imgproc.LINE_AA,
                4,
            )
        } finally {
            p.release()
        }
    }

    fun fill(target: Mat, pts: List<Point>, color: Scalar) {
        if (pts.size < 3) return
        val poly = subpixel(pts)
        try {
            Imgproc.fillPoly(target, listOf(poly), color, Imgproc.LINE_AA, 4, Point())
        } finally {
            poly.release()
        }
    }

    fun outline(target: Mat, path: PenCurve, bounds: Rect?, wide: Double, narrow: Double) {
        if (bounds == null) {
            stroke(target, path, wide)
            return
        }
        val pts = smooth(path.points, true)
        if (pts.size < 3) return
        // Build each side of the swept nib. Even at the transition near the hairline the wall is
        // continuous.
        val left = ArrayList<Point>(pts.size)
        val right = ArrayList<Point>(pts.size)
        for (i in pts.indices) {
            val p = pts[i]
            val a = pts[(i + pts.size - 1) % pts.size]
            val b = pts[(i + 1) % pts.size]
            val d = distance(a, b).coerceAtLeast(.001)
            val outside =
                hypot(
                    maxOf(bounds.x - p.x, 0.0, p.x - bounds.x - bounds.width),
                    maxOf(bounds.y - p.y, 0.0, p.y - bounds.y - bounds.height),
                )
            val t = (outside / (wide * 2.2)).coerceIn(0.0, 1.0)
            val r = (narrow + (wide - narrow) * t * t * (3 - 2 * t)) * .5
            val nx = (a.y - b.y) / d * r
            val ny = (b.x - a.x) / d * r
            left += Point(p.x + nx, p.y + ny)
            right += Point(p.x - nx, p.y - ny)
        }
        val l = subpixel(left)
        val r = subpixel(right)
        try {
            Imgproc.fillPoly(target, listOf(l, r), BLACK, Imgproc.LINE_AA, 4, Point())
        } finally {
            l.release()
            r.release()
        }
    }

    fun contours(mask: Mat, minArea: Double, eps: Double): List<PenCurve> =
        NativeImages().use { m ->
            val raw = ArrayList<MatOfPoint>()
            try {
                Imgproc.findContours(
                    mask,
                    raw,
                    m.mat(),
                    Imgproc.RETR_CCOMP,
                    Imgproc.CHAIN_APPROX_SIMPLE,
                )
                raw.filter { Geometry.contourArea(it) >= minArea }
                    .mapNotNull {
                        val pts = simplify(it.toArray().toList(), true, eps)
                        if (pts.size >= 3) PenCurve(pts, true) else null
                    }
            } finally {
                raw.forEach(Mat::release)
            }
        }

    /** Trace each interface once. A triple junction is the common endpoint of its three curves. */
    fun seams(labels: ByteArray, w: Int, h: Int): List<PenCurve> {
        val stride = w + 1
        val edges = HashMap<Int, Int>()
        fun edge(v: Int, vertical: Int, a: Int, b: Int) {
            if (a != b && a != 0 && b != 0) edges[2 * v + vertical] = minOf(a, b) * 32 + maxOf(a, b)
        }
        for (y in 0 until h - 1) for (x in 0 until w - 1) {
            val i = y * w + x
            val a = labels[i].toInt()
            if (a == 0) continue
            val v = y * stride + x
            edge(v + 1, 1, a, labels[i + 1].toInt())
            edge(v + stride, 0, a, labels[i + w].toInt())
        }
        fun toPoint(v: Int) = Point(v % stride - .5, v / stride - .5)
        fun offset(e: Int) = if (e and 1 == 0) 1 else stride
        fun continuation(v: Int, incoming: Int, tag: Int): Int {
            var next = -1
            for (e in intArrayOf(2 * v, 2 * v + 1, 2 * (v - 1), 2 * (v - stride) + 1)) {
                if (e == incoming || edges[e] != tag) continue
                if (next != -1) return -1
                next = e
            }
            return next
        }
        val used = HashSet<Int>()
        val result = ArrayList<PenCurve>()
        for ((start, tag) in edges) {
            if (!used.add(start)) continue
            val v0 = start / 2
            val v1 = v0 + offset(start)
            fun extend(from: Int): ArrayList<Int> {
                val chain = ArrayList<Int>()
                var v = from
                var last = start
                while (true) {
                    chain += v
                    val next = continuation(v, last, tag)
                    if (next < 0 || !used.add(next)) break
                    v = if (next / 2 == v) v + offset(next) else next / 2
                    last = next
                }
                return chain
            }
            val front = extend(v1)
            val closed = front.last() == v0
            val ids = if (closed) front else extend(v0).asReversed() + front
            if (ids.size < 3) continue
            val pts = simplify(ids.map(::toPoint), closed, 2.5)
            if (pts.size >= if (closed) 3 else 2) result += PenCurve(pts, closed, tag)
        }
        return result
    }
}
