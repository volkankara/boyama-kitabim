package com.boyamakitabim.app.conversion

import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opencv.core.Point

class FacePoseTest {
    private fun face(
        noseOffset: Double,
        farEyeWidth: Double,
        mirror: Boolean = false,
        roll: Double = 0.0,
    ): List<Point> {
        val result = MutableList(478) { Point() }
        fun measured(x: Double, y: Double): Point {
            val u = if (mirror) -x else x
            return Point(180 + u * cos(roll) - y * sin(roll), 160 + u * sin(roll) + y * cos(roll))
        }
        result[33] = measured(-20 - farEyeWidth / 2, 0.0)
        result[133] = measured(-20 + farEyeWidth / 2, 0.0)
        result[362] = measured(8.0, 0.0)
        result[263] = measured(32.0, 0.0)
        result[1] = measured(noseOffset, 44.0)
        return result
    }

    @Test
    fun strongProfileWorksOnEitherSideAndWithHeadTilt() {
        assertTrue(FacePose.isProfile(face(-25.0, 11.0)))
        assertTrue(FacePose.isProfile(face(-25.0, 11.0, mirror = true, roll = .44)))
    }

    @Test
    fun offsetAndForeshorteningMustBothAgree() {
        assertFalse(FacePose.isProfile(face(-17.0, 11.0)))
        assertFalse(FacePose.isProfile(face(-25.0, 23.0)))
        assertFalse(FacePose.isProfile(List(478) { Point(80.0, 90.0) }))
    }
}
