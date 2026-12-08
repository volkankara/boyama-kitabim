package com.boyamakitabim.app.conversion

import kotlin.math.*
import org.opencv.core.*
import org.opencv.imgproc.Imgproc

/**
 * The contour model proposes dividers. Resolve only broad connected cloth panels and measure their
 * material colours against the original photo at page resolution.
 */
internal object FabricRegions {
    fun fit(cloth: Mat, learned: Mat, lab: ByteArray, output: ByteArray): Boolean =
        NativeImages().use { m ->
            val support = m.resized(learned, ART, Imgproc.INTER_CUBIC)
            Imgproc.threshold(support, support, 184.0, 255.0, Imgproc.THRESH_BINARY_INV)
            Imgproc.morphologyEx(support, support, Imgproc.MORPH_CLOSE, m.kernel(15))
            val core = m.mat()
            Core.bitwise_not(support, core)
            Core.bitwise_and(core, cloth, core)
            val ids = m.mat()
            val stats = m.mat()
            val n = Imgproc.connectedComponentsWithStats(core, ids, stats, m.mat(), 4)
            val total = Core.countNonZero(cloth)
            val chosen =
                (1 until n)
                    .filter {
                        stats.get(it, Imgproc.CC_STAT_AREA)[0] > maxOf(950.0, total * .0045) &&
                            minOf(
                                stats.get(it, Imgproc.CC_STAT_WIDTH)[0],
                                stats.get(it, Imgproc.CC_STAT_HEIGHT)[0],
                            ) > 14
                    }
                    .sortedByDescending { stats.get(it, Imgproc.CC_STAT_AREA)[0] }
                    .take(14)
            if (chosen.size < 3) return false
            val components = IntArray(output.size).also { ids.get(0, 0, it) }
            val index = IntArray(n) { -1 }
            chosen.forEachIndexed { i, id -> index[id] = i }
            val colours = Array(chosen.size) { DoubleArray(4) }
            fun channel(i: Int, k: Int) = lab[3 * i + k].toInt() and 255
            for (i in components.indices step 9) {
                val j = index[components[i]]
                if (j < 0) continue
                for (k in 0..2) colours[j][k] += channel(i, k).toDouble()
                colours[j][3]++
            }
            for (c in colours) for (k in 0..2) c[k] /= maxOf(1.0, c[3])
            fun delta(a: DoubleArray, b: DoubleArray) =
                sqrt(.60 * (a[0] - b[0]).pow(2) + (a[1] - b[1]).pow(2) + (a[2] - b[2]).pow(2))
            if (colours.drop(1).none { delta(it, colours[0]) > 12 }) return false
            // Use up to four fabric colours. Spatial components with the same material can share
            // ink.
            val centres = mutableListOf(colours[0])
            while (centres.size < 4) {
                val next = colours.maxBy { c -> centres.minOf { delta(c, it) } }
                if (centres.minOf { delta(next, it) } < 10) break
                centres += next
            }
            val mapped =
                IntArray(chosen.size) { i ->
                    8 + centres.indices.minBy { delta(colours[i], centres[it]) }
                }
            val owners = IntArray(output.size)
            val queue = IntArray(output.size)
            var tail = 0
            // During expansion a label travels through fabric only, including the narrow band of
            // uncertain pixels between the two photographed colours.
            for (i in output.indices) {
                val j = index[components[i]]
                if (j >= 0 && output[i].toInt() in 8..11) owners[i] = j + 1
            }
            val step = intArrayOf(-1, 1, -ART_W, ART_W)
            for (i in ART_W until output.size - ART_W) if (
                owners[i] > 0 && step.any { owners[i + it] == 0 && output[i + it].toInt() in 8..11 }
            )
                queue[tail++] = i
            var head = 0
            while (head < tail) {
                val i = queue[head++]
                for (d in step) {
                    val k = i + d
                    if (k !in output.indices || owners[k] != 0 || output[k].toInt() !in 8..11)
                        continue
                    owners[k] = owners[i]
                    queue[tail++] = k
                }
            }
            val pale =
                colours[0][0] > 169 &&
                    abs(colours[0][1] - 128) + abs(colours[0][2] - 128) < 20 &&
                    stats.get(chosen[0], Imgproc.CC_STAT_AREA)[0] > total * .58
            for (i in output.indices) if (owners[i] > 0) {
                val j = owners[i] - 1
                output[i] =
                    if (pale && j == 0 && abs(channel(i, 0) - colours[0][0]) > 27)
                        (12 + output[i].toInt() - 8).toByte()
                    else mapped[j].toByte()
            }
            true
        }

