package com.example.recora.domain.identity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.io.ByteArrayInputStream

class ContentFingerprintTest {
    @Test
    fun fingerprintsKnownContent() {
        val fingerprint = ContentFingerprint.from(ByteArrayInputStream("abc".toByteArray()))

        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            fingerprint.sha256
        )
    }

    @Test
    fun fingerprintsEmptyContent() {
        val fingerprint = ContentFingerprint.from(ByteArrayInputStream(byteArrayOf()))

        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            fingerprint.sha256
        )
    }

    @Test
    fun readsContentAcrossBufferBoundaries() {
        val fingerprint = ContentFingerprint.from(ByteArrayInputStream(ByteArray(8193) { 'x'.code.toByte() }))

        assertEquals(
            "e5c8309afda18ec4ec225ada92dab2d5768f7d845d8cebf2b9968392a6bfd6de",
            fingerprint.sha256
        )
    }

    @Test
    fun changedContentHasDifferentFingerprint() {
        val first = ContentFingerprint.from(ByteArrayInputStream("saved item".toByteArray()))
        val changed = ContentFingerprint.from(ByteArrayInputStream("saved item changed".toByteArray()))

        assertNotEquals(first, changed)
    }
}
