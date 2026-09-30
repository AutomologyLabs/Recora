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
        val privateFile = File(File(filesDir, "shared_prefs"), "secure_settings.xml").apply {
            parentFile?.mkdirs()
            writeText("private")
        }
        try {
            assertEquals(image.canonicalPath, safeAppImagePath(filesDir, image.absolutePath))
            assertEquals(image.canonicalPath, safeAppImagePath(filesDir, image.toURI().toString()))
            assertNull(safeAppImagePath(filesDir, privateFile.absolutePath))
            assertNull(safeAppImagePath(filesDir, "https://example.com/preview.jpg"))
            assertNull(safeAppImagePath(filesDir, "content://com.recora.app.provider/files/shared_prefs/secure_settings.xml"))
            assertNull(safeAppImagePath(filesDir, File(filesDir, "images/missing.jpg").absolutePath))
        } finally {
            image.delete()
            privateFile.delete()
        }
    }
}
