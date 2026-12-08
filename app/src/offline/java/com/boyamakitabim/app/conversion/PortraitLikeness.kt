package com.boyamakitabim.app.conversion

import kotlin.math.*
import org.opencv.core.*
import org.opencv.imgproc.Imgproc

/** A photographic fit for the visible eyelids, brows and mouth, drawn on the native page. */
internal class PortraitLikeness(
    private val page: FramedPortrait,
    private val p: List<Point>,
    private val m: NativeImages,
    private val pupils: Mat? = null,
) {
    private val tones = PhotoTones(page.reference)
    private val ink = m.keep(Mat.zeros(ART, CvType.CV_8U))
    val featureKinds=m.keep(Mat.zeros(ART,CvType.CV_8U))
    private val erase = m.keep(Mat.zeros(ART, CvType.CV_8U))
    private val outer = ByteArray(ART_W * ART_H).also { page.silhouette.get(0, 0, it) }
    private val pen = (page.bounds.height * .00185).coerceIn(1.6, 3.8)
    private val pose = FacePose.turn(p)

    private fun visible(q: Point) =
        q.x in 0.0..(ART_W - 1.0) &&
            q.y in 0.0..(ART_H - 1.0) &&
            outer[q.y.toInt() * ART_W + q.x.toInt()].toInt() != 0

    private fun curve(q: List<Point>, width: Double = pen) =
        FeatureCurves.tapered(ink, q, width, WHITE)

    private fun fill(q: List<Point>, mat: Mat = ink) =
        VectorPaths.fill(mat, VectorPaths.smooth(q, true), WHITE)

    private fun mesh(axis: FeatureAxis, ids: IntArray) =
        ids.map { axis.local(p[it]) }.sortedBy { it.x }

    private fun pointSet(a: Double, b: Double, n: Int) = List(n) { a + (b - a) * it / (n - 1) }

    private fun median(a: List<Double>) = a.sorted()[a.size / 2]

    private fun smooth(q: List<Point>, eps: Double) = VectorPaths.simplify(q, false, eps)

    private var predictedInk: ByteArray? = null

    private fun neural(q: Point): Double {
        val a = predictedInk ?: return 0.0
        val x = q.x.roundToInt().coerceIn(0, ART_W - 1)
        val y = q.y.roundToInt().coerceIn(0, ART_H - 1)
        return 255.0 - (a[y * ART_W + x].toInt() and 255)
    }

    // Follow one continuous model ridge between the two anatomical corners. This produces one
    // aperture even if the local model draws several broken lashes or individual teeth.
    private fun fitLid(
        f: FeatureAxis,
        us: List<Double>,
        ys: List<Double>,
        lower: Boolean,
        radius: Double,
    ): List<Double> {
        if (predictedInk == null) return ys
        val guide = us.indices.map { f.at(us[it], ys[it]) }
        val d = (f.width * .044).coerceIn(1.6, 5.8) * (if (lower) 1 else -1)
        val fitted =
            FeatureCurves.trace(guide, radius.coerceIn(1.6, 10.5), 1.0, true) { q, _, _ ->
                    val outer = Point(q.x - f.dy * d, q.y + f.dx * d)
                    .46 * neural(q) - .34 * neural(outer)
                }
                .map(f::local)
        return us.indices.map { i ->
            if (i == 0 || i == us.lastIndex) ys[i]
            else
                .26 * ys[i] +
                    .74 * (.18 * fitted[i - 1].y + .64 * fitted[i].y + .18 * fitted[i + 1].y)
        }
    }

    fun draw(facePrior: Mat? = null) {
        predictedInk = facePrior?.let { v -> ByteArray(ART_W * ART_H).also { v.get(0, 0, it) } }
        val smile = mouth()
        val left = FeatureAxis(p[33], p[133])
        val right = FeatureAxis(p[362], p[263])
        fun drawEye(
            axis: FeatureAxis,
            upper: IntArray,
            lower: IntArray,
            iris: Int,
            browTop: IntArray,
            browBase: IntArray,
        ) {
            if (axis.width < 4 || !visible(p[iris]) || !visible(axis.at(.48, 0.0))) return
            eye(axis, upper, lower, iris)
            eyebrow(axis, browTop, browBase)
        }
        drawEye(
            left,
            leftUpper,
            leftLower,
            468,
            intArrayOf(70, 63, 105, 66, 107),
            intArrayOf(46, 53, 52, 65, 55),
        )
        drawEye(
            right,
            rightUpper,
            rightLower,
            473,
            intArrayOf(336, 296, 334, 293, 300),
            intArrayOf(285, 295, 282, 283, 276),
        )
        noseAndCheek(smile)
        if (facePrior != null) CloseUpFace.apply(facePrior, ink, p)
        val mask = m.keep(page.silhouette.clone())
        val rims = m.equalsLabel(page.classes, 5)
        Imgproc.morphologyEx(rims, rims, Imgproc.MORPH_GRADIENT, m.kernel(3))
        mask.setTo(BLACK, rims)
        Core.bitwise_and(ink, mask, ink)
        Imgproc.erode(mask, mask, m.kernel(7))
        Core.bitwise_and(erase, mask, erase)
    }

    private val negative by lazy { m.mat().also { Core.bitwise_not(ink, it) } }

    fun applyTo(paper: Mat) {
        paper.setTo(WHITE, erase)
        Core.min(paper, negative, paper)
    }

    fun guide(): Mat {
        val result = m.keep(page.reference.clone())
        val colour = m.keep(Mat(ART, CvType.CV_8UC3, Scalar(175.0, 70.0, 16.0)))
        colour.copyTo(result, ink)
        return result
    }

    // Keep photographic evidence inside the landmark ribbon. The smile fold outside the
    // temporal canthus must never be interpreted as a continuation of the upper lid.
    private fun eye(f: FeatureAxis, up: IntArray, low: IntArray, iris: Int) {
        val w = f.width
        val top = mesh(f, up)
        val base = mesh(f, low)
        val us = pointSet(0.0, 1.0, 9)
        val predicted = us.map { FeatureCurves.height(top, it) }
        val gap = us.mapIndexed { i, u -> maxOf(0.0, FeatureCurves.height(base, u) - predicted[i]) }
        val irisU = f.local(p[iris]).x.coerceIn(.19, .81)
        val d = (w * .069).coerceIn(1.3, 4.5)
        fun lash(u: Double, v: Double) =
            tones.light(f.at(u, v - d)) - tones.light(f.at(u, v + d * .28))
        val opticalTop =
            us.mapIndexed { i, u ->
                val r = (w * .080).coerceIn(1.4, 5.2).toInt()
                val best = (-r..r).maxBy { o -> lash(u, predicted[i] + o) - 1.35 * abs(o) }
                predicted[i] + .68 * best * sin(PI * u)
            }
        val topY = fitLid(f, us, opticalTop, false, w * .19)
        val closed = gap.max() < maxOf(1.2, w * .029)
        val lid = us.mapIndexed { i, u -> f.at(u, topY[i]) }
        if (closed) {
            curve(lid, (w * .067).coerceIn(1.5, pen * 1.6))
            return
        }
        val opticalBottom =
            us.mapIndexed { i, u ->
                topY[i] + maxOf(gap[i] * 1.27, w * .166 * sin(PI * u).coerceAtLeast(0.0))
            }
        val fittedBottom = fitLid(f, us, opticalBottom, true, w * .13)
        val bottomY =
            us.indices.map { i ->
                maxOf(fittedBottom[i], topY[i] + w * .105 * sin(PI * us[i]).coerceAtLeast(0.0))
            }
        val lower = us.mapIndexed { i, u -> f.at(u, bottomY[i]) }
        val outline = lid + lower.asReversed().drop(1).dropLast(1)
        val mask = m.keep(Mat.zeros(ART, CvType.CV_8U))
        fill(outline, mask)
        featureKinds.setTo(Scalar.all(1.0),mask)
        Core.bitwise_or(erase, mask, erase)
        val topLine = us.indices.map { Point(us[it], topY[it]) }
        val bottomLine = us.indices.map { Point(us[it], bottomY[it]) }
        fun center(u: Double) =
            .55 * FeatureCurves.height(topLine, u) + .45 * FeatureCurves.height(bottomLine, u)
        val gaze =
            pointSet(maxOf(.13, irisU - .20), minOf(.87, irisU + .20), 19).maxBy { u ->
                val v = center(u)
                (tones.light(f.at(u - .13, v)) + tones.light(f.at(u + .13, v))) * .33 -
                    tones.light(f.at(u, v)) + .12 * neural(f.at(u, v)) - .60 * w * abs(u - irisU)
            }
        val pupil = m.keep(Mat.zeros(ART, CvType.CV_8U))
        val radius =
            (distance(p[iris + 1], p[iris + 3]) * .39)
                .coerceIn(.094 * w, .162 * w)
                .coerceAtLeast(1.65)
        Imgproc.circle(
            pupil,
            f.at(gaze, center(gaze)),
            radius.roundToInt(),
            WHITE,
            -1,
            Imgproc.LINE_AA,
        )
        Core.bitwise_and(pupil, mask, pupil)
        pupils?.let { Core.max(it, pupil, it) }
        Core.max(ink, pupil, ink)
        VectorPaths.stroke(ink, PenCurve(outline, true), (w * .034).coerceIn(1.0, 2.35), WHITE)
        curve(lid, (w * .079).coerceIn(1.8, pen * 1.85))
    }

    private fun measuredFold(
        guide: List<Point>,
        radius: Double,
        flank: Double,
        width: Double,
        minScore: Double,
    ) {
        val d = flank.coerceIn(1.6, 7.0)
        fun evidence(q: Point, n: Point): Double {
            if (!visible(q)) return -99.0
            val a = Point(q.x + n.x * d, q.y + n.y * d)
            val b = Point(q.x - n.x * d, q.y - n.y * d)
            return (tones.light(a) + tones.light(b)) * .5 - tones.light(q)
        }
        val line =
            FeatureCurves.trace(guide, radius.coerceIn(2.0, 15.0), 1.2) { q, n, _ ->
                evidence(q, n)
            }
        val scores =
            line.indices.map { i ->
                val a = line[maxOf(0, i - 1)]
                val b = line[minOf(line.lastIndex, i + 1)]
                val norm = distance(a, b).coerceAtLeast(.01)
                evidence(line[i], Point((a.y - b.y) / norm, (b.x - a.x) / norm))
            }
        if (median(scores) < minScore || scores.count { it > minScore * .6 } < scores.size * .63)
            return
        val a = scores.indexOfFirst { it >= minScore * .54 }
        val b = scores.indexOfLast { it >= minScore * .54 }
        if (b > a + 3) curve(smooth(line.subList(a, b + 1), 1.45), width)
    }

    private fun eyebrow(axis: FeatureAxis, upper: IntArray, lower: IntArray) {
        val w = axis.width
        if (w < 6) return
        val hi = mesh(axis, upper)
        val lo = mesh(axis, lower)
        val us = pointSet(minOf(hi.first().x, lo.first().x), maxOf(hi.last().x, lo.last().x), 19)
        val tops = ArrayList<Point>()
        val lows = ArrayList<Point>()
        for ((i, u) in us.withIndex()) {
            val a = FeatureCurves.height(hi, u)
            val b = FeatureCurves.height(lo, u)
            val mid = (a + b) * .5
            val r = (w * .23).coerceIn(3.0, 17.0)
            val values =
                (floor(minOf(a, b) - r).toInt()..ceil(maxOf(a, b) + r * .6).toInt()).filter {
                    visible(axis.at(u, it.toDouble()))
                }
            if (values.size < 3) continue
            val skin =
                .55 * tones.light(axis.at(u, minOf(a, b) - r * 1.45)) +
                    .45 * tones.light(axis.at(u, maxOf(a, b) + r * .90))
            val by =
                values.maxBy { v ->
                    skin - tones.light(axis.at(u, v.toDouble())) - .12 * abs(v - mid)
                }
            val contrast = skin - tones.light(axis.at(u, by.toDouble()))
            val cutoff = skin - maxOf(8.0, contrast * .43)
            var y0 = by
            var y1 = by
            while (y0 > values.first() && tones.light(axis.at(u, y0 - 1.0)) < cutoff) y0--
            while (y1 < values.last() && tones.light(axis.at(u, y1 + 1.0)) < cutoff) y1++
            val center = if (contrast > 8) (y0 + y1) * .44 + mid * .12 else mid
            val breadth = if (contrast > 8) (y1 - y0) * .69 else abs(b - a) * .48
            val half =
                breadth.coerceIn(1.6, maxOf(2.0, w * .24)) *
                    .5 *
                    (.18 + .82 * sin(PI * i / us.lastIndex).coerceAtLeast(0.0).pow(.60))
            tops += axis.at(u, center - half)
            lows += axis.at(u, center + half)
        }
        if (tops.size >= 4) fill(smooth(tops, 1.2) + smooth(lows, 1.2).asReversed())
    }

    private fun mouth(): Boolean {
        val measured = FeatureAxis(p[61], p[291])
        val widen = if (pose < 0) -.16 * abs(pose) else -.035
        val extend = if (pose > 0) .16 * abs(pose) else .035
        val f = FeatureAxis(measured.at(widen, 0.0), measured.at(1.0 + extend, 0.0))
        val w = f.width
        if (w < 5) return false
        val up = mesh(f, innerUpper)
        val low = mesh(f, innerLower)
        val outer = mesh(f, lowerLip)
        val us = pointSet(0.0, 1.0, 11)
        val top = us.map { FeatureCurves.height(up, it) }
        val bottom = us.map { FeatureCurves.height(low, it) }
        val gape = us.indices.maxOf { bottom[it] - top[it] }
        val gapOpen = gape > maxOf(2.25, w * .069)
        fun closedLip() {
            val middle =
                us.mapIndexed { i, u ->
                    val predicted = (top[i] + bottom[i]) * .5
                    val radius = (w * .043).coerceIn(1.0, 4.4).toInt()
                    val shift =
                        (-radius..radius).minBy { v ->
                            tones.light(f.at(u, predicted + v)) + abs(v) * 2
                        }
                    f.at(u, predicted + .65 * shift)
                }
            curve(middle, (w * .041).coerceIn(1.6, 3.9))
        }
        if (!gapOpen) {
            closedLip()
            return top[5] > w * .042
        }
        // Retain both measured commissures even if a tooth is in shadow. At most one
        // closed enamel band; never turn the brightest central tooth into the entire mouth.
        val enamel =
            us.mapIndexed { i, u ->
                val a = top[i]
                val b = bottom[i]
                val r = (w * .05).coerceIn(1.1, 5.4)
                val first = floor(a - r).toInt()
                val last = ceil(maxOf(a, b) + r).toInt()
                val values = (first..last).map { v -> tones.enamel(f.at(u, v.toDouble())) }
                val peak = values.max()
                val around =
                    .5 * (tones.enamel(f.at(u, a - r * 2.1)) + tones.enamel(f.at(u, b + r * 2.4)))
                if (peak - around < 14 || peak < 48 || i == 0 || i == us.lastIndex) null
                else {
                    val threshold = around + .51 * (peak - around)
                    var x = values.indexOf(peak)
                    var y = x
                    while (x > 0 && values[x - 1] >= threshold) x--
                    while (y < values.lastIndex && values[y + 1] >= threshold) y++
                    if (y - x < 1) null else (first + x).toDouble() to (first + y).toDouble()
                }
            }
        val toothy = enamel.count { it != null } >= 3
        fun smoothAt(vals: List<Double>, i: Int): Double {
            if (i == 0 || i == vals.lastIndex) return vals[i]
            return .23 * vals[i - 1] + .54 * vals[i] + .23 * vals[i + 1]
        }
        val high =
            us.indices.map { i ->
                if (i == 0 || i == us.lastIndex) 0.0
                else enamel[i]?.let { .64 * top[i] + .36 * it.first } ?: top[i]
            }
        val deep =
            us.indices.map { i ->
                if (i == 0 || i == us.lastIndex) 0.0
                else
                    maxOf(
                        high[i] + sin(PI * us[i]) * w * .115,
                        enamel[i]?.let { .55 * bottom[i] + .45 * it.second } ?: bottom[i],
                    )
            }
        val topRidge = fitLid(f, us, us.indices.map { smoothAt(high, it) }, false, w * .13)
        val lowerRidge = fitLid(f, us, us.indices.map { smoothAt(deep, it) }, true, w * .13)
        val roof = us.mapIndexed { i, u -> f.at(u, topRidge[i]) }
        val floor =
            us.mapIndexed { i, u ->
                f.at(u, maxOf(lowerRidge[i], topRidge[i] + sin(PI * u) * w * .082))
            }
        val mouth = roof + floor.asReversed().drop(1).dropLast(1)
        fill(mouth, erase)
        val oral=m.keep(Mat.zeros(ART,CvType.CV_8U))
        fill(mouth,oral)
        featureKinds.setTo(Scalar.all(3.0),oral)
        if(toothy){
            val measured=us.indices.map{i->
                val lower=enamel[i]?.second
                if(lower==null) lowerRidge[i] else lower.coerceIn(topRidge[i],maxOf(topRidge[i],lowerRidge[i]))
            }
            val darkBelow=us.indices.count{lowerRidge[it]-measured[it]>maxOf(3.0,w*.045)}>=3
            if(darkBelow){
                val edge=us.mapIndexed{i,u->f.at(u,smoothAt(measured,i))}
                val band=m.keep(Mat.zeros(ART,CvType.CV_8U))
                fill(roof+edge.asReversed(),band)
                Core.bitwise_and(band,oral,band)
                featureKinds.setTo(Scalar.all(2.0),band)
            }else featureKinds.setTo(Scalar.all(2.0),oral)
        }
        VectorPaths.stroke(ink, PenCurve(mouth, true), (w * .029).coerceIn(1.4, 3.65), WHITE)
        curve(roof, (w * .036).coerceIn(1.6, 4.15))
        if (toothy) {
            // A single supported notch describes a gap or a shadow between teeth without
            // splitting the smile into tooth-sized colouring compartments.
            val notch =
                (2..us.lastIndex - 2).maxByOrNull { i ->
                    val y = .38 * topRidge[i] + .62 * lowerRidge[i]
                    val u = us[i]
                    .5 * (tones.enamel(f.at(u - .042, y)) + tones.enamel(f.at(u + .042, y))) -
                        tones.enamel(f.at(u, y))
                }
            if (notch != null) {
                val i = notch
                val u = us[i]
                val y = .38 * topRidge[i] + .62 * lowerRidge[i]
                val contrast =
                    .5 * (tones.enamel(f.at(u - .042, y)) + tones.enamel(f.at(u + .042, y))) -
                        tones.enamel(f.at(u, y))
                if (contrast > 12 && lowerRidge[i] - topRidge[i] > 5.5) {
                    val start = mixPoint(roof[i], floor[i], .57)
                    fill(
                        listOf(f.at(u - .018, lowerRidge[i]), start, f.at(u + .022, lowerRidge[i]))
                    )
                }
            }
            for ((i, j) in listOf(0 to 1, us.lastIndex to us.lastIndex - 1)) {
                fill(listOf(roof[i], roof[j], mixPoint(roof[j], floor[j], .45), floor[j]))
            }
        } else if (gape > w * .14) {
            val inner =
                us.mapIndexed { i, u -> f.at(u, smoothAt(high, i) * .78 + smoothAt(deep, i) * .22) }
            fill(roof + inner.asReversed())
        }
        val bow =
            us.mapIndexed { i, u ->
                val v =
                    deep[i] +
                        ((FeatureCurves.height(outer, u) - deep[i]) * .65).coerceIn(0.0, w * .16) *
                            sin(PI * u)
                f.at(u, v)
            }
        if (w > 58 && us.indices.maxOf { distance(bow[it], floor[it]) } > pen * 2.6)
            curve(bow.subList(2, bow.size - 2), pen * .86)
        return toothy || high[5] > w * .048
    }

    private fun noseAndCheek(smiling: Boolean) {
        val turned = abs(pose) > .25
        val nearRight = pose < 0
        val wing = if (nearRight) 327 else 98
        val high = if (nearRight) 278 else 48
        val span = distance(p[98], p[327]).coerceAtLeast(12.0)
        fun nostril(right: Boolean) {
            val base = p[if (right) 326 else 97]
            val outer = p[if (right) 327 else 98]
            val tip = p[2]
            val end = mixPoint(base, outer, .85)
            val mid = mixPoint(tip, end, .53)
            val sign = if (right) 1.0 else -1.0
            val bounds =
                listOf(
                    mixPoint(tip, mid, .45),
                    Point(mid.x, mid.y - span * .04),
                    end,
                    Point(end.x + sign * span * .035, end.y - span * .052),
                )
            val guide = FeatureCurves.regular(VectorPaths.smooth(bounds, false), 2.6)
            val fit =
                FeatureCurves.trace(guide, (span * .058).coerceIn(1.1, 4.0), 1.2, true) { q, _, _ ->
                    .45 *
                        (tones.light(Point(q.x, q.y - span * .045)) +
                            tones.light(Point(q.x, q.y + span * .045))) - tones.light(q)
                }
            curve(smooth(fit, 1.25), pen * 1.55)
        }
        nostril(nearRight)
        if (!turned) {
            nostril(!nearRight)
            val shadowRight = tones.light(p[327]) < tones.light(p[98])
            val side = if (shadowRight) 1.0 else -1.0
            val a = mixPoint(p[6], p[195], .42)
            val b = p[5]
            val tip = p[1]
            val arch =
                listOf(
                    Point(a.x + side * span * .14, a.y),
                    Point(b.x + side * span * .19, b.y),
                    Point(tip.x + side * span * .24, tip.y - span * .07),
                    mixPoint(p[2], p[if (shadowRight) 327 else 98], .63),
                )
            curve(arch, pen * 1.04)
        }
        if (turned) {
            val bridge =
                FeatureCurves.regular(
                    VectorPaths.smooth(
                        listOf(mixPoint(p[168], p[6], .45), p[197], p[195], p[5], p[4], p[1]),
                        false,
                    ),
                    3.0,
                )
            val front = if (nearRight) -1 else 1
            val slope =
                FeatureCurves.trace(bridge, (span * .10).coerceIn(3.0, 8.0), 1.2) { q, _, _ ->
                    val off = span * .09
                    val across =
                        tones.light(Point(q.x - front * off, q.y)) -
                            tones.light(Point(q.x + front * off, q.y))
                    if (visible(Point(q.x + front * off * .65, q.y))) across * .7 else -70.0
                }
            val inside = slope.takeWhile { q -> visible(Point(q.x + front * span * .075, q.y)) }
            if (inside.size > 5) curve(smooth(inside, 1.4), pen * .92)
        }
        if (smiling && span > 36) {
            val mouth = if (nearRight) 291 else 61
            val k = if (nearRight) 1 else -1
            val a = mixPoint(p[high], p[wing], .30)
            val b = p[mouth]
            val w = distance(p[61], p[291])
            val guide =
                listOf(
                    Point(a.x + k * w * .07, a.y + w * .025),
                    Point(a.x + (b.x - a.x) * .63 + k * w * .10, a.y + (b.y - a.y) * .41),
                    Point(b.x + k * w * .13, b.y - w * .11),
                    Point(b.x + k * w * .095, b.y + w * .16),
                )
            measuredFold(
                FeatureCurves.regular(VectorPaths.smooth(guide, false), 3.1),
                w * .14,
                w * .09,
                pen * 1.10,
                5.5,
            )
        }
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
