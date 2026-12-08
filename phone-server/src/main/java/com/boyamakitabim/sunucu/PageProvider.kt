package com.boyamakitabim.sunucu

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL

internal object PhoneHost {
    private var server: PageServer? = null

    @Synchronized fun start(context: Context): PageServer =
        server?.takeIf { it.isAlive } ?: PageServer(PageStore(context).page).also {
            it.start(5_000, true)
            server = it
        }
}

/** Bridges the signed offline app to the local HTTP service without granting it network access. */
class PageProvider : ContentProvider() {
    override fun onCreate() = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r" || uri.path != "/v1/page") throw FileNotFoundException("Unknown page")
        val context = checkNotNull(context)
        try {
            val server = PhoneHost.start(context)
            val connection = URL("http://127.0.0.1:${server.listeningPort}/v1/page")
                .openConnection(Proxy.NO_PROXY) as HttpURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.connectTimeout = 3000
                connection.readTimeout = 5000
                connection.setRequestProperty("Authorization", server.authorization)
                if (connection.responseCode != 200) throw FileNotFoundException("Page unavailable")
                val hold = File.createTempFile("read-", ".png", context.cacheDir)
                try {
                    connection.inputStream.use { input -> hold.outputStream().use { input.copyBoundedTo(it, MAX_PAGE_BYTES) } }
                    return ParcelFileDescriptor.open(hold, ParcelFileDescriptor.MODE_READ_ONLY)
                } finally { hold.delete() } // Open descriptors remain valid after unlink on Android.
            } finally { connection.disconnect() }
        } catch (e: IOException) {
            throw FileNotFoundException("Page unavailable").apply { initCause(e) }
        }
    }

    override fun getType(uri: Uri) = if (uri.path == "/v1/page") "image/png" else null
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()
}
