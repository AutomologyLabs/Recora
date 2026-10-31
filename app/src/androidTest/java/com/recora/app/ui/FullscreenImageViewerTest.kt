package com.recora.app.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.recora.app.domain.ViewerDetails
import com.recora.app.domain.ViewerPage
import com.recora.app.ui.components.FullscreenImageViewer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import java.io.File

/**
 * The viewer opens on the image alone, pages horizontally through the memories
 * of the active list and shows a details panel inside the viewer after a
 * vertical swipe.
 */
@RunWith(AndroidJUnit4::class)
class FullscreenImageViewerTest {

    private val composeTestRule = createComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain
        .outerRule(ForegroundAppRule())
        .around(composeTestRule)

    private var shownPage: ViewerPage? = null
    private var dismissCalls = 0
    private var pageEdgeCalls = 0

    private fun imageFile(name: String): String {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.filesDir, name)
        if (!file.exists()) {
            file.writeBytes(TINY_PNG)
        }
        return "file://${file.absolutePath}"
    }

    private fun details(
        memoryId: Int,
        title: String,
        ocrText: String? = null
    ): ViewerDetails = ViewerDetails(
        memoryId = memoryId,
        title = title,
        timestamp = 1_000L * memoryId,
        sourceName = null,
        originalDate = null,
        ocrText = ocrText,
        tags = emptyList(),
        status = null,
        summary = null,
        actions = emptyList()
    )

    /**
     * The viewer with a details panel that follows the visible memory, the
     * way the detail screen wires it.
     */
    private fun setViewer(
        pages: List<ViewerPage>,
        detailsFor: (ViewerPage) -> ViewerDetails? = { null }
    ) {
        composeTestRule.setContent {
            var visible by androidx.compose.runtime.remember {
                mutableStateOf(pages.firstOrNull())
            }
            FullscreenImageViewer(
                pages = pages,
                initialPage = 0,
                details = visible?.let(detailsFor),
                onDismissRequest = { dismissCalls++ },
                onPageChanged = {
                    shownPage = it
                    visible = it
                },
                onPageEdge = { pageEdgeCalls++ }
            )
        }
    }

    private fun hasText(text: String): Boolean =
        composeTestRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun imageNode(title: String) =
        composeTestRule.onNodeWithContentDescription(title, substring = true)

    @Test
    fun opensOnTheImageWithoutTitleOrActions() {
        setViewer(
            listOf(ViewerPage(1, imageFile("one.png"), "First memory", 1000L, 0)),
            detailsFor = { details(1, "First memory") }
        )

        composeTestRule.waitForIdle()
        assertFalse(
            "the title overlay must not be visible before the user asks for it",
            hasText("First memory")
        )
        assertEquals(0, dismissCalls)
    }

    @Test
    fun tappingTheImageShowsTheOverlayWithoutOpeningTheDetailsPanel() {
        setViewer(
            listOf(ViewerPage(1, imageFile("one.png"), "First memory", 1000L, 0)),
            detailsFor = { details(1, "First memory") }
        )

        imageNode("First memory").performClick()
        composeTestRule.waitForIdle()

        assertTrue("a tap must reveal the title overlay", hasText("First memory"))
        assertEquals("a tap must not open the details panel", 0, dismissCalls)
    }

    @Test
    fun horizontalSwipeMovesToTheNextMemory() {
        setViewer(
            listOf(
                ViewerPage(1, imageFile("one.png"), "First memory", 1000L, 0),
                ViewerPage(2, imageFile("two.png"), "Second memory", 2000L, 0)
            ),
            detailsFor = { details(it.memoryId, "Memory ${it.memoryId}") }
        )

        imageNode("First memory").performTouchInput { swipeLeft() }
        composeTestRule.waitForIdle()

        assertEquals(2, shownPage?.memoryId)
    }

    @Test
    fun verticalSwipeUpShowsTheDetailsPanelInsideTheViewer() {
        setViewer(
            listOf(ViewerPage(1, imageFile("one.png"), "First memory", 1000L, 0)),
            detailsFor = { details(1, "Panel title") }
        )

        imageNode("First memory").performTouchInput { swipeUp() }
        composeTestRule.waitForIdle()

        assertTrue("the panel must appear inside the viewer", hasText("Panel title"))
        assertEquals("the viewer must stay open", 0, dismissCalls)
    }

    @Test
    fun verticalSwipeDownCollapsesTheDetailsPanelWithoutLeavingTheViewer() {
        setViewer(
            listOf(ViewerPage(1, imageFile("one.png"), "First memory", 1000L, 0)),
            detailsFor = { details(1, "Panel title") }
        )

        imageNode("First memory").performTouchInput { swipeUp() }
        composeTestRule.waitForIdle()
        assertTrue(hasText("Panel title"))

        imageNode("First memory").performTouchInput { swipeDown() }
        composeTestRule.waitForIdle()

        assertFalse("the panel must collapse again", hasText("Panel title"))
        assertEquals("collapsing the panel must not navigate away", 0, dismissCalls)
    }

    @Test
    fun thePanelShowsTheMemoryOfTheVisibleImage() {
        setViewer(
            listOf(
                ViewerPage(1, imageFile("one.png"), "First memory", 1000L, 0),
                ViewerPage(2, imageFile("two.png"), "Second memory", 2000L, 0)
            ),
            detailsFor = { page ->
                details(page.memoryId, if (page.memoryId == 1) "First details" else "Second details")
            }
        )

        imageNode("First memory").performTouchInput { swipeUp() }
        composeTestRule.waitForIdle()
        assertTrue(hasText("First details"))

        imageNode("First memory").performTouchInput { swipeLeft() }
        composeTestRule.waitForIdle()

        assertTrue("the panel must follow the visible image", hasText("Second details"))
        assertFalse(hasText("First details"))
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun zoomedPanningDoesNotChangeThePage() {
        setViewer(
            listOf(
                ViewerPage(1, imageFile("one.png"), "First memory", 1000L, 0),
                ViewerPage(2, imageFile("two.png"), "Second memory", 2000L, 0)
            ),
            detailsFor = { details(it.memoryId, "Memory ${it.memoryId}") }
        )

        imageNode("First memory").performTouchInput {
            pinch(
                start0 = centerRight,
                end0 = centerRight.copy(x = centerRight.x * 2f, y = centerRight.y * 2f),
                start1 = centerLeft,
                end1 = centerLeft.copy(x = centerLeft.x * 0f, y = centerLeft.y * 0f)
            )
        }
        composeTestRule.waitForIdle()

        imageNode("First memory").performTouchInput { swipeLeft() }
        composeTestRule.waitForIdle()

        assertEquals("a zoomed image must not page", 1, shownPage?.memoryId)
    }

    @Test
    fun anUnreadableImageShowsThePlaceholder() {
        setViewer(
            listOf(ViewerPage(1, "file:///does/not/exist.png", "Broken memory", 1000L, 0))
        )

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Image unavailable").assertExists()
    }

    @Test
    fun theViewerAsksForMorePagesAtTheEdge() {
        setViewer(
            listOf(
                ViewerPage(1, imageFile("one.png"), "First memory", 1000L, 0),
                ViewerPage(2, imageFile("two.png"), "Second memory", 2000L, 0)
            )
        )

        composeTestRule.waitForIdle()

        assertTrue("the viewer must ask for more of the browsing list", pageEdgeCalls > 0)
    }

    @Test
    fun theViewerOpensOnTheRestoredSelection() {
        // The detail screen keeps the selected memory and attachment in its
        // saved state and hands them to the viewer as the initial page.
        composeTestRule.setContent {
            FullscreenImageViewer(
                pages = listOf(
                    ViewerPage(1, imageFile("one.png"), "First memory", 1000L, 0),
                    ViewerPage(2, imageFile("two.png"), "Second memory", 2000L, 0)
                ),
                initialPage = 1,
                onDismissRequest = {}
            )
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithContentDescription("Second memory", substring = true)
            .assertIsDisplayed()
    }

    @Test
    fun theViewerOpensOnTheSelectionWhenThePagesArriveLate() {
        // The browsing window is loaded asynchronously: the viewer can open
        // before the memories of the context are there.
        val pages = mutableStateOf(emptyList<ViewerPage>())
        composeTestRule.setContent {
            FullscreenImageViewer(
                pages = pages.value,
                initialPage = 1,
                onDismissRequest = {}
            )
        }
        composeTestRule.waitForIdle()

        pages.value = listOf(
            ViewerPage(1, imageFile("one.png"), "First memory", 1000L, 0),
            ViewerPage(2, imageFile("two.png"), "Second memory", 2000L, 0)
        )
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithContentDescription("Second memory", substring = true)
            .assertIsDisplayed()
    }

    private companion object {
        // A 1x1 transparent PNG.
        val TINY_PNG: ByteArray = android.util.Base64.decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==",
            android.util.Base64.DEFAULT
        )
    }
}
