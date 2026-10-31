package com.recora.app.ui

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.rules.ExternalResource

/**
 * Puts the app in the foreground before a Compose test rule starts its
 * test activity.
 *
 * MIUI refuses activity starts that come from a background app process
 * ("Abort background activity starts"), which makes the Compose test rule
 * hang forever. A shell command may start activities freely, so the app is
 * brought up first and the rule then finds the app in the foreground.
 */
class ForegroundAppRule : ExternalResource() {

    override fun before() {
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        device.executeShellCommand("am start -n com.recora.app/.MainActivity")
        device.wait(Until.hasObject(By.pkg("com.recora.app").depth(0)), 20_000)
    }
}
