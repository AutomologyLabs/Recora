package com.recora.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HighlightSelectionTest {

    @Test
    fun theMostCommonTagWins() {
        val selection = selectHighlight(
            listOf(
                1 to listOf("coffee", "morning"),
                2 to listOf("coffee"),
                3 to listOf("cat")
            )
        )

        assertEquals("coffee", selection?.tag)
        assertEquals(listOf(1, 2), selection?.memoryIds)
    }

    @Test
    fun aTieIsBrokenByTheFirstTag() {
        val selection = selectHighlight(
            listOf(
                1 to listOf("zebra"),
                2 to listOf("apple")
            )
        )

        assertEquals("apple", selection?.tag)
        assertEquals(listOf(2), selection?.memoryIds)
    }

    @Test
    fun theSameLibraryAlwaysPicksTheSameHighlight() {
        val candidates = listOf(
            1 to listOf("coffee", "morning"),
            2 to listOf("coffee"),
            3 to listOf("cat")
        )

        val first = selectHighlight(candidates)
        val second = selectHighlight(candidates.reversed())

        assertEquals(first, second)
    }

    @Test
    fun aTagOfOneMemoryIsCountedOnce() {
        val selection = selectHighlight(listOf(1 to listOf("coffee", "coffee")))

        assertEquals("coffee", selection?.tag)
        assertEquals(listOf(1), selection?.memoryIds)
    }

    @Test
    fun aLibraryWithoutTagsHasNoHighlight() {
        assertNull(selectHighlight(emptyList()))
        assertNull(selectHighlight(listOf(1 to emptyList())))
    }
}
