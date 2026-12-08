package com.boyamakitabim.app.conversion

import android.content.Context
import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay

internal class FakeCartoonConverter(private val assets: AssetManager) : CartoonConverter {
    override suspend fun convert(photo: File): Bitmap {
        delay(2_000)
        return decodeOwnedBitmap(Dispatchers.IO) {
            assets.open("sample_coloring_page.png").use { BitmapFactory.decodeStream(it) }
                ?: throw ConversionException(ConversionProblem.INVALID_IMAGE)
        }
    }
}

internal fun createCartoonConverter(context: Context): CartoonConverter = FakeCartoonConverter(context.assets)

internal fun cameraGuideFaces(context: Context):com.boyamakitabim.app.camera.GuideDetector = com.boyamakitabim.app.camera.PlatformGuideDetector()
