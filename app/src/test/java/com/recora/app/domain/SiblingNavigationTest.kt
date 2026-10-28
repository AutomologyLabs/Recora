package com.recora.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    @Test
    fun findsNeighboursInVisibleOrder() {
        val (previous, next) = siblingIdsAround(listOf(5, 6, 7), 6)
        assertEquals(5, previous)
        assertEquals(7, next)
    }

    @Test
    fun hasNoNeighbourAtTheEdges() {
        val (firstPrevious, firstNext) = siblingIdsAround(listOf(5, 6), 5)
        assertNull(firstPrevious)
        assertEquals(6, firstNext)

        val (lastPrevious, lastNext) = siblingIdsAround(listOf(5, 6), 6)
        assertEquals(5, lastPrevious)
        assertNull(lastNext)
    }

    @Test
    fun hasNoNeighboursWhenMemoryIsNotInTheList() {
        val (previous, next) = siblingIdsAround(listOf(5, 6), 99)
        assertNull(previous)
        assertNull(next)
    }
}
