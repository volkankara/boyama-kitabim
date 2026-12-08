package com.boyamakitabim.sunucu

import fi.iki.elonen.NanoHTTPD
import java.io.File
import java.io.FileNotFoundException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** The endpoint and its random credential live for the lifetime of this process. */
internal class PageServer(private val page: File) : NanoHTTPD("127.0.0.1", 0) {
    val authorization: String = "Bearer " + Base64.getUrlEncoder().withoutPadding().encodeToString(
        ByteArray(32).also { SecureRandom().nextBytes(it) }
    )

    init {
        setAsyncRunner(object : DefaultAsyncRunner() {
            @Synchronized override fun exec(handler: ClientHandler) {
                if (running.size >= 8) handler.close() else super.exec(handler)
            }
        })
    }

    override fun serve(session: IHTTPSession): Response {
        val response = when {
            session.method == Method.GET && session.uri == "/health" ->
                json(Response.Status.OK, """{"status":"ready","mode":"prepared-page","generation":false}""")
            !MessageDigest.isEqual(authorization.toByteArray(), session.headers["authorization"].orEmpty().toByteArray()) ->
                json(Response.Status.UNAUTHORIZED, """{"error":"unauthorized"}""")
            session.uri == "/v1/page" && session.method == Method.GET -> try {
                val input = page.inputStream()
                newFixedLengthResponse(Response.Status.OK, "image/png", input, input.channel.size())
            } catch (_: FileNotFoundException) {
                json(Response.Status.NOT_FOUND, """{"error":"no_page"}""")
            }
            session.uri == "/v1/convert" && session.method == Method.POST ->
                json(Response.Status.SERVICE_UNAVAILABLE, """{"error":"generation_unavailable"}""")
            else -> json(Response.Status.NOT_FOUND, """{"error":"not_found"}""")
        }
        response.addHeader("Cache-Control", "no-store")
        response.closeConnection(true)
        return response
    }

    private fun json(status: Response.Status, body: String) =
        newFixedLengthResponse(status, "application/json", body)
}
