package com.boyamakitabim.app.conversion

import kotlin.math.sqrt
import org.opencv.core.*
import org.opencv.imgproc.Imgproc

/**
 * A bounded change of proportions. Use the same coordinates for the picture, mask and face mesh.
 */
internal class PortraitProportions(face: FloatArray, private val images: NativeImages) {
    private val cx = face[0] + face[2] * .5
    private val cy = face[1] + face[3] * .44
    private val rx = face[2] * 1.55
    private val ry = face[3] * 1.48
    private val strength = if (face[2] < PAGE_WIDTH * .33) .32 else .23
    private val mapX = images.keep(Mat(PAPER, CvType.CV_32F))
    private val mapY = images.keep(Mat(PAPER, CvType.CV_32F))

    private fun gain(r2: Double): Double {
        val weight = (1.0 - r2).coerceAtLeast(0.0)
        return 1.0 - strength * weight * weight
    }

    init {
        val xmap = FloatArray(PAGE_WIDTH * PAGE_HEIGHT)
        val ymap = FloatArray(xmap.size)
        for (y in 0 until PAGE_HEIGHT) for (x in 0 until PAGE_WIDTH) {
            val dx = (x - cx) / rx
            val dy = (y - cy) / ry
            val k = gain(dx * dx + dy * dy)
            val i = y * PAGE_WIDTH + x
            xmap[i] = (cx + (x - cx) * k).toFloat()
            ymap[i] = (cy + (y - cy) * k).toFloat()
        }
        mapX.put(0, 0, xmap)
        mapY.put(0, 0, ymap)
    }

    fun image(source: Mat, discrete: Boolean = false): Mat =
        images.mat().also {
            Imgproc.remap(
                source,
                it,
                mapX,
                mapY,
                if (discrete) Imgproc.INTER_NEAREST else Imgproc.INTER_LINEAR,
                Core.BORDER_CONSTANT,
                if (discrete) Scalar.all(0.0) else WHITE,
            )
        }

    fun point(p: Point): Point {
        val dx = (p.x - cx) / rx
        val dy = (p.y - cy) / ry
        val radius = sqrt(dx * dx + dy * dy)
        if (radius >= 1 || radius < .00001) return p
        var low = radius
        var high = 1.0
        repeat(15) {
            val r = (low + high) * .5
            if (r * gain(r * r) < radius) low = r else high = r
        }
        val scale = (low + high) * .5 / radius
        return Point(cx + (p.x - cx) * scale, cy + (p.y - cy) * scale)
    }
}
