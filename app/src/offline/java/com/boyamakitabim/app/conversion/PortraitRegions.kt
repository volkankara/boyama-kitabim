package com.boyamakitabim.app.conversion

import kotlin.math.*
import org.opencv.core.*
import org.opencv.geometry.Geometry
import org.opencv.imgproc.Imgproc

/** IDs 0–5 are the MediaPipe classes. 6 is facial hair and 8–11 are local garment colours. */
internal class PortraitRegions(private val page: FramedPortrait, private val m: NativeImages) {
    val zones = m.keep(page.classes.clone())
    private val lab = m.mat()
    private val gray = m.mat()
    private val skin = m.equalsLabel(page.classes, 2)
    private val clothes = m.equalsLabel(page.classes, 4)
    val hair = m.equalsLabel(page.classes, 1)
    val beard = m.keep(Mat.zeros(ART, CvType.CV_8U))
    val hands = m.keep(Mat.zeros(ART, CvType.CV_8U))
    val handLines = ArrayList<PenCurve>()
    var heldObject: PenCurve? = null
        private set

    val hairLines = ArrayList<PenCurve>()
    val buttons = ArrayList<Pair<Point, Double>>()
    private val size = ART_W * ART_H
    private val colours = ByteArray(size * 3)

    init {
        Imgproc.cvtColor(page.reference, lab, Imgproc.COLOR_BGR2Lab)
        Imgproc.GaussianBlur(lab, lab, Size(0.0, 0.0), 3.1)
        lab.get(0, 0, colours)
        Imgproc.cvtColor(page.reference, gray, Imgproc.COLOR_BGR2GRAY)
    }

    private fun channel(i: Int, c: Int) = colours[3 * i + c].toInt() and 255

    private fun colourDistance(i: Int, c: DoubleArray): Double {
        val l = channel(i, 0) - c[0]
        val a = channel(i, 1) - c[1]
        val b = channel(i, 2) - c[2]
        return l * l + 1.15 * (a * a + b * b)
    }

    private fun clusters(mask: Mat, k: Int): List<DoubleArray> {
        val region = ByteArray(size).also { mask.get(0, 0, it) }
        val samples =
            (region.indices step 31).filter { region[it].toInt() != 0 }.sortedBy { channel(it, 0) }
        if (samples.size < k * 4) return emptyList()
        val centers =
            MutableList(k) { n ->
                val i = samples[((n + .5) * samples.size / k).toInt()]
                DoubleArray(3) { c -> channel(i, c).toDouble() }
            }
        repeat(8) {
            val sums = Array(k) { DoubleArray(4) }
            for (i in samples) {
                val j = centers.indices.minBy { colourDistance(i, centers[it]) }
                val sum = sums[j]
                for (c in 0..2) sum[c] += channel(i, c).toDouble()
                sum[3]++
            }
            for (j in centers.indices) if (sums[j][3] > 0)
                for (c in 0..2) centers[j][c] = sums[j][c] / sums[j][3]
        }
        return centers.sortedBy { it[0] }
    }

