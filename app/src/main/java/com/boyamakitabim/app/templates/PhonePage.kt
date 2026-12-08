package com.boyamakitabim.app.templates

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import androidx.core.net.toUri
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

internal object PhonePage {
    const val KEY = "phone-server"
    private const val AUTHORITY = "com.boyamakitabim.sunucu.pages"
    private const val HOST_PACKAGE = "com.boyamakitabim.sunucu"

    fun isAvailable(context: Context): Boolean {
        val pm = context.packageManager
        val provider = pm.resolveContentProvider(AUTHORITY, 0) ?: return false
        return provider.packageName == HOST_PACKAGE &&
            pm.checkSignatures(context.packageName, HOST_PACKAGE) == PackageManager.SIGNATURE_MATCH
    }

    fun write(context: Context, file: File) {
        if (!isAvailable(context)) throw FileNotFoundException("Phone server unavailable")
        val uri = "content://$AUTHORITY/v1/page".toUri()
        val source = context.contentResolver.openInputStream(uri) ?: throw FileNotFoundException("No prepared page")
        source.use { input ->
            file.outputStream().buffered().use { output ->
                val buffer = ByteArray(32 * 1024)
                var total = 0L
                while (true) {
                    val count = input.read(buffer)
                    if (count == -1) break
                    total += count
                    if (total > 12L * 1024 * 1024) throw IOException("Page exceeds size limit")
                    output.write(buffer, 0, count)
                }
            }
        }
        val info = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, info)
        if (info.outMimeType != "image/png" || info.outWidth !in 1..1536 || info.outHeight !in 1..1536)
            throw IOException("Invalid prepared page")
    }
}
