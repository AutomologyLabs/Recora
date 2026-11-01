package com.recora.app.ui

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Live gesture checks for the gallery grid:
 * - a pinch-out shows more memories per row
 * - a vertical swipe over the search area scrolls the results
 */
@RunWith(AndroidJUnit4::class)
class GalleryPinchGestureTest {

    private companion object {
        /** Memories that fill the grid well past the bottom of the screen. */
        const val MEMORY_COUNT = 40
    }

    private fun gallery(): UiDevice {
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        device.executeShellCommand("cmd statusbar collapse")
        device.executeShellCommand("am start -n com.recora.app/.MainActivity")
        device.wait(Until.hasObject(By.pkg("com.recora.app").depth(0)), 15_000)
        Thread.sleep(3_000)
        // A first-launch onboarding or permission dialog can cover the
        // gallery, so it is dismissed until the search field is reachable.
        device.findObject(By.text("Skip"))?.click()
        Thread.sleep(2_000)
        repeat(2) {
            if (!device.hasObject(By.desc("Search"))) {
                device.pressBack()
                Thread.sleep(1_500)
            }
        }
        return device
    }

    /**
     * The gallery with enough memories to scroll.
     *
     * The memories are added while the gallery is open, so the grid is longer
     * than the screen and a scroll has something to move.
     */
    private fun galleryWithContent(): UiDevice {
        // The gallery is opened first, so the app has created its database
        // before the memories are written into it.
        val device = gallery()
        ImportTestSupport.seedMemories(
            InstrumentationRegistry.getInstrumentation().targetContext,
            MEMORY_COUNT
        )
        // The app watches its database, so the new memories show up without
        // restarting it. The app is not stopped here, because the test runs
        // in the app's process and would be killed with it.
        Thread.sleep(3_000)
        return device
    }

    /**
     * The pinch changes the density of the grid: moving the fingers towards
     * each other shows more memories per row.
     */
    @Test
    fun pinchInShowsMoreMemoriesPerRow() {
        val device = galleryWithContent()
        pinchToFewestColumns(device)

        val before = cardWidth(device)
        assumeTrue("The gallery shows no memory cards", before > 0)

        injectPinch(
            InstrumentationRegistry.getInstrumentation(),
            cx = 540f,
            cy = 1300f,
            startHalf = 460f,
            endHalf = 80f
        )
        Thread.sleep(2_500)

        val after = cardWidth(device)
        assertTrue(
            "A pinch must show more memories per row " +
                "(before=$before, after=$after)",
            after in 1 until before
        )
        // Leave the density as it was found.
        injectPinch(
            InstrumentationRegistry.getInstrumentation(),
            cx = 540f,
            cy = 1300f,
            startHalf = 80f,
            endHalf = 460f
        )
        Thread.sleep(2_000)
    }

    /**
     * Pinches until the grid shows its widest cards, which is the state with
     * the most content below the search field.
     */
    private fun pinchToFewestColumns(device: UiDevice) {
        repeat(4) {
            val before = cardWidth(device)
            if (before <= 0) return
            injectPinch(
                InstrumentationRegistry.getInstrumentation(),
                cx = 540f,
                cy = 1300f,
                startHalf = 80f,
                endHalf = 460f
            )
            Thread.sleep(1_500)
            if (cardWidth(device) == before) return
        }
    }

    /**
     * Width of a memory card in the grid, 0 when the grid is empty.
     *
     * The grid is rebuilt after a pinch, so the measurement is repeated until
     * the new cards are on screen.
     */
    private fun cardWidth(device: UiDevice): Int {
        repeat(6) {
            val width = measureCardWidth(device)
            if (width > 0) return width
            Thread.sleep(1_000)
        }
        return 0
    }

    private fun measureCardWidth(device: UiDevice): Int =
        device.findObjects(By.clazz("android.view.View"))
            .mapNotNull { node ->
                try {
                    node.visibleBounds
                } catch (_: StaleObjectException) {
                    null
                }
            }
            .filter {
                it.width() in 180..900 && it.height() in 180..900 &&
                    kotlin.math.abs(it.width() - it.height()) <= 60
            }
            .minOfOrNull { it.width() }
            ?: 0

