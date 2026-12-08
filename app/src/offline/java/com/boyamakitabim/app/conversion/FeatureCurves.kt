package com.boyamakitabim.app.conversion

import kotlin.math.*
import org.opencv.core.*

/**
 * Samples a feature in its own frame; a tilted or three-quarter face needs no horizontal
 * assumptions.
 */
internal class FeatureAxis(private val a: Point, b: Point) {
    val width = distance(a, b).coerceAtLeast(1.0)
    val dx = (b.x - a.x) / width
    val dy = (b.y - a.y) / width

    fun at(u: Double, v: Double) =
        Point(a.x + dx * width * u - dy * v, a.y + dy * width * u + dx * v)

    fun local(p: Point) =
        Point(((p.x - a.x) * dx + (p.y - a.y) * dy) / width, (p.y - a.y) * dx - (p.x - a.x) * dy)
}

internal class PhotoTones(image: Mat) {
    private val w = image.cols()
    private val h = image.rows()
    private val pixels = ByteArray(w * h * 3).also { image.get(0, 0, it) }

    fun light(p: Point) = value(p, false)

    fun enamel(p: Point) = value(p, true)

    private fun value(p: Point, tooth: Boolean): Double {
        val x = p.x.coerceIn(0.0, w - 1.001)
        val y = p.y.coerceIn(0.0, h - 1.001)
        val i = 3 * (y.toInt() * w + x.toInt())
        val fx = x - x.toInt()
        val fy = y - y.toInt()
        fun sample(j: Int): Double {
            val b = pixels[j].toInt() and 255
            val g = pixels[j + 1].toInt() and 255
            val r = pixels[j + 2].toInt() and 255
            val l = .299 * r + .587 * g + .114 * b
            return if (tooth) l - .93 * (maxOf(r, g, b) - minOf(r, g, b)) else l
        }
        return (1 - fy) * (sample(i) * (1 - fx) + sample(i + 3) * fx) +
            fy * (sample(i + 3 * w) * (1 - fx) + sample(i + 3 * w + 3) * fx)
    }
}

internal object FeatureCurves {
    fun height(path: List<Point>, u: Double): Double {
        val i = path.indexOfFirst { it.x >= u }
        if (i < 0) return path.last().y
        if (i == 0) return path.first().y
        val a = path[i - 1]
        val b = path[i]
        return a.y + (b.y - a.y) * (u - a.x) / (b.x - a.x).coerceAtLeast(.0001)
    }

    fun regular(path: List<Point>, step: Double): List<Point> {
        if (path.size < 2) return path
        val lengths = DoubleArray(path.size)
        for (i in 1 until path.size) lengths[i] = lengths[i - 1] + distance(path[i - 1], path[i])
        val n = ceil(lengths.last() / step).toInt().coerceIn(3, 300)
        var k = 1
        return (0..n).map { i ->
            val d = lengths.last() * i / n
            while (k < path.lastIndex && lengths[k] < d) k++
            mixPoint(
                path[k - 1],
                path[k],
                ((d - lengths[k - 1]) / (lengths[k] - lengths[k - 1]).coerceAtLeast(.001)).coerceIn(
                    0.0,
                    1.0,
                ),
            )
        }
    }

    /**
     * Find one continuous, supported path through the search ribbon. Isolated dark pixels cannot
     * move a knot.
     */
    fun trace(
        guide: List<Point>,
        radius: Double,
        step: Double,
        pinEnds: Boolean = false,
        evidence: (point: Point, normal: Point, index: Int) -> Double,
    ): List<Point> {
        val r = ceil(radius / step).toInt().coerceIn(1, 24)
        val offsets = DoubleArray(2 * r + 1) { (it - r) * step }
        val normals =
            guide.indices.map { i ->
                val a = guide[maxOf(0, i - 1)]
                val b = guide[minOf(i + 1, guide.lastIndex)]
                val d = distance(a, b).coerceAtLeast(.001)
                Point((a.y - b.y) / d, (b.x - a.x) / d)
            }
        val back = Array(guide.size) { IntArray(offsets.size) }
        var previous = DoubleArray(offsets.size)
        for ((i, p) in guide.withIndex()) {
            val n = normals[i]
            val next = DoubleArray(offsets.size)
            for (k in offsets.indices) {
                val v = offsets[k]
                val sample = Point(p.x + n.x * v, p.y + n.y * v)
                val end = pinEnds && (i == 0 || i == guide.lastIndex)
                val merit =
                    if (end) -5 * v * v
                    else evidence(sample, n, i) - 7.5 * (v / radius.coerceAtLeast(1.0)).pow(2)
                var best = 0.0
                if (i > 0) {
                    best = Double.NEGATIVE_INFINITY
                    for (j in maxOf(0, k - 7)..minOf(offsets.lastIndex, k + 7)) {
                        val diff = abs(offsets[j] - v)
                        val score = previous[j] - .67 * diff - .19 * diff * diff
                        if (score > best) {
                            best = score
                            back[i][k] = j
                        }
                    }
                }
                next[k] = best + merit
            }
            previous = next
        }
        var j = previous.indices.maxBy { previous[it] }
        val result = guide.toMutableList()
        for (i in guide.indices.reversed()) {
            val v = offsets[j]
            val n = normals[i]
            result[i] = Point(guide[i].x + n.x * v, guide[i].y + n.y * v)
            j = back[i][j]
        }
        return result
    }

    fun tapered(
        out: Mat,
        knots: List<Point>,
        width: Double,
        color: Scalar = BLACK,
        tip: Double = .16,
    ) {
        if (knots.size < 2) return
        val pts = regular(VectorPaths.smooth(knots, false), 1.6)
        val left = ArrayList<Point>()
        val right = ArrayList<Point>()
        for ((i, p) in pts.withIndex()) {
            val a = pts[maxOf(0, i - 1)]
            val b = pts[minOf(pts.lastIndex, i + 1)]
            val fraction = i.toDouble() / pts.lastIndex
            val rad =
                .5 * width * (tip + (1 - tip) * sin(PI * fraction).coerceAtLeast(0.0).pow(.58))
            val d = distance(a, b).coerceAtLeast(.01)
            val nx = (a.y - b.y) * rad / d
            val ny = (b.x - a.x) * rad / d
            left += Point(p.x + nx, p.y + ny)
            right += Point(p.x - nx, p.y - ny)
        }
        VectorPaths.fill(out, left + right.asReversed(), color)
    }
}
