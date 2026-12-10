package com.boyamakitabim.app.conversion

import android.graphics.Bitmap
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

internal fun interface CartoonConverter {
    suspend fun convert(photo: File): Bitmap
}

// Hold the decoded pixels across the dispatcher switch, including prompt cancellation.
internal suspend fun decodeOwnedBitmap(dispatcher: CoroutineDispatcher, decode: () -> Bitmap): Bitmap {
    var owned: Bitmap? = null
    try {
        withContext(dispatcher) { owned = decode() }
        return checkNotNull(owned).also { owned = null }
    } finally {
        owned?.recycle()
    }
}

internal enum class ConversionProblem { OFFLINE, TIMEOUT, SERVER, BUSY, NO_PERSON, CONNECTION, INVALID_IMAGE, CONFIGURATION, MISSING_PHOTO, INTERRUPTED, STORAGE, DEVICE }

/** Fotoğraftan kaynaklanan sorunlarda aynı fotoğrafla tekrar denemek işe yaramaz. */
internal val ConversionProblem.retryable: Boolean
    get() = this != ConversionProblem.NO_PERSON && this != ConversionProblem.INVALID_IMAGE &&
        this != ConversionProblem.MISSING_PHOTO

internal class ConversionException(val problem: ConversionProblem, cause: Throwable? = null) :
    IOException(problem.name, cause)

internal const val CONVERSION_TIMEOUT_MS = 60_000L