    fun clothing(learned: Mat? = null) {
        val centers = clusters(clothes, 4)
        if (centers.isEmpty()) return
        val bytes = ByteArray(size).also { zones.get(0, 0, it) }
        val smooth = m.mat()
        Imgproc.GaussianBlur(lab, smooth, Size(0.0, 0.0), 8.0)
        val broad = ByteArray(size * 3).also { smooth.get(0, 0, it) }
        for (i in bytes.indices) if (bytes[i].toInt() == 4) {
            var best = 0
            var dist = Double.MAX_VALUE
            for (j in centers.indices) {
                val c = centers[j]
                val dl = (broad[3 * i].toInt() and 255) - c[0]
                val da = (broad[3 * i + 1].toInt() and 255) - c[1]
                val db = (broad[3 * i + 2].toInt() and 255) - c[2]
                val d = dl * dl + 1.15 * (da * da + db * db)
                if (d < dist) {
                    dist = d
                    best = j
                }
            }
            bytes[i] = (8 + best).toByte()
        }
        val neutralCoat = centers.count { abs(it[1] - 128) + abs(it[2] - 128) < 24 } >= 3
        val preserveCoat =
            (learned == null || neutralCoat) &&
                GarmentPanels.separate(page, clothes, lab, bytes, centers)
        if (
            !preserveCoat &&
                (learned == null || !FabricRegions.fit(clothes, learned, colours, bytes))
        ) {
            val merged = IntArray(4) { 8 + it }
            for (j in 1..3) {
                val a = centers[j - 1]
                val b = centers[j]
                val neutral =
                    maxOf(abs(a[1] - 128), abs(a[2] - 128), abs(b[1] - 128), abs(b[2] - 128)) < 14
                val shade = if (b[0] < 82 || a[0] > 155) 49.0 else 29.0
                if (neutral && b[0] - a[0] < shade) merged[j] = merged[j - 1]
            }
            for (i in bytes.indices) {
                val c = bytes[i].toInt() - 8
                if (c in 0..3) bytes[i] = merged[c].toByte()
            }
        }
        if (learned != null) FabricRegions.joinRepeatingBands(clothes, colours, bytes)
        zones.put(0, 0, bytes)
        findButtons()
    }

    private fun findButtons() =
        NativeImages().use { t ->
            val soft = t.mat()
            Imgproc.GaussianBlur(gray, soft, Size(0.0, 0.0), 1.7)
            val bg = t.mat()
            Imgproc.GaussianBlur(soft, bg, Size(0.0, 0.0), 16.0)
            val spots = t.mat()
            Core.subtract(bg, soft, spots)
            Imgproc.threshold(spots, spots, 24.0, 255.0, Imgproc.THRESH_BINARY)
            val inner = t.mat()
            Imgproc.erode(clothes, inner, t.kernel(15))
            Core.bitwise_and(spots, inner, spots)
            Imgproc.morphologyEx(spots, spots, Imgproc.MORPH_CLOSE, t.kernel(7))
            val ranked = ArrayList<Triple<Double, Point, Double>>()
            for (c in VectorPaths.contours(spots, 42.0, 1.1)) {
                val poly = t.keep(MatOfPoint(*c.points.toTypedArray()))
                val r = Geometry.boundingRect(poly)
                val radius = (r.width + r.height) * .25
                if (
                    radius !in page.bounds.height * .0049..page.bounds.height * .018 ||
                        r.width.toDouble() / r.height !in .60..1.52
                )
                    continue
                val area = Geometry.contourArea(poly)
                val perimeter =
                    c.points.indices.sumOf {
                        distance(c.points[it], c.points[(it + 1) % c.points.size])
                    }
                val round = 4 * PI * area / (perimeter * perimeter)
                if (round < .69 || area / (r.width * r.height) < .53) continue
                val p = Point(r.x + r.width * .5, r.y + r.height * .5)
                val ring =
                    (0..15)
                        .map { a ->
                            val theta = a * PI / 8
                            fun l(rad: Double) =
                                gray
                                    .get(
                                        (p.y + sin(theta) * rad)
                                            .roundToInt()
                                            .coerceIn(0, ART_H - 1),
                                        (p.x + cos(theta) * rad).roundToInt().coerceIn(0, ART_W - 1),
                                    )[0]
                            l(radius * 1.50) - l(radius * .50)
                        }
                        .sorted()
                if (ring[4] > 8 && ring[8] > 19)
                    ranked += Triple(round * round * sqrt(ring[8]) * radius, p, radius)
            }
            for ((_, p, r) in ranked.sortedByDescending { it.first }) {
                if (buttons.size >= 4) break
                if (buttons.none { distance(it.first, p) < 2.5 * maxOf(it.second, r) })
                    buttons += p to r
            }
        }

