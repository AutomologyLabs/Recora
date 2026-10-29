package com.recora.app.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.recora.app.domain.ViewerPage
import com.recora.app.ui.components.FullscreenImageViewer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The viewer opens on the image alone, pages horizontally through the memories
 * of the active list and opens the details panel on a vertical swipe.
 */
@RunWith(AndroidJUnit4::class)
class FullscreenImageViewerTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private var shownPage: ViewerPage? = null
    private var showDetailsCalls = 0
    private var collapseDetailsCalls = 0

    private fun imageFile(name: String): String {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.filesDir, name)
        if (!file.exists()) {
            file.writeBytes(TINY_PNG)
        }
        return "file://${file.absolutePath}"
    }

    private fun setViewer(pages: List<ViewerPage>) {
        composeTestRule.setContent {
            FullscreenImageViewer(
                pages = pages,
                initialPage = 0,
                onDismissRequest = {},
                onShare = {},
                onEdit = {},
                onPageChanged = { shownPage = it },
                onShowDetails = { showDetailsCalls++ },
                onCollapseDetails = { collapseDetailsCalls++ }
            )
        }
    }

    private fun hasText(text: String): Boolean =
        composeTestRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun imageNode(title: String) =
        composeTestRule.onNodeWithContentDescription(title, substring = true)

    @Test
    fun opensOnTheImageWithoutTitleOrActions() {
        setViewer(listOf(ViewerPage(1, imageFile("one.png"), "First memory", 1000L, 0)))

        composeTestRule.waitForIdle()
        assertFalse(
            "the title overlay must not be visible before the user asks for it",
            hasText("First memory")
        )
        assertEquals(0, showDetailsCalls)
    }

    @Test
    fun tappingTheImageShowsTheOverlayWithoutOpeningTheDetailsPanel() {
        setViewer(listOf(ViewerPage(1, imageFile("one.png"), "First memory", 1000L, 0)))

        imageNode("First memory").performClick()
        composeTestRule.waitForIdle()

        assertTrue("a tap must reveal the title overlay", hasText("First memory"))
        assertEquals("a tap must not open the details panel", 0, showDetailsCalls)
    }

    @Test
    fun horizontalSwipeMovesToTheNextMemory() {
        setViewer(
            listOf(
                ViewerPage(1, imageFile("one.png"), "First memory", 1000L, 0),
                ViewerPage(2, imageFile("two.png"), "Second memory", 2000L, 0)
            )
        )

        imageNode("First memory").performTouchInput { swipeLeft() }
        composeTestRule.waitForIdle()

        assertEquals(2, shownPage?.memoryId)
    }

    @Test
    fun verticalSwipeUpOpensTheDetailsPanel() {
        setViewer(listOf(ViewerPage(1, imageFile("one.png"), "First memory", 1000L, 0)))

        imageNode("First memory").performTouchInput { swipeUp() }
        composeTestRule.waitForIdle()

        assertEquals(1, showDetailsCalls)
        assertEquals(0, collapseDetailsCalls)
    }

    @Test
    fun verticalSwipeDownCollapsesTheDetailsPanel() {
        setViewer(listOf(ViewerPage(1, imageFile("one.png"), "First memory", 1000L, 0)))

        imageNode("First memory").performTouchInput { swipeDown() }
        composeTestRule.waitForIdle()

        assertEquals(1, collapseDetailsCalls)
        assertEquals(0, showDetailsCalls)
    }

    private companion object {
        // A 1x1 transparent PNG.
        val TINY_PNG: ByteArray = android.util.Base64.decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==",
            android.util.Base64.DEFAULT
        )
    }
}
