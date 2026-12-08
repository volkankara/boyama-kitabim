package com.boyamakitabim.app.painting

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class PaintRegionsTest {
    @Test
    fun smallRegionsHaveOneTargetAndLockedEyesDoNotRedirectTaps() {
        val pixels =
            IntArray(100 * 60) { if (it == 21 * 100 + 21) 1 else if (it == 25 * 100 + 25) 2 else 0 }
        val map =
            PaintRegions(
                100,
                60,
                pixels,
                listOf(
                    PaintRegion(40 * 100 + 60, 27f, 0),
                    PaintRegion(2121, 1f, 0),
                    PaintRegion(2525, 1f, PaintRegion.EYE),
                ),
            )
        assertEquals(1, map.hit(19, 20, 48f, 6f, true))
        assertEquals(-1, map.hit(25, 25, 48f, 6f, true))
        assertEquals(2, map.hit(25, 25, 48f, 6f, false))
        assertEquals(0, map.hit(63, 30, 48f, 6f, false))
        val file = File.createTempFile("region-map", ".bin")
        try {
            map.save(file)
            val restored = PaintRegions.load(file, 100, 60)
            assertArrayEquals(pixels, restored.labels)
            val colors = IntArray(6000)
            assertTrue(restored.fill(colors, 1, 42) {})
            assertEquals(1, colors.count { it == 42 })
        } finally {
            file.delete()
        }
    }
}
