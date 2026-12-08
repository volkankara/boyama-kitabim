package com.boyamakitabim.app.conversion

import kotlin.math.*
import org.opencv.core.*
import org.opencv.geometry.Geometry
import org.opencv.imgproc.Imgproc

/**
 * Curves are fitted to this portrait's measured landmarks in a coordinate frame that follows head
 * roll.
 */
internal class CharacterFace(
    private val ink: Mat,
    private val photo: Mat,
    private val reference: Mat,
    private val p: List<Point>,
    private val parts: ByteArray,
    private val learned: Mat,
) {
    private fun mid(a: Point, b: Point) = Point((a.x + b.x) / 2, (a.y + b.y) / 2)

    private fun mix(a: Point, b: Point, k: Double) =
        Point(a.x + (b.x - a.x) * k, a.y + (b.y - a.y) * k)

    private val left = mid(p[33], p[133])
    private val right = mid(p[362], p[263])
    private val center = mid(left, right)
    private val span = hypot(right.x - left.x, right.y - left.y).coerceAtLeast(1.0)
    private val dx = (right.x - left.x) / span
    private val dy = (right.y - left.y) / span
    private val pen = (span * .045).roundToInt().coerceIn(2, 5)
    private val turn = FacePose.turn(p)
    private val light by lazy {
        NativeImages().use { images ->
            val gray = images.mat()
            Imgproc.cvtColor(photo, gray, Imgproc.COLOR_BGR2GRAY)
            ByteArray(PAGE_WIDTH * PAGE_HEIGHT).also { gray.get(0, 0, it) }
        }
    }

    private val referenceLight by lazy {
        NativeImages().use { images ->
            val gray = images.mat()
            Imgproc.cvtColor(reference, gray, Imgproc.COLOR_BGR2GRAY)
            ByteArray(PAGE_WIDTH * PAGE_HEIGHT).also { gray.get(0, 0, it) }
        }
    }

    private fun brightnessAt(x: Double, y: Double): Double {
        val point = onFace(x, y)
        val col = point.x.roundToInt().coerceIn(0, PAGE_WIDTH - 1)
        val row = point.y.roundToInt().coerceIn(0, PAGE_HEIGHT - 1)
        return (referenceLight[row * PAGE_WIDTH + col].toInt() and 255).toDouble()
    }

    private val black = WHITE // the ink mask uses 255 for printed black
    private val clear = Scalar.all(0.0)

    private fun onFace(x: Double, y: Double) =
        Point(center.x + span * (dx * x - dy * y), center.y + span * (dy * x + dx * y))

    private fun local(q: Point) =
        Point(
            ((q.x - center.x) * dx + (q.y - center.y) * dy) / span,
            (-(q.x - center.x) * dy + (q.y - center.y) * dx) / span,
        )

    private fun local(index: Int) = local(p[index])

    private fun at(ids: IntArray) = ids.map { p[it] }

    private fun path(
        points: List<Point>,
        closed: Boolean,
        thickness: Int = pen,
        fill: Scalar? = null,
    ) {
        val contour = faceSpline(points, closed)
        try {
            if (fill != null) Imgproc.fillPoly(ink, listOf(contour), fill)
            if (thickness > 0)
                Imgproc.polylines(ink, listOf(contour), closed, black, thickness, Imgproc.LINE_8)
        } finally {
            contour.release()
        }
    }

    fun draw() {
        if (span < 7) return
        val glasses = lensBounds()
        drawBrow(intArrayOf(70, 63, 105, 66, 107), intArrayOf(46, 53, 52, 65, 55), glasses != null)
        drawBrow(
            intArrayOf(336, 296, 334, 293, 300),
            intArrayOf(285, 295, 282, 283, 276),
            glasses != null,
        )
        if (FacePose.isProfile(p)) profileNose() else nose()
        if (abs(turn) <= .65 || !profileFeatures()) facialHair()
        if (abs(turn) > .36 && span >= 32) turnedCheek() else cheeks()
        if (glasses != null) drawGlasses(glasses)
    }

    private fun profileNose() {
        val wing = if (turn < 0) 327 else 98
        val nostril = if (turn < 0) 326 else 97
        val rim = if (turn < 0) 460 else 240
        val upperWing = if (turn < 0) 294 else 64
        val crest = if (turn < 0) 278 else 48
        // At this angle the root of the nose already shares the silhouette with the far eye.
        path(at(intArrayOf(197, 195, 5, 4, 1, 19, 2)), false, pen)
        val midRim = local(mid(p[nostril], p[rim]))
        path(
            listOf(
                p[nostril],
                onFace(midRim.x, midRim.y - .038),
                p[rim],
                onFace(midRim.x, midRim.y + .018),
            ),
            true,
            1,
            black,
        )
        path(at(intArrayOf(rim, wing, upperWing, crest)), false, maxOf(1, pen - 1))
    }

    private fun profileFeatures(): Boolean {
        val sign = if (turn < 0) 1 else -1
        val ear = local(if (sign > 0) 454 else 234)
        // Keep the learned fold only where it lies beyond the temple on the visible ear.
        NativeImages().use { m ->
            val supported = ByteArray(parts.size)
            learned.get(0, 0, supported)
            for (i in supported.indices) {
                if (supported[i].toInt() == 0) continue
                val q = local(Point((i % PAGE_WIDTH).toDouble(), (i / PAGE_WIDTH).toDouble()))
                if (
                    parts[i].toInt() !in 2..3 ||
                        sign * (q.x - ear.x) !in -0.12..0.78 ||
                        q.y - ear.y !in -0.6..0.64
                )
                    supported[i] = 0
            }
            val fold = m.emptyPage().apply { put(0, 0, supported) }
            PhotoStrokes.draw(ink, fold, 2, maxOf(9.0, span * .19), maxOf(2, pen - 1), 2, 1.7)
        }
        fun luminance(q: Point): Int =
            light[
                    q.y.toInt().coerceIn(0, PAGE_HEIGHT - 1) * PAGE_WIDTH +
                        q.x.toInt().coerceIn(0, PAGE_WIDTH - 1)]
                .toInt() and 255
        val side = if (sign > 0) 454 else 234
        val nearLip = if (sign > 0) 291 else 61
        val cheek = mix(mix(p[6], p[side], .53), p[nearLip], .24)
        val chin = mix(p[17], p[152], .7)
        val upperLip = mix(p[2], p[0], .66)
        if (luminance(cheek) - luminance(chin) < 13 || luminance(cheek) - luminance(upperLip) < 10)
            return false
        val farLip = if (sign > 0) 61 else 291
        val nearJaw = if (sign > 0) 397 else 172
        val near = local(nearLip)
        val far = local(farLip)
        val width = abs(near.x - far.x)
        val outline =
            mutableListOf(
                p[side],
                mix(p[side], p[nearJaw], .31),
                onFace(near.x + sign * .58, near.y - .24),
                onFace(near.x + sign * .24, near.y - .10),
            )
        // Follow the skin-to-moustache transition above the lip without crossing the smile.
        for (i in 6 downTo 0) {
            val u = i / 6.0
            val x = far.x + (near.x - far.x) * u
            val lipY = far.y + (near.y - far.y) * u
            val guess = lipY - width * (.16 + .18 * sin(Math.PI * u))
            val shift =
                (-4..4).maxBy { k ->
                    val y = guess + k * .02
                    brightnessAt(x, y - .055) - brightnessAt(x, y + .055) - .72 * k * k
                }
            outline += onFace(x, minOf(lipY - .11, guess + shift * .015))
        }
        outline += onFace(far.x - sign * .31, far.y - width * .19)
        path(outline, false, pen)
        return true
    }

    private fun drawBrow(top: IntArray, bottom: IntArray, glasses: Boolean) {
        val upper = ArrayList<Point>()
        val lower = ArrayList<Point>()
        val outerFirst = abs(local(top.first()).x) > abs(local(top.last()).x)
        for (i in top.indices) {
            val a = local(top[i])
            val b = local(bottom[i])
            val x = (a.x + b.x) * .5
            val mid = (a.y + b.y) * .5
            val height = abs(b.y - a.y).coerceAtLeast(.024)
            // Follow brow pigment within the landmark band. Taper the temple end more than the nose
            // end.
            val ref =
                (brightnessAt(x, mid - height * .95) + brightnessAt(x, mid + height * .95)) * .5
            var weight = 0.0
            var weighted = 0.0
            var strongest = 0.0
            for (j in -7..7) {
                val y = mid + j * height * .12
                val signal =
                    ((ref - brightnessAt(x, y)).coerceIn(0.0, 90.0) - j * j * .19).coerceAtLeast(
                        0.0
                    )
                strongest = maxOf(strongest, signal)
                weight += signal
                weighted += signal * y
            }
            val centerY =
                (if (weight > 15) mid * .12 + .88 * weighted / weight else mid) -
                    (if (glasses) .046 else .008)
            val position = if (outerFirst) i else top.lastIndex - i
            val taper =
                when (position) {
                    0 -> .12
                    1 -> .81
                    4 -> .49
                    else -> 1.0
                }
            val half = height * (.27 + .12 * (strongest / 45).coerceAtMost(1.0)) * taper
            upper += onFace(x, centerY - half)
            lower += onFace(x, centerY + half)
        }
        NativeImages().use { images ->
            val brow = images.emptyPage()
            Imgproc.fillPoly(
                brow,
                listOf(images.keep(faceSpline(upper + lower.asReversed(), true))),
                black,
            )
            val free = images.mat()
            Imgproc.dilate(ink, free, images.kernel(maxOf(3, pen or 1)))
            Core.bitwise_not(free, free)
            Core.bitwise_and(brow, free, brow)
            Core.bitwise_or(ink, brow, ink)
        }
    }

    private fun nose() {
        val a = local(98)
        val b = local(97)
        val tip = local(2)
        val c = local(326)
        val d = local(327)
        val ridge = local(197)
        if (abs(turn) > .30) {
            // In three-quarter view the nasal ridge is the projected centreline. Connecting an eye
            // socket to the far nostril puts ink across the cheek.
            val side = if (turn < 0) -1.0 else 1.0
            val bridge = local(195)
            val mid = local(5)
            val cap = local(4)
            val apex = local(1)
            val base = local(19)
            path(
                listOf(
                    onFace(bridge.x + side * .035, bridge.y + .015),
                    onFace(mid.x + side * .037, mid.y),
                    onFace(cap.x + side * .034, cap.y),
                    onFace(apex.x + side * .025, apex.y),
                    onFace(base.x, base.y + .012),
                    onFace(tip.x, tip.y + .006),
                ),
                false,
                maxOf(2, pen - 1),
            )
            val nearWing = if (side < 0) d else a
            val nearInner = if (side < 0) c else b
            path(
                listOf(
                    onFace(nearInner.x, nearInner.y + .008),
                    onFace(nearInner.x * .45 + nearWing.x * .55, nearWing.y + .012),
                    onFace(nearWing.x, nearWing.y - .012),
                    onFace(nearWing.x + side * .015, nearWing.y - .080),
                ),
                false,
                maxOf(1, pen - 1),
            )
            return
        }
        // Follow the visible side of the nose from its bridge to the wing. The opposite nostril is
        // a short accent.
        fun brightness(sign: Double): Double {
            var total = 0.0
            for (i in 0..7) {
                val q = onFace(ridge.x + sign * (.10 + i * .005), ridge.y + .09 + i * .035)
                val rgb =
                    photo.get(
                        q.y.toInt().coerceIn(0, PAGE_HEIGHT - 1),
                        q.x.toInt().coerceIn(0, PAGE_WIDTH - 1),
                    )
                total += rgb[0] * .11 + rgb[1] * .59 + rgb[2] * .30
            }
            return total
        }
        val sign = if (brightness(-1.0) < brightness(1.0)) -1.0 else 1.0
        val wing = if (sign < 0) a else d
        val inner = if (sign < 0) b else c
        val other = if (sign < 0) d else a
        val root = local(6)
        path(
            listOf(
                onFace(root.x + sign * .088, root.y + .045),
                onFace(ridge.x + sign * .095, ridge.y + .09),
                onFace((ridge.x + wing.x) * .5, wing.y - .11),
                onFace(wing.x, wing.y - .017),
                onFace(wing.x - sign * .035, wing.y + .028),
                onFace(inner.x, inner.y + .001),
                onFace(tip.x, tip.y + .033),
                onFace(tip.x - sign * .082, tip.y + .018),
            ),
            false,
            maxOf(2, pen - 1),
        )
        path(
            listOf(
                onFace(other.x, other.y - .025),
                onFace(other.x, other.y + .018),
                onFace(other.x + sign * .052, other.y + .033),
            ),
            false,
            maxOf(1, pen - 1),
        )
    }

    /** Sample the actual smile crease, which may only be visible on the near cheek. */
    private fun turnedCheek() {
        val side = if (turn < 0) 1.0 else -1.0
        val wing = local(if (side > 0) 327 else 98)
        val lip = local(if (side > 0) 291 else 61)
        val start = Point(wing.x + side * .13, wing.y - .075)
        val end = Point(lip.x + side * .21, lip.y - .08)
        val rows = 14
        val count = 13
        val points = Array(rows) { Array(count) { Point() } }
        val contrast = Array(rows) { DoubleArray(count) }
        val links = Array(rows) { IntArray(count) }
        var prior = DoubleArray(count)
        for (i in 0 until rows) {
            val t = .32 + .68 * i / (rows - 1)
            val cx = start.x + (end.x - start.x) * t + side * .105 * sin(Math.PI * t)
            val cy = start.y + (end.y - start.y) * t - .035 * sin(Math.PI * t)
            val tx = end.x - start.x + side * .105 * Math.PI * cos(Math.PI * t)
            val ty = end.y - start.y - .035 * Math.PI * cos(Math.PI * t)
            val length = hypot(tx, ty).coerceAtLeast(.01)
            val nx = ty / length
            val ny = -tx / length
            val score = DoubleArray(count)
            for (k in 0 until count) {
                val step = (k - 6) / 6.0
                val x = cx + step * .09 * nx
                val y = cy + step * .09 * ny
                points[i][k] = Point(x, y)
                val a = brightnessAt(x - nx * .06, y - ny * .06)
                val b = brightnessAt(x + nx * .06, y + ny * .06)
                val strength = (a + b) * .5 - brightnessAt(x, y) + abs(a - b) * .16
                contrast[i][k] = strength
                val localScore = strength - 2.8 * step * step
                val j =
                    if (i == 0) 0 else prior.indices.maxBy { prior[it] - .62 * (it - k) * (it - k) }
                links[i][k] = j
                score[k] = localScore + if (i == 0) 0.0 else prior[j] - .62 * (j - k) * (j - k)
            }
            prior = score
        }
        var k = prior.indices.maxBy { prior[it] }
        val curve = Array(rows) { Point() }
        val confidence = DoubleArray(rows)
        for (i in rows - 1 downTo 0) {
            curve[i] = points[i][k]
            confidence[i] = contrast[i][k]
            k = links[i][k]
        }
        if (confidence.sorted()[rows / 2] < 7.0) return
        val begin = (0 until rows).firstOrNull { confidence[it] > 7.0 } ?: return
        val last = (rows - 1 downTo begin).first { confidence[it] > 7.0 }
        if (last - begin < 7) return
        val detail = ArrayList<Point>()
        for (i in begin..last step 2) {
            val a = curve[maxOf(begin, i - 1)]
            val b = curve[i]
            val c = curve[minOf(last, i + 1)]
            detail += onFace((a.x + 2 * b.x + c.x) * .25, (a.y + 2 * b.y + c.y) * .25)
        }
        if (detail.size >= 3) path(detail, false, maxOf(1, pen - 2))
    }

    private fun cheeks() =
        NativeImages().use { images ->
            val source = ByteArray(parts.size)
            learned.get(0, 0, source)
            val noseX = local(2).x
            for (side in listOf(-1, 1)) {
                val supported = ByteArray(parts.size)
                val low = local(17).y + .12
                for (i in source.indices) {
                    if (source[i].toInt() == 0 || parts[i].toInt() != 3) continue
                    val q = local(Point((i % PAGE_WIDTH).toDouble(), (i / PAGE_WIDTH).toDouble()))
                    val u = side * (q.x - noseX)
                    if (q.y in .56..low && u in 0.34..0.68) supported[i] = -1
                }
                val edge = images.emptyPage().apply { put(0, 0, supported) }
                PhotoStrokes.draw(
                    ink,
                    edge,
                    1,
                    span * .31,
                    maxOf(2, pen - 1),
                    maxOf(2, pen),
                    maxOf(1.5, span * .028),
                )
            }
        }

    private data class Lens(
        val x0: Double,
        val x1: Double,
        val y0: Double,
        val y1: Double,
        val upperLeft: Double,
        val upperRight: Double,
        val lowerLeft: Double,
        val lowerRight: Double,
    )

    private fun lensBounds(): List<Lens>? {
        val sides = listOf(ArrayList<Point>(), ArrayList<Point>())
        for (y in
            maxOf(0, (center.y - span * .8).toInt())..minOf(
                    PAGE_HEIGHT - 1,
                    (center.y + span * .8).toInt(),
                )) {
            for (x in
                maxOf(0, (center.x - span * 1.3).toInt())..minOf(
                        PAGE_WIDTH - 1,
                        (center.x + span * 1.3).toInt(),
                    )) {
                if (parts[y * PAGE_WIDTH + x].toInt() != 5) continue
                val q = local(Point(x.toDouble(), y.toDouble()))
                if (abs(q.x) in .07..1.04 && q.y in -0.43..0.56) sides[if (q.x < 0) 0 else 1].add(q)
            }
        }
        val result = ArrayList<Lens>()
        for ((i, samples) in sides.withIndex()) {
            if (samples.size < maxOf(6, (span * span * .012).toInt())) return null
            val xs = samples.map { it.x }.sorted()
            val ys = samples.map { it.y }.sorted()
            fun quant(a: List<Double>, f: Double) = a[((a.size - 1) * f).toInt()]
            if (quant(xs, .97) - quant(xs, .03) < .32 || quant(ys, .12) > .008) return null
            val x = if (i == 0) -.50 else .50
            val x0 = quant(xs, .035).coerceIn(x - .54, x - .28)
            val x1 = quant(xs, .965).coerceIn(x + .28, x + .54)
            val y0 = quant(ys, .055).coerceIn(-.40, -.15)
            val y1 = quant(ys, .95).coerceIn(.24, .53)
            fun rim(lo: Double, hi: Double, top: Boolean): Double {
                val ysInBand =
                    samples.filter { (it.x - x0) / (x1 - x0) in lo..hi }.map { it.y }.sorted()
                if (ysInBand.size < 3) return if (top) y0 else y1 - .055
                return if (top) quant(ysInBand, .06).coerceIn(y0 - .09, y0 + .13)
                else if (quant(ysInBand, .94) < .14) y1 - .085
                else quant(ysInBand, .94).coerceIn(y1 - .22, y1 + .045)
            }
            result.add(
                Lens(
                    x0,
                    x1,
                    y0,
                    y1,
                    rim(.04, .26, true),
                    rim(.74, .96, true),
                    rim(.12, .31, false),
                    rim(.69, .88, false),
                )
            )
        }
        return result
    }

    private fun drawGlasses(pair: List<Lens>) {
        for (lens in pair) {
            val w = lens.x1 - lens.x0
            val h = lens.y1 - lens.y0
            fun pt(u: Double, y: Double) = onFace(lens.x0 + w * u, y)
            path(
                listOf(
                    pt(.045, lens.upperLeft + .025),
                    pt(.22, lens.upperLeft),
                    pt(.53, lens.y0),
                    pt(.82, lens.upperRight),
                    pt(.975, lens.upperRight + .045),
                    pt(.955, lens.y0 + h * .56),
                    pt(.82, lens.lowerRight),
                    pt(.52, lens.y1),
                    pt(.205, lens.lowerLeft),
                    pt(.065, lens.y0 + h * .67),
                ),
                true,
                pen + 1,
            )
        }
        val l = pair[0]
        val r = pair[1]
        path(
            listOf(
                onFace(l.x1, l.y0 + .10),
                onFace((l.x1 + r.x0) * .5, (l.y0 + r.y0) * .5 + .055),
                onFace(r.x0, r.y0 + .10),
            ),
            false,
            pen,
        )
    }

    private fun facialHair() =
        NativeImages().use { images ->
            val data = light
            val cheeks = ArrayList<Int>()
            for (side in listOf(-1, 1)) for (j in 0..5) for (i in 0..5) {
                val pt = onFace(side * (.31 + .032 * i), .29 + .026 * j)
                val pos =
                    pt.y.toInt().coerceIn(0, PAGE_HEIGHT - 1) * PAGE_WIDTH +
                        pt.x.toInt().coerceIn(0, PAGE_WIDTH - 1)
                if (parts[pos].toInt() == 3) cheeks.add(data[pos].toInt() and 255)
            }
            if (cheeks.size < 12) return@use
            cheeks.sort()
            val skin = cheeks[cheeks.size / 2]
            val maxDark = minOf(skin * .70, skin - 25.0)
            val upper = local(0)
            val chin = local(152)
            val nose = local(2)
            val lip = local(17)
            val mouthLeft = local(61)
            val mouthRight = local(291)
            val region = ByteArray(data.size)
            val eligible = IntArray(3)
            for (y in
                maxOf(0, (center.y - span * .5).toInt())..minOf(
                        PAGE_HEIGHT - 1,
                        (center.y + span * 2.1).toInt(),
                    )) {
                for (x in
                    maxOf(0, (center.x - span * 1.2).toInt())..minOf(
                            PAGE_WIDTH - 1,
                            (center.x + span * 1.2).toInt(),
                        )) {
                    val i = y * PAGE_WIDTH + x
                    if (parts[i].toInt() != 3) continue
                    val q = local(Point(x.toDouble(), y.toDouble()))
                    val u = abs(q.x - upper.x)
                    val moustache =
                        q.y > nose.y - 0.016 &&
                            q.y < upper.y + 0.035 + u * 0.15 &&
                            q.x > mouthLeft.x - 0.075 &&
                            q.x < mouthRight.x + 0.075
                    val beard = q.y > lip.y + 0.055 && q.y < chin.y + 0.025 && u < 0.62
                    if (moustache || beard) {
                        val type = if (moustache) 1 else 2
                        eligible[type]++
                        if ((data[i].toInt() and 255) <= maxDark) region[i] = type.toByte()
                    }
                }
            }
            val masks = images.emptyPage().apply { put(0, 0, region) }
            for (label in 1..2) {
                val mask = images.equalsLabel(masks, label)
                val fraction = Core.countNonZero(mask).toDouble() / maxOf(1, eligible[label])
                if (fraction < (if (label == 1) .53 else .60)) continue
                Imgproc.morphologyEx(
                    mask,
                    mask,
                    Imgproc.MORPH_CLOSE,
                    images.kernel(maxOf(3, (span * .055).toInt() or 1)),
                )
                val count = Core.countNonZero(mask)
                val minArea = span * span * (if (label == 1) .032 else .105)
                if (count < minArea) continue
                val box = Geometry.boundingRect(mask)
                if (box.width < span * (if (label == 1) .42 else .54)) continue
                val shapes = images.emptyPage()
                fillShapes(shapes, mask, 255, minArea * .45, maxOf(1.1, span * .018))
                if (label == 1) {
                    // Keep a white separation between a moustache and a closed mouth at small print
                    // sizes.
                    val halo = images.mat()
                    Imgproc.dilate(shapes, halo, images.kernel(maxOf(5, (pen + 2) or 1)))
                    ink.setTo(clear, halo)
                }
                if (label == 1 && box.height < 11) {
                    Core.bitwise_or(ink, shapes, ink)
                    continue
                }
                ink.setTo(clear, shapes)
                Imgproc.morphologyEx(
                    shapes,
                    shapes,
                    Imgproc.MORPH_GRADIENT,
                    images.kernel(maxOf(3, pen or 1)),
                )
                Core.bitwise_or(ink, shapes, ink)
            }
        }
}
