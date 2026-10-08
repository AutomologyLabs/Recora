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
}
