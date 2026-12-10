package com.boyamakitabim.app.camera

import android.graphics.RectF
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FaceGuideTest {
    @Test fun noFaceAsksToFind() = assertEquals(GuideHint.FIND, framingHint(emptyList()))

    @Test fun singleFaceKeepsTodaysRules() {
        assertEquals(GuideHint.CLOSER, framingHint(listOf(RectF(.45f, .35f, .55f, .55f))))
        assertEquals(GuideHint.READY, framingHint(listOf(RectF(.35f, .25f, .65f, .65f))))
    }

    @Test fun groupIsReadyWhenEveryFaceIsInside() = assertEquals(
        GuideHint.READY,
        framingHint(listOf(RectF(.10f, .30f, .20f, .42f), RectF(.70f, .32f, .80f, .44f))),
    )

    @Test fun groupWithACutFaceKeepsLooking() = assertEquals(
        GuideHint.FIND,
        framingHint(listOf(RectF(.10f, .30f, .20f, .42f), RectF(.92f, .32f, 1.05f, .44f))),
    )
}
