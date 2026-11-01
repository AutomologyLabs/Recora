package com.recora.app.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Regression test for the gallery navigation.
 *
 * Primary destinations live in a Material 3 navigation drawer. The test
 * verifies on a live device that a SINGLE tap on the drawer button opens it,
 * that every destination fires on one tap (Tasks, Settings) and that the
 * drawer closes again.
 */
@RunWith(AndroidJUnit4::class)
class GalleryDrawerNavigationTest {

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
        while (attempts < 6 && !device.hasObject(By.desc(DRAWER_BUTTON))) {
            device.pressBack()
            device.executeShellCommand("am start -n com.recora.app/.MainActivity")
            Thread.sleep(500)
            attempts++
        }
        assertTrue(
            "Gallery must be visible before the drawer can be tested",
            device.wait(Until.hasObject(By.desc(DRAWER_BUTTON)), 20_000)
        )
        return device
    }

    private fun drawerButton(device: UiDevice): UiObject2 =
        device.findObject(By.desc(DRAWER_BUTTON))
            ?: device.wait(Until.findObject(By.desc(DRAWER_BUTTON)), 5_000)
            ?: error("drawer button not found")

    /** True when the node is on screen, not parked off-screen in a closed drawer. */
    private fun isOnScreen(device: UiDevice, text: String): Boolean {
        val node = device.findObject(By.text(text)) ?: return false
        val bounds = node.visibleBounds
        return bounds.width() > 0 && bounds.height() > 0 && bounds.left >= 0
    }

    /**
     * The scrim is the narrow clickable strip next to the drawer sheet.
     */
    private fun scrim(device: UiDevice): UiObject2 =
        device.findObjects(By.pkg("com.recora.app").clazz("android.view.View"))
            .firstOrNull { node ->
                val bounds = node.visibleBounds
                bounds.width() in 1 until (device.displayWidth / 2) &&
                    bounds.left > 0 && bounds.right >= device.displayWidth
            }
            ?: error("drawer scrim not found")

    @Test
    fun singleTapOpensDrawerAndTasksNavigates() {
        val device = device()

        // One tap must open the drawer.
        drawerButton(device).click()
        assertTrue(
            "Drawer items must be visible after a single tap",
            device.wait(Until.hasObject(By.text("Tasks")), 3_000)
        )
        assertTrue(isOnScreen(device, "Gallery"))
        assertTrue(isOnScreen(device, "Tasks"))
        assertTrue(isOnScreen(device, "Collections"))
        assertTrue(isOnScreen(device, "Trash"))
        assertFalse("The Hidden destination must be gone", isOnScreen(device, "Hidden"))
        assertTrue(isOnScreen(device, "Settings"))

        // One tap on Tasks must navigate to the tasks screen.
        device.findObject(By.text("Tasks")).click()
        val reachedTasks = device.wait(
            Until.hasObject(By.text("My Day")), 8_000
        ) || device.wait(Until.hasObject(By.text("Upcoming")), 2_000)
        assertTrue("Tasks drawer item must open the tasks screen", reachedTasks)

        // Back must return to the gallery with the drawer closed.
        device.pressBack()
        assertTrue(
            "Back from Tasks must return to the gallery",
            device.wait(Until.hasObject(By.desc(DRAWER_BUTTON)), 8_000)
        )
        assertFalse("The drawer must be closed after navigating away", isOnScreen(device, "Tasks"))
    }

    @Test
    fun settingsOpensFromDrawerAndOutsideTapClosesIt() {
        val device = device()

        // Settings opens from the same drawer.
        drawerButton(device).click()
        assertTrue(device.wait(Until.hasObject(By.text("Settings")), 3_000))
        device.findObject(By.text("Settings")).click()
        assertTrue(
            "Settings drawer item must open Settings",
            device.wait(
                Until.hasObject(
                    By.clazz("android.widget.TextView").text("Settings")
                ), 8_000
            )
        )
        device.pressBack()
        assertTrue(device.wait(Until.hasObject(By.desc(DRAWER_BUTTON)), 8_000))

        // Tapping outside closes the drawer without any action.
        drawerButton(device).click()
        assertTrue(device.wait(Until.hasObject(By.text("Tasks")), 3_000))
        scrim(device).click()
        assertTrue(
            "Outside tap must close the drawer",
            device.wait(Until.gone(By.text("Tasks")), 3_000)
                || !isOnScreen(device, "Tasks")
        )
    }

    @Test
    fun trashDestinationSwitchesTheGalleryFilter() {
        val device = device()

        drawerButton(device).click()
        val trash = device.wait(Until.findObject(By.text("Trash")), 3_000)
        assertNotNull("Trash must be offered in the drawer", trash)
        trash.click()

        // The trash view shows its own banner.
        assertTrue(
            "Trash drawer item must open the trash view",
            device.wait(Until.hasObject(By.textContains("Trash")), 5_000)
        )
    }

    private companion object {
        const val DRAWER_BUTTON = "Open navigation menu"
    }
}