    fun facialHair(fitToPhoto: Boolean = false) {
        if (fitToPhoto) {
            BeardContour.draw(page, lab, gray, beard, zones)
            return
        }
        val p = page.points ?: return
        NativeImages().use { t ->
            val face = t.equalsLabel(page.classes, 3)
            val centers = clusters(face, 4)
            if (centers.isEmpty()) return
            val faceMask = ByteArray(size).also { face.get(0, 0, it) }
            val axis = mixPoint(p[33], p[263], .5)
            val chin = p[152]
            val len = distance(axis, chin).coerceAtLeast(1.0)
            val dx = (chin.x - axis.x) / len
            val dy = (chin.y - axis.y) / len
            fun down(x: Double, y: Double) = ((x - axis.x) * dx + (y - axis.y) * dy) / len
            val nose = down(p[2].x, p[2].y)
            val lip = down(p[17].x, p[17].y)
            val samples = ArrayList<Int>()
            val jaw = Geometry.boundingRect(t.keep(MatOfPoint(*p.toTypedArray())))
            val top = jaw.y.coerceAtLeast(0)
            val bottom = (jaw.y + jaw.height).coerceAtMost(ART_H)
            val l = jaw.x.coerceAtLeast(0)
            val r = (jaw.x + jaw.width).coerceAtMost(ART_W)
            for (y in top until bottom step 3) for (x in l until r step 3) {
                val i = y * ART_W + x
                if (
                    faceMask[i].toInt() != 0 &&
                        down(x.toDouble(), y.toDouble()) in .12..(nose - .12)
                )
                    samples += i
            }
            if (samples.size < 20) return
            val skinL = samples.map { channel(it, 0) }.sorted()[samples.size * 3 / 5]
            val skinWarm = samples.map { channel(it, 2) }.sorted()[samples.size / 2]
            val dark =
                centers.filter { it[0] < skinL - 16 || it[2] < skinWarm - 7 && it[0] < skinL + 3 }
            if (dark.isEmpty()) return
            val bytes = ByteArray(size)
            var chinTotal = 0
            var chinDark = 0
            var stacheTotal = 0
            var stacheDark = 0
            val mouthWidth = distance(p[61], p[291]).coerceAtLeast(1.0)
            val mouthCenter = mixPoint(p[61], p[291], .5)
            val blur = t.mat()
            Imgproc.GaussianBlur(gray, blur, Size(0.0, 0.0), 2.5)
            val detail = t.mat()
            Core.absdiff(gray, blur, detail)
            Imgproc.blur(detail, detail, Size(9.0, 9.0))
            val texture = ByteArray(size).also { detail.get(0, 0, it) }
            for (y in top until bottom) for (x in l until r) {
                val i = y * ART_W + x
                if (faceMask[i].toInt() == 0) continue
                val v = down(x.toDouble(), y.toDouble())
                if (v < nose - .075) continue
                val horizontal =
                    abs((x - mouthCenter.x) * dy - (y - mouthCenter.y) * dx) / mouthWidth
                val nearest = centers.minBy { colourDistance(i, it) }
                val strong =
                    nearest in dark &&
                        (channel(i, 0) < skinL - 25 ||
                            channel(i, 2) < skinWarm - 5 && (texture[i].toInt() and 255) > 2)
                if (v > lip + .04) {
                    chinTotal++
                    if (strong) chinDark++
                }
                if (v in nose..(lip - .12) && horizontal < .51) {
                    stacheTotal++
                    if (strong) stacheDark++
                }
                if (strong) bytes[i] = -1
            }
            if (chinTotal < 100 || chinDark < chinTotal * .31 || stacheDark < stacheTotal * .19)
                return
            val raw = t.keep(Mat(ART, CvType.CV_8U)).apply { put(0, 0, bytes) }
            val k = (len * .068).toInt().coerceIn(7, 35) or 1
            Imgproc.morphologyEx(raw, raw, Imgproc.MORPH_CLOSE, t.kernel(k))
            Imgproc.morphologyEx(raw, raw, Imgproc.MORPH_OPEN, t.kernel((k / 2) or 1))
            val shapes = VectorPaths.contours(raw, len * len * .035, 3.6)
            val largest =
                shapes.maxByOrNull { c ->
                    Geometry.contourArea(t.keep(MatOfPoint(*c.points.toTypedArray())))
                } ?: return
            // Follow the colour change across the cheek, including the lit hairs at the chin.
            // Work in a face-aligned coordinate system so a tilted head has the same envelope.
            val dense = ByteArray(size)
            VectorPaths.fill(beard, VectorPaths.smooth(largest.points, true), WHITE)
            beard.get(0, 0, dense)
            val across = { x: Double, y: Double -> (x - axis.x) * dy - (y - axis.y) * dx }
            val width = distance(p[234], p[454]).coerceAtLeast(30.0)
            val bin = maxOf(3.0, width / 23)
            val levels = HashMap<Int, MutableList<Double>>()
            for (y in top until bottom step 2) for (x in l until r step 2) {
                val i = y * ART_W + x
                if (dense[i].toInt() == 0) continue
                val u = floor(across(x.toDouble(), y.toDouble()) / bin).toInt()
                levels.getOrPut(u) { ArrayList() }.add(down(x.toDouble(), y.toDouble()))
            }
            if (levels.size < 4) {
                beard.setTo(BLACK)
                return
            }
            val first = levels.keys.min()
            val last = levels.keys.max()
            val mouthU = across(mouthCenter.x, mouthCenter.y)
            val rim =
                (first..last).map { n ->
                    val list = levels[n].orEmpty().sorted()
                    if (list.size < 3) lip + .045 else list[list.size / 14]
                }
            val upper =
                rim.indices.map { i ->
                    val near = abs((first + i + .5) * bin - mouthU) / mouthWidth
                    val smooth =
                        (-2..2).sumOf { d ->
                            rim[(i + d).coerceIn(0, rim.lastIndex)] * (3 - abs(d))
                        } / 9.0
                    if (near < .50) minOf(smooth, nose + .017 + .09 * near) else smooth
                }
            val turn = FacePose.turn(p)
            val filled = ByteArray(size)
            val faceBounds = Geometry.boundingRect(face)
            for (y in top until (faceBounds.y + faceBounds.height).coerceAtMost(ART_H)) for (x in
                faceBounds.x until faceBounds.x + faceBounds.width) {
                val i = y * ART_W + x
                if (faceMask[i].toInt() == 0) continue
                val u = across(x.toDouble(), y.toDouble()) / bin - first - .5
                val v = down(x.toDouble(), y.toDouble())
                if (v < nose - .02) continue
                val idx = floor(u).toInt().coerceIn(0, upper.lastIndex)
                val fraction = (u - idx).coerceIn(0.0, 1.0)
                var value =
                    upper[idx] * (1 - fraction) + upper[minOf(idx + 1, upper.lastIndex)] * fraction
                val cheek =
                    (across(x.toDouble(), y.toDouble()) - mouthU) * (if (turn < 0) 1 else -1) /
                        width
                if (abs(turn) > .29 && cheek in .14..0.72) value -= minOf(.17, (cheek - .14) * .36)
                val beyond = maxOf(-u, u - upper.lastIndex, 0.0)
                if (v >= value + beyond * .10) filled[i] = -1
            }
            beard.put(0, 0, filled)
            zones.setTo(Scalar.all(6.0), beard)
        }
    }

