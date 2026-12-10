package com.boyamakitabim.app.conversion

import com.boyamakitabim.app.conversion.ConversionProblem.*
import com.boyamakitabim.app.ui.failureView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversionProblemTest {
    @Test fun photoProblemsAreNotRetryable() {
        listOf(NO_PERSON, INVALID_IMAGE, MISSING_PHOTO).forEach { assertFalse(it.retryable) }
        listOf(DEVICE, INTERRUPTED, STORAGE, TIMEOUT).forEach { assertTrue(it.retryable) }
    }

    @Test fun failureViewOffersRetryExactlyForRetryableProblems() {
        ConversionProblem.entries.forEach { assertEquals(it.retryable, failureView(it, false).canRetry) }
    }
}
