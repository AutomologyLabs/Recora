package com.recora.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class SiblingNavigationTest {

    @Test
    fun parsesEncodedIdsAndIgnoresGarbage() {
        assertEquals(listOf(3, 7, 9), parseSiblingIds("3,7,9"))
        assertEquals(listOf(3, 9), parseSiblingIds("3, ,x,9"))
        assertEquals(emptyList<Int>(), parseSiblingIds(null))
        assertEquals(emptyList<Int>(), parseSiblingIds(""))
    }

    @Test
    fun encodesAndParsesRoundTrip() {
        val ids = listOf(12, 4, 88)
        assertEquals(ids, parseSiblingIds(encodeSiblingIds(ids)))
    }
}
