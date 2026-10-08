package com.recora.app.ui

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Live gesture check: pinching out on the gallery grid steps the timeline
 * zoom from Days to Months (the "Today" section header becomes a month).
 */
@RunWith(AndroidJUnit4::class)
class GalleryPinchGestureTest {

    @Test
    fun pinchOutSwitchesTimelineToMonths() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val device = UiDevice.getInstance(instrumentation)

        device.executeShellCommand("am start -n com.recora.app/.MainActivity")
        device.wait(Until.hasObject(By.pkg("com.recora.app").depth(0)), 15_000)
        Thread.sleep(3_000)
        device.pressBack() // dismiss any first-launch permission dialog
        Thread.sleep(1_000)

        val hasTodayBefore = device.findObject(By.text("Today")) != null

        injectPinchOut(instrumentation, cx = 540f, cy = 1300f, startHalf = 80f, endHalf = 460f)
        Thread.sleep(2_000)

        val todayGone = device.findObject(By.text("Today")) == null
        val hasMonthHeader = device.hasObject(By.textContains("October"))
        assertTrue(
            "Pinch-out should switch the timeline to Months " +
                "(todayBefore=$hasTodayBefore, todayGone=$todayGone, monthHeader=$hasMonthHeader)",
            todayGone || hasMonthHeader
        )
    }

    /** Two-finger pinch-out injected through UiAutomation. */
    private fun injectPinchOut(inst: android.app.Instrumentation, cx: Float, cy: Float, startHalf: Float, endHalf: Float) {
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
            inst.uiAutomation.injectInputEvent(e, true)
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
