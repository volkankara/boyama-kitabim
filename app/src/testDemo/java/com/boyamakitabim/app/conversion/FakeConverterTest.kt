package com.boyamakitabim.app.conversion

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FakeConverterTest {
    @get:Rule val folder = TemporaryFolder()

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun waitsTwoSecondsAndReturnsThePackagedPortraitPage() = runTest {
        val converter = FakeCartoonConverter(RuntimeEnvironment.getApplication().assets)
        val photo = folder.newFile("local-photo.jpg")
        val result = async { converter.convert(photo) }
        runCurrent()
        advanceTimeBy(1_999)
        assertFalse(result.isCompleted)
        advanceTimeBy(1)
        runCurrent()
        val image = result.await()
        try { assertEquals(3 * image.height, 4 * image.width) } finally { image.recycle() }
    }
}
