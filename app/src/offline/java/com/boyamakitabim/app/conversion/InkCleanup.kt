package com.boyamakitabim.app.conversion

import java.io.File
import org.opencv.core.*
import org.opencv.geometry.Geometry
import org.opencv.imgproc.Imgproc

internal class InkCleanup(
    private val silhouette: Mat,
    private val classes: ByteArray,
    private val cartoon: Mat,
    private val reference: Mat,
    private val light: Mat,
    private val points: List<Point>?,
) {
    private val doublePage = Size(PAGE_WIDTH * 2.0, PAGE_HEIGHT * 2.0)
    private val output = Size(768.0, 1024.0)

    fun render(directory: File, checkActive: () -> Unit) =
        NativeImages().use { common ->
            with(common) {
                val labels = emptyPage().apply { put(0, 0, classes) }
                val semantic = boundaries(labels)
                val outer = mat()
                Imgproc.morphologyEx(silhouette, outer, Imgproc.MORPH_GRADIENT, kernel(11))
                val interior = mat()
                Imgproc.erode(silhouette, interior, kernel(13))
                val forbidden = mat()
                Imgproc.dilate(semantic, forbidden, kernel(9))
                interior.setTo(Scalar.all(0.0), forbidden)
                val faceSkin = equalsLabel(labels, 3)
                val featureZone = emptyPage()
                val faceInk = emptyPage()
                val expression = points?.let { PortraitExpression(reference, it, common) }
                if (points != null) {
                    val outline =
                        keep(
                            MatOfPoint(
                                *intArrayOf(
                                        70,
                                        63,
                                        105,
                                        66,
                                        107,
                                        336,
                                        296,
                                        334,
                                        293,
                                        300,
                                        263,
                                        345,
                                        291,
                                        405,
                                        17,
                                        181,
                                        61,
                                        116,
                                        33,
                                    )
                                    .map { points[it] }
                                    .toTypedArray()
                            )
                        )
                    Imgproc.fillPoly(featureZone, listOf(outline), WHITE)
                    Imgproc.dilate(featureZone, featureZone, kernel(9))
                    Core.bitwise_or(featureZone, faceSkin, featureZone)
                    val learned = mat()
                    Imgproc.threshold(light, learned, 184.0, 255.0, Imgproc.THRESH_BINARY_INV)
                    CharacterFace(faceInk, cartoon, reference, points, classes, learned).draw()
                    Core.bitwise_and(faceInk, silhouette, faceInk)
                    expression?.draw(silhouette, labels, common)
                }
                val highLight = resized(light, doublePage, Imgproc.INTER_CUBIC)
                for (detail in DrawingDetail.entries) {
                    checkActive()
                    NativeImages().use { level ->
                        with(level) {
                            val n = detail.ordinal
                            val threshold = doubleArrayOf(105.0, 143.0, 178.0)[n]
                            val rough = mat()
                            Imgproc.threshold(
                                highLight,
                                rough,
                                threshold,
                                255.0,
                                Imgproc.THRESH_BINARY_INV,
                            )
                            val strongerFace = mat()
                            Imgproc.threshold(
                                highLight,
                                strongerFace,
                                threshold + 24,
                                255.0,
                                Imgproc.THRESH_BINARY_INV,
                            )
                            strongerFace.copyTo(
                                rough,
                                resized(faceSkin, doublePage, Imgproc.INTER_NEAREST),
                            )
                            writeStage(directory, DrawingStage.BINARY, paper(rough), detail)
                            // Supersampled binary ink is used for topology; antialias only after
                            // this pass.
                            Imgproc.morphologyEx(rough, rough, Imgproc.MORPH_CLOSE, kernel(5))
                            removeSpecks(
                                rough,
                                intArrayOf(175, 105, 55)[n],
                                intArrayOf(26, 19, 13)[n],
                            )
                            val working = resized(rough, PAPER, Imgproc.INTER_AREA)
                            Imgproc.GaussianBlur(working, working, Size(3.0, 3.0), .72)
                            Imgproc.threshold(working, working, 108.0, 255.0, Imgproc.THRESH_BINARY)
                            hollowBlobs(working)
                            Imgproc.dilate(working, working, kernel(3))
                            Core.bitwise_and(working, interior, working)
                            working.setTo(Scalar.all(0.0), featureZone)
                            val barriers = mat()
                            Core.bitwise_or(working, semantic, barriers)
                            Core.bitwise_or(barriers, outer, barriers)
                            val drawing = sharedBoundaries(barriers, intArrayOf(850, 410, 190)[n])
                            Core.bitwise_or(drawing, semantic, drawing)
                            Core.bitwise_or(drawing, outer, drawing)
                            // A few long supported folds and locks can describe form inside a large
                            // area.
                            val support = mat()
                            Imgproc.threshold(
                                light,
                                support,
                                threshold,
                                255.0,
                                Imgproc.THRESH_BINARY_INV,
                            )
                            Core.bitwise_and(support, interior, support)
                            support.setTo(Scalar.all(0.0), featureZone)
                            Imgproc.morphologyEx(support, support, Imgproc.MORPH_CLOSE, kernel(5))
                            removeSpecks(
                                support,
                                intArrayOf(150, 85, 42)[n],
                                intArrayOf(47, 32, 21)[n],
                            )
                            val pen = centerlines(support)
                            Imgproc.dilate(pen, pen, kernel(5))
                            Core.bitwise_or(drawing, pen, drawing)
                            if (points == null) {
                                val inferredFace = mat()
                                Core.bitwise_and(working, faceSkin, inferredFace)
                                PhotoStrokes.draw(drawing, inferredFace, 8, 10.0, 2, 2, 1.2)
                            }
                            writeStage(directory, DrawingStage.CLEAN, paper(drawing), detail)
                            Core.bitwise_or(drawing, faceInk, drawing)
                            val featurePreview = keep(drawing.clone())
                            expression?.applyTo(featurePreview)
                            writeStage(directory, DrawingStage.FACE, paper(featurePreview), detail)
                            val fixed = mat()
                            Core.bitwise_or(faceInk, semantic, fixed)
                            Core.bitwise_or(fixed, outer, fixed)
                            mergePockets(drawing, intArrayOf(100, 62, 34)[n], fixed)
                            Core.bitwise_or(drawing, outer, drawing)
                            val high = resized(drawing, doublePage, Imgproc.INTER_CUBIC)
                            Imgproc.GaussianBlur(high, high, Size(5.0, 5.0), 1.05)
                            Imgproc.threshold(high, high, 118.0, 255.0, Imgproc.THRESH_BINARY)
                            Imgproc.morphologyEx(high, high, Imgproc.MORPH_CLOSE, kernel(3))
                            expression?.applyTo(high)
                            writeStage(
                                directory,
                                DrawingStage.PAGE,
                                resized(paper(high), output, Imgproc.INTER_AREA),
                                detail,
                            )
                        }
                    }
                }
            }
        }

    private fun NativeImages.paper(ink: Mat) = mat().also { Core.bitwise_not(ink, it) }

    // Zhang–Suen thinning preserves connected branches while reducing each stroke to its midline.
    // Only active pixels are visited. A thicker collar outline never becomes a black patch.
    private fun NativeImages.centerlines(ink: Mat): Mat {
        val w = ink.cols()
        val data = ByteArray(ink.total().toInt()).also { ink.get(0, 0, it) }
        val active = IntArray(Core.countNonZero(ink))
        var count = 0
        for (i in w + 1 until data.size - w - 1) if (data[i].toInt() != 0 && i % w in 1 until w - 1)
            active[count++] = i
        val offsets = intArrayOf(-w, -w + 1, 1, w + 1, w, w - 1, -1, -w - 1)
        val remove = IntArray(count)
        do {
            var changed = false
            for (pass in 0..1) {
                var amount = 0
                for (j in 0 until count) {
                    val i = active[j]
                    if (data[i].toInt() == 0) continue
                    var bits = 0
                    for (d in 0..7) if (data[i + offsets[d]].toInt() != 0) bits = bits or (1 shl d)
                    if (skeletonLut[pass][bits]) remove[amount++] = i
                }
                for (j in 0 until amount) data[remove[j]] = 0
                changed = changed || amount > 0
            }
        } while (changed)
        return mat().also {
            ink.copyTo(it)
            it.put(0, 0, data)
        }
    }

    companion object {
        private val skeletonLut =
            Array(2) { pass ->
                BooleanArray(256) { bits ->
                    fun on(n: Int) = bits and (1 shl n) != 0
                    val transitions = (0..7).count { !on(it) && on((it + 1) % 8) }
                    val removable =
                        if (pass == 0) !(on(0) && on(2) && on(4)) && !(on(2) && on(4) && on(6))
                        else !(on(0) && on(2) && on(6)) && !(on(0) && on(4) && on(6))
                    Integer.bitCount(bits) in 2..6 && transitions == 1 && removable
                }
            }
    }

    // Grow the surviving white cells into the discarded specks and the ink itself. The midline
    // between two cells becomes one smooth, closed wall, irrespective of the model's ink width.
    private fun NativeImages.sharedBoundaries(barriers: Mat, minArea: Int): Mat {
        val closed = mat()
        Imgproc.morphologyEx(barriers, closed, Imgproc.MORPH_CLOSE, kernel(5))
        val components = mat()
        val stats = mat()
        val count = Imgproc.connectedComponentsWithStats(paper(closed), components, stats, mat(), 4)
        val sizes = IntArray(count * 5).also { stats.get(0, 0, it) }
        val ids = IntArray(PAGE_WIDTH * PAGE_HEIGHT).also { components.get(0, 0, it) }
        val bytes =
            ByteArray(ids.size) { i ->
                if (ids[i] != 0 && sizes[5 * ids[i] + 4] >= minArea) 0 else -1
            }
        val seeds = emptyPage().apply { put(0, 0, bytes) }
        val nearest = mat()
        Imgproc.distanceTransformWithLabels(
            seeds,
            mat(),
            nearest,
            Geometry.DIST_L2,
            5,
            Imgproc.DIST_LABEL_CCOMP,
        )
        nearest.get(0, 0, ids)
        val exterior = ids[0]
        val mask = ByteArray(ids.size).also { silhouette.get(0, 0, it) }
        val lines = emptyPage()
        // Smooth each retained region independently, then rasterize into a single shared label map.
        val regionIds = mat()
        nearest.convertTo(regionIds, CvType.CV_16U)
        Imgproc.medianBlur(regionIds, regionIds, 5)
        val simplified = keep(regionIds.clone())
        val boxes = HashMap<Int, Rect>()
        for (i in ids.indices) {
            val id = ids[i]
            if (id == exterior || mask[i].toInt() == 0) continue
            val x = i % PAGE_WIDTH
            val y = i / PAGE_WIDTH
            val b = boxes[id]
            if (b == null) boxes[id] = Rect(x, y, 1, 1)
            else {
                val right = maxOf(b.x + b.width, x + 1)
                val bottom = maxOf(b.y + b.height, y + 1)
                b.x = minOf(b.x, x)
                b.y = minOf(b.y, y)
                b.width = right - b.x
                b.height = bottom - b.y
            }
        }
        for ((id, rect) in boxes.entries.sortedByDescending { it.value.area() }) {
            NativeImages().use { part ->
                val region = part.equalsLabel(part.keep(regionIds.submat(rect)), id)
                fillShapes(part.keep(simplified.submat(rect)), region, id, minArea * .65, 1.6)
            }
        }
        val numbers = ShortArray(ids.size).also { simplified.get(0, 0, it) }
        bytes.fill(0)
        for (y in 1 until PAGE_HEIGHT - 1) for (x in 1 until PAGE_WIDTH - 1) {
            val i = y * PAGE_WIDTH + x
            if (mask[i].toInt() == 0) continue
            val a = numbers[i].toInt()
            // Close tiny rasterisation gaps between smoothed polygons as well as internal walls.
            if (a != numbers[i + 1].toInt() || a != numbers[i + PAGE_WIDTH].toInt()) bytes[i] = -1
        }
        lines.put(0, 0, bytes)
        Imgproc.morphologyEx(lines, lines, Imgproc.MORPH_CLOSE, kernel(3))
        Imgproc.dilate(lines, lines, kernel(5))
        val inner = mat()
        Imgproc.erode(silhouette, inner, kernel(5))
        Core.bitwise_and(lines, inner, lines)
        return lines
    }

    private fun NativeImages.boundaries(labels: Mat): Mat {
        val regions = emptyPage()
        // One label per pixel means neighbouring regions have one shared boundary.
        for (id in intArrayOf(4, 2, 3, 1, 5)) {
            val part = equalsLabel(labels, id)
            Imgproc.medianBlur(part, part, 7)
            Imgproc.morphologyEx(part, part, Imgproc.MORPH_CLOSE, kernel(7))
            fillShapes(regions, part, id, if (id == 5) 90.0 else 210.0, 2.0)
            if (id == 1 || id == 4) splitBroadColor(regions, part, id)
        }
        val dark = mat()
        Imgproc.morphologyEx(regions, dark, Imgproc.MORPH_GRADIENT, kernel(3))
        Imgproc.threshold(dark, dark, 0.0, 255.0, Imgproc.THRESH_BINARY)
        Imgproc.dilate(dark, dark, kernel(3))
        val inside = mat()
        Imgproc.erode(silhouette, inside, kernel(7))
        Core.bitwise_and(dark, inside, dark)
        return dark
    }

    private fun NativeImages.splitBroadColor(regions: Mat, part: Mat, label: Int) {
        val area = Core.countNonZero(part)
        if (area < 900) return
        val gray = mat()
        Imgproc.cvtColor(cartoon, gray, Imgproc.COLOR_BGR2GRAY)
        Imgproc.GaussianBlur(gray, gray, Size(0.0, 0.0), 4.5)
        val colors = ByteArray(classes.size).also { gray.get(0, 0, it) }
        val mask = ByteArray(classes.size).also { part.get(0, 0, it) }
        val histogram = IntArray(256)
        for (i in mask.indices) if (mask[i].toInt() != 0) histogram[colors[i].toInt() and 255]++
        fun percentile(f: Double): Int {
            var total = 0
            for (v in histogram.indices) {
                total += histogram[v]
                if (total >= area * f) return v
            }
            return 255
        }
        if (percentile(.85) - percentile(.15) < (if (label == 1) 17 else 30)) return
        val lights = mat()
        Imgproc.threshold(gray, lights, percentile(.54).toDouble(), 255.0, Imgproc.THRESH_BINARY)
        Core.bitwise_and(lights, part, lights)
        Imgproc.morphologyEx(lights, lights, Imgproc.MORPH_OPEN, kernel(if (label == 1) 11 else 15))
        fillShapes(
            regions,
            lights,
            if (label == 1) 6 else 7,
            area * (if (label == 1) .15 else .075),
            if (label == 1) 2.8 else 4.0,
        )
    }

    private fun NativeImages.removeSpecks(ink: Mat, minArea: Int, minExtent: Int) {
        val labels = mat()
        val stats = mat()
        val count = Imgproc.connectedComponentsWithStats(ink, labels, stats, mat())
        val statsData = IntArray(count * 5).also { stats.get(0, 0, it) }
        for (id in 1 until count) {
            val j = id * 5
            val w = statsData[j + 2]
            val h = statsData[j + 3]
            if (statsData[j + 4] >= minArea && maxOf(w, h) >= minExtent) continue
            NativeImages().use { region ->
                val box = Rect(statsData[j], statsData[j + 1], w, h)
                region
                    .keep(ink.submat(box))
                    .setTo(Scalar.all(0.0), region.equalsLabel(region.keep(labels.submat(box)), id))
            }
        }
    }

    private fun NativeImages.hollowBlobs(ink: Mat) {
        // Only turn thick masses into outlines. Thin lines can belong to the very same component.
        val core = mat()
        Imgproc.erode(ink, core, kernel(11))
        if (Core.countNonZero(core) == 0) return
        Imgproc.dilate(core, core, kernel(7))
        ink.setTo(Scalar.all(0.0), core)
    }

    private fun NativeImages.mergePockets(ink: Mat, limit: Int, protected: Mat) {
        val labels = mat()
        val stats = mat()
        val count = Imgproc.connectedComponentsWithStats(paper(ink), labels, stats, mat(), 4)
        val w = ink.cols()
        val h = ink.rows()
        val ids = IntArray(w * h).also { labels.get(0, 0, it) }
        val guard = ByteArray(w * h).also { protected.get(0, 0, it) }
        val data = IntArray(count * 5).also { stats.get(0, 0, it) }
        val dirs = arrayOf(1 to 0, 0 to 1, -1 to 0, 0 to -1)
        for (id in 1 until count) {
            val j = id * 5
            if (data[j + 4] > limit) continue
            var best = 11
            var from = 0
            var to = 0
            for (y in data[j + 1] until data[j + 1] + data[j + 3]) for (x in
                data[j] until data[j] + data[j + 2]) {
                val p = y * w + x
                if (ids[p] != id) continue
                for ((dx, dy) in dirs) {
                    for (k in 1 until best) {
                        val nx = x + dx * k
                        val ny = y + dy * k
                        if (nx !in 1 until w - 1 || ny !in 1 until h - 1) break
                        val q = ny * w + nx
                        if (guard[q].toInt() != 0 || ids[q] == id) break
                        if (ids[q] == 0) continue
                        if (
                            data[ids[q] * 5 + 4] > limit &&
                                (0..k).all { step ->
                                    val px = x + dx * step
                                    val py = y + dy * step
                                    (py - 3..py + 3).all { sy ->
                                        (px - 3..px + 3).all { sx ->
                                            if (sx !in 0 until w || sy !in 0 until h) false
                                            else {
                                                val index = sy * w + sx
                                                val region = ids[index]
                                                guard[index].toInt() == 0 &&
                                                    (region == 0 ||
                                                        region == id ||
                                                        region == ids[q])
                                            }
                                        }
                                    }
                                }
                        ) {
                            best = k
                            from = p
                            to = q
                        }
                        break
                    }
                }
            }
            if (best < 11)
                Imgproc.line(
                    ink,
                    Point((from % w).toDouble(), (from / w).toDouble()),
                    Point((to % w).toDouble(), (to / w).toDouble()),
                    Scalar.all(0.0),
                    3,
                )
        }
    }
}
