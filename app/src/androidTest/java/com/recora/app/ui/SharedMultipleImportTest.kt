package com.recora.app.ui

import android.content.ComponentName
import android.content.ContentUris
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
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
 * End-to-end check of the share path: several images shared from another app
 * must reach the same import pipeline as images picked inside the app.
 */
@RunWith(AndroidJUnit4::class)
class SharedMultipleImportTest {

    private val device: UiDevice =
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    /** Two gallery images with different content. */
    private fun twoGalleryImages(): List<Uri> {
        val ids = mutableListOf<Long>()
        context.contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Images.Media._ID),
            "${MediaStore.Images.Media.DISPLAY_NAME} LIKE ?",
            arrayOf("imp_%"),
            null
        )?.use { cursor ->
            while (cursor.moveToNext() && ids.size < 2) {
                ids += cursor.getLong(0)
            }
        }
        assertEquals("The device must hold the two test images", 2, ids.size)
        return ids.map { ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, it) }
    }

    /**
     * The imported memories in the app database, newest last.
     *
     * Auto-captures are left out: the app watches the gallery for new photos
     * on its own, which would add memories that no import created.
     */
    private fun memories(): List<Triple<Int, String?, String?>> =
        ImportTestSupport.importedMemories(context)

    /** Removes every memory, so an import is not skipped as a duplicate. */
    private fun clearMemories() = ImportTestSupport.clearMemories(context)

    /** Shares the two images with the app and imports them separately. */
    @Test
    fun twoSharedPhotosCanBeImportedSeparately() {
        clearMemories()
        val before = memories().size

        val uris = twoGalleryImages()
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/*"
            // The share entry of the app is the alias that opens the
            // composer; an implicit intent would open the system chooser.
            component = ComponentName(context, "com.recora.app.ShareOpenInApp")
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_ACTIVITY_NEW_TASK
            )
        }
        // MIUI refuses activity starts from a background process, so the app
        // is brought up first and the share is sent into the running app.
        device.executeShellCommand("am start -n com.recora.app/.MainActivity")
        device.wait(Until.hasObject(By.pkg("com.recora.app").depth(0)), 20_000)
        Thread.sleep(2_000)
        context.startActivity(intent)

        // The share arrives in the composer and asks how to organize it.
        val separate = device.wait(Until.findObject(By.text("Separately")), 30_000)
            ?: error("the import choice sheet did not appear")
        separate.click()
        Thread.sleep(6_000)

        val save = device.wait(Until.findObject(By.text("Save Now")), 20_000)
            ?: error("the composer did not open")
        save.click()
        Thread.sleep(12_000)

        val after = memories()
        Log.i("SharedMultiple", "before=$before after=${after.size} $after")
        val imported = after.drop(before)
        assertEquals("Two separate memories must be created", 2, imported.size)
        imported.forEach { memory ->
            assertTrue(
                "Every separate memory must hold exactly one image, got ${memory.second}",
                memory.second?.contains("\",\"") != true
            )
        }
    }
}
