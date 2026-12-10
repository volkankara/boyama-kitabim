package com.boyamakitabim.app.ui

import com.boyamakitabim.app.R
import com.boyamakitabim.app.conversion.ConversionProblem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FailureViewTest {
    @Test fun smallPhotoShowsTheNewMessageAndOnlyRetake() {
        val v = failureView(ConversionProblem.INVALID_IMAGE, fromGallery = false)
        assertEquals(R.string.conversion_small_photo, v.message)
        assertFalse(v.canRetry)
        assertEquals(R.string.retake, v.replace)
        assertEquals(R.drawable.ic_camera, v.icon)
    }

    @Test fun galleryPhotoOffersAnotherPhoto() =
        assertEquals(R.string.pick_another_photo, failureView(ConversionProblem.NO_PERSON, true).replace)

    @Test fun deviceProblemOffersRetry() {
        val v = failureView(ConversionProblem.DEVICE, false)
        assertTrue(v.canRetry)
        assertEquals(R.drawable.ic_conversion, v.icon)
    }
}
