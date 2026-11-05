package com.recora.app.utils

import android.app.Application
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class SafeAppImagePathTest {
    @Test
    fun allowsOnlyExistingAppOwnedImageFiles() {
        val filesDir = RuntimeEnvironment.getApplication().filesDir
        val image = File(File(filesDir, "images"), "preview.jpg").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1, 2, 3))
        }
        val thumbnail = File(File(filesDir, "thumbnails"), "preview.jpg").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1, 2, 3))
        }
        val privateFile = File(File(filesDir, "shared_prefs"), "secure_settings.xml").apply {
            parentFile?.mkdirs()
            writeText("private")
        }
        try {
            assertEquals(image.canonicalPath, safeAppImagePath(filesDir, image.absolutePath))
            assertEquals(image.canonicalPath, safeAppImagePath(filesDir, image.toURI().toString()))
            assertEquals(thumbnail.canonicalPath, safeAppImagePath(filesDir, thumbnail.absolutePath))
            assertNull(safeAppImagePath(filesDir, privateFile.absolutePath))
            assertNull(safeAppImagePath(filesDir, "https://example.com/preview.jpg"))
            assertNull(safeAppImagePath(filesDir, "content://com.recora.app.provider/files/shared_prefs/secure_settings.xml"))
            assertNull(safeAppImagePath(filesDir, File(filesDir, "images/missing.jpg").absolutePath))
        } finally {
            image.delete()
            thumbnail.delete()
            privateFile.delete()
        }
    }

    @Test
    fun theRenderPathAcceptsTheAppMediaWithoutTouchingTheDisk() {
        val filesDir = RuntimeEnvironment.getApplication().filesDir
        val imagesRoot = File(filesDir, "images").absolutePath
        val thumbnailsRoot = File(filesDir, "thumbnails").absolutePath

        // The file does not exist: the image loader reports the error, the
        // composition does not wait for the file system.
        assertEquals(
            "$imagesRoot/preview.jpg",
            appImagePath(filesDir, "$imagesRoot/preview.jpg")
        )
        assertEquals(
            "$thumbnailsRoot/preview.jpg",
            appImagePath(filesDir, "$thumbnailsRoot/preview.jpg")
        )
        assertEquals(
            "$imagesRoot/preview.jpg",
            appImagePath(filesDir, "file://$imagesRoot/preview.jpg")
        )
    }

    @Test
    fun theRenderPathRejectsEverythingOutsideTheAppMedia() {
        val filesDir = RuntimeEnvironment.getApplication().filesDir
        val privateRoot = File(filesDir, "shared_prefs").absolutePath

        assertNull(appImagePath(filesDir, null))
        assertNull(appImagePath(filesDir, ""))
        assertNull(appImagePath(filesDir, "https://example.com/preview.jpg"))
        assertNull(appImagePath(filesDir, "$privateRoot/secure_settings.xml"))
        // A path that walks out of the app media stays outside.
        assertNull(appImagePath(filesDir, "${File(filesDir, "images").absolutePath}/../shared_prefs/secure_settings.xml"))
        // A file uri with an authority is not a plain app file.
        assertNull(appImagePath(filesDir, "file://authority${File(filesDir, "images").absolutePath}/preview.jpg"))
    }
}
