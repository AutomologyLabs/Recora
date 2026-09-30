package com.recora.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import android.net.Uri
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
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

    @Test
    fun sharedImagesMustUseExternalContentProviderUris() {
        assertEquals(
            Uri.parse("content://media/images/12"),
            InputGuard.sanitizeSharedImageUri(Uri.parse("content://media/images/12"), "com.recora.app.provider")
        )
        assertNull(
            InputGuard.sanitizeSharedImageUri(Uri.parse("content://com.recora.app.provider/files/private"), "com.recora.app.provider")
        )
        assertNull(InputGuard.sanitizeSharedImageUri(Uri.parse("file:///data/user/0/com.recora.app/files/private"), "com.recora.app.provider"))
        assertNull(InputGuard.sanitizeSharedImageUri(Uri.parse("https://example.com/image.png"), "com.recora.app.provider"))
    }
}
