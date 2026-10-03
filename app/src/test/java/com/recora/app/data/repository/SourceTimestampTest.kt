package com.recora.app.data.repository

import org.junit.Assert.assertEquals
import org.junit.Test

class SourceTimestampTest {
    @Test
    fun prefersTakenDateInMillis() {
        assertEquals(1_700_000_123_456L, resolveSourceTimestamp(1_700_000_123_456L, 1_700_000_999, 9L))
    }

    @Test
    fun fallsBackToAddedDateConvertedFromSeconds() {
        assertEquals(1_700_000_999_000L, resolveSourceTimestamp(0L, 1_700_000_999, 9L))
        assertEquals(1_700_000_999_000L, resolveSourceTimestamp(-1L, 1_700_000_999, 9L))
    }

    @Test
    fun fallsBackToNowWhenMediaDatesAreMissing() {
        assertEquals(9L, resolveSourceTimestamp(0L, 0L, 9L))
    }
}
