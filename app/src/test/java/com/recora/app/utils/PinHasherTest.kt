package com.recora.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinHasherTest {

    @Test
    fun hashIsDeterministicForSamePinAndSalt() {
        val salt = PinHasher.newSalt()
        assertEquals(PinHasher.hash("123456", salt), PinHasher.hash("123456", salt))
    }

    @Test
    fun differentSaltsProduceDifferentHashesForSamePin() {
        val a = PinHasher.hash("123456", PinHasher.newSalt())
        val b = PinHasher.hash("123456", PinHasher.newSalt())
        assertNotEquals(a, b)
    }

    @Test
    fun wrongPinProducesDifferentHash() {
        val salt = PinHasher.newSalt()
        assertNotEquals(PinHasher.hash("123456", salt), PinHasher.hash("654321", salt))
    }

    @Test
    fun saltsAreUniqueAndHex() {
        val salts = List(20) { PinHasher.newSalt() }
        assertEquals(20, salts.toSet().size)
        assertTrue(salts.all { it.matches(Regex("^[0-9a-f]{32}$")) })
    }

    @Test
    fun validityRequiresExactlySixDigits() {
        assertTrue(PinHasher.isValidPin("012345"))
        assertFalse(PinHasher.isValidPin("01245"))
        assertFalse(PinHasher.isValidPin("0123456"))
        assertFalse(PinHasher.isValidPin("01a345"))
        assertFalse(PinHasher.isValidPin("a1b2c3"))
    }

    @Test
    fun hashUsesPbkdf2Format() {
        val salt = PinHasher.newSalt()
        val hash = PinHasher.hash("123456", salt)
        assertTrue("hash must carry the pbkdf2 marker", hash.startsWith(PinHasher.PBKDF2_PREFIX))
        assertFalse(PinHasher.needsUpgrade(hash))
        assertTrue(hash.removePrefix(PinHasher.PBKDF2_PREFIX).matches(Regex("^[0-9a-f]{64}$")))
    }

    @Test
    fun verifyAcceptsCurrentFormat() {
        val salt = PinHasher.newSalt()
        val stored = PinHasher.hash("135790", salt)
        assertTrue(PinHasher.verify(stored, "135790", salt))
        assertFalse(PinHasher.verify(stored, "999999", salt))
    }

    @Test
    fun verifyStillAcceptsLegacySingleRoundHashes() {
        val salt = PinHasher.newSalt()
        // What pre-0.7.2 code stored: one SHA-256 round of salt + pin.
        val legacy = java.security.MessageDigest.getInstance("SHA-256")
            .digest((salt + "135790").toByteArray(Charsets.UTF_8))
            .joinToString("") { b -> "%02x".format(b) }

        assertTrue(PinHasher.needsUpgrade(legacy))
        assertTrue("legacy install must keep verifying", PinHasher.verify(legacy, "135790", salt))
        assertFalse(PinHasher.verify(legacy, "999999", salt))
    }

    @Test
    fun kdfWorkFactorIsPinned() {
        // A regression that silently drops the iteration count would make
        // offline brute force trivial again; pin the cost here.
        val start = System.nanoTime()
        PinHasher.hash("123456", PinHasher.newSalt())
        val elapsedMs = (System.nanoTime() - start) / 1_000_000
        assertTrue("PBKDF2 must take real work (got ${elapsedMs}ms)", elapsedMs >= 100)
    }
}