    /** Group repeated high-contrast bands on the same fabric into one paintable panel. */
    fun joinRepeatingBands(cloth: Mat, lab: ByteArray, output: ByteArray) =
        NativeImages().use { m ->
            val box = org.opencv.geometry.Geometry.boundingRect(cloth)
            if (box.width < 80 || box.height < 70) return@use
            val size = box.width * box.height
            val inside = ByteArray(size).also { m.keep(cloth.submat(box)).get(0, 0, it) }
            fun at(i: Int) = 3 * ((box.y + i / box.width) * ART_W + box.x + i % box.width)
            fun value(i: Int, c: Int) = lab[at(i) + c].toInt() and 255
            fun key(i: Int) = value(i, 1) / 12 * 24 + value(i, 2) / 12
            val hist = IntArray(576)
            var used = 0
            var vivid = 0
            for (i in inside.indices step 5) if (inside[i].toInt() != 0) {
                used++
                if (value(i, 0) > 36 && abs(value(i, 1) - 128) + abs(value(i, 2) - 128) > 30) {
                    hist[key(i)]++
                    vivid++
                }
            }
            if (vivid < used * .15 || vivid < 30) return@use
            val base = hist.indices.maxBy { hist[it] }
            val avg = DoubleArray(3)
            var samples = 0
            for (i in inside.indices step 5) if (inside[i].toInt() != 0 && key(i) == base) {
                for (c in avg.indices) avg[c] += value(i, c).toDouble()
                samples++
            }
            for (c in avg.indices) avg[c] /= maxOf(1, samples)
            fun chroma(i: Int) = abs(value(i, 1) - avg[1]) + abs(value(i, 2) - avg[2])
            val local = m.keep(Mat(box.height, box.width, CvType.CV_8U))
            val bits =
                ByteArray(size) { i ->
                    if (inside[i].toInt() != 0 && chroma(i) < 28 && value(i, 0) < avg[0] + 38)
                        (-1).toByte()
                    else 0
                }
            local.put(0, 0, bits)
            fun kernel(w: Double, h: Double) =
                m.keep(
                    Imgproc.getStructuringElement(
                        Imgproc.MORPH_ELLIPSE,
                        Size(
                            (maxOf(3, (w * box.width).roundToInt()) or 1).toDouble(),
                            (maxOf(3, (h * box.width).roundToInt()) or 1).toDouble(),
                        ),
                    )
                )
            Imgproc.dilate(local, local, kernel(.15, .15))
            local.get(0, 0, bits)
            for (i in bits.indices) if (
                inside[i].toInt() == 0 || value(i, 0) < avg[0] + 32 || chroma(i) <= 31
            )
                bits[i] = 0
            local.put(0, 0, bits)
            Imgproc.morphologyEx(local, local, Imgproc.MORPH_CLOSE, kernel(.072, .10))
            val labels = m.mat()
            val stats = m.mat()
            val count = Imgproc.connectedComponentsWithStats(local, labels, stats, m.mat(), 4)
            val ids = IntArray(size).also { labels.get(0, 0, it) }
            for (id in 1 until count) {
                val x = stats.get(id, Imgproc.CC_STAT_LEFT)[0].toInt()
                val y = stats.get(id, Imgproc.CC_STAT_TOP)[0].toInt()
                val w = stats.get(id, Imgproc.CC_STAT_WIDTH)[0].toInt()
                val h = stats.get(id, Imgproc.CC_STAT_HEIGHT)[0].toInt()
                if (w < box.width * .19 || w.toDouble() / h !in 1.4..10.0) continue
                val rows =
                    (y until y + h).filter { r ->
                        (x + w / 5 until x + w * 4 / 5).count { c ->
                            ids[r * box.width + c] == id && bits[r * box.width + c].toInt() != 0
                        } > w * .24
                    }
                if (rows.size < 5 || rows.zipWithNext().count { (a, b) -> b - a > 2 } < 1) continue
                val edge = ArrayList<Point>()
                for (r in rows.first()..rows.last() step 3) {
                    val xs =
                        (x until x + w).filter { c ->
                            ids[r * box.width + c] == id && bits[r * box.width + c].toInt() != 0
                        }
                    if (xs.size > w * .18) {
                        edge += Point(xs.first().toDouble(), r.toDouble())
                        edge += Point(xs.last().toDouble(), r.toDouble())
                    }
                }
                if (edge.size < 6) continue
                val points = m.keep(MatOfPoint(*edge.toTypedArray()))
                val hull = m.keep(MatOfInt())
                org.opencv.geometry.Geometry.convexHull(points, hull)
                val panel = m.keep(Mat.zeros(box.size(), CvType.CV_8U))
                VectorPaths.fill(
                    panel,
                    VectorPaths.smooth(hull.toArray().map { edge[it] }, true),
                    WHITE,
                )
                val selected = ByteArray(size).also { panel.get(0, 0, it) }
                for (i in selected.indices) if (
                    inside[i].toInt() != 0 && (selected[i].toInt() and 255) > 127
                )
                    output[at(i) / 3] = 15
            }
        }
}
