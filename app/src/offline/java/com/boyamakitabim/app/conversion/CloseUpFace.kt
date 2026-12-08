package com.boyamakitabim.app.conversion

import kotlin.math.*
import org.opencv.core.*
import org.opencv.geometry.Geometry
import org.opencv.imgproc.Imgproc

/**
 * A second, tightly framed pass of the bundled models resolves expressions that occupy only a few
 * pixels in the whole-person inference. Paths are fitted on the native canvas.
 */
internal object CloseUpFace {
    fun predict(
        page: FramedPortrait,
        colour: ColorModel,
        contours: ContourModel,
        owner: NativeImages,
    ): Mat? {
        val p = page.points ?: return null
        val b = Geometry.boundingRect(owner.keep(MatOfPoint(*p.take(468).toTypedArray())))
        if (b.height < 32 || b.width < 16) return null
        val h = (maxOf(b.height * 1.27, b.width * 1.35)).roundToInt().coerceIn(48, ART_H)
        val w = minOf(ART_W, h * 3 / 4)
        val x = (b.x + (b.width - w) / 2).coerceIn(0, ART_W - w)
        val y = (b.y + (b.height - h) / 2).coerceIn(0, ART_H - h)
        val region = Rect(x, y, w, h)
        val map = owner.keep(Mat(ART, CvType.CV_8U, WHITE))
        NativeImages().use { m ->
            val image =
                m.resized(m.keep(page.reference.submat(region)), PAPER, Imgproc.INTER_LINEAR)
            val mask =
                m.resized(m.keep(page.silhouette.submat(region)), PAPER, Imgproc.INTER_NEAREST)
            val local = contours.light(colour.render(image, mask, m), m)
            val out = m.keep(map.submat(region))
            Imgproc.resize(local, out, region.size(), 0.0, 0.0, Imgproc.INTER_CUBIC)
        }
        return map
    }

