package com.boyamakitabim.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.boyamakitabim.app.conversion.*
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.opencv.android.OpenCVLoader
import org.opencv.core.*
import org.opencv.imgproc.Imgproc

@RunWith(AndroidJUnit4::class)
class PortraitExpressionTest {
    private val x = 180.0
    private val y = 270.0
    private val width = 70.0

    private fun curve(points: MutableList<Point>, ids: List<Int>, height: Double): List<Point> =
        ids.mapIndexed { i, id ->
            val t = i.toDouble() / ids.lastIndex
            Point(x + width * t, y + height * sin(PI * t)).also { points[id] = it }
        }

    private fun NativeImages.render(photo: Mat, points: List<Point>): Mat {
        val mask = keep(Mat(PAPER, CvType.CV_8UC1, WHITE))
        val skin = keep(Mat(PAPER, CvType.CV_8UC1, Scalar.all(3.0)))
        val ink = emptyPage()
        PortraitExpression(photo, points, this).also {
            it.draw(mask, skin, this)
            it.applyTo(ink)
        }
        return ink
    }

    @Test
    fun aSidewaysGlanceMovesThePupilBetweenTheSameTwoLids() {
        assertTrue(OpenCVLoader.initLocal())
        for (gaze in listOf(.30, .70)) NativeImages().use { m ->
            val points = MutableList(478) { Point() }
            val top = curve(points, listOf(362, 398, 384, 385, 386, 387, 388, 466, 263), -8.0)
            val bottom = curve(points, listOf(362, 382, 381, 380, 374, 373, 390, 249, 263), 8.0)
            val photo = m.keep(Mat(PAPER, CvType.CV_8UC3, Scalar(122.0, 155.0, 201.0)))
            val eye = m.keep(faceSpline(top + bottom.asReversed().drop(1).dropLast(1), true))
            Imgproc.fillPoly(photo, listOf(eye), Scalar.all(235.0))
            val cx = x + width * gaze
            points[473] = Point(cx, y)
            points[474] = Point(cx + 8, y)
            points[475] = Point(cx, y - 8)
            points[476] = Point(cx - 8, y)
            points[477] = Point(cx, y + 8)
            Imgproc.circle(photo, points[473], 6, Scalar.all(38.0), Imgproc.FILLED)
            val drawing = m.render(photo, points)
            fun inkAt(u: Double): Int {
                val region =
                    m.keep(drawing.submat(Rect((x + width * u).toInt() - 6, y.toInt() - 3, 13, 7)))
                return Core.countNonZero(region)
            }
            assertTrue(
                "gaze $gaze did not reach the iris position",
                inkAt(gaze) > inkAt(1 - gaze) + 16,
            )
        }
    }

    @Test
    fun aToothySmileKeepsOnePaintCellAndClosedLipsKeepNone() {
        assertTrue(OpenCVLoader.initLocal())
        for (open in listOf(false, true)) NativeImages().use { m ->
            val points = MutableList(478) { Point() }
            val top =
                curve(
                    points,
                    listOf(78, 191, 80, 81, 82, 13, 312, 311, 310, 415, 308),
                    if (open) 0.0 else 5.0,
                )
            val bottom =
                curve(
                    points,
                    listOf(78, 95, 88, 178, 87, 14, 317, 402, 318, 324, 308),
                    if (open) 13.0 else 5.3,
                )
            curve(
                points,
                listOf(61, 146, 91, 181, 84, 17, 314, 405, 321, 375, 291),
                if (open) 24.0 else 12.0,
            )
            val photo = m.keep(Mat(PAPER, CvType.CV_8UC3, Scalar(104.0, 135.0, 187.0)))
            if (open) {
                val teeth = m.keep(faceSpline(top + bottom.asReversed().drop(1).dropLast(1), true))
                Imgproc.fillPoly(photo, listOf(teeth), Scalar(221.0, 232.0, 239.0))
            }
            val drawing = m.render(photo, points)
            val paper = m.mat()
            Imgproc.threshold(drawing, paper, 90.0, 255.0, Imgproc.THRESH_BINARY_INV)
            val labels = m.mat()
            val components = Imgproc.connectedComponents(paper, labels, 4)
            if (!open) {
                assertEquals(
                    "A closed smile must leave the paper connected on both sides of its crease",
                    2,
                    components,
                )
                return@use
            }
            val background = labels.get(0, 0)[0]
            val row = (y + 6).toInt()
            val left = labels.get(row, (x + width * .36).toInt())[0]
            val right = labels.get(row, (x + width * .64).toInt())[0]
            assertEquals(left, right, 0.0)
            assertTrue("test point was on ink", left != 0.0)
            assertTrue("The tooth band should be independently fillable", left != background)
        }
    }
}
