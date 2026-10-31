package com.recora.app.ui

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.recora.app.importer.ImportChoice
import com.recora.app.importer.availableImportChoices
import com.recora.app.ui.components.sheets.ImageImportChoiceSheet
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/**
 * On-device checks for the import choice sheet.
 *
 * The sheet is stateless, so the test does not touch app data or the system
 * photo picker.
 */
@RunWith(AndroidJUnit4::class)
class ImageImportChoiceSheetTest {

    private val composeRule = createComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain
        .outerRule(ForegroundAppRule())
        .around(composeRule)

    private var selected: ImportChoice? = null
    private var cancelled = false

    private fun setUpSheet(choices: List<ImportChoice>) {
        selected = null
        cancelled = false
        composeRule.setContent {
            ImageImportChoiceSheet(
                imageCount = 8,
                choices = choices,
                onSelect = { selected = it },
                onCancel = { cancelled = true }
            )
        }
    }

    @Test
    fun groupAndSeparateAreBothOfferedForANewMemory() {
        setUpSheet(availableImportChoices(isEditing = false))
        composeRule.onNodeWithTag("import_choice_group").assertIsDisplayed()
        composeRule.onNodeWithTag("import_choice_separate").assertIsDisplayed()
    }

    @Test
    fun editingNeverOffersSeparateMemories() {
        setUpSheet(availableImportChoices(isEditing = true))
        composeRule.onNodeWithTag("import_choice_group").assertIsDisplayed()
        composeRule.onAllNodesWithTag("import_choice_separate").assertCountEquals(0)
    }

    @Test
    fun choosingAnOptionReportsItOnce() {
        setUpSheet(availableImportChoices(isEditing = false))
        composeRule.onNodeWithTag("import_choice_separate").performClick()
        composeRule.waitForIdle()
        assertEquals(ImportChoice.SEPARATE, selected)
    }

    @Test
    fun cancelReportsNoChoice() {
        setUpSheet(availableImportChoices(isEditing = false))
        composeRule.onNodeWithTag("import_choice_cancel").performClick()
        composeRule.waitForIdle()
        assertEquals(null, selected)
        assertEquals(true, cancelled)
    }
}
