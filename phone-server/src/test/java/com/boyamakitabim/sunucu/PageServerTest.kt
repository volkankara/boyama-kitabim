package com.boyamakitabim.sunucu

import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL

class PageServerTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var page: File
    private lateinit var server: PageServer

    @Before fun start() {
        page = File(folder.root, "page.png")
        server = PageServer(page).also { it.start(2000, true) }
    }

    @After fun stop() { server.stop() }

    private fun request(path: String, token: String? = null, method: String = "GET"): Pair<Int, ByteArray> {
        val http = URL("http://127.0.0.1:${server.listeningPort}$path").openConnection(Proxy.NO_PROXY) as HttpURLConnection
        try {
            http.requestMethod = method
            http.connectTimeout = 2000
            http.readTimeout = 2000
            if (token != null) http.setRequestProperty("Authorization", token)
            val status = http.responseCode
            val stream = if (status >= 400) http.errorStream else http.inputStream
            assertEquals("no-store", http.getHeaderField("Cache-Control"))
            return status to stream.use { it.readBytes() }
        } finally { http.disconnect() }
    }

    @Test fun healthDescribesManualModeAndPersonalPhotosAreNeverAccepted() {
        val health = request("/health")
        assertEquals(200, health.first)
        assertTrue(health.second.decodeToString().contains("\"generation\":false"))
        val result = request("/v1/convert", server.authorization, "POST")
        assertEquals(503, result.first)
        assertTrue(result.second.decodeToString().contains("generation_unavailable"))
        assertFalse(page.exists())
    }

    @Test fun pageIsPrivateCanBeReplacedAndCredentialsExpireOnRestart() {
        assertEquals(401, request("/v1/page").first)
        assertEquals(401, request("/v1/page", "Bearer wrong").first)
        val token = server.authorization
        assertEquals(404, request("/v1/page", token).first)
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 11)
        page.writeBytes(png)
        val result = request("/v1/page", token)
        assertEquals(200, result.first)
        assertArrayEquals(png, result.second)
        page.writeBytes(byteArrayOf(42))
        server.stop()
        server = PageServer(page).also { it.start(2000, true) }
        assertEquals(401, request("/v1/page", token).first)
        assertArrayEquals(byteArrayOf(42), request("/v1/page", server.authorization).second)
    }
}
