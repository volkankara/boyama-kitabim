package com.boyamakitabim.app.conversion

import java.io.File
import kotlin.math.*
import org.opencv.core.*
import org.opencv.geometry.Geometry
import org.opencv.imgproc.Imgproc

internal class VectorColoringPage(
    private val page: FramedPortrait,
    private val learned: Mat,
    private val facePrior: Mat?,
    private val directory: File,
    private val fitToPhoto: Boolean,
    private val layered:Boolean,
    private val checkActive: () -> Unit,
) {
    private val height = page.bounds.height.toDouble()
    private val silhouettePen = height * .01
    private val regionPen = (height * .0039).coerceAtLeast(2.1)
    private val facePen = (height * .0018).coerceAtLeast(1.2)
    private val palette =
        arrayOf(
            Scalar(255.0, 255.0, 255.0),
            Scalar(73.0, 81.0, 102.0),
            Scalar(132.0, 195.0, 238.0),
            Scalar(178.0, 208.0, 252.0),
            Scalar(193.0, 150.0, 91.0),
            Scalar(111.0, 181.0, 91.0),
            Scalar(104.0, 108.0, 124.0),
            WHITE,
            Scalar(63.0, 60.0, 58.0),
            Scalar(139.0, 108.0, 83.0),
            Scalar(190.0, 153.0, 116.0),
            Scalar(226.0, 200.0, 169.0),
        )

    private fun NativeImages.blank() = keep(Mat(ART, CvType.CV_8UC1, WHITE))

    private fun colourMap(labels: Mat, m: NativeImages): Mat {
        val channels =
            (0..2).map { c ->
                val lut =
                    m.keep(Mat(1, 256, CvType.CV_8U)).apply {
                        put(
                            0,
                            0,
                            ByteArray(256) { i ->
                                (palette.getOrNull(if (i in 12..15) i - 4 else i) ?: WHITE)
                                    .`val`[c]
                                    .toInt()
                                    .toByte()
                            },
                        )
                    }
                m.mat().also { Core.LUT(labels, lut, it) }
            }
        return m.mat().also { Core.merge(channels, it) }
    }

    private fun faceBox(m: NativeImages): Rect? {
        val p = page.points
        val b =
            if (p != null) Geometry.boundingRect(m.keep(MatOfPoint(*p.toTypedArray())))
            else Geometry.boundingRect(m.equalsLabel(page.classes, 3))
        if (b.width < 12 || b.height < 12) return null
        val pad = (b.width * .08).toInt() + 4
        return Rect(b.x - pad, b.y - pad, b.width + 2 * pad, b.height + 2 * pad)
    }

    fun render() =
        NativeImages().use { m ->
            writeStage(directory, DrawingStage.SUBJECT, page.reference)
            writeStage(directory, DrawingStage.MASK, page.silhouette)
            writeStage(directory, DrawingStage.CLASSES, colourMap(page.classes, m))
            val framed = m.keep(page.reference.clone())
            Imgproc.rectangle(framed, page.bounds, Scalar(120.0, 92.0, 30.0), 3, Imgproc.LINE_AA)
            page.neck?.let {
                Imgproc.drawMarker(
                    framed,
                    it,
                    Scalar(40.0, 68.0, 214.0),
                    Imgproc.MARKER_CROSS,
                    22,
                    3,
                    Imgproc.LINE_AA,
                )
            }
            writeStage(directory, DrawingStage.FRAME, framed)
            val regions = PortraitRegions(page, m)
            regions.clothing(learned.takeIf { fitToPhoto })
            checkActive()
            regions.facialHair(fitToPhoto)
            regions.fingers()
            if (fitToPhoto) regions.hairLines += HairLocks.measure(page, regions.hair)
            else regions.hairLocks()
            checkActive()
            val bytes = regions.cleaned()
            if (Core.countNonZero(regions.beard) == 0) File(directory, "no-beard").createNewFile()
            if (regions.hairLines.isEmpty()) File(directory, "no-hair-locks").createNewFile()
            val edges = VectorPaths.seams(bytes, ART_W, ART_H)
            val perimeterMask =
                if (fitToPhoto)
                    m.mat().also { v ->
                        Imgproc.GaussianBlur(
                            page.silhouette,
                            v,
                            Size(0.0, 0.0),
                            (height * .0028).coerceIn(2.2, 4.5),
                        )
                        Imgproc.threshold(v, v, 127.0, 255.0, Imgproc.THRESH_BINARY)
                    }
                else page.silhouette
            val perimeter =
                VectorPaths.contours(
                    perimeterMask,
                    height * height * .00012,
                    if (fitToPhoto) 3.15 else 2.6,
                )
            val smoothRim = perimeter.flatMap { VectorPaths.smooth(it.points, true) }
            val outerBand = m.mat()
            Imgproc.erode(page.silhouette, outerBand, m.kernel(9))
            fun connectRim(ink: Mat, e: PenCurve, width: Double) {
                if (e.closed || smoothRim.isEmpty()) return
                for (p in listOf(e.points.first(), e.points.last())) {
                    if (
                        outerBand
                            .get(
                                p.y.toInt().coerceIn(0, ART_H - 1),
                                p.x.toInt().coerceIn(0, ART_W - 1),
                            )[0] > 0
                    )
                        continue
                    val hit = smoothRim.minBy { (p.x - it.x).pow(2) + (p.y - it.y).pow(2) }
                    if (distance(p, hit) < silhouettePen * 4)
                        VectorPaths.stroke(ink, PenCurve(listOf(p, hit), false), width)
                }
            }
            val objectMask = m.equalsLabel(page.classes, 5)
            fun masked(layer: Mat, mask: Mat, lines: List<PenCurve>, width: Double) =
                NativeImages().use { tmp ->
                    val ink = tmp.blank()
                    lines.forEach { VectorPaths.stroke(ink, it, width) }
                    Core.min(layer, ink, ink)
                    ink.copyTo(layer, mask)
                }
            val box = faceBox(m)
            fun stage(stage: DrawingStage, block: (Mat) -> Unit) =
                NativeImages().use { t ->
                    val out = t.blank()
                    block(out)
                    writeStage(directory, stage, out)
                }
            stage(DrawingStage.HAIR) { ink ->
                VectorPaths.contours(regions.hair, 100.0, 2.6).forEach {
                    VectorPaths.stroke(ink, it, regionPen)
                }
                regions.hairLines.forEach { VectorPaths.stroke(ink, it, facePen) }
            }
            stage(DrawingStage.BEARD) { ink ->
                VectorPaths.contours(regions.beard, 120.0, 2.6).forEach {
                    VectorPaths.stroke(ink, it, regionPen)
                }
            }
            stage(DrawingStage.HANDS) { ink ->
                VectorPaths.contours(regions.hands, 150.0, 2.6).forEach {
                    VectorPaths.stroke(ink, it, regionPen)
                }
                val others = m.equalsLabel(page.classes, 5)
                VectorPaths.contours(others, 110.0, 2.6).forEach {
                    VectorPaths.stroke(ink, it, regionPen)
                }
                regions.heldObject?.let { masked(ink, objectMask, listOf(it), regionPen * .78) }
                regions.handLines.forEach { VectorPaths.stroke(ink, it, facePen) }
            }
            val clothDebug = colourMap(regions.zones, m)
            val clothMask = m.mat()
            Core.compare(page.classes, Scalar.all(4.0), clothMask, Core.CMP_NE)
            clothDebug.setTo(WHITE, clothMask)
            regions.buttons.forEach { (p, r) ->
                Imgproc.circle(clothDebug, p, r.roundToInt(), BLACK, 3, Imgproc.LINE_AA)
            }
            writeStage(directory, DrawingStage.CLOTHES, clothDebug)
            val raw = m.mat()
            Imgproc.morphologyEx(regions.zones, raw, Imgproc.MORPH_GRADIENT, m.kernel(3))
            Imgproc.threshold(raw, raw, 0.0, 255.0, Imgproc.THRESH_BINARY_INV)
            val expression =
                page.points
                    ?.takeUnless { fitToPhoto }
                    ?.let { p ->
                        PortraitExpression(page.reference, p.map { Point(it.x * .5, it.y * .5) }, m)
                            .also { it.draw(page.silhouette, page.classes, m) }
                    }
            val pupils = if (layered) m.keep(Mat.zeros(ART, CvType.CV_8U)) else null
            val likeness =
                page.points
                    ?.takeIf { fitToPhoto }
                    ?.let { PortraitLikeness(page, it, m, pupils).also { v -> v.draw(facePrior) } }
            if (fitToPhoto)
                writeStage(
                    directory,
                    DrawingStage.EXPRESSION_GUIDE,
                    likeness?.guide() ?: page.reference,
                )
            val faceFeatures = m.blank()
            val lensWalls=m.blank()
            val facialFields=likeness?.featureKinds?:m.keep(Mat.zeros(ART,CvType.CV_8U))
            drawFace(faceFeatures, box, m, lensWalls, facialFields.takeIf { layered }, pupils)
            val whitePaper = pupils?.let { RegionLayers.whitePaper(facialFields, it, m) }
            var walls:Mat?=null
            for (detail in listOf(DrawingDetail.MEDIUM,DrawingDetail.LOW,DrawingDetail.HIGH)) NativeImages().use { t ->
                checkActive()
                val n = detail.ordinal
                writeStage(directory, DrawingStage.BINARY, raw, detail)
                val out = t.blank()
                val structuralLevel=if(layered)1 else n
                val penScale = listOf(.91, 1.0, 1.06)[structuralLevel]
                edges.forEach { e ->
                    val a = e.pair / 32
                    val b = e.pair % 32
                    val width =
                        (if (a == 3 && b == 6) regionPen * (if (fitToPhoto) .53 else .72)
                        else regionPen) * penScale
                    val epsilon =
                        when {
                            a >= 8 && b >= 8 -> listOf(13.0, 8.2, 5.3)[structuralLevel]
                            b == 6 -> listOf(6.5, 4.7, 3.2)[structuralLevel]
                            else -> listOf(3.7, 2.65, 1.8)[structuralLevel]
                        }
                    val path = VectorPaths.simplify(e.points, e.closed, epsilon)
                    if (path.size >= if (e.closed) 3 else 2) {
                        VectorPaths.stroke(out, e.copy(points = path), width)
                        connectRim(out, e, width)
                    }
                }
                perimeter.forEach { VectorPaths.outline(out, it, box, silhouettePen, regionPen) }
                if(layered && walls==null){
                    val structural=t.keep(out.clone())
                    Core.min(structural,lensWalls,structural)
                    regions.heldObject?.takeIf{it.closed}?.let{masked(structural,objectMask,listOf(it),regionPen*.78)}
                    val features=facialFields
                    walls=RegionLayers.create(structural,features,regions.zones,directory,m)
                }
                masked(out, regions.hair, regions.hairLines.take(4 + n), regionPen * .71)
                regions.handLines.take(minOf(3, 2 + n)).forEach {
                    VectorPaths.stroke(out, it, facePen)
                }
                regions.heldObject?.let { masked(out, objectMask, listOf(it), regionPen * .78) }
                for ((p, r) in regions.buttons) {
                    Imgproc.circle(out, p, r.roundToInt(), WHITE, Imgproc.FILLED, Imgproc.LINE_AA)
                    Imgproc.circle(
                        out,
                        p,
                        r.roundToInt(),
                        BLACK,
                        regionPen.roundToInt().coerceAtLeast(2),
                        Imgproc.LINE_AA,
                    )
                }
                writeStage(directory, DrawingStage.CLEAN, out, detail)
                fun expressionOn(layer: Mat) {
                    likeness?.applyTo(layer)
                    if (expression != null) {
                        Core.bitwise_not(layer, layer)
                        expression.applyTo(layer)
                        Core.bitwise_not(layer, layer)
                    }
                }
                val faceOnly = t.keep(faceFeatures.clone())
                expressionOn(faceOnly)
                writeStage(directory, DrawingStage.FACE, faceOnly, detail)
                if (detail == DrawingDetail.MEDIUM) {
                    val widths = t.blank()
                    edges.forEach { VectorPaths.stroke(widths, it, regionPen) }
                    perimeter.forEach {
                        VectorPaths.outline(widths, it, box, silhouettePen, regionPen)
                    }
                    Core.min(widths, faceOnly, widths)
                    writeStage(directory, DrawingStage.WIDTHS, widths)
                }
                Core.min(out, faceFeatures, out)
                expressionOn(out)
                if (fitToPhoto) ColorableCells.simplify(out, page)
                whitePaper?.restore(out)
                walls?.let { RegionLayers.decorate(out, it, directory, detail, t) }
                writeStage(directory, DrawingStage.PAGE, out, detail)
            }
        }

    private fun drawFace(target: Mat, box: Rect?, m: NativeImages, lensWalls: Mat, facialFields: Mat?, pupils: Mat?) {
        val p = page.points
        if (p == null) {
            if (fitToPhoto && ProfileDrawing.draw(page, target, m, facialFields, pupils)) return
            // Without landmarks use broad tonal cells inside face-skin, gated by the cartoon model.
            if (box == null) return
            val gray = m.mat()
            Imgproc.cvtColor(page.reference, gray, Imgproc.COLOR_BGR2GRAY)
            Imgproc.GaussianBlur(gray, gray, Size(0.0, 0.0), 5.0)
            val skin = m.equalsLabel(page.classes, 3)
            val features = m.mat()
            Imgproc.threshold(
                gray,
                features,
                Core.mean(gray, skin).`val`[0] * .65,
                255.0,
                Imgproc.THRESH_BINARY_INV,
            )
            Core.bitwise_and(features, skin, features)
            VectorPaths.contours(features, 90.0, 2.2)
                .sortedByDescending { it.points.size }
                .take(6)
                .forEach { line ->
                    if (
                        line.points.any { q ->
                            learned
                                .get(
                                    (q.y * .5).toInt().coerceIn(0, PAGE_HEIGHT - 1),
                                    (q.x * .5).toInt().coerceIn(0, PAGE_WIDTH - 1),
                                )[0] < 205
                        }
                    )
                        VectorPaths.stroke(target, line, facePen)
                }
            return
        }
        fun curve(vararg ids: Int, width: Double = facePen) =
            VectorPaths.stroke(target, PenCurve(ids.map { p[it] }, false), width)
        fun brow(above: IntArray, below: IntArray) {
            val top = above.indices.map { mixPoint(p[above[it]], p[below[it]], .29) }
            val lower =
                above.indices.map {
                    mixPoint(
                        p[above[it]],
                        p[below[it]],
                        if (it == 0 || it == above.lastIndex) .56 else .79,
                    )
                }
            VectorPaths.fill(target, VectorPaths.smooth(top + lower.asReversed(), true), BLACK)
        }
        if (!fitToPhoto) {
            brow(intArrayOf(70, 63, 105, 66, 107), intArrayOf(46, 53, 52, 65, 55))
            brow(intArrayOf(336, 296, 334, 293, 300), intArrayOf(285, 295, 282, 283, 276))
            val turn = FacePose.turn(p)
            if (abs(turn) > .30) {
                curve(197, 195, 5, 4, 1, 19, 2)
                if (turn < 0) curve(326, 460, 327, 294, 278) else curve(97, 240, 98, 64, 48)
            } else {
                curve(195, 5, 4, 98, 97, 2)
                curve(326, 327, 294)
            }
            // One measured cheek fold on the exposed side; omit it if the photograph supplies no
            // local
            // contrast.
            val sign = if (turn < 0) 1 else -1
            val side = if (sign > 0) 327 else 98
            val corner = if (sign > 0) 291 else 61
            val span = distance(p[33], p[263])
            val drift = span * .10
            val a = mixPoint(p[side], p[corner], .25)
            val b = mixPoint(p[side], p[corner], .74)
            val fold =
                listOf(
                    Point(a.x + sign * drift, a.y),
                    Point((a.x + b.x) * .5 + sign * drift * 1.45, (a.y + b.y) * .5),
                    Point(b.x + sign * drift, b.y + drift * .28),
                )
            fun l(q: Point, offset: Double) =
                page.reference
                    .get(
                        q.y.toInt().coerceIn(0, ART_H - 1),
                        (q.x + offset).toInt().coerceIn(0, ART_W - 1),
                    )
                    .average()
            if (
                abs(turn) > .35 &&
                    fold.sumOf { abs(l(it, -drift * .4) - l(it, drift * .4)) } / 3 > 12
            )
                VectorPaths.stroke(target, PenCurve(fold, false), facePen * .76)
        }
        val turn = FacePose.turn(p)
        if (abs(turn) > .29) drawNearEar(target, turn, p, m)
        val span = distance(p[33], p[263])
        // Preserve clear lenses even if the multiclass model only detects the dark frame segments.
        val accessory = m.equalsLabel(page.classes, 5)
        val eyes = listOf(33 to 133, 362 to 263)
        val rims =
            eyes.map { (a, b) ->
                val c = mixPoint(p[a], p[b], .5)
                val eyeWidth = distance(p[a], p[b])
                val rx = maxOf(eyeWidth * .85, span * .27)
                val ry = maxOf(eyeWidth * .62, span * .17)
                val x = (c.x - rx * 1.3).toInt().coerceIn(0, ART_W - 1)
                val y = (c.y - ry * 1.22).toInt().coerceIn(0, ART_H - 1)
                val roi =
                    Rect(
                        x,
                        y,
                        (2.6 * rx).toInt().coerceIn(1, ART_W - x),
                        (2.44 * ry).toInt().coerceIn(1, ART_H - y),
                    )
                val mask = m.keep(accessory.submat(roi))
                if (Core.countNonZero(mask) < roi.area() * .025) null
                else {
                    val arc =
                        (0..23).map { i ->
                            val th = i * PI / 12
                            val cs = cos(th)
                            val sn = sin(th)
                            Point(
                                c.x + rx * sign(cs) * abs(cs).pow(.75),
                                c.y + ry * sign(sn) * abs(sn).pow(.75),
                            )
                        }
                    PenCurve(arc, true)
                }
            }
        if (rims.all { it != null }) {
            rims.filterNotNull().forEach { VectorPaths.stroke(target, it, regionPen);VectorPaths.stroke(lensWalls,it,regionPen) }
            VectorPaths.stroke(
                target,
                PenCurve(listOf(rims[0]!!.points[0], rims[1]!!.points[12]), false),
                facePen,
            )
        }
    }

    private fun drawNearEar(target: Mat, turn: Double, p: List<Point>, m: NativeImages) {
        val side = if (turn < 0) 1 else -1
        val eye = mixPoint(p[33], p[263], .5)
        val face = m.equalsLabel(page.classes, 3)
        val bounds = Geometry.boundingRect(face)
        val span = distance(p[10], p[152])
        val outer = if (side > 0) bounds.x + bounds.width - 1.0 else bounds.x.toDouble()
        val x0 = outer - side * span * .061
        val y0 = eye.y + span * .026
        val bgr = page.reference
        fun tone(x: Int, y: Int) =
            bgr.get(y.coerceIn(0, ART_H - 1), x.coerceIn(0, ART_W - 1)).average()
        val arc = ArrayList<Point>()
        var contrast = 0.0
        for ((u, v) in
            listOf(
                -.077 to -.016,
                -.050 to -.053,
                -.018 to -.058,
                .003 to -.018,
                -.008 to .034,
                -.040 to .087,
                -.062 to .092,
            )) {
            val x = x0 + side * u * span
            val y = (y0 + v * span).roundToInt().coerceIn(0, ART_H - 1)
            val radius = maxOf(2, (span * .016).toInt())
            val px =
                (x.roundToInt() - radius..x.roundToInt() + radius)
                    .filter { it in 1 until ART_W - 1 && face.get(y, it)[0] > 0 }
                    .minByOrNull { tone(it, y) + abs(x - it) * .7 } ?: return
            val outerSkin = tone((px + side * span * .033).roundToInt(), y)
            contrast += outerSkin - tone(px, y)
            arc += Point(px.toDouble(), y.toDouble())
        }
        if (contrast / arc.size > 8)
            VectorPaths.stroke(target, PenCurve(arc, false), facePen * 1.08)
    }
}
