package com.boyamakitabim.app.conversion

import kotlin.math.abs
import kotlin.math.hypot
import org.opencv.core.*
import org.opencv.geometry.Geometry
import org.opencv.imgproc.Imgproc

/**
 * Keep a handful of long, photo-supported seams. Short texture edges cannot turn into pen strokes.
 */
internal object PhotoStrokes {

    fun draw(
        ink: Mat,
        support: Mat,
        limit: Int,
        minimumLength: Double,
        pen: Int,
        clearance: Int,
        tolerance: Double,
        snap: Boolean = false,
    ) =
        NativeImages().use { tmp ->
            val busy = tmp.mat()
            Imgproc.dilate(ink, busy, tmp.kernel(2 * clearance + 1))
            val free = tmp.mat()
            Core.bitwise_not(busy, free)
            Core.bitwise_and(free, support, free)
            val size = Size(288.0, 384.0)
            val small = tmp.resized(free, size, Imgproc.INTER_AREA)
            val bytes = ByteArray(288 * 384)
            small.get(0, 0, bytes)
            val ids = IntArray(bytes.size)
            val prev = IntArray(bytes.size)
            val seen = IntArray(bytes.size)
            val queue = IntArray(bytes.size)
            val candidates = ArrayList<Pair<Double, List<Point>>>()
            var id = 0
            var stamp = 0
            fun traverse(start: Int, mark: Boolean): Int {
                stamp++
                var first = 0
                var last = 1
                queue[0] = start
                seen[start] = stamp
                prev[start] = -1
                if (mark) ids[start] = id
                while (first < last) {
                    val i = queue[first++]
                    val x = i % 288
                    val y = i / 288
                    for (ny in maxOf(0, y - 1)..minOf(383, y + 1)) for (nx in
                        maxOf(0, x - 1)..minOf(287, x + 1)) {
                        val n = ny * 288 + nx
                        if (seen[n] == stamp || (bytes[n].toInt() and 255) < 90) continue
                        if (mark && ids[n] != 0 || !mark && ids[n] != id) continue
                        seen[n] = stamp
                        if (mark) ids[n] = id
                        prev[n] = i
                        queue[last++] = n
                    }
                }
                return queue[last - 1]
            }
            for (i in bytes.indices) {
                if ((bytes[i].toInt() and 255) < 90 || ids[i] != 0) continue
                id++
                val a = traverse(i, true)
                val b = traverse(a, false)
                val chain = ArrayList<Point>()
                var n = b
                while (n >= 0) {
                    chain.add(Point((n % 288) * 2.0 + .5, (n / 288) * 2.0 + .5))
                    n = prev[n]
                }
                val length = chain.size * 2.0
                if (length < minimumLength) continue
                val chord =
                    hypot(chain.first().x - chain.last().x, chain.first().y - chain.last().y)
                if (chord < length * .49) continue
                val score = chord * .65 + length * .35
                candidates.add(score to chain)
            }
            val existing = ByteArray(PAGE_WIDTH * PAGE_HEIGHT)
            if (snap) ink.get(0, 0, existing)
            fun anchor(end: Point, inside: Point): Point {
                if (!snap) return end
                val distance = hypot(end.x - inside.x, end.y - inside.y).coerceAtLeast(1.0)
                val ux = (end.x - inside.x) / distance
                val uy = (end.y - inside.y) / distance
                var best = Double.MAX_VALUE
                var hit = end
                val radius = clearance * 3
                for (y in
                    maxOf(0, end.y.toInt() - radius)..minOf(
                            PAGE_HEIGHT - 1,
                            end.y.toInt() + radius,
                        )) {
                    for (x in
                        maxOf(0, end.x.toInt() - radius)..minOf(
                                PAGE_WIDTH - 1,
                                end.x.toInt() + radius,
                            )) {
                        if (existing[y * PAGE_WIDTH + x].toInt() == 0) continue
                        val vx = x - end.x
                        val vy = y - end.y
                        val length = hypot(vx, vy)
                        if (length > radius || vx * ux + vy * uy < length * .58) continue
                        val score = length + abs(ux * vy - uy * vx) * 1.8
                        if (score < best) {
                            best = score
                            hit = Point(x.toDouble(), y.toDouble())
                        }
                    }
                }
                return hit
            }
            for ((_, points) in candidates.sortedByDescending { it.first }.take(limit)) {
                val path = tmp.keep(MatOfPoint2f(*points.toTypedArray()))
                val simplified = tmp.keep(MatOfPoint2f())
                Geometry.approxPolyDP(path, simplified, tolerance, false)
                val knots = simplified.toArray()
                if (knots.size < 2) continue
                knots[0] = anchor(knots.first(), knots[1])
                knots[knots.lastIndex] = anchor(knots.last(), knots[knots.lastIndex - 1])
                val smooth = ArrayList<Point>()
                smooth.add(knots.first())
                for (i in 1 until knots.size) {
                    val a = knots[i - 1]
                    val b = knots[i]
                    for (f in listOf(.28, .72)) smooth.add(
                        Point(a.x + (b.x - a.x) * f, a.y + (b.y - a.y) * f)
                    )
                }
                smooth.add(knots.last())
                val line = tmp.keep(MatOfPoint(*smooth.toTypedArray()))
                Imgproc.polylines(ink, listOf(line), false, WHITE, pen, Imgproc.LINE_8)
            }
        }
}
