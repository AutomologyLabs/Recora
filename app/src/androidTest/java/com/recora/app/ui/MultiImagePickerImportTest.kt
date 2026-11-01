package com.recora.app.ui

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End-to-end check of the multi-image import through the system photo picker:
 * two photos are picked and the app asks how to organize them.
 *
 * The test reads the app database directly, because the test runs in the
 * same process as the app and therefore sees the same data.
 */
@RunWith(AndroidJUnit4::class)
class MultiImagePickerImportTest {

    private val device: UiDevice =
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    /**
     * Keeps the screen awake.
     *
     * The phone is not charging and its screen turns off after a few
     * seconds, which would make every tap land on a black screen.
     */
    private fun wake() {
        device.executeShellCommand("input keyevent KEYCODE_WAKEUP")
        device.executeShellCommand("wm dismiss-keyguard")
        Thread.sleep(500)
    }

    /** Removes every memory, so an import is not skipped as a duplicate. */
    private fun clearMemories() = ImportTestSupport.clearMemories(
        InstrumentationRegistry.getInstrumentation().targetContext
    )

    /** Opens the gallery and the sheet with the import sources. */
    private fun openAddSheet() {
        wake()
        device.executeShellCommand("am force-stop com.google.android.photopicker")
        device.executeShellCommand("cmd statusbar collapse")
        device.executeShellCommand("am start -n com.recora.app/.MainActivity")
        device.wait(Until.hasObject(By.pkg("com.recora.app").depth(0)), 15_000)
        Thread.sleep(3_000)
        wake()
        // A notification shade can cover the app and swallow every tap.
        if (device.hasObject(By.text("Notifications")) || device.hasObject(By.text("Quick settings"))) {
            device.pressBack()
            Thread.sleep(2_000)
        }
        device.findObject(By.text("Skip"))?.click()
        Thread.sleep(3_000)

        var fab = device.wait(Until.findObject(By.desc("Add Memory")), 8_000)
        if (fab == null) {
            device.pressBack()
            Thread.sleep(2_000)
            fab = device.wait(Until.findObject(By.desc("Add Memory")), 8_000)
        }
        fab ?: error("no add button")
        fab.click()
        val upload = device.wait(Until.findObject(By.text("Upload Image")), 5_000)
            ?: error("no upload entry")
        upload.click()
    }

    /** Selects the first two photos of the picker grid and confirms. */
    private fun pickTwoPhotos() {
        Thread.sleep(6_000)
        wake()
        device.click(179, 1350)
        Thread.sleep(1_500)
        wake()
        device.click(540, 1350)
        Thread.sleep(2_000)
        wake()
        val done = device.wait(Until.findObject(By.text("Done")), 8_000)
            ?: error("the picker has no confirm button")
        done.click()
    }

    /**
     * The imported memories in the app database, newest last.
     *
     * Auto-captures are left out: the app watches the gallery for new photos
     * on its own, which would add memories that no import created.
     */
    private fun memories(): List<Triple<Int, String?, String?>> =
        ImportTestSupport.importedMemories(
            InstrumentationRegistry.getInstrumentation().targetContext
        )

    /** Picks two photos, chooses an organization and saves the result. */
    private fun importTwoPhotos(choice: String) {
        openAddSheet()
        pickTwoPhotos()

        val option = device.wait(Until.findObject(By.text(choice)), 15_000)
            ?: error("the import choice sheet did not offer '$choice'")
        option.click()
        Thread.sleep(6_000)
        wake()

        // The composer holds the staged images and saves them.
        val save = device.wait(Until.findObject(By.text("Save Now")), 15_000)
            ?: error("the composer did not open")
        save.click()
        Thread.sleep(12_000)
        wake()

        val gallery = device.wait(Until.findObject(By.desc("Search")), 20_000)
        assertTrue("The gallery did not come back", gallery != null)
    }

    @Test
    fun twoPickedPhotosCanBeImportedSeparately() {
        clearMemories()
        val before = memories().size

        importTwoPhotos("Separately")

        val after = memories()
        Log.i("MultiImagePicker", "before=$before after=${after.size} $after")
        val imported = after.drop(before)
        assertEquals("Two separate memories must be created", 2, imported.size)
        imported.forEach { memory ->
            assertTrue(
                "Every separate memory must hold exactly one image, got ${memory.second}",
                memory.second?.contains("\",\"") != true
            )
        }
    }

    @Test
    fun twoPickedPhotosCanBeImportedAsOneMemory() {
        clearMemories()
        val before = memories().size

        importTwoPhotos("Group together")

        val after = memories()
        Log.i("MultiImagePicker", "before=$before after=${after.size} $after")
        val imported = after.drop(before)
        assertEquals("One grouped memory must be created", 1, imported.size)
        assertTrue(
            "The grouped memory must hold both images, got ${imported.first().second}",
            imported.first().second?.count { it == '"' } == 4
        )
    }
}
