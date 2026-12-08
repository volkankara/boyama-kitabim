package com.boyamakitabim.app.conversion

import kotlin.math.*
import org.opencv.core.*
import org.opencv.imgproc.Imgproc

/** A colour boundary is facial hair only when the chin and moustache also supply fine texture. */
internal object BeardContour {
    fun draw(page: FramedPortrait, lab: Mat, gray: Mat, beard: Mat, zones: Mat) {
        val p = page.points ?: return
        val f = FeatureAxis(p[33], p[263])
        val mouth = distance(p[61], p[291])
        if (mouth < 14 || f.width < 25) return
        NativeImages().use { m ->
            val face = m.equalsLabel(page.classes, 3)
            val raw = m.mat()
            val smooth = m.mat()
            Imgproc.GaussianBlur(gray, smooth, Size(0.0, 0.0), 2.0)
            Core.absdiff(gray, smooth, raw)
            Imgproc.blur(raw, raw, Size(9.0, 9.0))
            fun median(q: Point, rx: Double, ry: Double): DoubleArray? {
                val values = Array(4) { ArrayList<Double>() }
                for (j in -3..3) for (i in -4..4) {
                    val x =
                        (q.x + f.dx * rx * i / 4 - f.dy * ry * j / 3)
                            .roundToInt()
                            .coerceIn(0, ART_W - 1)
                    val y =
                        (q.y + f.dy * rx * i / 4 + f.dx * ry * j / 3)
                            .roundToInt()
                            .coerceIn(0, ART_H - 1)
                    if (face.get(y, x)[0] == 0.0) continue
                    val colour = lab.get(y, x)
                    for (c in 0..2) values[c].add(colour[c])
                    values[3].add(raw.get(y, x)[0])
                }
                if (values[0].size < 20) return null
                return DoubleArray(4) { values[it].sorted()[values[it].size / 2] }
            }
            val chin = median(mixPoint(p[17], p[152], .58), mouth * .27, mouth * .10) ?: return
            val moustache = median(mixPoint(p[2], p[0], .45), mouth * .27, mouth * .04) ?: return
            val temple = median(mixPoint(p[168], p[10], .38), mouth * .24, mouth * .08) ?: return
            val cheek = median(mixPoint(p[425], p[327], .42), mouth * .13, mouth * .09) ?: temple
            val normal = (temple[3] + cheek[3]) / 2
            if (
                chin[3] < maxOf(2.6, normal * 1.36 + .6) ||
                    moustache[3] < maxOf(3.0, normal * 1.30 + .6)
            )
                return
            if (temple[0] - moustache[0] < 18 && temple[1] + temple[2] - chin[1] - chin[2] < 9)
                return
            val turn = FacePose.turn(p)
            fun cheekArc(right: Boolean): List<Point> {
                val sign = if (right) 1.0 else -1.0
                val corner = p[if (right) 291 else 61]
                val side = p[if (right) 454 else 234]
                val brow = p[if (right) 263 else 33]
                val wing = p[if (right) 327 else 98]
                val extent = (f.local(side).x - f.local(corner).x) * f.width * sign
                if (extent < mouth * .42) {
                    val end = f.local(corner)
                    return listOf(
                        f.at(end.x + sign * .83, end.y - mouth * .45),
                        mixPoint(wing, corner, .35),
                    )
                }
                val base = f.local(corner)
                val ear = f.local(side)
                val eye = f.local(brow)
                val sideburn = f.at(ear.x * .68 + eye.x * .32, eye.y * .47 + ear.y * .53)
                val below = mixPoint(p[if (right) 361 else 132], p[if (right) 288 else 58], .24)
                val cheekLow = f.at(base.x + sign * .18 * mouth / f.width, base.y + mouth * .14)
                val flow =
                    listOf(
                        sideburn,
                        mixPoint(sideburn, cheekLow, .40),
                        mixPoint(cheekLow, sideburn, .26).let {
                            Point(it.x - f.dy * mouth * .18, it.y + f.dx * mouth * .18)
                        },
                        cheekLow,
                        mixPoint(wing, corner, .66),
                        mixPoint(wing, corner, .13),
                    )
                val guide = FeatureCurves.regular(VectorPaths.smooth(flow, false), 5.0)
                val fitted =
                    FeatureCurves.trace(guide, (mouth * .13).coerceIn(3.0, 12.0), 1.7, true) {
                        q,
                        n,
                        _ ->
                        val d = mouth * .075
                        fun sample(k: Double): DoubleArray {
                            val x = (q.x + n.x * k).toInt().coerceIn(0, ART_W - 1)
                            val y = (q.y + n.y * k).toInt().coerceIn(0, ART_H - 1)
                            return lab.get(y, x)
                        }
                        val a = sample(d)
                        val b = sample(-d)
                        abs(a[1] + a[2] - b[1] - b[2]) + .25 * abs(a[0] - b[0])
                    }
                return listOf(below) + VectorPaths.simplify(fitted, false, 3.1)
            }
            val left = cheekArc(false)
            val right = cheekArc(true)
            val nose = mixPoint(p[2], p[0], .13)
            val high = left + listOf(nose) + right.asReversed()
            val l = f.local(high.first())
            val r = f.local(high.last())
            val low = f.local(p[152]).y + mouth * .65
            // At a turned face the hidden jaw projects inward; extend the fill to the true cheek
            // outline.
            fun bottom(side: Point, sign: Double) =
                f.at(side.x + sign * (if (abs(turn) > .35) 1.4 else .5), low)
            VectorPaths.fill(
                beard,
                VectorPaths.smooth(high + listOf(bottom(r, 1.0), bottom(l, -1.0)), true),
                WHITE,
            )
            Imgproc.threshold(beard, beard, 100.0, 255.0, Imgproc.THRESH_BINARY)
            Core.bitwise_and(beard, face, beard)
            zones.setTo(Scalar.all(6.0), beard)
        }
    }
}
