package com.boyamakitabim.app.conversion

import kotlin.math.*
import org.opencv.core.*
import org.opencv.geometry.Geometry
import org.opencv.imgproc.Imgproc

/** Inspect the same four-connected paper that a child's fill sees, including two-pixel gaps. */
internal object ColorableCells {
    fun simplify(page: Mat, portrait: FramedPortrait) =
        NativeImages().use { m ->
            val ink = m.mat()
            Imgproc.threshold(page, ink, 111.0, 255.0, Imgproc.THRESH_BINARY_INV)
            val walls = m.keep(ink.clone())
            val close = m.mat()
            for ((w, h, pattern) in
                listOf(
                    Triple(3, 1, byteArrayOf(1, 1, 1)),
                    Triple(1, 3, byteArrayOf(1, 1, 1)),
                    Triple(3, 3, byteArrayOf(1, 0, 0, 0, 1, 0, 0, 0, 1)),
                    Triple(3, 3, byteArrayOf(0, 0, 1, 0, 1, 0, 1, 0, 0)),
                )) {
                val kernel = m.keep(Mat(h, w, CvType.CV_8U)).apply { put(0, 0, pattern) }
                Imgproc.morphologyEx(ink, close, Imgproc.MORPH_CLOSE, kernel)
                Core.max(walls, close, walls)
            }
            val paper = m.mat()
            Core.bitwise_not(walls, paper)
            val ids = m.mat()
            val stats = m.mat()
            val centers = m.mat()
            val count = Imgproc.connectedComponentsWithStats(paper, ids, stats, centers, 4)
            val data = IntArray(ART_W * ART_H)
            ids.get(0, 0, data)
            val atlas = ByteArray(data.size).also { portrait.classes.get(0, 0, it) }
            val outside = data[0]
            val distances = m.mat()
            Imgproc.distanceTransform(paper, distances, Geometry.DIST_L2, 5)
            val distance = FloatArray(data.size).also { distances.get(0, 0, it) }
            val radius = FloatArray(count)
            for (i in data.indices) if (distance[i] > radius[data[i]]) radius[data[i]] = distance[i]
            val area = IntArray(count) { stats.get(it, Imgproc.CC_STAT_AREA)[0].toInt() }
            for (id in 1 until count) {
                if (id == outside || radius[id] >= 12 || area[id] > 7800) continue
                val x = stats.get(id, Imgproc.CC_STAT_LEFT)[0].toInt()
                val y = stats.get(id, Imgproc.CC_STAT_TOP)[0].toInt()
                val w = stats.get(id, Imgproc.CC_STAT_WIDTH)[0].toInt()
                val h = stats.get(id, Imgproc.CC_STAT_HEIGHT)[0].toInt()
                val cx = centers.get(id, 0)[0].roundToInt().coerceIn(0, ART_W - 1)
                val cy = centers.get(id, 1)[0].roundToInt().coerceIn(0, ART_H - 1)
                val kind = atlas[cy * ART_W + cx].toInt()
                val tiny = area[id] < 40 || radius[id] <= 2.15
                if (!tiny && (kind == 3 || kind == 5)) continue
                val x0 = maxOf(0, x - 15)
                val y0 = maxOf(0, y - 15)
                val roi = Rect(x0, y0, minOf(ART_W, x + w + 15) - x0, minOf(ART_H, y + h + 15) - y0)
                NativeImages().use { t ->
                    val labels = t.keep(ids.submat(roi))
                    val cell = t.equalsLabel(labels, id)
                    val local = t.keep(page.submat(roi))
                    if (tiny) {
                        val pocket = t.mat()
                        Imgproc.dilate(cell, pocket, t.kernel(3))
                        local.setTo(BLACK, pocket)
                    } else {
                        val band = t.mat()
                        Imgproc.dilate(cell, band, t.kernel(23))
                        val ring = ByteArray(roi.width * roi.height).also { band.get(0, 0, it) }
                        val hits = IntArray(count)
                        for (i in ring.indices) if (ring[i].toInt() != 0) {
                            val site = (y0 + i / roi.width) * ART_W + x0 + i % roi.width
                            val label = data[site]
                            if (
                                label != id &&
                                    label != outside &&
                                    label != 0 &&
                                    area[label] > area[id] &&
                                    atlas[site].toInt() == kind
                            )
                                hits[label]++
                        }
                        val adjacent = hits.indices.maxBy { hits[it] }
                        if (hits[adjacent] >= 4) {
                            val neighbour = t.equalsLabel(labels, adjacent)
                            Imgproc.dilate(neighbour, neighbour, t.kernel(21))
                            Core.bitwise_and(band, neighbour, band)
                            val protect = t.mat()
                            // A junction with a third region, especially the outer rim, must
                            // survive.
                            val others =
                                ByteArray(ring.size) { i ->
                                    val a = data[(y0 + i / roi.width) * ART_W + x0 + i % roi.width]
                                    if (a != 0 && a != id && a != adjacent) (-1).toByte() else 0
                                }
                            val mask =
                                t.keep(Mat(roi.height, roi.width, CvType.CV_8U)).apply {
                                    put(0, 0, others)
                                }
                            Imgproc.dilate(mask, protect, t.kernel(9))
                            band.setTo(BLACK, protect)
                            local.setTo(WHITE, band)
                        }
                    }
                }
            }
        }
}
