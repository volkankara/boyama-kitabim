package com.boyamakitabim.app.conversion

import android.graphics.Bitmap
import android.graphics.Color
import java.io.File
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal fun coloringPageFile(source: File) =
    if (source.name.endsWith(".page.png")) source else File(source.parentFile, "${source.nameWithoutExtension}.page.png")

internal object ColoringPageProcessor {
    const val THRESHOLD = 160

    suspend fun blackAndWhite(source: Bitmap): Bitmap {
        val width = source.width
        val height = source.height
        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        output.setHasAlpha(false)
        val row = IntArray(width)
        val context = currentCoroutineContext()
        try {
            for (y in 0 until height) {
                context.ensureActive()
                source.getPixels(row, 0, width, 0, y, width, 1)
                for (x in row.indices) {
                    val pixel = row[x]
                    val gray = (299 * Color.red(pixel) + 587 * Color.green(pixel) + 114 * Color.blue(pixel) + 500) / 1000
                    val alpha = Color.alpha(pixel)
                    val onWhite = (gray * alpha + 255 * (255 - alpha) + 127) / 255
                    row[x] = if (onWhite < THRESHOLD) Color.BLACK else Color.WHITE
                }
                output.setPixels(row, 0, width, 0, y, width, 1)
            }
            return output
        } catch (error: Exception) {
            output.recycle()
            throw error
        }
    }
}
