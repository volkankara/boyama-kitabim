package com.boyamakitabim.app

import com.boyamakitabim.app.conversion.*
import org.junit.Assert.*
import org.junit.Test
import org.opencv.android.OpenCVLoader
import org.opencv.core.*

class VectorInkDeviceTest {
    @Test
    fun silhouetteNarrowsAtFaceAndRemainsClosedSubpixelInk() {
        assertTrue(OpenCVLoader.initLocal())
        NativeImages().use { m ->
            val sheet = m.keep(Mat(ART, CvType.CV_8U, WHITE))
            val box =
                PenCurve(
                    listOf(
                        Point(260.25, 160.0),
                        Point(875.75, 160.0),
                        Point(875.75, 1320.0),
                        Point(260.25, 1320.0),
                    ),
                    true,
                )
            // Extra collinear anchors make straight measurements independent of corner rounding.
            val polygon = ArrayList<Point>()
            box.points.forEachIndexed { i, a ->
                val b = box.points[(i + 1) % 4]
                for (k in 0..9) polygon += mixPoint(a, b, k * .1)
            }
            VectorPaths.outline(sheet, PenCurve(polygon, true), Rect(230, 350, 100, 230), 11.6, 4.5)
            val row = ByteArray(ART_W)
            fun thickness(y: Int): Int {
                sheet.get(y, 0, row)
                return (240..280).count { (row[it].toInt() and 255) < 128 }
            }
            assertTrue(thickness(460) in 4..6)
            assertTrue(thickness(950) in 11..13)
            val all = ByteArray(ART_W * ART_H).also { sheet.get(0, 0, it) }
            assertTrue(all.count { (it.toInt() and 255) in 1..254 } > 1000)
            val ink = java.util.BitSet(all.size)
            for (i in all.indices) if ((all[i].toInt() and 255) < 128) ink.set(i)
            val fill = IntArray(all.size)
            assertTrue(
                com.boyamakitabim.app.painting.scanlineFill(fill, ink, ART_W, ART_H, 500, 500, 7)
            )
            assertEquals(7, fill[1080 * ART_W + 585])
            assertEquals(0, fill[0])
        }
    }
}