    fun fingers() {
        val cut =
            page.points?.let { p -> p[152].y + distance(p[10], p[152]) * .16 }
                ?: page.bounds.y + page.bounds.height * .24
        skin.copyTo(hands)
        if (cut > 0)
            m.keep(hands.rowRange(0, cut.toInt().coerceIn(1, ART_H))).setTo(Scalar.all(0.0))
        if (Core.countNonZero(hands) < 200) return
        NativeImages().use { t ->
            val accessory = t.equalsLabel(page.classes, 5)
            if (cut > 0) t.keep(accessory.rowRange(0, cut.toInt().coerceIn(1, ART_H))).setTo(BLACK)
            val near = t.mat()
            Imgproc.dilate(hands, near, t.kernel(29))
            Core.bitwise_and(near, accessory, near)
            if (Core.countNonZero(near) > 250) {
                val dark = t.mat()
                Imgproc.threshold(gray, dark, 72.0, 255.0, Imgproc.THRESH_BINARY_INV)
                Core.bitwise_and(dark, accessory, dark)
                val outline =
                    VectorPaths.contours(dark, 850.0, 2.7).maxByOrNull { c ->
                        Geometry.contourArea(t.keep(MatOfPoint(*c.points.toTypedArray())))
                    }
                if (outline != null) {
                    val poly = t.keep(MatOfPoint2f(*outline.points.toTypedArray()))
                    val rect = Geometry.minAreaRect(poly)
                    val wide = maxOf(rect.size.width, rect.size.height)
                    val short = minOf(rect.size.width, rect.size.height)
                    val area =
                        Geometry.contourArea(t.keep(MatOfPoint(*outline.points.toTypedArray())))
                    if (short > 24 && wide / short in 1.24..2.5 && area > wide * short * .74) {
                        val corners = Array(4) { Point() }
                        rect.points(corners)
                        val inset = corners.map { mixPoint(rect.center, it, .78) }
                        val border = ArrayList<Point>()
                        for (i in inset.indices) {
                            border += mixPoint(inset[i], inset[(i + 3) % 4], .14)
                            border += mixPoint(inset[i], inset[(i + 1) % 4], .14)
                            border += mixPoint(inset[i], inset[(i + 1) % 4], .50)
                        }
                        // Discard a fitted rectangle whose rim would cross a foreground finger.
                        val path = VectorPaths.smooth(border, true)
                        if (
                            path.count { q ->
                                accessory
                                    .get(
                                        q.y.toInt().coerceIn(0, ART_H - 1),
                                        q.x.toInt().coerceIn(0, ART_W - 1),
                                    )[0] > 0
                            } >= path.size * .72
                        )
                            heldObject = PenCurve(border, true)
                    }
                }
            }
            val relief = t.mat()
            Imgproc.morphologyEx(gray, relief, Imgproc.MORPH_BLACKHAT, t.kernel(17))
            Imgproc.GaussianBlur(relief, relief, Size(5.0, 5.0), 1.2)
            Imgproc.threshold(relief, relief, 15.0, 255.0, Imgproc.THRESH_BINARY)
            val inside = t.mat()
            Imgproc.erode(hands, inside, t.kernel(7))
            Core.bitwise_and(relief, inside, relief)
            Imgproc.morphologyEx(relief, relief, Imgproc.MORPH_CLOSE, t.kernel(5))
            val candidates = ArrayList<Pair<Double, PenCurve>>()
            for (c in VectorPaths.contours(relief, 48.0, 1.6)) {
                val pts = c.points
                val mean = Point(pts.map { it.x }.average(), pts.map { it.y }.average())
                val ang =
                    .5 *
                        atan2(
                            2 * pts.sumOf { (it.x - mean.x) * (it.y - mean.y) },
                            pts.sumOf { (it.x - mean.x).pow(2) - (it.y - mean.y).pow(2) },
                        )
                val dx = cos(ang)
                val dy = sin(ang)
                val projected = pts.map { (it.x - mean.x) * dx + (it.y - mean.y) * dy }
                val a = projected.min()
                val b = projected.max()
                val length = b - a
                val spread = pts.maxOf { abs(-(it.x - mean.x) * dy + (it.y - mean.y) * dx) }
                if (length < maxOf(22.0, page.bounds.height * .018) || spread > length * .22)
                    continue
                val line =
                    (0..6).map { j ->
                        val v = a + length * j / 6
                        val close = pts.indices.sortedBy { abs(projected[it] - v) }.take(3)
                        val offset =
                            close
                                .map { -(pts[it].x - mean.x) * dy + (pts[it].y - mean.y) * dx }
                                .average()
                        Point(mean.x + dx * v - dy * offset, mean.y + dy * v + dx * offset)
                    }
                candidates += length to PenCurve(line, false)
            }
            for ((_, c) in candidates.sortedByDescending { it.first }) {
                if (handLines.size == 3) break
                if (handLines.none { distance(it.points[it.points.size / 2], c.points[3]) < 24 })
                    handLines += c
            }
        }
    }

