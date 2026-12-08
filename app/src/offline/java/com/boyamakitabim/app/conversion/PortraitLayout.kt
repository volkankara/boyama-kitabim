package com.boyamakitabim.app.conversion

import kotlin.math.*
import org.opencv.core.*
import org.opencv.geometry.Geometry
import org.opencv.imgproc.Imgproc

internal const val ART_W = 1152
internal const val ART_H = 1536
internal val ART = Size(ART_W.toDouble(), ART_H.toDouble())

internal data class FramedPortrait(
    val reference: Mat,
    val classes: Mat,
    val silhouette: Mat,
    val points: List<Point>?,
    val neck: Point?,
    val enlarged: Boolean,
    val bounds: Rect,
)

/**
 * Model predictions are priors. Guided upsampling locates their borders in the original RGB image.
 */
internal class PortraitLayout(
    source: Mat,
    person: Mat,
    scores: FloatArray,
    box: Rect,
    private val m: NativeImages,
) {
    private val lowerEdgeCropped = box.y + box.height >= source.rows() - 2
    val probeFrame: Rect
    val reference: Mat
    val silhouette: Mat
    private val classes: Mat

    init {
        val scale = minOf(492.0 / box.width, 583.0 / box.height)
        val w = maxOf(1, (box.width * scale).roundToInt())
        val h = maxOf(1, (box.height * scale).roundToInt())
        probeFrame = Rect((PAGE_WIDTH - w) / 2, (PAGE_HEIGHT - h) / 2, w, h)
        val sx = 2.0 * w / box.width
        val sy = 2.0 * h / box.height
        val affine = transform(sx, sy, 2 * probeFrame.x - sx * box.x, 2 * probeFrame.y - sy * box.y)
        val labels = guidedClasses(source, scores)
        val allowed = m.mat()
        Imgproc.dilate(
            person,
            allowed,
            m.kernel((maxOf(source.rows(), source.cols()) / 42).coerceIn(7, 37) or 1),
        )
        labels.setTo(Scalar.all(0.0), m.mat().also { Core.bitwise_not(allowed, it) })
        classes = warp(labels, affine, true)
        silhouette = foreground(classes)
        val fitted = warp(source, affine, false)
        reference = onWhite(fitted, silhouette)
    }

    // The landmark model accepts a crop without a detector box. A semantic face candidate is
    // especially helpful for a side view obscuring one of the two eyes expected by YuNet.
    fun faceProposal(): FloatArray? {
        val face = m.equalsLabel(classes, 3)
        val mask = m.mat()
        val stats = m.mat()
        val n = Imgproc.connectedComponentsWithStats(face, mask, stats, m.mat())
        val id = (1 until n).maxByOrNull { stats.get(it, Imgproc.CC_STAT_AREA)[0] } ?: return null
        val x = stats.get(id, Imgproc.CC_STAT_LEFT)[0].toFloat() / 2
        val y = stats.get(id, Imgproc.CC_STAT_TOP)[0].toFloat() / 2
        val w = stats.get(id, Imgproc.CC_STAT_WIDTH)[0].toFloat() / 2
        val h = stats.get(id, Imgproc.CC_STAT_HEIGHT)[0].toFloat() / 2
        if (minOf(w, h) < 12) return null
        return floatArrayOf(x, y, w, h, x + w * .30f, y + h * .39f, x + w * .70f, y + h * .39f)
    }

    private fun transform(sx: Double, sy: Double, x: Double, y: Double) =
        m.keep(Mat(2, 3, CvType.CV_64F)).apply { put(0, 0, sx, 0.0, x, 0.0, sy, y) }

    private fun warp(image: Mat, affine: Mat, mask: Boolean) =
        m.mat().also {
            Imgproc.warpAffine(
                image,
                it,
                affine,
                ART,
                if (mask) Imgproc.INTER_NEAREST else Imgproc.INTER_LINEAR,
                Core.BORDER_CONSTANT,
                if (mask) Scalar.all(0.0) else WHITE,
            )
        }

    private fun foreground(labels: Mat) =
        m.mat().also { Imgproc.threshold(labels, it, 0.0, 255.0, Imgproc.THRESH_BINARY) }

    private fun onWhite(photo: Mat, mask: Mat) =
        m.keep(Mat(ART, photo.type(), WHITE)).also { photo.copyTo(it, mask) }

    private fun guidedClasses(source: Mat, scores: FloatArray): Mat =
        NativeImages().use { t ->
            val size = Size(256.0, 256.0)
            val small = t.resized(source, size, Imgproc.INTER_AREA)
            val prior =
                ByteArray(256 * 256) { i ->
                    var best = 0
                    for (c in 1..5) if (scores[6 * i + c] > scores[6 * i + best]) best = c
                    best.toByte()
                }
            val map = t.keep(Mat(size, CvType.CV_8U)).apply { put(0, 0, prior) }
            val guide =
                Array(3) { c ->
                    t.mat().also {
                        Core.extractChannel(small, it, c)
                        it.convertTo(it, CvType.CV_32F, 1.0 / 255)
                    }
                }
            fun blur(a: Mat, b: Mat) = Imgproc.GaussianBlur(a, b, Size(0.0, 0.0), 2.2)
            val mean = guide.map { a -> t.mat().also { blur(a, it) } }
            val variance = t.keep(Mat(size, CvType.CV_32F, Scalar.all(.0018)))
            for (c in 0..2) {
                val v = t.mat()
                Core.multiply(guide[c], guide[c], v)
                blur(v, v)
                Core.subtract(v, t.keep(mean[c].mul(mean[c])), v)
                Core.add(variance, v, variance)
            }
            val full =
                Array(3) { c ->
                    t.mat().also {
                        Core.extractChannel(source, it, c)
                        it.convertTo(it, CvType.CV_32F, 1.0 / 255)
                    }
                }
            val winner = m.keep(Mat.zeros(source.size(), CvType.CV_8U))
            val best = t.keep(Mat(source.size(), CvType.CV_32F, Scalar.all(-10.0)))
            for (id in 0..5) NativeImages().use { k ->
                val p = k.equalsLabel(map, id)
                p.convertTo(p, CvType.CV_32F, 1.0 / 255)
                val meanP = k.mat()
                blur(p, meanP)
                val bias = k.keep(meanP.clone())
                val score = k.keep(Mat.zeros(source.size(), CvType.CV_32F))
                for (c in 0..2) {
                    val a = k.keep(p.mul(guide[c]))
                    blur(a, a)
                    Core.subtract(a, k.keep(meanP.mul(mean[c])), a)
                    Core.divide(a, variance, a)
                    Core.subtract(bias, k.keep(a.mul(mean[c])), bias)
                    val coeff = k.resized(a, source.size(), Imgproc.INTER_LINEAR)
                    Core.add(score, k.keep(coeff.mul(full[c])), score)
                }
                Core.add(score, k.resized(bias, source.size(), Imgproc.INTER_LINEAR), score)
                Core.addWeighted(
                    score,
                    .84,
                    k.resized(p, source.size(), Imgproc.INTER_LINEAR),
                    .16,
                    0.0,
                    score,
                )
                val better = k.mat()
                Core.compare(score, best, better, Core.CMP_GT)
                winner.setTo(Scalar.all(id.toDouble()), better)
                Core.max(best, score, best)
            }
            Imgproc.medianBlur(winner, winner, 5)
            winner
        }

    fun frame(landmarks: List<Point>?, enlarge: Boolean): FramedPortrait {
        var labels = classes
        var photo = reference
        var points = landmarks
        var pivot: Point? = null
        if (points != null) {
            val p = points
            val chin = p[152]
            val templeSpan = hypot(p[454].x - p[234].x, p[454].y - p[234].y)
            val face = m.equalsLabel(classes, 3)
            val facePixels = ByteArray(ART_W * ART_H).also { face.get(0, 0, it) }
            // The bottom of face-skin over the centre of the jaw is the head/neck junction.
            val bottom = ArrayList<Point>()
            val radius = maxOf(3, (templeSpan * .19).toInt())
            for (x in
                (chin.x.toInt() - radius).coerceAtLeast(0)..(chin.x.toInt() + radius).coerceAtMost(
                        ART_W - 1
                    ) step 3) {
                val lo = (chin.y - templeSpan * .24).toInt().coerceAtLeast(0)
                val hi = (chin.y + templeSpan * .22).toInt().coerceAtMost(ART_H - 1)
                val y = (hi downTo lo).firstOrNull { facePixels[it * ART_W + x].toInt() != 0 }
                if (y != null) bottom += Point(x.toDouble(), y.toDouble())
            }
            pivot =
                if (bottom.size > 2)
                    Point(
                        bottom.map { it.x }.average(),
                        bottom.map { it.y }.sorted()[bottom.size / 2],
                    )
                else chin
            if (enlarge) {
                val head = m.mat()
                Core.bitwise_or(m.equalsLabel(classes, 1), face, head)
                val seed = m.keep(Mat.zeros(ART, CvType.CV_8U))
                val hull =
                    m.keep(
                        MatOfPoint(
                            *listOf(10, 338, 454, 397, 152, 172, 234, 109)
                                .map { p[it] }
                                .toTypedArray()
                        )
                    )
                Imgproc.fillConvexPoly(seed, hull, WHITE)
                Imgproc.dilate(
                    seed,
                    seed,
                    m.kernel((templeSpan * .31).toInt().coerceIn(7, 151) or 1),
                )
                Core.bitwise_and(m.equalsLabel(classes, 5), seed, seed)
                Core.bitwise_or(head, seed, head)
                // Keep hair connected to this subject's face, including long hair beyond the face
                // box.
                val components = m.mat()
                val stats = m.mat()
                val n = Imgproc.connectedComponentsWithStats(head, components, stats, m.mat())
                val faceSeed = p[168]
                val hit =
                    components
                        .get(
                            faceSeed.y.toInt().coerceIn(0, ART_H - 1),
                            faceSeed.x.toInt().coerceIn(0, ART_W - 1),
                        )[0]
                        .toInt()
                if (n > 1) {
                    val id =
                        if (hit > 0) hit
                        else (1 until n).maxBy { stats.get(it, Imgproc.CC_STAT_AREA)[0] }
                    val main = m.equalsLabel(components, id)
                    // Spectacle rims can be detached from skin by their transparent lens interiors.
                    Imgproc.dilate(main, main, m.kernel(13))
                    Core.bitwise_and(head, main, head)
                }
                val k = 1.18
                val anchor = pivot
                val grow = transform(k, k, anchor.x * (1 - k), anchor.y * (1 - k))
                val bigHead = warp(head, grow, true)
                // An inverse warp gives every output pixel a source. The collar meets the
                // enlarged jaw continuously even when the original face mask is concave.
                val inverse = m.mat()
                Core.bitwise_not(bigHead, inverse)
                val distance = m.mat()
                Imgproc.distanceTransform(inverse, distance, Geometry.DIST_L2, 3)
                val count = ART_W * ART_H
                val distances = FloatArray(count).also { distance.get(0, 0, it) }
                val mapX = FloatArray(count)
                val mapY = FloatArray(count)
                val feather =
                    maxOf(42.0, templeSpan * .68, Geometry.boundingRect(bigHead).height * .28)
                for (y in 0 until ART_H) for (x in 0 until ART_W) {
                    val i = y * ART_W + x
                    val u = (distances[i] / feather).coerceIn(0.0, 1.0)
                    val weight = 1.0 - u * u * (3.0 - 2.0 * u)
                    val back = weight * (1.0 / k - 1.0)
                    mapX[i] = (x + back * (x - anchor.x)).toFloat()
                    mapY[i] = (y + back * (y - anchor.y)).toFloat()
                }
                val mx = m.keep(Mat(ART, CvType.CV_32F)).apply { put(0, 0, mapX) }
                val my = m.keep(Mat(ART, CvType.CV_32F)).apply { put(0, 0, mapY) }
                labels =
                    m.mat().also {
                        Imgproc.remap(
                            classes,
                            it,
                            mx,
                            my,
                            Imgproc.INTER_NEAREST,
                            Core.BORDER_CONSTANT,
                            BLACK,
                        )
                    }
                photo =
                    m.mat().also {
                        Imgproc.remap(
                            reference,
                            it,
                            mx,
                            my,
                            Imgproc.INTER_LINEAR,
                            Core.BORDER_CONSTANT,
                            WHITE,
                        )
                    }
                points =
                    p.map {
                        Point(anchor.x + (it.x - anchor.x) * k, anchor.y + (it.y - anchor.y) * k)
                    }
            }
        }
        val b = Geometry.boundingRect(foreground(labels))
        val scale = minOf(.94 * ART_W / b.width, .867 * ART_H / b.height)
        val x = (ART_W - b.width * scale) / 2 - b.x * scale
        val y = (ART_H - b.height * scale) / 2 - b.y * scale
        val matrix = transform(scale, scale, x, y)
        val framed = warp(labels, matrix, true)
        if (lowerEdgeCropped) roundCutEdge(framed)
        val mask = foreground(framed)
        fun mapped(p: Point) = Point(x + scale * p.x, y + scale * p.y)
        return FramedPortrait(
            onWhite(warp(photo, matrix, false), mask),
            framed,
            mask,
            points?.map(::mapped),
            pivot?.let(::mapped),
            enlarge && points != null,
            Geometry.boundingRect(mask),
        )
    }

    private fun roundCutEdge(framed: Mat) {
        val bounds = Geometry.boundingRect(foreground(framed))
        val floor = bounds.y + bounds.height - 1
        val row = ByteArray(ART_W)
        framed.get((floor - 2).coerceAtLeast(bounds.y), 0, row)
        val left = row.indexOfFirst { it.toInt() != 0 }
        val right = row.indexOfLast { it.toInt() != 0 }
        if (left < 0 || right - left < bounds.width * .28) return
        val center = bounds.x + bounds.width * .5
        val radius = bounds.width * .5
        val depth = bounds.height * .063
        for (y in (floor - depth.toInt() - 1).coerceAtLeast(0)..floor) {
            framed.get(y, 0, row)
            for (x in row.indices) {
                val u = ((x - center) / radius).coerceIn(-1.0, 1.0)
                if (y > floor - depth * u * u) row[x] = 0
            }
            framed.put(y, 0, row)
        }
    }
}
