package com.boyamakitabim.app.conversion

import kotlin.math.*
import org.opencv.core.*
import org.opencv.imgproc.Imgproc

/** Fit just the expression to the aligned photograph. Work in each feature's own tilted frame. */
internal class PortraitExpression(
    photo: Mat,
    private val points: List<Point>,
    images: NativeImages,
) {
    private val sourceWidth = photo.cols()
    private val sourceHeight = photo.rows()
    private val nativePage = sourceWidth == ART_W && sourceHeight == ART_H
    private val lineType = if (nativePage) Imgproc.LINE_AA else Imgproc.LINE_8
    private val pixels = ByteArray((photo.total() * 3).toInt()).also { photo.get(0, 0, it) }
    private val doubleSize = Size(2.0 * PAGE_WIDTH, 2.0 * PAGE_HEIGHT)
    private val ink = images.keep(Mat.zeros(doubleSize, CvType.CV_8UC1))
    private val clear = images.keep(Mat.zeros(doubleSize, CvType.CV_8UC1))
    private val smallInk = images.mat()
    private val smallClear = images.mat()

    private inner class Frame(left: Int, right: Int) {
        private val origin = points[left]
        val width = hypot(points[right].x - origin.x, points[right].y - origin.y).coerceAtLeast(.01)
        private val dx = (points[right].x - origin.x) / width
        private val dy = (points[right].y - origin.y) / width

        fun point(u: Double, v: Double) =
            Point(origin.x + dx * width * u - dy * v, origin.y + dy * width * u + dx * v)

        fun local(p: Point) =
            Point(
                ((p.x - origin.x) * dx + (p.y - origin.y) * dy) / width,
                (p.y - origin.y) * dx - (p.x - origin.x) * dy,
            )

        fun curve(ids: IntArray) = ids.map { local(points[it]) }.sortedBy { it.x }

        fun light(u: Double, v: Double, tooth: Boolean = false) = sample(point(u, v), tooth)
    }

    private fun sample(p: Point, tooth: Boolean): Double {
        val x = (if (nativePage) p.x * 2 else p.x).coerceIn(0.0, sourceWidth - 1.001)
        val y = (if (nativePage) p.y * 2 else p.y).coerceIn(0.0, sourceHeight - 1.001)
        val col = x.toInt()
        val row = y.toInt()
        fun texel(i: Int): Double {
            val b = pixels[i].toInt() and 255
            val g = pixels[i + 1].toInt() and 255
            val r = pixels[i + 2].toInt() and 255
            val gray = .299 * r + .587 * g + .114 * b
            return if (tooth) gray - .85 * (maxOf(r, g, b) - minOf(r, g, b)) else gray
        }
        val i = (row * sourceWidth + col) * 3
        val below = i + 3 * sourceWidth
        val fx = x - col
        val fy = y - row
        return (1 - fy) * ((1 - fx) * texel(i) + fx * texel(i + 3)) +
            fy * ((1 - fx) * texel(below) + fx * texel(below + 3))
    }

    private fun List<Point>.height(u: Double): Double {
        val k = indexOfFirst { it.x >= u }
        if (k < 0) return last().y
        if (k == 0) return first().y
        val a = this[k - 1]
        val b = this[k]
        return a.y + (b.y - a.y) * (u - a.x) / (b.x - a.x).coerceAtLeast(.0001)
    }

    private fun doubled(p: Point) = Point(2 * p.x, 2 * p.y)

    private fun stroke(path: List<Point>, width: Double) {
        if (nativePage) {
            VectorPaths.stroke(ink, PenCurve(path.map(::doubled), false), width * 1.75, WHITE)
            return
        }
        val line = faceSpline(path.map(::doubled), false)
        try {
            Imgproc.polylines(
                ink,
                listOf(line),
                false,
                WHITE,
                (width * 2).roundToInt().coerceAtLeast(1),
            )
        } finally {
            line.release()
        }
    }

    private fun aperture(path: List<Point>, mask: Mat) {
        if (nativePage) {
            VectorPaths.fill(mask, VectorPaths.smooth(path.map(::doubled), true), WHITE)
            return
        }
        val line = faceSpline(path.map(::doubled), true)
        try {
            Imgproc.fillPoly(mask, listOf(line), WHITE)
        } finally {
            line.release()
        }
    }

    fun draw(silhouette: Mat, labels: Mat, images: NativeImages) {
        val smiling = mouth()
        val left = Frame(33, 133)
        val right = Frame(362, 263)
        fun foreshortenedLimit(
            f: Frame,
            near: Frame,
            topIds: IntArray,
            bottomIds: IntArray,
        ): Double {
            if (f.width >= near.width * .63) return Double.POSITIVE_INFINITY
            val top = near.curve(topIds)
            val bottom = near.curve(bottomIds)
            val height = (1..7).maxOf { i -> bottom.height(i / 8.0) - top.height(i / 8.0) }
            if (height > .2 * near.width) return Double.POSITIVE_INFINITY
            return maxOf(2.4, height * 1.4 * sqrt(f.width / near.width))
        }
        eye(
            left,
            leftUpper,
            leftLower,
            468,
            -1,
            smiling,
            foreshortenedLimit(left, right, rightUpper, rightLower),
        )
        eye(
            right,
            rightUpper,
            rightLower,
            473,
            1,
            smiling,
            foreshortenedLimit(right, left, leftUpper, leftLower),
        )
        val skin = images.mat()
        // Glasses stay on top. Only the narrow frame itself needs protection.
        val rims = images.equalsLabel(labels, 5)
        Imgproc.morphologyEx(rims, rims, Imgproc.MORPH_GRADIENT, images.kernel(3))
        Core.bitwise_not(rims, skin)
        Core.bitwise_and(skin, silhouette, skin)
        val visible =
            if (nativePage) skin else images.resized(skin, doubleSize, Imgproc.INTER_NEAREST)
        Core.bitwise_and(ink, visible, ink)
        Imgproc.erode(visible, visible, images.kernel(5))
        Core.bitwise_and(clear, visible, clear)
        if (!nativePage) {
            Imgproc.resize(ink, smallInk, PAPER, 0.0, 0.0, Imgproc.INTER_AREA)
            Imgproc.resize(clear, smallClear, PAPER, 0.0, 0.0, Imgproc.INTER_NEAREST)
        }
    }

    fun applyTo(drawing: Mat) {
        val high = drawing.cols() == doubleSize.width.toInt()
        drawing.setTo(Scalar.all(0.0), if (high) clear else smallClear)
        Core.bitwise_or(drawing, if (high) ink else smallInk, drawing)
    }

    private fun eye(
        frame: Frame,
        topIds: IntArray,
        bottomIds: IntArray,
        iris: Int,
        temple: Int,
        smiling: Boolean,
        lidLimit: Double,
    ) {
        val w = frame.width
        if (w < 3.5) return
        val top = frame.curve(topIds)
        val bottom = frame.curve(bottomIds)
        val irisPoint = frame.local(points[iris])
        val ts = (0..8).map { it / 8.0 }
        val separation = ts.maxOf { bottom.height(it) - top.height(it) }
        val d = (w * .085).coerceIn(1.1, 4.0)
        // The lash is darker than the skin immediately above it. The short far eye can be
        // displaced by several pixels even when the mesh locates the near eye precisely.
        val reach = (w * .32 + 4).coerceIn(3.0, 8.0).roundToInt()
        fun lidEvidence(u: Double, y: Double): Double =
            frame.light(u, y - d) - frame.light(u, y + d * .25)
        val offsets =
            ts.map { t ->
                val u = t.coerceIn(.12, .88)
                (-reach..reach)
                    .maxBy { offset ->
                        val y = top.height(u) + offset
                        (lidEvidence(u - .035, y) +
                            2 * lidEvidence(u, y) +
                            lidEvidence(u + .035, y)) * .25 -
                            (if (w < 20) .25 else .58) * offset * offset
                    }
                    .toDouble()
            }
        val shift =
            ts.indices.map { i ->
                .89 * (offsets[maxOf(0, i - 1)] + 2 * offsets[i] + offsets[minOf(8, i + 1)]) / 4
            }
        val irisU = irisPoint.x.coerceIn(.12, .88)
        val step = (.045 * w).coerceAtLeast(.8)
        fun irisEvidence(u: Double): Double {
            val i = (u * 8).roundToInt().coerceIn(0, 8)
            val y = shift[i] + top.height(u) * .38 + bottom.height(u) * .62
            val center =
                (frame.light(u, y) * 2 + frame.light(u, y - step) + frame.light(u, y + step)) / 4
            val side = (frame.light(u - .12, y) + frame.light(u + .12, y)) / 2
            return side - center - abs(u - irisU) * 66
        }
        val measuredU = (-6..6).map { (irisU + it * .023).coerceIn(.12, .88) }.maxBy(::irisEvidence)
        val gaze = if (irisEvidence(measuredU) > 3) .65 * measuredU + .35 * irisU else irisU
        val closed = separation < maxOf(.9, .045 * w)
        val upper = mutableListOf<Point>()
        val lower = mutableListOf<Point>()
        val localUpper = mutableListOf<Point>()
        val localLower = mutableListOf<Point>()
        for ((i, u) in ts.withIndex()) {
            val hi = top.height(u)
            val lo = maxOf(hi, bottom.height(u))
            val middle = (hi + lo) / 2 + shift[i]
            val arch = sin(PI * u)
            val irisLift = exp(-((u - gaze) / .34).pow(2)) * minOf(3.7, .105 * w)
            val gap =
                if (i == 0 || i == 8) 0.0
                else minOf((lo - hi) * 1.36 + arch * irisLift, lidLimit * arch.pow(.64))
            val x = .5 + (u - .5) * 1.075
            localUpper += Point(u, middle - gap * .54)
            localLower += Point(u, middle + gap * .46)
            upper += frame.point(x, localUpper.last().y)
            lower += frame.point(x, localLower.last().y)
        }
        val pen = (w * .052).coerceIn(.78, 2.7)
        if (!closed) {
            val outline = upper + lower.asReversed().drop(1).dropLast(1)
            NativeImages().use { m ->
                val inside = m.keep(Mat.zeros(doubleSize, CvType.CV_8UC1))
                aperture(outline, inside)
                Core.bitwise_or(clear, inside, clear)
                val irisInk = m.keep(Mat.zeros(doubleSize, CvType.CV_8UC1))
                val hi = localUpper.height(gaze)
                val lo = localLower.height(gaze)
                val apertureH = (lo - hi).coerceAtLeast(.5)
                val meshH = (bottom.height(irisU) - top.height(irisU)).coerceAtLeast(.5)
                val relativeY = ((irisPoint.y - top.height(irisU)) / meshH).coerceIn(.22, .74)
                val center =
                    doubled(frame.point(.5 + (gaze - .5) * 1.075, hi + relativeY * apertureH))
                val diameter =
                    abs(frame.local(points[iris + 1]).x - frame.local(points[iris + 3]).x) * w
                val radius = (diameter * .39).coerceIn(maxOf(.8, w * .075), maxOf(1.0, w * .175))
                if (apertureH > w * .24 && radius > 2.5) {
                    Imgproc.circle(irisInk, center, (radius * 2).roundToInt(), WHITE, 2, lineType)
                    Imgproc.circle(
                        irisInk,
                        center,
                        radius.roundToInt().coerceAtLeast(2),
                        WHITE,
                        Imgproc.FILLED,
                        lineType,
                    )
                } else {
                    Imgproc.circle(
                        irisInk,
                        center,
                        (radius * 2).roundToInt(),
                        WHITE,
                        Imgproc.FILLED,
                        lineType,
                    )
                }
                if (apertureH > 3.0 && radius > 2.2) {
                    Imgproc.circle(
                        irisInk,
                        Point(center.x - radius * .4, center.y - apertureH * .14),
                        (radius * .38).roundToInt().coerceIn(1, 4),
                        Scalar.all(0.0),
                        Imgproc.FILLED,
                        lineType,
                    )
                }
                Core.bitwise_and(irisInk, inside, irisInk)
                Core.bitwise_or(ink, irisInk, ink)
            }
            stroke(lower, pen * .52)
        }
        stroke(upper, pen)
        if (smiling && w > 19)
            smileFold(frame, temple, if (temple < 0) shift.first() else shift.last(), pen)
    }

    private fun smileFold(f: Frame, side: Int, corner: Double, pen: Double) {
        val end = if (side < 0) .18 else .82
        val w = f.width
        fun pointAt(t: Double, slope: Double) =
            corner + w * (.135 + .052 * sin(PI * t / .50) + t * slope)
        fun evidence(slope: Double, t: Double): Double {
            val u = end + side * t
            val v = pointAt(t, slope)
            val d = (w * .07).coerceIn(1.2, 3.5)
            return (f.light(u, v - d) + f.light(u, v + d)) / 2 - f.light(u, v)
        }
        val ts = listOf(.0, .12, .25, .38, .50)
        val slope = (-5..2).map { it * .085 }.maxBy { s -> ts.sumOf { evidence(s, it) } }
        if (ts.count { evidence(slope, it) > 4.2 } < 4) return
        stroke(ts.map { t -> f.point(end + side * t, pointAt(t, slope)) }, pen * .51)
    }

    private data class Band(val u: Double, val top: Double, val bottom: Double, val peak: Double)

    private fun toothBand(f: Frame, upper: List<Point>, lower: List<Point>): List<Band> {
        val w = f.width
        val bands =
            (0..24).mapNotNull { i ->
                val u = i / 24.0
                val a = upper.height(u)
                val b = lower.height(u)
                val margin = minOf(6.0, w * .09)
                val first = (minOf(a, b) - margin).roundToInt()
                val last = (maxOf(a, b) + margin).roundToInt()
                val values = (first..last).map { f.light(u, it.toDouble(), true) }
                val above = f.light(u, a - maxOf(2.0, w * .13), true)
                val below = f.light(u, b + maxOf(2.5, w * .14), true)
                val base = .40 * above + .60 * below
                val peak = values.max()
                if (peak - base < maxOf(13.0, abs(base) * .14) || peak - maxOf(above, below) < 7)
                    return@mapNotNull null
                val threshold = base + (peak - base) * .53
                val mid = values.indexOf(peak)
                var start = mid
                var stop = mid
                while (start > 0 && values[start - 1] >= threshold) start--
                while (stop < values.lastIndex && values[stop + 1] >= threshold) stop++
                if (stop - start < maxOf(1, (w * .03).toInt())) return@mapNotNull null
                Band(u, first + start - .4, first + stop + .4, peak)
            }
        if (bands.isEmpty()) return emptyList()
        val bright = bands.map { it.peak }.sorted()[(bands.size * .72).toInt()]
        val runs = mutableListOf<MutableList<Band>>()
        for (band in bands) {
            val run = runs.lastOrNull()
            if (
                run == null ||
                    band.u - run.last().u > .132 ||
                    abs(band.top - run.last().top) > maxOf(3.0, .12 * w)
            )
                runs.add(mutableListOf(band))
            else run.add(band)
        }
        val best =
            runs
                .filter { run -> run.count { it.peak >= bright - maxOf(20.0, bright * .20) } >= 5 }
                .maxByOrNull { it.size }
                .orEmpty()
        if (best.size < 7 || best.last().u - best.first().u < .30) return emptyList()
        return best
    }

    private fun mouth(): Boolean {
        val f = Frame(61, 291)
        val w = f.width
        if (w < 5) return false
        val upper = f.curve(innerUpper)
        val lower = f.curve(innerLower)
        val lip = f.curve(lowerLip)
        val ts = (0..10).map { it / 10.0 }
        val open = ts.maxOf { lower.height(it) - upper.height(it) } > maxOf(1.6, w * .073)
        val teeth = if (open) toothBand(f, upper, lower) else emptyList()
        val pen = (w * .036).coerceIn(.9, 2.65)
        fun seam(u: Double, y: Double): Double {
            val d = (w * .065).coerceIn(1.4, 4.2)
            val reach = (w * .095).coerceIn(1.0, 5.0).toInt()
            val off =
                (-reach..reach).maxBy { n ->
                    (f.light(u, y + n - d) + f.light(u, y + n + d)) * .5 -
                        f.light(u, y + n) -
                        n * n * .50
                }
            return y + .80 * off
        }
        val cornerLift =
            if (teeth.isEmpty()) 0.0
            else
                minOf(
                    w * .072,
                    (.5 * (lower.height(.35) + lower.height(.65)) * .36).coerceAtLeast(0.0),
                )
        fun corner(end: Double, direction: Int, atEdge: Boolean): Double {
            if (!atEdge) return end
            return (1..6)
                .map { end + direction * it * .024 }
                .minBy { u -> f.light(u, seam(u, 0.0)) + 80 * abs(u - end) }
        }
        val leftU = corner(0.0, -1, teeth.isNotEmpty() && teeth.first().u < .085)
        val rightU = corner(1.0, 1, teeth.isNotEmpty() && teeth.last().u > .915)
        val left = seam(leftU, 0.0) - cornerLift
        val right = seam(rightU, 0.0) - cornerLift
        val upperEdge = mutableListOf<Point>()
        val lowerEdge = mutableListOf<Point>()
        if (teeth.isNotEmpty()) {
            val first = teeth.first().u.coerceAtLeast(.055)
            val last = teeth.last().u.coerceAtMost(.945)
            fun profile(high: Boolean) =
                teeth.mapIndexed { i, b ->
                    fun h(n: Int) =
                        teeth[n.coerceIn(0, teeth.lastIndex)].let {
                            if (high) it.top else it.bottom
                        }
                    Point(b.u, (h(i - 1) + 2 * h(i) + h(i + 1)) / 4)
                }
            val upperBand = profile(true)
            val lowerBand = profile(false)
            fun measured(u: Double, values: List<Point>): Double {
                val edge = u.coerceIn(first, last)
                val v = values.height(edge)
                return when {
                    u < first -> left + (v - left) * (u - leftU) / (first - leftU)
                    u > last -> right + (v - right) * (rightU - u) / (rightU - last)
                    else -> v
                }
            }
            val knots = (ts + first + last + leftU + rightU).distinct().sorted()
            for (u in knots) {
                val arch = sin(PI * (u - leftU) / (rightU - leftU))
                upperEdge += Point(u, measured(u, upperBand) - .75 * arch)
                lowerEdge += Point(u, measured(u, lowerBand) + minOf(3.2, .063 * w) * arch)
            }
        } else {
            for (u in ts) {
                val hi = upper.height(u)
                val lo = maxOf(hi, lower.height(u))
                val y =
                    when (u) {
                        0.0 -> left
                        1.0 -> right
                        else -> seam(u, (hi + lo) / 2)
                    }
                upperEdge += Point(u, if (open && u > 0 && u < 1) hi else y)
                lowerEdge += Point(u, if (open && u > 0 && u < 1) lo else y)
            }
        }
        fun mouthPoint(u: Double, y: Double) =
            f.point(if (teeth.isEmpty()) u else .5 + (u - .5) * 1.075, y)
        fun toPage(edge: List<Point>) = edge.map { mouthPoint(it.x, it.y) }
        val topPath = toPage(upperEdge)
        if (open) {
            val bottomPath = toPage(lowerEdge)
            aperture(topPath + bottomPath.asReversed().drop(1).dropLast(1), clear)
            stroke(bottomPath, pen * .78)
            if (teeth.isNotEmpty()) {
                // The shaded corner beside the teeth gives the mouth depth in three-quarter view.
                for ((edge, end) in listOf(teeth.first().u to leftU, teeth.last().u to rightU)) {
                    if (abs(edge - end) < .14) continue
                    val u = end + (edge - end).coerceIn(-.22, .22) * .80
                    val mid = (u + end) * .5
                    val shape =
                        listOf(
                            mouthPoint(end, upperEdge.height(end)),
                            mouthPoint(mid, upperEdge.height(mid)),
                            mouthPoint(u, upperEdge.height(u)),
                            mouthPoint(u + (end - u) * .18, lowerEdge.height(u)),
                            mouthPoint(mid, lowerEdge.height(mid)),
                        )
                    aperture(shape, ink)
                }
            }
        }
        stroke(topPath, pen)
        if (w > 15) {
            val lipPath =
                listOf(.23, .35, .49, .63, .73).map { u ->
                    val edge = lowerEdge.height(u)
                    mouthPoint(u, edge + maxOf(0.0, lip.height(u) - edge) * .65)
                }
            if (lip.height(.45) - lowerEdge.height(.45) > 3 * pen) stroke(lipPath, pen * .63)
        }
        if (teeth.isNotEmpty() && w >= 28) {
            // Short notches follow real dark interdental gaps. The tooth band stays one paint cell.
            fun gap(b: Band): Double {
                val y = b.bottom - .28 * (b.bottom - b.top)
                return (f.light(b.u - .045, y, true) + f.light(b.u + .045, y, true)) * .5 -
                    f.light(b.u, y, true)
            }
            val notches = mutableListOf<Double>()
            for (b in
                teeth
                    .filter { it.u > teeth.first().u + .075 && it.u < teeth.last().u - .055 }
                    .sortedByDescending(::gap)) {
                if (gap(b) < 6 || notches.any { abs(it - b.u) < .14 }) continue
                val hi = upperEdge.height(b.u)
                val lo = lowerEdge.height(b.u)
                if (lo - hi < 2.7 * pen) continue
                stroke(
                    listOf(mouthPoint(b.u, lo), mouthPoint(b.u - .01, lo - (lo - hi) * .34)),
                    pen * .62,
                )
                notches += b.u
                if (notches.size == 2) break
            }
        }
        return teeth.isNotEmpty() || minOf(left, right) < upperEdge.height(.5) - w * .075
    }

    companion object {
        private val leftUpper = intArrayOf(33, 246, 161, 160, 159, 158, 157, 173, 133)
        private val leftLower = intArrayOf(33, 7, 163, 144, 145, 153, 154, 155, 133)
        private val rightUpper = intArrayOf(362, 398, 384, 385, 386, 387, 388, 466, 263)
        private val rightLower = intArrayOf(362, 382, 381, 380, 374, 373, 390, 249, 263)
        private val innerUpper = intArrayOf(78, 191, 80, 81, 82, 13, 312, 311, 310, 415, 308)
        private val innerLower = intArrayOf(78, 95, 88, 178, 87, 14, 317, 402, 318, 324, 308)
        private val lowerLip = intArrayOf(61, 146, 91, 181, 84, 17, 314, 405, 321, 375, 291)
    }
}
