package com.boyamakitabim.sunucu

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.math.roundToInt

internal const val MAX_EDGE = 1536
private const val MAX_SOURCE_BYTES = 32L * 1024 * 1024
internal const val MAX_PAGE_BYTES = 12L * 1024 * 1024

internal fun InputStream.copyBoundedTo(out: OutputStream, limit: Long): Long {
    val buffer = ByteArray(32 * 1024)
    var total = 0L
    while (true) {
        val count = read(buffer)
        if (count == -1) break
        total += count
        if (total > limit) throw IOException("Image exceeds size limit")
        out.write(buffer, 0, count)
    }
    return total
}

internal class PageStore(context: Context) {
    private val cache = context.cacheDir
    val page = File(context.filesDir, "published-page.png")

    fun replace(input: InputStream) {
        val source = File.createTempFile("picked-", ".image", cache)
        try {
            source.outputStream().use { input.copyBoundedTo(it, MAX_SOURCE_BYTES) }
            val staged = File.createTempFile("prepared-", ".png", page.parentFile)
            try {
                encode(source, staged)
                Files.move(staged.toPath(), page.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } finally { staged.delete() }
        } finally { source.delete() }
    }

    fun remove() { Files.deleteIfExists(page.toPath()) }

    private fun encode(source: File, output: File) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(source.path, bounds)
        if (bounds.outMimeType !in setOf("image/png", "image/jpeg", "image/webp") ||
            bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Unsupported image")
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (longest / sample >= 2 * MAX_EDGE) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        val original = BitmapFactory.decodeFile(source.path, options) ?: throw IOException("Unreadable image")
        try {
            val exif = try { ExifInterface(source) } catch (_: IOException) { null }
            val scale = minOf(1f, MAX_EDGE.toFloat() / maxOf(original.width, original.height))
            val matrix = Matrix().apply {
                setScale(if (exif?.isFlipped == true) -scale else scale, scale)
                postRotate((exif?.rotationDegrees ?: 0).toFloat())
            }
            val rect = RectF(0f, 0f, original.width.toFloat(), original.height.toFloat())
            matrix.mapRect(rect)
            matrix.postTranslate(-rect.left, -rect.top)
            val image = Bitmap.createBitmap(rect.width().roundToInt().coerceIn(1, MAX_EDGE),
                rect.height().roundToInt().coerceIn(1, MAX_EDGE), Bitmap.Config.ARGB_8888)
            try {
                val ink = Paint(Paint.FILTER_BITMAP_FLAG).apply {
                    colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
                }
                Canvas(image).apply { drawColor(Color.WHITE); drawBitmap(original, matrix, ink) }
                output.outputStream().buffered().use {
                    if (!image.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException("PNG encoding failed")
                }
                if (output.length() !in 1..MAX_PAGE_BYTES) throw IOException("Invalid PNG size")
            } finally { image.recycle() }
        } finally { original.recycle() }
    }
}
