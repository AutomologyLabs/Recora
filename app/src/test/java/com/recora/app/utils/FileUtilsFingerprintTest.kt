package com.recora.app.utils

import android.app.Application
import android.net.Uri
import com.recora.app.domain.identity.ContentFingerprint
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class FileUtilsFingerprintTest {
    @Test
    fun copiesContentAndReturnsFingerprintForCopiedBytes() {
        runBlocking {
            val context = RuntimeEnvironment.getApplication()
            val sourceBytes = ByteArray(24_577) { (it % 251).toByte() }
            val source = File.createTempFile("recora-source", ".jpg", context.cacheDir)
            var copiedFile: File? = null
            try {
                source.writeBytes(sourceBytes)
                val stored = FileUtils(context).copyFileToInternalStorageWithFingerprint(
                    Uri.fromFile(source),
                    "image"
                )

                val result = requireNotNull(stored)
                val copied = File(result.uri.path!!)
                copiedFile = copied
                assertArrayEquals(sourceBytes, copied.readBytes())
                assertEquals(
                    ContentFingerprint.from(ByteArrayInputStream(sourceBytes)),
                    result.fingerprint
                )
            } finally {
                source.delete()
                copiedFile?.delete()
            }
        }
    }

    /**
     * A copy keeps the name of its source.
     *
     * The name is the only proof of what the media was, so a picked
     * screenshot must stay a screenshot after the copy.
     */
    @Test
    fun theCopyKeepsTheNameOfTheSource() {
        runBlocking {
            val context = RuntimeEnvironment.getApplication()
            val screenshot = File(context.cacheDir, "Screenshot_2026-11-01-12-00-00.jpg")
            val photo = File(context.cacheDir, "IMG_20261101_120000.jpg")
            var copiedScreenshot: File? = null
            var copiedPhoto: File? = null
            try {
                screenshot.writeBytes(byteArrayOf(1, 2, 3))
                photo.writeBytes(byteArrayOf(4, 5, 6))

                copiedScreenshot = File(
                    requireNotNull(
                        FileUtils(context).copyFileToInternalStorage(
                            Uri.fromFile(screenshot),
                            "image"
                        )
                    ).path!!
                )
                copiedPhoto = File(
                    requireNotNull(
                        FileUtils(context).copyFileToInternalStorage(
                            Uri.fromFile(photo),
                            "image"
                        )
                    ).path!!
                )

                assertTrue(copiedScreenshot.name.contains("Screenshot_2026-11-01-12-00-00"))
                assertTrue(copiedPhoto.name.contains("IMG_20261101_120000"))
                assertFalse(copiedPhoto.name.contains("screenshot", ignoreCase = true))
            } finally {
                screenshot.delete()
                photo.delete()
                copiedScreenshot?.delete()
                copiedPhoto?.delete()
            }
        }
    }

    /**
     * The photo picker hands out the media id instead of the name.
     *
     * The id is not a name, so it must never end up as one.
     */
    @Test
    fun aMediaIdIsNotAName() {
        assertTrue(isMediaId("1000402306.jpg"))
        assertTrue(isMediaId("1000402306"))
        assertFalse(isMediaId("imp_1.jpg"))
        assertFalse(isMediaId("Screenshot_2026-11-01-12-00-00.png"))
    }
}