    fun hairLocks() {
        if (Core.countNonZero(hair) < 700) return
        NativeImages().use { t ->
            val map = t.mat()
            val stats = t.mat()
            val n = Imgproc.connectedComponentsWithStats(hair, map, stats, t.mat())
            val id = (1 until n).maxByOrNull { stats.get(it, Imgproc.CC_STAT_AREA)[0] } ?: return
            val main = t.equalsLabel(map, id)
            val rect = Geometry.boundingRect(main)
            val faceBounds = Geometry.boundingRect(t.equalsLabel(page.classes, 3))
            // A few tufts below a cap are too small to carry four long, colourable locks.
            if (
                faceBounds.area() > 0 &&
                    (Core.countNonZero(main) < faceBounds.area() * .075 ||
                        rect.width < faceBounds.width * .21 &&
                            rect.height < faceBounds.height * .48)
            )
                return
            val inside = ByteArray(size).also { main.get(0, 0, it) }
            val g = t.mat()
            gray.convertTo(g, CvType.CV_32F)
            Imgproc.GaussianBlur(g, g, Size(0.0, 0.0), 1.8)
            val kx =
                t.keep(Mat(1, 3, CvType.CV_32F)).apply { put(0, 0, floatArrayOf(-.5f, 0f, .5f)) }
            val ky = t.keep(kx.t())
            val gx = t.mat()
            val gy = t.mat()
            Imgproc.filter2D(g, gx, -1, kx)
            Imgproc.filter2D(g, gy, -1, ky)
            val xx = t.keep(gx.mul(gx))
            val yy = t.keep(gy.mul(gy))
            val xy = t.keep(gx.mul(gy))
            Core.subtract(xx, yy, xx)
            val scale = (rect.width * .055).coerceIn(6.0, 21.0)
            Imgproc.GaussianBlur(xx, xx, Size(0.0, 0.0), scale)
            Imgproc.GaussianBlur(xy, xy, Size(0.0, 0.0), scale)
            val a = FloatArray(size).also { xx.get(0, 0, it) }
            val b = FloatArray(size).also { xy.get(0, 0, it) }
            val side = if ((page.points?.let(FacePose::turn) ?: 0.0) > .20) -1 else 1
            val sideways = rect.width * 1.46 >= rect.height
            val run = if (sideways) rect.width else rect.height
            val cross = if (sideways) rect.height else rect.width
            fun at(u: Int, v: Int): Point =
                if (sideways)
                    Point(
                        (if (side > 0) rect.x + u else rect.x + rect.width - 1 - u).toDouble(),
                        (rect.y + v).toDouble(),
                    )
                else Point((rect.x + v).toDouble(), (rect.y + u).toDouble())
            // The levels share a flow field. Their ordering prevents two locks from crossing.
            val levels = listOf(.42, .68, .19, .83, .54, .29)
            val paths = levels.map { ArrayList<Point>() }
            var drift = 0.0
            var previousMid: Double? = null
            var previousStart = -1
            for (u in 0 until run step 4) {
                var start = -1
                var bestStart = -1
                var bestEnd = -1
                var bestScore = Double.NEGATIVE_INFINITY
                for (v in 0..cross) {
                    val p = if (v < cross) at(u, v) else null
                    val hit = p != null && inside[p.y.toInt() * ART_W + p.x.toInt()].toInt() != 0
                    if (hit && start < 0) start = v
                    if (!hit && start >= 0) {
                        val score =
                            (v - start) -
                                if (previousStart < 0) 0.0 else abs(previousStart - start) * .32
                        if (score > bestScore) {
                            bestStart = start
                            bestEnd = v - 1
                            bestScore = score
                        }
                        start = -1
                    }
                }
                if (bestEnd - bestStart < 4) continue
                previousStart = bestStart
                val mid = (bestStart + bestEnd) * .5
                val p = at(u, mid.toInt())
                val i = p.y.toInt() * ART_W + p.x.toInt()
                val theta = .5 * atan2(2.0 * b[i], a[i].toDouble()) + PI / 2
                val tx = cos(theta)
                val ty = sin(theta)
                val slope =
                    if (sideways) {
                        if (abs(tx) > .22) ty / tx * side else 0.0
                    } else {
                        if (abs(ty) > .22) tx / ty else 0.0
                    }
                val span = (bestEnd - bestStart).toDouble()
                val chordChange = previousMid?.let { mid - it } ?: 0.0
                drift =
                    (.93 * drift + .3 * (slope.coerceIn(-1.8, 1.8) * 4 - chordChange)).coerceIn(
                        -span * .13,
                        span * .13,
                    )
                previousMid = mid
                val progress = u.toDouble() / run
                for (j in levels.indices) {
                    val v = levels[j] + 1.43 * (progress - .5)
                    if (v !in 0.0..1.0) continue
                    val row =
                        (bestStart + span * v + drift * sin(v * PI))
                            .roundToInt()
                            .coerceIn(bestStart, bestEnd)
                    paths[j] += at(u, row)
                }
            }
            for (path in paths) {
                if (path.size * 4 < maxOf(24.0, run * .31)) continue
                val softened =
                    path.indices.map { i ->
                        if (i == 0 || i == path.lastIndex) path[i]
                        else {
                            val band =
                                (maxOf(0, i - 4)..minOf(path.lastIndex, i + 4)).map { path[it] }
                            Point(band.map { it.x }.average(), band.map { it.y }.average())
                        }
                    }
                val simple = VectorPaths.simplify(softened, false, (run * .015).coerceIn(2.5, 7.0))
                hairLines += PenCurve(simple, false)
            }
        }
    }

