package com.recora.app.ui.screens

/**
 * Single source of truth for the onboarding pager.
 *
 * Page count, progress indicators, Skip and Next visibility, Back behaviour and
 * the final CTA are all derived from this list, so the pager can never point at
 * a page that does not exist.
 */
enum class OnboardingPage {
    WELCOME,
    RECORAI,
    PERMISSIONS,
    HOW_IT_WORKS;

    companion object {
        /** Number of onboarding pages. */
        val count: Int get() = entries.size

        /** Index of the last page (the one with the Get Started CTA). */
        val lastIndex: Int get() = entries.lastIndex
    }
}

/** True while another page exists after [currentPage]. */
fun canShowNext(currentPage: Int): Boolean = currentPage < OnboardingPage.lastIndex

/** Next page index, clamped to the last real page. */
fun nextPage(currentPage: Int): Int = (currentPage + 1).coerceAtMost(OnboardingPage.lastIndex)

/** True when the user can go back to a previous page. */
fun canGoBack(currentPage: Int): Boolean = currentPage > 0

/** Previous page index, clamped to the first page. */
fun previousPage(currentPage: Int): Int = (currentPage - 1).coerceAtLeast(0)

/** Skip is offered on every page except the final Get Started page. */
fun shouldShowSkip(currentPage: Int): Boolean = currentPage < OnboardingPage.lastIndex
