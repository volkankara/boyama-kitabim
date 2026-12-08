package com.boyamakitabim.app.conversion

import kotlin.math.abs
import kotlin.math.hypot
import org.opencv.core.Point

/**
 * Signed horizontal foreshortening from the eye centres and nose tip. Positive points to image
 * right.
 */
internal object FacePose {
    fun isProfile(p: List<Point>): Boolean {
        val left = Point((p[33].x + p[133].x) / 2, (p[33].y + p[133].y) / 2)
        val right = Point((p[362].x + p[263].x) / 2, (p[362].y + p[263].y) / 2)
        val dx = right.x - left.x
        val dy = right.y - left.y
        val span = hypot(dx, dy)
        if (span < 18) return false
        val offset =
            abs((p[1].x - (left.x + right.x) / 2) * dx + (p[1].y - (left.y + right.y) / 2) * dy) /
                (span * span)
        val a = hypot(p[33].x - p[133].x, p[33].y - p[133].y)
        val b = hypot(p[263].x - p[362].x, p[263].y - p[362].y)
        return offset > .52 && minOf(a, b) < maxOf(a, b) * .77
    }

    fun turn(points: List<Point>?): Double {
        if (points == null) return 0.0
        val left = Point((points[33].x + points[133].x) / 2, (points[33].y + points[133].y) / 2)
        val right = Point((points[362].x + points[263].x) / 2, (points[362].y + points[263].y) / 2)
        val dx = right.x - left.x
        val dy = right.y - left.y
        val squared = (dx * dx + dy * dy).coerceAtLeast(1.0)
        val nose = points[1]
        val offset =
            ((nose.x - (left.x + right.x) / 2) * dx + (nose.y - (left.y + right.y) / 2) * dy) /
                squared
        val magnitude = ((abs(offset) - .105) / .34).coerceIn(0.0, 1.0)
        return if (offset < 0) -magnitude else magnitude
    }
}
