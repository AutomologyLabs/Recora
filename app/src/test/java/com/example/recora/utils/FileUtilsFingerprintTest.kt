package com.example.recora.utils

import android.app.Application
import android.net.Uri
import com.example.recora.domain.identity.ContentFingerprint
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
    fun copiesContentAndReturnsFingerprintForCopiedBytes() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val sourceBytes = ByteArray(24_577) { (it % 251).toByte() }
        val source = File.createTempFile("recora-source", ".jpg", context.cacheDir)
        source.writeBytes(sourceBytes)

        val stored = FileUtils(context).copyFileToInternalStorageWithFingerprint(
            Uri.fromFile(source),
            "image"
        )

        assertNotNull(stored)
        val copiedFile = File(requireNotNull(stored).uri.path!!)
        assertArrayEquals(sourceBytes, copiedFile.readBytes())
        assertEquals(
            ContentFingerprint.from(ByteArrayInputStream(sourceBytes)),
            stored.fingerprint
        )
        source.delete()
        copiedFile.delete()
    }
}
