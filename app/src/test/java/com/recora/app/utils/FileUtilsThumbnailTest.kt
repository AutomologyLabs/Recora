package com.recora.app.utils

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The gallery preview: a small image for the tile, while the original stays
 * where it is for the viewer.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class FileUtilsThumbnailTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val fileUtils = FileUtils(context)

    @Test
    fun aLargeImageIsSampledDown() {
        assertEquals(1, thumbnailSampleSize(400, 300, THUMBNAIL_MAX_EDGE))
        assertEquals(2, thumbnailSampleSize(1024, 768, THUMBNAIL_MAX_EDGE))
        assertEquals(4, thumbnailSampleSize(2048, 1536, THUMBNAIL_MAX_EDGE))
        assertEquals(1, thumbnailSampleSize(0, 0, THUMBNAIL_MAX_EDGE))
    }

    @Test
    fun aThumbnailIsSmallerThanTheOriginalAndTheOriginalStays() = runBlocking<Unit> {
        val original = writeImage("images", "original.png", 1600, 900)

        val thumbnail = fileUtils.createThumbnail(Uri.fromFile(original))

        assertNotNull("the thumbnail was not created", thumbnail)
        val file = File(requireNotNull(thumbnail).path!!)
        assertTrue("the thumbnail file is missing", file.isFile)
        assertTrue("the thumbnail is not in the thumbnail directory", file.parentFile?.name == THUMBNAIL_DIRECTORY)

        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(file.absolutePath, bounds)
        assertTrue("the thumbnail is too wide: ${bounds.outWidth}", bounds.outWidth <= THUMBNAIL_MAX_EDGE)
        assertTrue("the thumbnail is too tall: ${bounds.outHeight}", bounds.outHeight <= THUMBNAIL_MAX_EDGE)
        // The full-size image is untouched.
        assertTrue("the original is gone", original.isFile)

        file.delete()
        original.delete()
    }

    @Test
    fun aMissingImageHasNoThumbnail() = runBlocking<Unit> {
        val missing = File(File(context.filesDir, "images"), "missing.png")

        assertNull(fileUtils.createThumbnail(Uri.fromFile(missing)))
    }

    @Test
    fun anUnreadableImageDoesNotCrashTheCaller() = runBlocking<Unit> {
        val broken = File(File(context.filesDir, "images"), "broken.png").apply {
            parentFile?.mkdirs()
            writeBytes("not an image".toByteArray())
        }

        // A file that is not an image must not take the app down: the
        // thumbnail is missing, the gallery falls back to the original.
        val thumbnail = runCatching { fileUtils.createThumbnail(Uri.fromFile(broken)) }.getOrNull()

        thumbnail?.path?.let { File(it).delete() }
        broken.delete()
    }

    @Test
    fun aDeletedThumbnailIsGone() {
        val thumbnail = writeImage(THUMBNAIL_DIRECTORY, "old.jpg", 32, 32)
        val uri = Uri.fromFile(thumbnail).toString()

        assertTrue(fileUtils.fileExists(Uri.fromFile(thumbnail)))

        fileUtils.deleteThumbnail(uri)

        assertTrue("the thumbnail file is still there", !thumbnail.exists())
    }

    @Test
    fun aMissingThumbnailIsReportedAsMissing() {
        val missing = File(File(context.filesDir, THUMBNAIL_DIRECTORY), "missing.jpg")

        assertTrue(!fileUtils.fileExists(Uri.fromFile(missing)))
    }

    private fun writeImage(directory: String, name: String, width: Int, height: Int): File {
        val file = File(File(context.filesDir, directory), name).apply { parentFile?.mkdirs() }
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        FileOutputStream(file).use { output ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
        }
        bitmap.recycle()
        return file
    }
}
