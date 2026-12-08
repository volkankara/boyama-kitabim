package com.boyamakitabim.app.conversion

import com.boyamakitabim.app.painting.PaintRegion
import com.boyamakitabim.app.painting.PaintRegions
import java.io.File
import kotlin.math.*
import org.opencv.core.*
import org.opencv.geometry.Geometry
import org.opencv.imgproc.Imgproc

/**
 * Only region boundaries enter the partition. Eyelashes, hairs, creases and fingers can cross it.
 */
internal object RegionLayers {
    fun create(
        base: Mat,
        features: Mat,
        materials: Mat,
        directory: File,
        owner: NativeImages,
    ): Mat =
        NativeImages().use { m ->
            val ink = m.mat()
            Imgproc.threshold(base, ink, 127.0, 255.0, Imgproc.THRESH_BINARY_INV)
            val ids = m.mat()
            val dist = m.mat()
            Imgproc.distanceTransformWithLabels(
                ink,
                dist,
                ids,
                Geometry.DIST_L2,
                5,
                Imgproc.DIST_LABEL_CCOMP,
            )
            var count = Core.minMaxLoc(ids).maxVal.toInt() + 1
            val cells = IntArray(ART_W * ART_H).also { ids.get(0, 0, it) }
            val face = ByteArray(cells.size).also { features.get(0, 0, it) }
            val zones = ByteArray(cells.size).also { materials.get(0, 0, it) }
            // Place measured eye and mouth interiors directly. A narrow sliver of visible sclera
            // can be smaller than its antialiased stroke and still needs its own protected label.
            val components = m.mat()
            val indices = IntArray(cells.size)
            for (kind in 1..3) {
                val mask = m.equalsLabel(features, kind)
                if (Core.countNonZero(mask) == 0) continue
                val adds = Imgproc.connectedComponents(mask, components, 8, CvType.CV_32S) - 1
                components.get(0, 0, indices)
                for (i in indices.indices) if (indices[i] != 0) cells[i] = count + indices[i] - 1
                count += adds
            }
            ids.put(0, 0, cells)
            val stats = Array(count) { IntArray(22) }
            for (i in cells.indices) {
                val row = stats[cells[i]]
                row[(zones[i].toInt() and 255).coerceAtMost(16)]++
                val f = face[i].toInt() and 255
                if (f in 1..3) row[16 + f]++
                row[20]++
            }
            val feature =
                IntArray(count) { id ->
                    val f = (1..3).maxBy { stats[id][16 + it] }
                    if (stats[id][16 + f] > stats[id][20] * .40) f else 0
                }
            val material =
                IntArray(count) { id ->
                    val label = (0..16).maxBy { stats[id][it] }
                    if (label in 8..15) 4 else label
                }
            fun geometry(): Pair<Mat, Mat> {
                val field = m.mat()
                ids.convertTo(field, CvType.CV_32F)
                val seam = m.mat()
                Imgproc.morphologyEx(field, seam, Imgproc.MORPH_GRADIENT, m.kernel(3))
                seam.convertTo(seam, CvType.CV_8U)
                Imgproc.threshold(seam, seam, 0.0, 255.0, Imgproc.THRESH_BINARY)
                val room = m.mat()
                Core.bitwise_not(seam, room)
                Imgproc.distanceTransform(room, room, Geometry.DIST_L2, 5)
                return seam to room
            }
            var room = geometry().second
            val radius = FloatArray(count)
            val anchors = IntArray(count) { -1 }
            val clearance = FloatArray(cells.size)
            fun measure() {
                radius.fill(0f)
                anchors.fill(-1)
                room.get(0, 0, clearance)
                for (i in cells.indices) {
                    val id = cells[i]
                    if (anchors[id] < 0 || clearance[i] > radius[id]) {
                        radius[id] = clearance[i]
                        anchors[id] = i
                    }
                }
            }
            measure()
            // Remove accidental splits inside the *same* material. Keep adjacent hands, clothes,
            // glasses and face distinct even when they are smaller than a normal tap.
            val outside = cells[0]
            val neighbours = Array(count) { HashMap<Int, Int>() }
            fun touch(a: Int, b: Int) {
                if (
                    a == b ||
                        a == outside ||
                        b == outside ||
                        feature[a] != 0 ||
                        feature[b] != 0 ||
                        material[a] != material[b]
                )
                    return
                val (small, big) = if (stats[a][20] < stats[b][20]) a to b else b to a
                if (radius[small] < ART_W * .0583 && stats[small][20] < stats[big][20])
                    neighbours[small][big] = (neighbours[small][big] ?: 0) + 1
            }
            for (y in 0 until ART_H) for (x in 0 until ART_W) {
                val i = y * ART_W + x
                val a = cells[i]
                if (x > 0 && a != cells[i - 1]) touch(a, cells[i - 1])
                if (y > 0 && a != cells[i - ART_W]) touch(a, cells[i - ART_W])
            }
            val parent =
                IntArray(count) { id -> neighbours[id].maxByOrNull { it.value }?.key ?: id }
            if (parent.indices.any { parent[it] != it }) {
                for (id in parent.indices) {
                    var k = id
                    while (parent[k] != k) k = parent[k]
                    parent[id] = k
                }
                for (i in cells.indices) cells[i] = parent[cells[i]]
                ids.put(0, 0, cells)
                room = geometry().second
                measure()
            }
            // Width belongs to the interface itself. Clipping thick ink by the material
            // under the brush creates spurs where a narrow zone approaches the silhouette.
            val seeds = Array(4) { ByteArray(cells.size) }
            fun edge(i: Int, j: Int) {
                val a = cells[i]
                val b = cells[j]
                if (a == b) return
                val tier =
                    when {
                        feature[a] != 0 || feature[b] != 0 -> 0
                        a != outside && b != outside -> 1
                        material[if (a == outside) b else a] == 3 -> 2
                        else -> 3
                    }
                seeds[tier][i] = (-1).toByte()
                seeds[tier][j] = (-1).toByte()
            }
            for (y in 0 until ART_H) {
                val row = y * ART_W
                for (x in 0 until ART_W) {
                    val i = row + x
                    if (x + 1 < ART_W && cells[i] != cells[i + 1]) edge(i, i + 1)
                    if (y + 1 < ART_H && cells[i] != cells[i + ART_W]) edge(i, i + ART_W)
                }
            }
            val wall = owner.keep(Mat(ART, CvType.CV_8U, WHITE))
            val tierInk = m.mat()
            val penRadii = doubleArrayOf(.8, 1.45, 1.7, 4.75)
            for ((tier, seed) in seeds.withIndex()) {
                val mask = m.keep(Mat(ART, CvType.CV_8U))
                mask.put(0, 0, seed)
                if (Core.countNonZero(mask) == 0) continue
                Core.bitwise_not(mask, mask)
                Imgproc.distanceTransform(mask, room, Geometry.DIST_L2, 5)
                room.convertTo(tierInk, CvType.CV_8U, 255.0, (.5 - penRadii[tier]) * 255)
                Core.min(wall, tierInk, wall)
            }
            val usable = m.mat()
            Imgproc.threshold(wall, usable, 127.0, 255.0, Imgproc.THRESH_BINARY)
            Imgproc.distanceTransform(usable, room, Geometry.DIST_L2, 5)
            measure()
            writeStage(directory, DrawingStage.BOUNDARIES, wall)
            val diagnostic = m.mat()
            features.convertTo(diagnostic, CvType.CV_8U, 78.0)
            writeStage(directory, DrawingStage.FEATURE_REGIONS, diagnostic)
            PaintRegions(
                    ART_W,
                    ART_H,
                    cells,
                    List(count) { PaintRegion(anchors[it], radius[it], feature[it]) },
                )
                .save(File(directory, "partition.bin"))
            wall
        }

    /** A dark crease or an antialiased old stroke can cover a small tooth entirely.
     * Preserve measured pupils and the rim of each aperture; only its white interior is reset. */
    class WhitePaper(private val mask: Mat, private val iris: Mat) {
        fun restore(paper: Mat) = iris.copyTo(paper, mask)
    }

    fun whitePaper(fields: Mat, pupils: Mat, m: NativeImages): WhitePaper {
        val interior = m.mat()
        Core.inRange(fields, Scalar.all(1.0), Scalar.all(2.0), interior)
        Imgproc.erode(interior, interior, m.kernel(3))
        val iris = m.mat()
        Core.bitwise_not(pupils, iris)
        return WhitePaper(interior, iris)
    }

    fun decorate(paper: Mat, wall: Mat, directory: File, detail: DrawingDetail, m: NativeImages) {
        val divisor = m.mat()
        Core.max(wall, Scalar.all(1.0), divisor)
        val ornament = m.mat()
        Core.divide(paper, divisor, ornament, 255.0)
        ornament.setTo(WHITE, m.equalsLabel(wall, 0))
        writeStage(directory, DrawingStage.ORNAMENT, ornament, detail)
        Core.min(paper, wall, paper)
    }
}
