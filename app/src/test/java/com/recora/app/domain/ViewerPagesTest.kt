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

    @Test
    fun theRestoredSelectionOpensTheRightPage() {
        val pages = buildViewerPages(
            listOf(
                ViewerEntry(1, listOf("a.png", "b.png"), "First", 1000L),
                ViewerEntry(2, listOf("c.png"), "Second", 2000L)
            )
        )

        assertEquals(2, initialViewerPage(pages, memoryId = 2, attachmentIndex = 0))
        assertEquals(1, initialViewerPage(pages, memoryId = 1, attachmentIndex = 1))
        // A selection that no longer exists falls back to the first page.
        assertEquals(0, initialViewerPage(pages, memoryId = 99, attachmentIndex = 0))
        assertEquals(0, initialViewerPage(emptyList(), memoryId = 1, attachmentIndex = 0))
    }

    @Test
    fun theViewerKeepsItsPlaceWhenTheListGrows() {
        val pages = buildViewerPages(
            listOf(
                ViewerEntry(1, listOf("a.png"), "First", 1000L),
                ViewerEntry(2, listOf("b.png"), "Second", 2000L)
            )
        )
        val shown = pages[1]

        // The browsing window grew and the list starts earlier: the page the
        // user is on wins over the restored selection.
        val grown = buildViewerPages(
            listOf(
                ViewerEntry(0, listOf("z.png"), "Earlier", 500L),
                ViewerEntry(1, listOf("a.png"), "First", 1000L),
                ViewerEntry(2, listOf("b.png"), "Second", 2000L)
            )
        )

        assertEquals(2, viewerTargetPage(grown, anchor = shown, initialPage = 0))
    }

    @Test
    fun theViewerOpensOnTheSelectionWhenNothingWasShownYet() {
        val pages = buildViewerPages(
            listOf(
                ViewerEntry(1, listOf("a.png"), "First", 1000L),
                ViewerEntry(2, listOf("b.png"), "Second", 2000L)
            )
        )

        // The pages arrived after the viewer opened: the restored selection
        // decides which page is shown.
        assertEquals(1, viewerTargetPage(pages, anchor = null, initialPage = 1))
        // A selection that is out of range is clamped to the last page.
        assertEquals(1, viewerTargetPage(pages, anchor = null, initialPage = 9))
        assertEquals(0, viewerTargetPage(emptyList(), anchor = null, initialPage = 1))
    }
}
