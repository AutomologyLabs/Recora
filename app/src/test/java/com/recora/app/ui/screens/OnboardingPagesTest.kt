package com.recora.app.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The onboarding pager derives every page-boundary decision from
 * [OnboardingPage], so these rules are the contract the UI relies on.
 */
class OnboardingPagesTest {

    @Test
    fun pageCountMatchesTheNumberOfPages() {
        assertEquals(4, OnboardingPage.count)
        assertEquals(OnboardingPage.entries.size, OnboardingPage.count)
        assertEquals(3, OnboardingPage.lastIndex)
    }

    @Test
    fun nextIsOnlyOfferedWhileAnotherPageExists() {
        assertTrue(canShowNext(0))
        assertTrue(canShowNext(1))
        assertTrue(canShowNext(2))
        assertFalse(canShowNext(3))
    }

    @Test
    fun nextPageNeverPointsOutsideThePager() {
        assertEquals(1, nextPage(0))
        assertEquals(2, nextPage(1))
        assertEquals(3, nextPage(2))
        // Clamped: the last page must not offer a page 4.
        assertEquals(3, nextPage(3))
        assertEquals(3, nextPage(4))
    }

    @Test
    fun backIsAvailableOnIntermediatePagesOnly() {
        assertFalse(canGoBack(0))
        assertTrue(canGoBack(1))
        assertTrue(canGoBack(2))
        assertTrue(canGoBack(3))
        assertEquals(0, previousPage(1))
        assertEquals(1, previousPage(2))
        assertEquals(2, previousPage(3))
        // Clamped at the first page.
        assertEquals(0, previousPage(0))
    }

    @Test
    fun skipIsHiddenOnTheFinalPage() {
        assertTrue(shouldShowSkip(0))
        assertTrue(shouldShowSkip(1))
        assertTrue(shouldShowSkip(2))
        assertFalse(shouldShowSkip(3))
    }

    @Test
    fun everyPageIndexMapsToExactlyOnePage() {
        val mapped = OnboardingPage.entries.indices.map { OnboardingPage.entries[it] }
        assertEquals(OnboardingPage.count, mapped.size)
        assertEquals(OnboardingPage.count, mapped.distinct().size)
    }
}
