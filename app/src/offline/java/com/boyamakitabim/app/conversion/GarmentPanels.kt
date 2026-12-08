package com.boyamakitabim.app.conversion

import kotlin.math.*
import org.opencv.core.*
import org.opencv.geometry.Geometry
import org.opencv.imgproc.Imgproc

/** A dark inner garment bracketed on both sides by a brighter coat. All evidence is colour. */
internal object GarmentPanels {
    private data class Section(val y: Int, val left: Int, val right: Int)

    private data class Fit(val slope: Double, val offset: Double) {
        fun at(y: Int) = slope * y + offset
    }

    private fun fit(rows: List<Section>, width: Int, side: (Section) -> Int): Fit? {
        var kept = rows
        var fit = Fit(0.0, 0.0)
        repeat(4) {
            if (kept.size < rows.size * .64) return null
            val meanY = kept.map { it.y }.average()
            val meanX = kept.map(side).average()
            val slope =
                kept.sumOf { (it.y - meanY) * (side(it) - meanX) } /
                    kept.sumOf { (it.y - meanY).pow(2) }.coerceAtLeast(1.0)
            fit = Fit(slope, meanX - slope * meanY)
            kept = rows.filter { abs(side(it) - fit.at(it.y)) < width * .083 }
        }
        return fit
    }

    fun separate(
        page: FramedPortrait,
        clothing: Mat,
        lab: Mat,
        ids: ByteArray,
        centers: List<DoubleArray>,
    ): Boolean =
        NativeImages().use { m ->
            if (page.points == null || centers.last()[0] - centers.first()[0] < 48) return false
            val face = Geometry.boundingRect(m.equalsLabel(page.classes, 3))
            val coat = Geometry.boundingRect(clothing)
            if (face.width < 45 || coat.height < page.bounds.height * .32) return false
            val raw = ByteArray(ART_W * ART_H).also { clothing.get(0, 0, it) }
            val light = m.mat()
            Core.extractChannel(lab, light, 0)
            Imgproc.blur(light, light, Size(23.0, 23.0))
            val l = ByteArray(raw.size).also { light.get(0, 0, it) }
            fun lum(i: Int) = l[i].toInt() and 255
            val start = (face.y + face.height + coat.height * .025).toInt().coerceIn(0, ART_H - 1)
            val end = (coat.y + coat.height).coerceAtMost(ART_H)

            val rows = ArrayList<Section>()
            var center = face.x + face.width * .5
            val stride = (page.bounds.height / 150).coerceAtLeast(5)
            for (y in start until end step stride) {
                val mid = center.toInt().coerceIn(1, ART_W - 2)
                val o = y * ART_W
                val range = (face.width * .19).toInt().coerceAtLeast(4)
                val inner =
                    ((mid - range).coerceAtLeast(0)..(mid + range).coerceAtMost(ART_W - 1) step 3)
                        .filter { raw[o + it].toInt() != 0 }
                        .map { lum(o + it) }
                        .sorted()
                if (inner.size < range * .33) {
                    if (rows.size > 6) break else continue
                }
                fun bright(r: IntProgression): Int? {
                    val values = r.filter { raw[o + it].toInt() != 0 }.map { lum(o + it) }.sorted()
                    return if (values.size >= 8) values[((values.size - 1) * .87).toInt()] else null
                }
                val x0 = (mid - face.width * 1.1).toInt().coerceAtLeast(0)
                val x1 = (mid + face.width * 1.1).toInt().coerceAtMost(ART_W - 1)
                val left = bright(x0 until mid step 4) ?: continue
                val right = bright(mid..x1 step 4) ?: continue
                val low = inner[inner.size * 45 / 100]
                val high = minOf(left, right)
                if (high - low < 27) continue
                val threshold = low + (high - low) * .46
                fun brightAt(x: Int) = raw[o + x].toInt() != 0 && lum(o + x) > threshold
                val a =
                    (mid downTo x0 + 7).firstOrNull { brightAt(it) && brightAt(it - 7) } ?: continue
                val b = (mid..x1 - 7).firstOrNull { brightAt(it) && brightAt(it + 7) } ?: continue
                if (
                    (b - a).toDouble() !in face.width * .30..face.width * 1.7 ||
                        minOf(mid - a, b - mid) < face.width * .10
                )
                    continue
                if (rows.isNotEmpty() && y - rows.last().y > coat.height * .15) break
                rows += Section(y, a, b)
                center = .79 * center + .21 * (a + b) * .5
            }
            if (rows.size < 12 || rows.last().y - rows.first().y < coat.height * .31) return false
            val left = fit(rows, face.width) { it.left } ?: return false
            val right = fit(rows, face.width) { it.right } ?: return false
            if (abs(left.slope) > .8 || abs(right.slope) > .8) return false
            val lastSection = rows.last().y
            var stop = end
            for (y in maxOf(start, lastSection - stride * 2) until end step 4) {
                val a = left.at(y).toInt().coerceIn(0, ART_W - 1)
                val b = right.at(y).toInt().coerceIn(0, ART_W - 1)
                val xs = (a + 5 until b - 5 step 5).toList()
                val clothed = xs.filter { raw[y * ART_W + it].toInt() != 0 }
                if (
                    xs.isEmpty() ||
                        clothed.size < xs.size * .55 ||
                        clothed.map { lum(y * ART_W + it) }.average() > centers[2][0]
                ) {
                    stop = y
                    break
                }
            }
            val lapels = ByteArray(raw.size)
            val brightCut = (centers[1][0] + centers[3][0]) * .5
            for (y in coat.y until end) {
                val a = left.at(y)
                val b = right.at(y)
                for (x in coat.x until coat.x + coat.width) {
                    val i = y * ART_W + x
                    if (raw[i].toInt() == 0) continue
                    val distance = minOf(abs(x - a), abs(x - b))
                    val under = y < stop && x.toDouble() in a..b
                    ids[i] = if (under) 8 else 9
                    if (!under && y < stop && distance < face.width * .56 && lum(i) > brightCut)
                        lapels[i] = -1
                }
            }
            val patches = m.keep(Mat(ART, CvType.CV_8U)).apply { put(0, 0, lapels) }
            Imgproc.blur(patches, patches, Size(33.0, 33.0))
            Imgproc.threshold(patches, patches, 133.0, 255.0, Imgproc.THRESH_BINARY)
            val cc = m.mat()
            val stats = m.mat()
            val n = Imgproc.connectedComponentsWithStats(patches, cc, stats, m.mat())
            val map = IntArray(raw.size).also { cc.get(0, 0, it) }
            val contact = IntArray(n)
            for (y in start until stop step 2) for (x in listOf(left.at(y), right.at(y))) {
                for (dx in -13..13 step 3) {
                    val j = map[y * ART_W + (x.toInt() + dx).coerceIn(0, ART_W - 1)]
                    if (j != 0) contact[j]++
                }
            }
            val keep =
                BooleanArray(n) { j ->
                    j > 0 &&
                        contact[j] > 40 &&
                        stats.get(j, Imgproc.CC_STAT_AREA)[0] > coat.area() * .009
                }
            for (i in ids.indices) if (ids[i].toInt() == 9 && keep[map[i]]) ids[i] = 10
            sleeves(page, raw, l, ids, coat, start, m)
            true
        }

