package com.recora.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InputGuardTest {
    @Test
    fun sharedTextIsBounded() {
        val huge = "a".repeat(150_000)

        val sanitized = InputGuard.sanitizeSharedText(huge)

        assertEquals(100_000, sanitized?.length)
    }

    @Test
    fun blankSharedTextBecomesNull() {
        assertNull(InputGuard.sanitizeSharedText("   "))
        assertNull(InputGuard.sanitizeSharedText(null))
    }

    @Test
    fun oversizedUrlsAreRejected() {
        val hugeUrl = "https://example.com/" + "a".repeat(3000)

        assertNull(InputGuard.sanitizeUrl(hugeUrl))
    }

    @Test
    fun nonHttpUrlsAreRejected() {
        assertNull(InputGuard.sanitizeUrl("content://media/images/1"))
        assertNull(InputGuard.sanitizeUrl("javascript:alert(1)"))
    }

    @Test
    fun validUrlsPass() {
        assertEquals("https://example.com/page", InputGuard.sanitizeUrl("https://example.com/page"))
    }
}
