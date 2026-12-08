package com.boyamakitabim.app.painting

import java.util.BitSet
import org.junit.Assert.*
import org.junit.Test

class PaintPixelsTest {
    @Test fun fillsRightUpToInkAndOverExistingPaint() {
        val grid = listOf(".......", ".#####.", ".#...#.", ".#.#.#.", ".#...#.", ".#####.", ".......")
        val width = grid.first().length
        val ink = BitSet()
        grid.forEachIndexed { y, row -> row.forEachIndexed { x, ch -> if (ch == '#') ink.set(y * width + x) } }
        val pixels = IntArray(width * grid.size)
        pixels[3 * width + 2] = 91
        assertTrue(scanlineFill(pixels, ink, width, grid.size, 3, 2, 42))
        for (y in grid.indices) for (x in 0 until width) {
            assertEquals("pixel ($x, $y)", if (x in 2..4 && y in 2..4 && grid[y][x] == '.') 42 else 0, pixels[y * width + x])
        }
        assertFalse(scanlineFill(pixels, ink, width, grid.size, 3, 2, 42))
        assertFalse(scanlineFill(pixels, ink, width, grid.size, 3, 3, 42))
    }

    @Test fun diagonalContactDoesNotLeakOrWrapIntoTheNextRow() {
        val ink = BitSet().apply { set(1); set(3); set(5); set(7) }
        val pixels = IntArray(9)
        assertTrue(scanlineFill(pixels, ink, 3, 3, 1, 1, 4))
        assertArrayEquals(intArrayOf(0, 0, 0, 0, 4, 0, 0, 0, 0), pixels)
        assertTrue(scanlineFill(pixels, ink, 3, 3, 2, 0, 8))
        assertEquals(0, pixels[3])
        assertFalse(scanlineFill(pixels, ink, 3, 3, -1, 2, 4))
    }

    @Test fun openPaperFillsEveryEdgeWithoutRecursion() {
        val pixels = IntArray(1024 * 1400)
        assertTrue(scanlineFill(pixels, BitSet(), 1024, 1400, 1023, 1399, -1))
        assertTrue(pixels.all { it == -1 })
    }

    @Test fun oneAndTwoPixelBreaksStopTheFillWithoutExpandingTheOutline() {
        val w=19
        val ink=BitSet(w*w)
        for (i in 3..15) {
            ink.set(3*w+i); ink.set(15*w+i)
            ink.set(i*w+3); ink.set(i*w+15)
        }
        ink.clear(3*w+8); ink.clear(3*w+9); ink.clear(10*w+15)
        val sealed=sealInkGaps(ink,w,w)
        val pixels=IntArray(w*w)
        assertTrue(scanlineFill(pixels,sealed,w,w,8,8,12))
        assertEquals(0,pixels[0])
        assertEquals(12,pixels[4*w+8])
        assertFalse(ink[3*w+8])
        assertTrue(sealed[3*w+8])
    }

    @Test fun antialiasedEdgeGetsColourUnderTheInkWithoutLeaking() {
        val w=7
        val ink=BitSet(21).apply { set(3);set(10);set(17) }
        val pixels=IntArray(21)
        assertTrue(scanlineFill(pixels,ink,w,3,1,1,26,softInk=ink))
        assertEquals(26,pixels[10])
        assertEquals(0,pixels[11])
    }
}