    /**
     * Merge small components into their actual touching neighbour, restricted to the person's
     * silhouette.
     */
    fun cleaned(): ByteArray {
        val out = ByteArray(size).also { zones.get(0, 0, it) }
        val small = BooleanArray(size)
        for (id in 1..15) NativeImages().use { t ->
            val region = t.equalsLabel(zones, id)
            if (Core.countNonZero(region) == 0) return@use
            val map = t.mat()
            val stats = t.mat()
            val n = Imgproc.connectedComponentsWithStats(region, map, stats, t.mat(), 4)
            val keep =
                BooleanArray(n) { j ->
                    j == 0 ||
                        stats.get(j, Imgproc.CC_STAT_AREA)[0] >=
                            when (id) {
                                in 8..15 -> page.bounds.area() * .007
                                5 -> 120.0
                                else -> 200.0
                            }
                }
            if (keep.all { it }) return@use
            val ids = IntArray(size).also { map.get(0, 0, it) }
            for (i in ids.indices) if (!keep[ids[i]]) small[i] = true
        }
        val queue = IntArray(size)
        var tail = 0
        fun neighbour(i: Int): Int {
            for (off in intArrayOf(-1, 1, -ART_W, ART_W)) {
                val j = i + off
                if (j in out.indices && out[j].toInt() != 0 && !small[j]) return j
            }
            return -1
        }
        for (i in small.indices) if (small[i] && neighbour(i) >= 0) queue[tail++] = i
        var head = 0
        val queued = BooleanArray(size)
        for (k in 0 until tail) queued[queue[k]] = true
        while (head < tail) {
            val i = queue[head++]
            val j = neighbour(i)
            if (j < 0) continue
            out[i] = out[j]
            small[i] = false
            for (off in intArrayOf(-1, 1, -ART_W, ART_W)) {
                val k = i + off
                if (k in out.indices && small[k] && !queued[k]) {
                    queue[tail++] = k
                    queued[k] = true
                }
            }
        }
        zones.put(0, 0, out)
        return out
    }
}
