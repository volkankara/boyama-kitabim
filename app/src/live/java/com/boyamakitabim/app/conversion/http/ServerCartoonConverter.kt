package com.boyamakitabim.app.conversion

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.Response

private const val MAX_RESPONSE_BYTES = 16L * 1024 * 1024
private const val MAX_DECODED_PIXELS = 2L * 1024 * 1024

internal class ServerCartoonConverter(
    private val endpoint: String,
    private val isConnected: () -> Boolean,
    private val client: OkHttpClient = defaultClient,
) : CartoonConverter {
    override suspend fun convert(photo: File): Bitmap {
        val url = endpoint.toHttpUrlOrNull()?.takeIf { it.isHttps && it.username.isEmpty() && it.password.isEmpty() }
            ?: throw ConversionException(ConversionProblem.CONFIGURATION)
        if (!photo.isFile) throw ConversionException(ConversionProblem.MISSING_PHOTO)
        if (!isConnected()) throw ConversionException(ConversionProblem.OFFLINE)
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("photo", "photo.jpg", photo.asRequestBody("image/jpeg".toMediaType()))
            .addFormDataPart("prompt", CARTOON_PROMPT)
            .build()
        val request = Request.Builder().url(url).post(body).header("Accept", "image/png, image/jpeg, image/webp").build()
        val bytes = try {
            download(request)
        } catch (error: ConversionException) {
            throw error
        } catch (error: InterruptedIOException) {
            throw ConversionException(ConversionProblem.TIMEOUT, error)
        } catch (error: IOException) {
            val reason = if (isConnected()) ConversionProblem.CONNECTION else ConversionProblem.OFFLINE
            throw ConversionException(reason, error)
        }
        return decodeOwnedBitmap(Dispatchers.Default) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw ConversionException(ConversionProblem.INVALID_IMAGE)
            var sample = 1
            fun sampled(size: Int) = (size.toLong() + sample - 1) / sample
            while (sampled(bounds.outWidth) * sampled(bounds.outHeight) > MAX_DECODED_PIXELS ||
                maxOf(sampled(bounds.outWidth), sampled(bounds.outHeight)) > 4096) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                ?: throw ConversionException(ConversionProblem.INVALID_IMAGE)
        }
    }

    private suspend fun download(request: Request): ByteArray = suspendCancellableCoroutine { result ->
        val call = client.newCall(request)
        result.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = result.resumeWithException(e)

            override fun onResponse(call: Call, response: Response) {
                try {
                    val bytes = response.use {
                        if (it.code == 408 || it.code == 504) throw ConversionException(ConversionProblem.TIMEOUT)
                        if (it.code == 422) throw ConversionException(ConversionProblem.NO_PERSON)
                        if (it.code == 429) throw ConversionException(ConversionProblem.BUSY)
                        if (!it.isSuccessful) throw ConversionException(ConversionProblem.SERVER)
                        val body = it.body
                        val source = body.source()
                        if (body.contentLength() > MAX_RESPONSE_BYTES || source.request(MAX_RESPONSE_BYTES + 1)) {
                            throw ConversionException(ConversionProblem.INVALID_IMAGE)
                        }
                        source.readByteArray()
                    }
                    result.resume(bytes)
                } catch (error: IOException) {
                    result.resumeWithException(error)
                }
            }
        })
    }

    companion object {
        val defaultClient by lazy {
            OkHttpClient.Builder()
                .callTimeout(CONVERSION_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .readTimeout(CONVERSION_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .writeTimeout(CONVERSION_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .connectTimeout(CONVERSION_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .retryOnConnectionFailure(false)
                .followRedirects(false)
                .build()
        }
    }
}
