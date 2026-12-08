package com.boyamakitabim.app.conversion

import kotlin.math.*
import org.opencv.core.*
import org.opencv.geometry.Geometry
import org.opencv.imgproc.Imgproc

/**
 * Separate the lifted fringe, crown and temple into locks. Each cut starts and ends on existing
 * ink.
 */
internal object HairLocks {
    // Search ribbons in scalp coordinates (along the hairstyle, depth within the local hair mask).
    private val shortHair =
        listOf(
            listOf(.10 to 1.0, .14 to .62, .19 to .33, .29 to .0),
            listOf(.38 to .0, .41 to .20, .54 to .52, .64 to 1.0),
            listOf(.49 to .0, .61 to .19, .76 to .39, .96 to .53),
            listOf(.74 to 1.0, .78 to .73, .84 to .56, .96 to .53),
        )

    fun measure(page: FramedPortrait, hair: Mat): List<PenCurve> =
        NativeImages().use { m ->
            val components = m.mat()
            val stats = m.mat()
            val count = Imgproc.connectedComponentsWithStats(hair, components, stats, m.mat())
            val mainId =
                (1 until count).maxByOrNull { stats.get(it, Imgproc.CC_STAT_AREA)[0] }
                    ?: return emptyList()
            val region = m.equalsLabel(components, mainId)
            val box = Geometry.boundingRect(region)
            val face = Geometry.boundingRect(m.equalsLabel(page.classes, 3))
            if (
                Core.countNonZero(region) < maxOf(650.0, face.area() * .075) ||
                    box.width < face.width * .20 && box.height < face.height * .48
            )
                return emptyList()
            val w = box.width
            val h = box.height
            val mask = m.keep(region.submat(box))
            val bits = ByteArray(w * h).also { mask.get(0, 0, it) }
            val gray = m.mat()
            Imgproc.cvtColor(m.keep(page.reference.submat(box)), gray, Imgproc.COLOR_BGR2GRAY)
            gray.convertTo(gray, CvType.CV_32F)
            val scale = (minOf(w, h) / 280.0).coerceIn(.56, 2.2)
            fun blur(src: Mat, sigma: Double) =
                m.mat().also { Imgproc.GaussianBlur(src, it, Size(0.0, 0.0), sigma * scale) }
            val light = blur(gray, 2.4)
            val weight = m.mat()
            mask.convertTo(weight, CvType.CV_32F, 1.0 / 255)
            val mass = blur(weight, 13.0)
            Core.max(mass, Scalar.all(.02), mass)
            val broad = blur(m.keep(gray.mul(weight)), 13.0)
            Core.divide(broad, mass, broad)
            Core.subtract(broad, light, broad)
            val groove = FloatArray(bits.size).also { broad.get(0, 0, it) }
            val kx =
                m.keep(Mat(1, 3, CvType.CV_32F)).apply { put(0, 0, floatArrayOf(-.5f, 0f, .5f)) }
            val gx = m.mat()
            val gy = m.mat()
            Imgproc.filter2D(light, gx, -1, kx)
            Imgproc.filter2D(light, gy, -1, m.keep(kx.t()))
            val xx = m.keep(gx.mul(gx))
            val yy = m.keep(gy.mul(gy))
            val xy = m.keep(gx.mul(gy))
            val energy = m.mat()
            Core.add(xx, yy, energy)
            Core.subtract(xx, yy, xx)
            Core.add(xy, xy, xy)
            fun field(a: Mat) =
                FloatArray(bits.size).also { blur(m.keep(a.mul(weight)), 7.2).get(0, 0, it) }
            val angle = field(xx)
            val cross = field(xy)
            val strength = field(energy)
            for (i in angle.indices) {
                val ax = angle[i].toDouble()
                val ay = cross[i].toDouble()
                strength[i] = (hypot(ax, ay) / (strength[i] + .15)).coerceIn(0.0, 1.0).toFloat()
                val theta = .5 * atan2(ay, ax) + PI / 2
                angle[i] = cos(theta).toFloat()
                cross[i] = sin(theta).toFloat()
            }
            val eyeY =
                page.points?.let { (it[33].y + it[263].y) * .5 } ?: (face.y + face.height * .40)
            val shoulderHair = box.y + h > eyeY + face.height * .50 && h > face.height * .90
            val turn = page.points?.let(FacePose::turn) ?: 0.0
            val reverse =
                if (abs(turn) > .18) turn > 0
                else {
                    // With a frontal face, use the position of the crown in the actual silhouette.
                    val high =
                        (0 until w).filter { x ->
                            (0 until maxOf(1, h / 8)).any { y -> bits[y * w + x].toInt() != 0 }
                        }
                    high.isNotEmpty() && high.average() < w * .43
                }
            fun index(p: Point) =
                (p.y.roundToInt().coerceIn(0, h - 1)) * w + p.x.roundToInt().coerceIn(0, w - 1)
            val rim =
                VectorPaths.contours(mask, box.area() * .01, 1.4).flatMap {
                    FeatureCurves.regular(it.points + it.points.first(), 1.5)
                }
            if (rim.size < 8) return emptyList()
            fun near(p: Point, set: List<Point>) =
                set.minBy { (it.x - p.x).pow(2) + (it.y - p.y).pow(2) }
            fun column(u: Double, depth: Double): Point {
                val total = h
                val pos = ((if (reverse) 1 - u else u) * (w - 1)).roundToInt()
                fun point(v: Int) = Point(pos.toDouble(), v.toDouble())
                var start = -1
                var a = 0
                var b = 0
                for (k in 0..total) {
                    val hit = k < total && bits[index(point(k))].toInt() != 0
                    if (hit && start < 0) start = k
                    if (!hit && start >= 0) {
                        if (k - start > b - a) {
                            a = start
                            b = k - 1
                        }
                        start = -1
                    }
                }
                return mixPoint(point(a), point(b), depth)
            }
            val paths = ArrayList<PenCurve>()
            val lines = ArrayList<List<Point>>()
            val longLocks = ArrayList<List<Point>>()
            if (shoulderHair) {
                val part = ((face.x + face.width * .51 - box.x) / w).coerceIn(.32, .68)
                for (right in listOf(false, true)) {
                    fun side(v: Double, blend: Double): Point? {
                        val y = (v * (h - 1)).roundToInt()
                        val split = (part * w).toInt()
                        val range = if (right) split until w else (0..split)
                        val xs = range.filter { bits[y * w + it].toInt() != 0 }
                        if (xs.size < 5) return null
                        val outer = if (right) xs.last() else xs.first()
                        val inner = if (right) xs.first() else xs.last()
                        return Point(outer + (inner - outer) * blend, y.toDouble())
                    }
                    val main = listOf(.09 to .78, .24 to .75, .42 to .64, .65 to .44, .91 to .18)
                    val sideLock = main.mapNotNull { (v, f) -> side(v, f) }
                    if (sideLock.size >= 4) longLocks += sideLock
                    val lower = listOf(.42 to .96, .57 to .72, .71 to .55, .86 to .53, .975 to .80)
                    val lowerLock = lower.mapNotNull { (v, f) -> side(v, f) }
                    if (
                        lowerLock.size >= 4 &&
                            distance(lowerLock.first(), lowerLock.last()) > h * .3
                    )
                        longLocks += lowerLock
                }
            }
            val guides =
                if (longLocks.isEmpty())
                    shortHair.map { plan -> plan.map { column(it.first, it.second) } }
                else longLocks
            for (guideKnots in guides) {
                val boundary = rim + lines.flatten()
                val knots = guideKnots.toMutableList()
                knots[0] = near(knots.first(), boundary)
                knots[knots.lastIndex] = near(knots.last(), boundary)
                val guide = FeatureCurves.regular(VectorPaths.smooth(knots, false), 4.5 * scale)
                val traced =
                    FeatureCurves.trace(guide, (w * .035).coerceIn(4.0, 15.0), 2 * scale, true) {
                            p,
                            n,
                            _ ->
                            val i = index(p)
                            if (bits[i].toInt() == 0) -120.0
                            else
                                .80 * groove[i].coerceIn(-22f, 26f) +
                                    8 * abs(-n.y * angle[i] + n.x * cross[i]) * strength[i]
                        }
                        .toMutableList()
                traced[0] = knots.first()
                traced[traced.lastIndex] = knots.last()
                val smoothed =
                    VectorPaths.smooth(VectorPaths.simplify(traced, false, 5.1 * scale), false)
                val cut =
                    (smoothed.size / 6 until smoothed.lastIndex).firstOrNull { i ->
                        val p = smoothed[i]
                        bits[index(p)].toInt() == 0 ||
                            lines.any { line ->
                                line.any { abs(p.x - it.x) < 2.5 && distance(p, it) < 2.5 }
                            }
                    } ?: smoothed.lastIndex
                val path = smoothed.take(cut + 1).toMutableList()
                if (path.size < 3) continue
                path[path.lastIndex] = near(path.last(), boundary)
                if (
                    distance(path.first(), path.last()) < minOf(w, h) * .16 ||
                        path.count { bits[index(it)].toInt() != 0 } < path.size * .90
                )
                    continue
                val clean = VectorPaths.simplify(path, false, 2.0 * scale)
                lines += FeatureCurves.regular(VectorPaths.smooth(clean, false), 1.6)
                paths += PenCurve(clean.map { Point(it.x + box.x, it.y + box.y) }, false)
            }
            paths
        }
}
