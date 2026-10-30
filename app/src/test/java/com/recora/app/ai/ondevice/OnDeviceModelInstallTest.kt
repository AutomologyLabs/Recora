package com.recora.app.ai.ondevice

import android.app.Application
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * The installation of an archive model is transactional: the model is
 * unpacked, marked and verified in a staging directory and only then promoted.
 * A failure never leaves the user without a working model, and a failure is
 * never reported as a success.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class OnDeviceModelInstallTest {

    private lateinit var manager: OnDeviceModelManager
    private lateinit var server: MockWebServer
    private val context get() = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        manager = OnDeviceModelManager(context, DiagnosticsBuffer(context))
        server = MockWebServer()
        server.start()
        context.filesDir.resolve("ondevice_models").deleteRecursively()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun archiveModel(
        zip: ByteArray,
        id: String = "vosk-test",
        root: String = "vosk-test"
    ): OnDeviceModelRegistry.OnDeviceModel = OnDeviceModelRegistry.OnDeviceModel(
        id = id,
        kind = OnDeviceModelRegistry.Kind.STT,
        displayName = "Test model",
        description = "test",
        license = "Apache-2.0",
        url = server.url("/$root.zip").toString(),
        fileName = "$root.zip",
        sizeBytes = zip.size.toLong(),
        sha256 = sha256(zip),
        isArchive = true,
        extractedDirName = root
    )

    private fun serve(bytes: ByteArray) {
        server.enqueue(MockResponse().setBody(Buffer().apply { write(bytes) }))
    }

    private fun modelDir(root: String): File =
        context.filesDir.resolve("ondevice_models/stt/$root")

    private fun buildZip(vararg entries: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            entries.forEach { (path, content) ->
                zip.putNextEntry(ZipEntry(path))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    @Test
    fun archiveInstallPromotesAVerifiedModelWithItsMarker() = runBlocking {
        val zip = buildZip("vosk-test/am/final.mdl" to "weights", "vosk-test/conf/model.conf" to "conf")
        val model = archiveModel(zip)
        serve(zip)

        assertTrue(manager.download(model).isSuccess)

        val installed = modelDir("vosk-test")
        assertTrue(installed.isDirectory)
        assertTrue("the marker travels with the model", installed.resolve(".recora-install.json").isFile)
        assertEquals(OnDeviceModelManager.InstallState.Verified, manager.installState(model))
    }

    @Test
    fun markerWriteFailureFailsTheInstallation() = runBlocking {
        val zip = buildZip("vosk-test/am/final.mdl" to "weights")
        val model = archiveModel(zip)
        serve(zip)
        manager.fileOps = object : OnDeviceModelManager.ModelFileOps {
            override fun writeText(file: File, text: String) {
                throw IOException("no space left on device")
            }

            override fun rename(source: File, target: File) = source.renameTo(target)
            override fun delete(file: File) = file.delete()
            override fun deleteRecursively(file: File) = file.deleteRecursively()
        }

        val result = manager.download(model)

        assertTrue("a marker that cannot be written is an installation failure", result.isFailure)
        assertFalse("no half-installed model is left behind", modelDir("vosk-test").exists())
    }

    @Test
    fun failedPromotionKeepsThePreviousModel() = runBlocking {
        val first = buildZip("vosk-test/am/final.mdl" to "first")
        val model = archiveModel(first)
        serve(first)
        assertTrue(manager.download(model).isSuccess)
        val installedFile = modelDir("vosk-test").resolve("am/final.mdl")
        assertEquals("first", installedFile.readText())

        // A new revision whose promotion fails must not touch the old model.
        val second = buildZip("vosk-test/am/final.mdl" to "second")
        val revised = archiveModel(second)
        serve(second)
        val realRename = manager.fileOps
        manager.fileOps = object : OnDeviceModelManager.ModelFileOps {
            override fun writeText(file: File, text: String) = realRename.writeText(file, text)
            // The promotion of the staged directory fails; the restore of the
            // previous model still works.
            override fun rename(source: File, target: File): Boolean =
                if (source.name.endsWith(".new")) false else realRename.rename(source, target)

            override fun delete(file: File) = realRename.delete(file)
            override fun deleteRecursively(file: File) = realRename.deleteRecursively(file)
        }

        val result = manager.download(revised)

        assertTrue(result.isFailure)
        assertEquals("the previous model is still the installed one", "first", installedFile.readText())
        assertEquals(OnDeviceModelManager.InstallState.Verified, manager.installState(model))
    }

    @Test
    fun aCorruptedPromotionPutsThePreviousModelBack() = runBlocking {
        val first = buildZip("vosk-test/am/final.mdl" to "first")
        val model = archiveModel(first)
        serve(first)
        assertTrue(manager.download(model).isSuccess)
        val installedFile = modelDir("vosk-test").resolve("am/final.mdl")

        // The promotion succeeds but the tree that lands is not the verified
        // one: the previous model has to come back.
        val second = buildZip("vosk-test/am/final.mdl" to "second")
        val revised = archiveModel(second)
        serve(second)
        val realOps = manager.fileOps
        manager.fileOps = object : OnDeviceModelManager.ModelFileOps {
            override fun writeText(file: File, text: String) = realOps.writeText(file, text)

            override fun rename(source: File, target: File): Boolean {
                val renamed = realOps.rename(source, target)
                if (renamed && source.name.endsWith(".new")) {
                    // Something damaged the tree on the way in.
                    target.resolve("am/final.mdl").writeText("tampered")
                }
                return renamed
            }

            override fun delete(file: File) = realOps.delete(file)
            override fun deleteRecursively(file: File) = realOps.deleteRecursively(file)
        }

        val result = manager.download(revised)

        assertTrue(result.isFailure)
        assertEquals("the previous model is back", "first", installedFile.readText())
        assertEquals(OnDeviceModelManager.InstallState.Verified, manager.installState(model))
    }

    @Test
    fun anInterruptedPromotionIsRecoveredFromTheBackup() = runBlocking {
        val zip = buildZip("vosk-test/am/final.mdl" to "weights")
        val model = archiveModel(zip)
        serve(zip)
        assertTrue(manager.download(model).isSuccess)

        // Simulate a process death between the two promotion renames: the
        // previous model sits in the backup directory and the new one is
        // broken.
        val installed = modelDir("vosk-test")
        val backup = context.filesDir.resolve("ondevice_models/stt/vosk-test.previous")
        installed.renameTo(backup)
        installed.mkdirs()
        installed.resolve("am").mkdirs()
        installed.resolve("am/final.mdl").writeText("half-written")

        assertEquals(
            OnDeviceModelManager.InstallState.Verified,
            manager.installState(model)
        )
        assertEquals("weights", installed.resolve("am/final.mdl").readText())
        assertFalse(backup.exists())
    }

    @Test
    fun aMissingMarkerMakesTheModelUnusable() = runBlocking {
        val zip = buildZip("vosk-test/am/final.mdl" to "weights")
        val model = archiveModel(zip)
        serve(zip)
        assertTrue(manager.download(model).isSuccess)

        modelDir("vosk-test").resolve(".recora-install.json").delete()

        assertEquals(OnDeviceModelManager.InstallState.Corrupt, manager.installState(model))
        assertFalse(manager.isUsable(model))
    }

    @Test
    fun anArchiveWithoutModelFilesIsRejected() = runBlocking {
        val zip = buildZip("vosk-test/" to "")
        val model = archiveModel(zip)
        serve(zip)

        val result = manager.download(model)

        assertTrue(result.isFailure)
        assertFalse(modelDir("vosk-test").exists())
    }

    @Test
    fun anArchiveThatEscapesTheModelDirectoryIsRejected() = runBlocking {
        val zip = buildZip("../escaped.txt" to "nope")
        val model = archiveModel(zip)
        serve(zip)

        val result = manager.download(model)

        assertTrue(result.isFailure)
        assertFalse(context.filesDir.resolve("ondevice_models/stt/escaped.txt").exists())
        assertFalse(modelDir("vosk-test").exists())
    }

    @Test
    fun aValidModelIsReusedWithoutASecondDownload() = runBlocking {
        val zip = buildZip("vosk-test/am/final.mdl" to "weights")
        val model = archiveModel(zip)
        serve(zip)
        assertTrue(manager.download(model).isSuccess)
        val requests = server.requestCount

        assertTrue(manager.download(model).isSuccess)

        assertEquals("a verified model is reused", requests, server.requestCount)
    }
}