    fun apply(reference: Mat, ink: Mat, p: List<Point>) {
        val size = distance(p[10], p[152])
        val nose = distance(p[98], p[327]).coerceAtLeast(8.0)
        // Pixel coordinates in an expanded convex landmark neighbourhood, clipped to the native
        // page.
        fun patch(ids: IntArray, ex: Double, ey: Double, isNose: Boolean, expected: Double) {
            val path = ids.map { p[it] }
            val x0 = floor(path.minOf { it.x } - ex - 3).toInt().coerceIn(0, ART_W - 1)
            val y0 = floor(path.minOf { it.y } - ey - 3).toInt().coerceIn(0, ART_H - 1)
            val x1 = ceil(path.maxOf { it.x } + ex + 4).toInt().coerceIn(x0 + 1, ART_W)
            val y1 = ceil(path.maxOf { it.y } + ey + 4).toInt().coerceIn(y0 + 1, ART_H)
            val roi = Rect(x0, y0, x1 - x0, y1 - y0)
            if (roi.width < 5 || roi.height < 4) return
            NativeImages().use { t ->
                val sub = t.keep(reference.submat(roi))
                val allowed = t.keep(Mat.zeros(roi.size(), CvType.CV_8U))
                val local = path.map { Point(it.x - x0, it.y - y0) }
                for (i in local.indices) {
                    val a = local[i]
                    val b = local[(i + 1) % local.size]
                    Imgproc.line(allowed, a, b, WHITE, 2)
                }
                val pts = t.keep(MatOfPoint(*local.toTypedArray()))
                val hull = t.keep(MatOfInt())
                Geometry.convexHull(pts, hull)
                val poly = t.keep(MatOfPoint(*hull.toArray().map { local[it] }.toTypedArray()))
                Imgproc.fillConvexPoly(allowed, poly, WHITE)
                val window =
                    t.keep(
                        Imgproc.getStructuringElement(
                            Imgproc.MORPH_ELLIPSE,
                            Size(
                                (2 * ex.roundToInt() + 1).toDouble(),
                                (2 * ey.roundToInt() + 1).toDouble(),
                            ),
                        )
                    )
                Imgproc.dilate(allowed, allowed, window)
                val binary = t.mat()
                Imgproc.GaussianBlur(
                    sub,
                    binary,
                    Size(0.0, 0.0),
                    (size * 0.0016).coerceIn(0.65, 1.7),
                )
                Imgproc.threshold(
                    binary,
                    binary,
                    if (isNose) 179.0 else 162.0,
                    255.0,
                    Imgproc.THRESH_BINARY_INV,
                )
                Core.bitwise_and(binary, allowed, binary)
                val labels = t.mat()
                val stats = t.mat()
                val n = Imgproc.connectedComponentsWithStats(binary, labels, stats, t.mat())
                val minimum =
                    if (isNose) maxOf(2.0, size * size * 0.000028)
                    else maxOf(2.0, size * size * 0.000050)
                val selected =
                    (1 until n).filter { id ->
                        val area = stats.get(id, Imgproc.CC_STAT_AREA)[0]
                        val span =
                            maxOf(
                                stats.get(id, Imgproc.CC_STAT_WIDTH)[0],
                                stats.get(id, Imgproc.CC_STAT_HEIGHT)[0],
                            )
                        area >= minimum && span >= expected * (if (isNose) 0.11 else 0.16)
                    }
                if (selected.isEmpty()) return
                val selectedMask = t.keep(Mat.zeros(roi.size(), CvType.CV_8U))
                for (id in selected) selectedMask.setTo(WHITE, t.equalsLabel(labels, id))
                val bounds = Geometry.boundingRect(selectedMask)
                if (bounds.width < expected * 0.56) return
                val ratio =
                    Core.countNonZero(selectedMask).toDouble() /
                        maxOf(1, Core.countNonZero(allowed))
                if (ratio !in 0.012..0.64) return
                val contours = ArrayList<MatOfPoint>()
                val hierarchy = t.mat()
                try {
                    Imgproc.findContours(
                        selectedMask,
                        contours,
                        hierarchy,
                        Imgproc.RETR_CCOMP,
                        Imgproc.CHAIN_APPROX_SIMPLE,
                    )
                    val drawing = t.keep(Mat.zeros(roi.size(), CvType.CV_8U))
                    fun contour(i: Int, color: Scalar) {
                        val vertices =
                            VectorPaths.simplify(
                                contours[i].toArray().toList(),
                                true,
                                (size * 0.0019).coerceIn(0.70, 1.9),
                            )
                        if (vertices.size >= 3)
                            VectorPaths.fill(drawing, VectorPaths.smooth(vertices, true), color)
                        else
                            Imgproc.drawContours(
                                drawing,
                                contours,
                                i,
                                color,
                                Imgproc.FILLED,
                                Imgproc.LINE_AA,
                            )
                    }
                    val tree = IntArray(contours.size * 4)
                    if (tree.isEmpty()) return
                    hierarchy.get(0, 0, tree)
                    for (i in contours.indices) if (tree[4 * i + 3] < 0) {
                        contour(i, WHITE)
                        var child = tree[4 * i + 2]
                        while (child >= 0) {
                            if (
                                Geometry.contourArea(contours[child]) >
                                    maxOf(2.0, size * size * 0.000026)
                            )
                                contour(child, BLACK)
                            child = tree[4 * child]
                        }
                    }
                    if (Core.countNonZero(drawing) < minimum) return
                    val layer = t.keep(ink.submat(roi))
                    if (isNose) layer.setTo(BLACK, allowed)
                    Core.max(layer, drawing, layer)
                } finally {
                    contours.forEach(Mat::release)
                }
            }
        }
        patch(
            intArrayOf(197, 195, 5, 48, 98, 97, 2, 326, 327, 278),
            nose * 0.17,
            nose * 0.115,
            true,
            nose,
        )
        // One side of the face is exposed in a three-quarter smile. Resolve long local creases,
        // leaving the hair and beard texture outside the expression layer.
        val yaw = FacePose.turn(p)
        if (abs(yaw) > 0.38) {
            val ids =
                if (yaw < 0) intArrayOf(263, 359, 345, 346, 352)
                else intArrayOf(33, 130, 116, 117, 123)
            patch(ids, nose * 0.13, nose * 0.10, false, nose * 0.82)
        }
    }
}
