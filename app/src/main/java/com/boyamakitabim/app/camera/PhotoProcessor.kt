package com.boyamakitabim.app.camera

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.util.Size
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlin.math.roundToInt

internal object PhotoProcessor {
    private const val MAX_EDGE = 1536

    fun writeJpeg(source: File, destination: File) {
        writeSampledJpeg({ source.inputStream().buffered() }, ExifInterface(source), destination)
    }

    fun writePickedJpeg(resolver: ContentResolver, uri: Uri, destination: File) {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) throw IOException("Expected a content URI")
        if (Build.VERSION.SDK_INT >= 28) {
            // ImageDecoder applies the encoded orientation and decodes directly at the requested size.
            val image = ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                val size = fittedSize(info.size.width, info.size.height)
                decoder.setTargetSize(size.width, size.height)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
            }
            try { encodeJpeg(image, destination) } finally { image.recycle() }
        } else {
            fun open() = resolver.openInputStream(uri)?.buffered() ?: throw IOException("Cannot open selected photo")
            val exif = try { open().use { ExifInterface(it) } } catch (_: IOException) { null }
            writeSampledJpeg(::open, exif, destination)
        }
    }

    private fun fittedSize(width: Int, height: Int): Size {
        if (width <= 0 || height <= 0) throw IOException("Invalid image bounds")
        val scale = minOf(1f, MAX_EDGE.toFloat() / maxOf(width, height))
        return Size((width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1))
    }

    private fun writeSampledJpeg(open: () -> InputStream, exif: ExifInterface?, destination: File) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Invalid image bounds")

        var sample = 1
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        while (longest / sample >= 2 * MAX_EDGE) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = open().use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IOException("Invalid image")
        try {
            val size = fittedSize(decoded.width, decoded.height)
            val transform = Matrix().apply {
                val scaleX = size.width.toFloat() / decoded.width
                setScale(if (exif?.isFlipped == true) -scaleX else scaleX, size.height.toFloat() / decoded.height)
                postRotate((exif?.rotationDegrees ?: 0).toFloat())
            }
            val upright = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, transform, true)
            try {
                encodeJpeg(upright, destination)
            } finally {
                if (upright !== decoded) upright.recycle()
            }
        } finally {
            decoded.recycle()
        }
    }

    private fun encodeJpeg(image: Bitmap, destination: File) {
        val opaque = if (image.hasAlpha()) {
            Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888).apply {
                Canvas(this).also {
                    it.drawColor(Color.WHITE)
                    it.drawBitmap(image, null, Rect(0, 0, width, height), null)
                }
            }
        } else image
        try {
            destination.outputStream().buffered().use { stream ->
                if (!opaque.compress(Bitmap.CompressFormat.JPEG, 90, stream)) throw IOException("JPEG encoding failed")
            }
        } finally {
            if (opaque !== image) opaque.recycle()
        }
    }
}
