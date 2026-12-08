package com.boyamakitabim.app.painting

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import java.util.ArrayDeque
import java.util.BitSet
import java.util.Arrays

internal enum class PaintTool { FILL, BRUSH, ERASER }
internal data class PenPoint(val x: Float, val y: Float)

// Complete short breaks in horizontal, vertical and diagonal pen strokes without expanding a wall.
internal fun sealInkGaps(ink: BitSet, width: Int, height: Int, gap: Int = 2): BitSet {
    val sealed = ink.clone() as BitSet
    val directions = arrayOf(1 to 0, 0 to 1, 1 to 1, -1 to 1)
    var i = ink.nextSetBit(0)
    while (i >= 0) {
        val x = i % width
        val y = i / width
        for ((dx, dy) in directions) {
            val step = dy * width + dx
            for (k in 1..gap+1) {
                if (x+k*dx !in 0 until width || y+k*dy !in 0 until height) break
                if (!ink[i+k*step]) continue
                for (distance in 1 until k) sealed.set(i+distance*step)
                break
            }
        }
        i = ink.nextSetBit(i+1)
    }
    return sealed
}

// The ink mask alone defines a region. Existing brush marks inside it are recolored as well.
internal fun scanlineFill(
    pixels: IntArray, ink: BitSet, width: Int, height: Int, x: Int, y: Int, color: Int,
    checkActive: () -> Unit = {}, softInk: BitSet? = null,
): Boolean {
    if (x !in 0 until width || y !in 0 until height || ink[y * width + x]) return false
    val seen = ink.clone() as BitSet
    val seeds = ArrayDeque<Int>()
    seeds.add(y * width + x)
    var changed = false
    while (seeds.isNotEmpty()) {
        checkActive()
        val seed = seeds.removeLast()
        if (seen[seed]) continue
        val rowStart = seed / width * width
        val rowEnd = rowStart + width
        var left = seed
        var right = seed + 1
        while (left > rowStart && !seen[left - 1]) left--
        while (right < rowEnd && !seen[right]) right++
        if (!changed) {
            for (i in left until right) if (pixels[i] != color) { changed = true; break }
        }
        Arrays.fill(pixels, left, right, color)
        // Color underneath partially transparent edge pixels without using them to continue the fill.
        if (softInk != null) {
            fun paintEdge(i: Int) {
                if (softInk[i] && pixels[i] != color) { pixels[i] = color; changed = true }
            }
            if (left > rowStart) paintEdge(left-1)
            if (right < rowEnd) paintEdge(right)
            for (i in left until right) {
                if (rowStart > 0) paintEdge(i-width)
                if (rowEnd < pixels.size) paintEdge(i+width)
            }
        }
        seen.set(left, right)
        fun enqueueRuns(start: Int, end: Int) {
            var p = start
            while (p < end) {
                while (p < end && seen[p]) p++
                if (p == end) break
                seeds.add(p)
                do { p++ } while (p < end && !seen[p])
            }
        }
        if (rowStart > 0) enqueueRuns(left - width, right - width)
        if (rowEnd < pixels.size) enqueueRuns(left + width, right + width)
    }
    return changed
}

internal fun drawStroke(canvas: Canvas, points: List<PenPoint>, width: Float, color: Int, erase: Boolean) {
    if (points.isEmpty()) return
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        if (erase) xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        strokeWidth = width
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    if (points.size == 1) {
        canvas.drawCircle(points[0].x, points[0].y, width / 2, paint)
    } else {
        val path = Path().apply {
            moveTo(points.first().x, points.first().y)
            for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
        }
        paint.style = Paint.Style.STROKE
        canvas.drawPath(path, paint)
    }
}

internal fun mergeLayers(colors: Bitmap, lines: Bitmap): Bitmap {
    val result = Bitmap.createBitmap(colors.width, colors.height, Bitmap.Config.ARGB_8888)
    result.density = Bitmap.DENSITY_NONE
    result.setHasAlpha(false)
    Canvas(result).apply {
        drawColor(Color.WHITE)
        val bounds = android.graphics.Rect(0, 0, result.width, result.height)
        drawBitmap(colors, null, bounds, null)
        drawBitmap(lines, null, bounds, null)
    }
    return result
}
