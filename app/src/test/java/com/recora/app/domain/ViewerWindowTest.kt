package com.recora.app.domain

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The viewer keeps only a bounded window of the browsing list and grows it
 * when the user pages past an edge.
 */
class ViewerWindowTest {

    /** A context whose order is known up front, like a search result list. */
    private class FakeOrderSource(private val ordered: List<Int>) : ViewerOrderSource {
        var beforeCalls = 0
        var afterCalls = 0

        override suspend fun orderedIds(): List<Int>? = ordered

        override suspend fun idsBefore(memoryId: Int, limit: Int): ViewerChunk {
            beforeCalls++
            val index = ordered.indexOf(memoryId)
            if (index <= 0) return ViewerChunk(emptyList(), false)
            val start = (index - limit).coerceAtLeast(0)
            return ViewerChunk(ordered.subList(start, index).toList(), start > 0)
        }

        override suspend fun idsAfter(memoryId: Int, limit: Int): ViewerChunk {
            afterCalls++
            val index = ordered.indexOf(memoryId)
            if (index < 0) return ViewerChunk(emptyList(), false)
            val end = (index + 1 + limit).coerceAtMost(ordered.size)
            return ViewerChunk(ordered.subList(index + 1, end).toList(), end < ordered.size)
        }
    }

    /** A context whose neighbours come from bounded database queries. */
    private class FakeDatabaseSource(
        private val before: List<Int>,
        private val after: List<Int>
    ) : ViewerOrderSource {
        override suspend fun orderedIds(): List<Int>? = null

        override suspend fun idsBefore(memoryId: Int, limit: Int): ViewerChunk {
            val ids = before.take(limit)
            return ViewerChunk(ids, ids.size == limit)
        }

        override suspend fun idsAfter(memoryId: Int, limit: Int): ViewerChunk {
            val ids = after.take(limit)
            return ViewerChunk(ids, ids.size == limit)
        }
    }

    @Test
    fun windowKeepsTheAnchorAndItsNeighbours() = runBlocking {
        val ordered = (1..100).toList()
        val source = FakeOrderSource(ordered)

        val window = ViewerWindowResolver.resolve(ViewerContext.gallery(50), source)

        assertEquals(50, window.anchorId)
        assertTrue("the window stays bounded", window.ids.size <= ViewerWindowResolver.RADIUS * 2 + 1)
        assertEquals(ordered.subList(24, 75), window.ids)
        assertTrue(window.hasMoreBefore)
        assertTrue(window.hasMoreAfter)
    }

    @Test
    fun windowAtTheStartOfTheListHasNoEarlierItems() = runBlocking {
        val ordered = (1..10).toList()
        val source = FakeOrderSource(ordered)

        val window = ViewerWindowResolver.resolve(ViewerContext.gallery(2), source)

        assertEquals(listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10), window.ids)
        assertFalse(window.hasMoreBefore)
        assertFalse(window.hasMoreAfter)
    }

    @Test
    fun databaseBackedContextUsesTheBoundedNeighbourQueries() = runBlocking {
        val source = FakeDatabaseSource(before = listOf(8, 9), after = listOf(12, 13))

        val window = ViewerWindowResolver.resolve(ViewerContext.gallery(10), source)

        assertEquals(listOf(8, 9, 10, 12, 13), window.ids)
        assertEquals(2, window.anchorIndex)
        assertFalse(window.hasMoreBefore)
        assertFalse(window.hasMoreAfter)
    }

    @Test
    fun aDeletedMemoryYieldsAnEmptyWindow() = runBlocking {
        val source = FakeOrderSource((1..10).toList())

        val window = ViewerWindowResolver.resolve(ViewerContext.gallery(999), source)

        assertTrue(window.ids.isEmpty())
        assertEquals(-1, window.anchorIndex)
    }

    @Test
    fun extendingForwardAddsTheNextChunk() = runBlocking {
        val ordered = (1..100).toList()
        val source = FakeOrderSource(ordered)
        val window = ViewerWindowResolver.resolve(ViewerContext.gallery(50), source)

        val extended = ViewerWindowResolver.extend(window, source, forward = true)

        assertEquals(ordered.subList(24, 100), extended.ids)
        assertFalse(extended.hasMoreAfter)
        assertEquals(25, extended.anchorIndex)
    }

    @Test
    fun extendingBackwardsMovesTheAnchorWithTheWindow() = runBlocking {
        val ordered = (1..100).toList()
        val source = FakeOrderSource(ordered)
        val window = ViewerWindowResolver.resolve(ViewerContext.gallery(50), source)

        val extended = ViewerWindowResolver.extend(window, source, forward = false)

        assertEquals(ordered.subList(0, 75), extended.ids)
        assertEquals("the anchor keeps pointing at the same memory", 50, extended.anchorId)
        assertFalse(extended.hasMoreBefore)
    }

    @Test
    fun aSingleItemContextNeverPages() = runBlocking {
        val source = SingleViewerOrderSource(5)

        val window = ViewerWindowResolver.resolve(ViewerContext.single(5), source)

        assertEquals(listOf(5), window.ids)
        assertFalse(window.hasMoreBefore)
        assertFalse(window.hasMoreAfter)
    }

    @Test
    fun theWindowStaysBoundedWhilePaging() = runBlocking {
        val ordered = (1..1000).toList()
        val source = FakeOrderSource(ordered)
        var window = ViewerWindowResolver.resolve(ViewerContext.gallery(500), source)

        repeat(10) {
            window = ViewerWindowResolver.extend(
                window = window,
                source = source,
                forward = true,
                currentId = 500
            )
        }

        assertTrue(
            "the viewer must not hold the whole list",
            window.ids.size <= ViewerWindowResolver.MAX_WINDOW
        )
        assertEquals("the anchor stays the selected memory", 500, window.anchorId)
    }
}
