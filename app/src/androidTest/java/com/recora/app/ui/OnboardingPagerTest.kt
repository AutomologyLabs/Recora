package com.recora.app.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.recora.app.ui.screens.OnboardingPager
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/**
 * On-device checks for the onboarding pager.
 *
 * The pager is exercised as a stateless composable so the test never touches
 * the installed app's stored data (no database, no preferences, no media).
 */
@RunWith(AndroidJUnit4::class)
class OnboardingPagerTest {

    private val composeRule = createComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain
        .outerRule(ForegroundAppRule())
        .around(composeRule)

    private var completions = 0

    private fun indicators(): SemanticsMatcher = SemanticsMatcher("onboarding indicator") { node ->
        node.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("onboarding_indicator_") == true
    }

    private fun setUpPager() {
        completions = 0
        composeRule.setContent {
            OnboardingPager(onComplete = { completions++ })
        }
    }

    @Test
    fun indicatorCountEqualsPageCount() {
        setUpPager()
        composeRule.onAllNodes(indicators()).assertCountEquals(4)
    }

    @Test
    fun nextWalksToTheFinalPageAndThenDisappears() {
        setUpPager()
        composeRule.onNodeWithTag("onboarding_next").assertIsDisplayed()

        repeat(3) {
            composeRule.onNodeWithTag("onboarding_next").performClick()
            composeRule.waitForIdle()
        }

        // The final page must not offer a Next arrow any more.
        composeRule.onAllNodesWithTag("onboarding_next").assertCountEquals(0)
        composeRule.onNodeWithTag("onboarding_get_started").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_page_how_it_works").assertIsDisplayed()
    }

    @Test
    fun getStartedCompletesOnboardingExactlyOnce() {
        setUpPager()
        repeat(3) {
            composeRule.onNodeWithTag("onboarding_next").performClick()
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithTag("onboarding_get_started").performClick()
        composeRule.waitForIdle()
        assertEquals(1, completions)
    }

    @Test
    fun skipCompletesOnboardingExactlyOnce() {
        setUpPager()
        composeRule.onNodeWithTag("onboarding_skip").performClick()
        composeRule.waitForIdle()
        assertEquals(1, completions)
    }

    @Test
    fun skipIsNotOfferedOnTheFinalPage() {
        setUpPager()
        repeat(3) {
            composeRule.onNodeWithTag("onboarding_next").performClick()
            composeRule.waitForIdle()
        }
        composeRule.onAllNodesWithTag("onboarding_skip").assertCountEquals(0)
    }

    @Test
    fun backReturnsToThePreviousPage() {
        setUpPager()
        composeRule.onNodeWithTag("onboarding_next").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("onboarding_page_recorai").assertIsDisplayed()

        composeRule.onNodeWithTag("onboarding_back").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("onboarding_page_welcome").assertIsDisplayed()
        // Back is not offered on the first page.
        composeRule.onAllNodesWithTag("onboarding_back").assertCountEquals(0)
    }

    @Test
    fun optionalPermissionRowsDoNotBlockCompletion() {
        setUpPager()
        repeat(2) {
            composeRule.onNodeWithTag("onboarding_next").performClick()
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithTag("onboarding_page_permissions").assertIsDisplayed()

        // Finishing onboarding without granting anything must still work.
        composeRule.onNodeWithTag("onboarding_next").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("onboarding_get_started").performClick()
        composeRule.waitForIdle()
        assertEquals(1, completions)
    }
}
