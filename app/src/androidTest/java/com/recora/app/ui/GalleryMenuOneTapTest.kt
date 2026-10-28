package com.recora.app.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Regression test for the reported "menu needs repeated taps" bug.
 *
 * Verifies on a live device that a SINGLE tap on the gallery overflow menu
 * opens it, that every menu action fires on one tap (Tasks, Settings), and
 * that tapping outside dismisses the menu.
 */
@RunWith(AndroidJUnit4::class)
class GalleryMenuOneTapTest {

    private fun device(): UiDevice {
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        // The test runs inside the app process, so it must never force-stop the app.
        device.executeShellCommand("cmd statusbar collapse")
        device.executeShellCommand("am start -n com.recora.app/.MainActivity")
        device.wait(Until.hasObject(By.pkg("com.recora.app").depth(0)), 15_000)
        // First launch shows onboarding; skip it when present.
        val skip = device.findObject(By.text("Skip"))
        if (skip != null) {
            skip.click()
        }
        // Land on the gallery regardless of where the previous test left us.
        var attempts = 0
        while (attempts < 6 && !device.hasObject(By.desc("More options"))) {
            device.pressBack()
            device.executeShellCommand("am start -n com.recora.app/.MainActivity")
            Thread.sleep(500)
            attempts++
        }
        assertTrue(
            "Gallery must be visible before the menu can be tested",
            device.wait(Until.hasObject(By.desc("More options")), 20_000)
        )
        return device
    }

    private fun menuButton(device: UiDevice) =
        device.findObject(By.desc("More options"))
            ?: device.wait(Until.findObject(By.desc("More options")), 5_000)

    @Test
    fun singleTapOpensMenuAndTasksNavigates() {
        val device = device()

        // One tap must open the menu.
        menuButton(device).click()
        assertTrue(
            "Menu items must be visible after a single tap",
            device.wait(Until.hasObject(By.text("Tasks")), 3_000)
        )
        assertTrue(device.hasObject(By.text("Settings")))
        assertTrue(device.hasObject(By.text("Trash")))
        assertTrue(device.hasObject(By.text("Hidden")))

        // One tap on Tasks must navigate to the tasks screen.
        device.findObject(By.text("Tasks")).click()
        val reachedTasks = device.wait(
            Until.hasObject(By.text("My Day")), 8_000
        ) || device.wait(Until.hasObject(By.text("Upcoming")), 2_000)
        assertTrue("Tasks menu item must open the tasks screen", reachedTasks)

        // Back must return to the gallery with the menu closed.
        device.pressBack()
        assertTrue(
            "Back from Tasks must return to the gallery",
            device.wait(Until.hasObject(By.desc("More options")), 8_000)
        )
        assertFalse(device.hasObject(By.text("Trash")))
    }

    @Test
    fun settingsOpensFromMenuAndOutsideTapDismisses() {
        val device = device()

        // Settings opens from the same menu.
        menuButton(device).click()
        assertTrue(device.wait(Until.hasObject(By.text("Settings")), 3_000))
        device.findObject(By.text("Settings")).click()
        assertTrue(
            "Settings menu item must open Settings",
            device.wait(
                Until.hasObject(
                    By.clazz("android.widget.TextView").text("Settings")
                ), 8_000
            )
        )
        device.pressBack()
        assertTrue(device.wait(Until.hasObject(By.desc("More options")), 8_000))

        // Tapping outside closes the menu without any action.
        menuButton(device).click()
        assertTrue(device.wait(Until.hasObject(By.text("Tasks")), 3_000))
        device.click(device.displayWidth / 2, device.displayHeight / 2)
        assertTrue(
            "Outside tap must dismiss the menu",
            device.wait(Until.gone(By.text("Tasks")), 3_000)
        )
    }
}
