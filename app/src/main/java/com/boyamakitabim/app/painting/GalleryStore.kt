package com.boyamakitabim.app.painting

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.IOException

internal object GalleryStore {
    @Suppress("DEPRECATION")
    fun save(context: Context, image: File, photo: File): Uri {
        val resolver = context.contentResolver
        val images = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val name = "Boyama-${photo.nameWithoutExtension.removeSuffix(".page")}.png"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= 29) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/BoyamaKitabim/")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            } else {
                val folder = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "BoyamaKitabim")
                if (!folder.isDirectory && !folder.mkdirs() && !folder.isDirectory) throw IOException("Cannot create Pictures directory")
                put(MediaStore.MediaColumns.DATA, File(folder, name).absolutePath)
            }
        }
        val uri = resolver.insert(images, values) ?: throw IOException("Cannot create gallery entry")
        try {
            val stream = resolver.openOutputStream(uri, "w") ?: throw IOException("Cannot open gallery entry")
            stream.use { target -> image.inputStream().use { it.copyTo(target) } }
            if (Build.VERSION.SDK_INT >= 29) {
                val ready = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                if (resolver.update(uri, ready, null, null) != 1) throw IOException("Cannot publish gallery entry")
            }
            return uri
        } catch (error: Exception) {
            resolver.delete(uri, null, null)
            throw error
        }
    }
}
