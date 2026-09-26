package com.recora.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class DisplayTitleTest {
    @Test
    fun userTitleWinsOverEverything() {
        assertEquals(
            "My name",
            displayTitle(userTitle = "My name", aiTitle = "AI title", sourceName = "IMG_1.jpg")
        )
    }

    @Test
    fun aiTitleUsedWhenNoUserTitle() {
        assertEquals(
            "AI title",
            displayTitle(userTitle = null, aiTitle = "AI title", sourceName = "IMG_1.jpg")
        )
    }

    @Test
    fun placeholderAiTitleFallsBackToSourceName() {
        assertEquals(
            "Screenshot_20260101_120000.jpg",
            displayTitle(userTitle = null, aiTitle = "New Screenshot", sourceName = "Screenshot_20260101_120000.jpg")
        )
    }

    @Test
    fun blankAiTitleFallsBackToSourceName() {
        assertEquals(
            "IMG_1.jpg",
            displayTitle(userTitle = null, aiTitle = "  ", sourceName = "IMG_1.jpg")
        )
    }

    @Test
    fun fallsBackToFallbackLabelWhenEverythingMissing() {
        assertEquals(
            "Untitled",
            displayTitle(userTitle = null, aiTitle = null, sourceName = null, fallback = "Untitled")
        )
    }
}
