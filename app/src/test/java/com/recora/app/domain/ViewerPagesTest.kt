package com.recora.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewerPagesTest {

    private fun entry(id: Int, uris: List<String>) =
        ViewerEntry(memoryId = id, uris = uris, title = "Memory $id", timestamp = id * 1000L)

    @Test
    fun pagesFollowTheListOrderOfTheMemories() {
        val pages = buildViewerPages(
            listOf(
                entry(7, listOf("a.jpg", "b.jpg")),
                entry(9, listOf("c.jpg"))
            )
        )

        assertEquals(listOf(7, 7, 9), pages.map { it.memoryId })
        assertEquals(listOf("a.jpg", "b.jpg", "c.jpg"), pages.map { it.uri })
        assertEquals(listOf(0, 1, 0), pages.map { it.attachmentIndex })
    }

    @Test
    fun memoriesWithoutImagesAddNoPages() {
        val pages = buildViewerPages(
            listOf(
                entry(1, emptyList()),
                entry(2, listOf("only.jpg")),
                entry(3, emptyList())
            )
        )

        assertEquals(1, pages.size)
        assertEquals(2, pages[0].memoryId)
    }

    @Test
    fun pagesCarryTheTitleAndTimestampOfTheirMemory() {
        val pages = buildViewerPages(listOf(entry(4, listOf("x.jpg"))))

        assertEquals("Memory 4", pages[0].title)
        assertEquals(4000L, pages[0].timestamp)
    }

    @Test
    fun anEmptyListHasNoPages() {
        assertTrue(buildViewerPages(emptyList()).isEmpty())
    }
}
