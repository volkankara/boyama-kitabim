package com.boyamakitabim.app.conversion

import android.graphics.Bitmap
import android.graphics.Color
import androidx.lifecycle.SavedStateHandle
import com.boyamakitabim.app.painting.paintingDirectory
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import okio.Buffer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ConversionTest {
    @get:Rule val folder = TemporaryFolder()

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun upgradeRefreshesAnUnpaintedPreviewOnceAndPreservesAnExistingPainting() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            var renders = 0
            val converter = object : StagedCartoonConverter {
                override suspend fun prepare(photo: File, directory: File) {
                    renders++
                    DrawingDetail.entries.forEach { it.page(directory).writeText("new") }
                }
            }
            fun oldPhoto(name: String): File = folder.newFile(name).also { photo ->
                val directory = stagesDirectory(photo).apply { mkdir() }
                DrawingDetail.entries.forEach { it.page(directory).writeText("old") }
                coloringPageFile(photo).writeText("old")
            }
            suspend fun preview(photo: File): String {
                val state = SavedStateHandle(mapOf("attempted_photo" to photo.name))
                val model = ConversionViewModel(converter, state)
                model.open(photo)
                val ready = withTimeout(5000) { model.state.first { it !is ConversionState.Loading } }
                return (ready as ConversionState.Ready).file.readText()
            }
            val pristine = oldPhoto("gallery.jpg")
            val painted = oldPhoto("camera.jpg")
            val draft = File(paintingDirectory(painted).apply { mkdir() }, "layer")
            draft.writeText("painted pixels")
            assertEquals("new", preview(pristine))
            assertEquals("new", preview(pristine))
            assertEquals("old", preview(painted))
            assertEquals("painted pixels", draft.readText())
            assertEquals(1, renders)
        } finally { Dispatchers.resetMain() }
    }

    @Test fun transparentAndThresholdPixelsBecomeOnlyOpaqueBlackOrWhite() = runBlocking {
        val input = Bitmap.createBitmap(5, 1, Bitmap.Config.ARGB_8888)
        val pixels = intArrayOf(Color.TRANSPARENT, Color.argb(40, 0, 0, 0), Color.rgb(159, 159, 159), Color.rgb(160, 160, 160), Color.BLUE)
        input.setPixels(pixels, 0, 5, 0, 0, 5, 1)
        val page = ColoringPageProcessor.blackAndWhite(input)
        try {
            val read = IntArray(5)
            page.getPixels(read, 0, 5, 0, 0, 5, 1)
            assertArrayEquals(intArrayOf(Color.WHITE, Color.WHITE, Color.BLACK, Color.WHITE, Color.BLACK), read)
        } finally { input.recycle(); page.recycle() }
    }

    @Test fun httpsProxyReceivesPhotoAndOriginalPromptAndHandlesInvalidResponses() = runBlocking {
        val photo = folder.newFile("camera.jpg").apply { writeText("PHOTO-CONTENTS") }
        val cert = HeldCertificate.Builder().commonName("localhost").addSubjectAlternativeName("localhost").build()
        val serverTls = HandshakeCertificates.Builder().heldCertificate(cert).build()
        val clientTls = HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        val client = OkHttpClient.Builder().sslSocketFactory(clientTls.sslSocketFactory(), clientTls.trustManager).build()
        val example = Bitmap.createBitmap(2, 1, Bitmap.Config.ARGB_8888).apply { setPixel(1, 0, Color.BLACK) }
        val encoded = ByteArrayOutputStream()
        try { assertTrue(example.compress(Bitmap.CompressFormat.PNG, 100, encoded)) } finally { example.recycle() }
        MockWebServer().use { server ->
            server.useHttps(serverTls.sslSocketFactory())
            server.start()
            val endpoint = server.url("/convert").toString()
            val converter = ServerCartoonConverter(endpoint, { true }, client)
            server.enqueue(MockResponse.Builder().body(Buffer().write(encoded.toByteArray())).build())
            val result = converter.convert(photo)
            try { assertEquals(Color.BLACK, result.getPixel(1, 0)) } finally { result.recycle() }
            val sent = checkNotNull(server.takeRequest(5, TimeUnit.SECONDS))
            assertEquals("POST", sent.method)
            assertEquals("/convert", sent.target)
            assertNull(sent.headers["Authorization"])
            val payload = sent.body!!.utf8()
            assertTrue(payload.contains("name=\"photo\"; filename=\"photo.jpg\""))
            assertTrue(payload.contains("PHOTO-CONTENTS"))
            assertTrue(payload.contains(CARTOON_PROMPT))
            suspend fun expect(problem: ConversionProblem, target: CartoonConverter = converter) {
                try { target.convert(photo).recycle(); fail("Expected $problem") }
                catch (error: ConversionException) { assertEquals(problem, error.problem) }
            }
            server.enqueue(MockResponse.Builder().code(503).build())
            expect(ConversionProblem.SERVER)
            server.enqueue(MockResponse.Builder().code(422).build())
            expect(ConversionProblem.NO_PERSON)
            server.enqueue(MockResponse.Builder().code(429).build())
            expect(ConversionProblem.BUSY)
            server.enqueue(MockResponse.Builder().code(504).build())
            expect(ConversionProblem.TIMEOUT)
            server.enqueue(MockResponse.Builder().body("invalid image").build())
            expect(ConversionProblem.INVALID_IMAGE)
            expect(ConversionProblem.OFFLINE, ServerCartoonConverter(endpoint, { false }, client))
            expect(ConversionProblem.CONFIGURATION, ServerCartoonConverter("http://localhost/convert", { true }, client))
        }
        client.connectionPool.evictAll()
        client.dispatcher.executorService.shutdown()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun timesOutAtSixtySecondsAndOnlyExplicitRetryStartsASecondRequest() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val photo = folder.newFile("photo.jpg")
            var calls = 0
            val converter = CartoonConverter { calls++; delay(65_000); throw AssertionError("Timeout was ignored") }
            val saved = SavedStateHandle()
            val model = ConversionViewModel(converter, saved)
            model.open(photo)
            model.open(photo)
            advanceTimeBy(59_999)
            assertEquals(ConversionState.Loading, model.state.value)
            advanceTimeBy(1)
            runCurrent()
            assertEquals(ConversionState.Failed(ConversionProblem.TIMEOUT), model.state.value)
            assertEquals(1, calls)
            val restored = ConversionViewModel(converter, saved)
            restored.open(photo)
            assertEquals(ConversionState.Failed(ConversionProblem.INTERRUPTED), restored.state.value)
            restored.retry()
            runCurrent()
            assertEquals(2, calls)
            restored.cancel()
            runCurrent()
        } finally { Dispatchers.resetMain() }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun readyStateCarriesOnlyTheMediumPageAndIgnoresSavedChoices() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            val converter = object : StagedCartoonConverter {
                override suspend fun prepare(photo: File, directory: File) {
                    DrawingDetail.entries.forEach { it.page(directory).writeText(it.name) }
                }
            }
            val photo = folder.newFile("camera.jpg")
            val saved = SavedStateHandle(mapOf("detail" to 2, "character" to true))
            val model = ConversionViewModel(converter, saved)
            model.open(photo)
            val ready =
                withTimeout(5000) { model.state.first { it !is ConversionState.Loading } }
                    as ConversionState.Ready
            assertEquals("MEDIUM", ready.file.readText())
            assertEquals(stagesDirectory(photo), ready.stages)
            val restored = ConversionViewModel(converter, SavedStateHandle(mapOf("detail" to 2)))
            restored.open(photo)
            val again = restored.state.value as ConversionState.Ready
            assertEquals("MEDIUM", again.file.readText())
            assertEquals(stagesDirectory(photo), again.stages)
        } finally { Dispatchers.resetMain() }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun unreadableResultIsRetryable() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            val converter = object : StagedCartoonConverter {
                override suspend fun prepare(photo: File, directory: File) {
                    DrawingDetail.entries.forEach { it.page(directory).writeText(it.name) }
                }
            }
            val photo = folder.newFile("camera.jpg")
            val model = ConversionViewModel(converter, SavedStateHandle())
            model.open(photo)
            val ready =
                withTimeout(5000) { model.state.first { it !is ConversionState.Loading } }
                    as ConversionState.Ready
            model.resultUnavailable(ready.file)
            assertEquals(ConversionState.Failed(ConversionProblem.STORAGE), model.state.value)
        } finally { Dispatchers.resetMain() }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun startingToPaintRemovesTheLegacyCharacterMarker() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            val converter = object : StagedCartoonConverter {
                override suspend fun prepare(photo: File, directory: File) {
                    DrawingDetail.entries.forEach { it.page(directory).writeText(it.name) }
                }
            }
            val photo = folder.newFile("camera.jpg")
            val model = ConversionViewModel(converter, SavedStateHandle())
            model.open(photo)
            withTimeout(5000) { model.state.first { it !is ConversionState.Loading } }
            val marker = File(stagesDirectory(photo), "reference-character").apply { writeText("") }
            var started = false
            model.startPainting { started = true }
            withTimeout(5000) { while (!started) delay(10) }
            assertFalse(marker.exists())
        } finally { Dispatchers.resetMain() }
    }
}
