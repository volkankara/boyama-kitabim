package com.boyamakitabim.app.conversion

import android.content.Context
import android.net.ConnectivityManager
import android.util.Base64
import com.boyamakitabim.app.BuildConfig
import java.net.InetAddress
import java.net.UnknownHostException
import java.security.KeyStore
import java.security.cert.CertificateFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient

private val serviceClient: OkHttpClient by lazy {
    if (BuildConfig.SERVER_CA.isEmpty()) return@lazy ServerCartoonConverter.defaultClient
    val der = Base64.decode(BuildConfig.SERVER_CA, Base64.DEFAULT)
    val anchor = CertificateFactory.getInstance("X.509").generateCertificate(der.inputStream())
    val store = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
        load(null)
        setCertificateEntry("paired-server", anchor)
    }
    val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(store) }
    val trust = factory.trustManagers.filterIsInstance<X509TrustManager>().single()
    val tls = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }
    val hostname = BuildConfig.CARTOON_SERVER_URL.toHttpUrl().host
    val client = ServerCartoonConverter.defaultClient.newBuilder().sslSocketFactory(tls.socketFactory, trust)
    if (BuildConfig.SERVER_TOKEN.isNotEmpty()) client.addInterceptor { chain ->
        chain.proceed(chain.request().newBuilder().header("Authorization", "Bearer " + BuildConfig.SERVER_TOKEN).build())
    }
    if (BuildConfig.LOCAL_SERVER) client.dns(object : Dns {
        override fun lookup(host: String): List<InetAddress> {
            if (host != hostname) return Dns.SYSTEM.lookup(host)
            val found = try { Dns.SYSTEM.lookup(host) } catch (_: UnknownHostException) { emptyList() }
            // Older phones and some Wi-Fi access points do not resolve multicast DNS.
            return (found + InetAddress.getByName(BuildConfig.SERVER_LAN_IP)).distinct()
        }
    })
    client.build()
}

internal fun createCartoonConverter(context: Context): CartoonConverter {
    val network = context.getSystemService(ConnectivityManager::class.java)
    return ServerCartoonConverter(BuildConfig.CARTOON_SERVER_URL, { network.activeNetwork != null }, serviceClient)
}

internal fun cameraGuideFaces(context: Context):com.boyamakitabim.app.camera.GuideDetector = com.boyamakitabim.app.camera.PlatformGuideDetector()