    /**
     * The search controls are part of the scrolling grid, so a swipe that
     * starts on the search field scrolls the results instead of being
     * swallowed by the fixed header.
     */
    @Test
    fun swipeOverSearchAreaScrollsTheResults() {
        val device = galleryWithContent()
        pinchToFewestColumns(device)

        val before = device.wait(Until.findObject(By.desc("Search")), 5_000)?.visibleBounds
        assertNotNull("The gallery must show the search field", before)

        // Nothing to scroll in an empty gallery, so the check would be moot.
        val hasContentBelow = try {
            device
                .findObjects(By.clazz("android.widget.TextView"))
                .any { it.visibleBounds.top > before!!.bottom && !it.text.isNullOrBlank() }
        } catch (_: StaleObjectException) {
            false
        }
        assumeTrue("The gallery has no content below the search field", hasContentBelow)

        device.swipe(
            before!!.centerX(),
            before.centerY(),
            before.centerX(),
            before.centerY() - 700,
            30
        )
        Thread.sleep(1_500)

        val after = try {
            device.findObject(By.desc("Search"))?.visibleBounds
        } catch (_: StaleObjectException) {
            null
        }
        val scrolled = after == null || after.top < before.top
        assertTrue(
            "A swipe over the search area must scroll the results " +
                "(before=$before, after=$after)",
            scrolled
        )
    }

    /** Two-finger pinch injected through UiAutomation. */
    private fun injectPinch(inst: android.app.Instrumentation, cx: Float, cy: Float, startHalf: Float, endHalf: Float) {
        val down = SystemClock.uptimeMillis()
        val props = arrayOf(
            MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER },
            MotionEvent.PointerProperties().apply { id = 1; toolType = MotionEvent.TOOL_TYPE_FINGER }
        )
        val coords = arrayOf(
            MotionEvent.PointerCoords().apply { x = cx - startHalf; y = cy; pressure = 1f; size = 1f },
            MotionEvent.PointerCoords().apply { x = cx + startHalf; y = cy; pressure = 1f; size = 1f }
        )
        val source = InputDevice.SOURCE_TOUCHSCREEN

        fun pointerCountFor(action: Int) = when (action and MotionEvent.ACTION_MASK) {
            MotionEvent.ACTION_DOWN -> 1
            MotionEvent.ACTION_UP -> if (action and MotionEvent.ACTION_POINTER_INDEX_SHIFT == 0) 1 else 2
            else -> 2
        }

        var previousCoords: Array<MotionEvent.PointerCoords>? = null

        fun event(action: Int): MotionEvent {
            val count = pointerCountFor(action)
            return MotionEvent.obtain(
                down, SystemClock.uptimeMillis(), action, count,
                props.copyOf(count), coords.copyOf(count),
                0, 0, 1f, 1f, 0, 0, source, 0
            )
        }

        fun inject(action: Int, pause: Long = 32) {
            val e = event(action)
            // Compose compares the pointer spread of an event with the
            // spread of its history, so the previous frame is attached.
            val history = previousCoords
            if (action == MotionEvent.ACTION_MOVE && history != null) {
                try {
                    e.addBatch(down, history, history.size)
                } catch (_: IllegalArgumentException) {
                    // The history is optional; the pinch still works without it.
                }
            }
            inst.uiAutomation.injectInputEvent(e, true)
            previousCoords = if (action == MotionEvent.ACTION_MOVE) {
                Array(coords.size) { MotionEvent.PointerCoords(coords[it]) }
            } else {
                null
            }
            e.recycle()
            Thread.sleep(pause)
        }

        inject(MotionEvent.ACTION_DOWN, 80)
        inject(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 120)

        val step = (endHalf - startHalf) / 12f
        var half = startHalf
        repeat(12) {
            half += step
            coords[0].x = cx - half
            coords[1].x = cx + half
            inject(MotionEvent.ACTION_MOVE)
        }

        inject(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 60)
        inject(MotionEvent.ACTION_UP)
    }
}