    private fun sleeves(
        page: FramedPortrait,
        fabric: ByteArray,
        light: ByteArray,
        ids: ByteArray,
        coat: Rect,
        start: Int,
        m: NativeImages,
    ) {
        val hand = m.equalsLabel(page.classes, 2)
        val top = (start + coat.height * .26).toInt().coerceIn(0, ART_H - 1)
        if (top > 0) m.keep(hand.rowRange(0, top)).setTo(BLACK)
        val hb = Geometry.boundingRect(hand)
        if (hb.height < 30 || hb.width < 35) return
        val h = ByteArray(fabric.size).also { hand.get(0, 0, it) }
        for (side in intArrayOf(-1, 1)) {
            val endX = if (side > 0) coat.x + coat.width - 1 else coat.x
            val boundsX = if (side > 0) hb.x + hb.width - 1 else hb.x
            if (abs(endX - boundsX) < coat.width * .17) continue
            val anchors = ArrayList<Int>()
            for (k in 1..maxOf(2, hb.width / 8) step 3) {
                val x = (boundsX - side * k).coerceIn(0, ART_W - 1)
                (hb.y until hb.y + hb.height)
                    .firstOrNull { h[it * ART_W + x].toInt() != 0 }
                    ?.let(anchors::add)
            }
            if (anchors.size < 3) continue
            val anchor = anchors.sorted()[anchors.size / 2]
            val step = maxOf(5, coat.width / 110)
            val samples = ArrayList<Point>()
            var expected = anchor.toDouble()
            val radius = (coat.height * .04).toInt().coerceIn(14, 37)
            for (k in 3 until abs(endX - boundsX) step step) {
                val x = boundsX + side * k
                var best = 0.0
                var hit = -1
                for (y in
                    (expected.toInt() - radius).coerceAtLeast(top)..(expected.toInt() + radius)
                            .coerceAtMost(ART_H - 24) step 2) {
                    if (abs(y - anchor) > coat.height * .175) continue
                    val i = y * ART_W + x
                    if (fabric[i - 17 * ART_W].toInt() == 0 || fabric[i + 17 * ART_W].toInt() == 0)
                        continue
                    val delta =
                        listOf(9, 16, 22).sumOf { off ->
                            (light[i + off * ART_W].toInt() and 255) -
                                (light[i - off * ART_W].toInt() and 255)
                        } / 3.0
                    val score = delta - abs(y - expected) * .52
                    if (score > best) {
                        best = score
                        hit = y
                    }
                }
                if (best > 16) {
                    expected = .48 * expected + .52 * hit
                    samples += Point(x.toDouble(), hit.toDouble())
                }
            }
            if (
                samples.size < 8 ||
                    abs(samples.last().x - samples.first().x) < abs(endX - boundsX) * .53
            )
                continue
            val mx = samples.map { it.x }.average()
            val my = samples.map { it.y }.average()
            val slope =
                samples.sumOf { (it.x - mx) * (it.y - my) } /
                    samples.sumOf { (it.x - mx).pow(2) }.coerceAtLeast(1.0)
            if (abs(slope) > .56 || abs(my + (boundsX - mx) * slope - anchor) > coat.height * .055)
                continue
            for (y in maxOf(top, (my - coat.height * .2).toInt()) until coat.y + coat.height) {
                val handEdge =
                    (if (side > 0) hb.x + hb.width - 1 downTo hb.x else hb.x until hb.x + hb.width)
                        .firstOrNull { x -> h[y * ART_W + x].toInt() != 0 } ?: boundsX
                for (k in 0..abs(endX - handEdge)) {
                    val x = handEdge + side * k
                    val i = y * ART_W + x
                    if (fabric[i].toInt() != 0 && ids[i].toInt() != 8 && y >= my + (x - mx) * slope)
                        ids[i] = 11
                }
            }
        }
    }
}
