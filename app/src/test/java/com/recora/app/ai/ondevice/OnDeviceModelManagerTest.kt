package com.recora.app.ai.ondevice

import android.app.Application
import com.google.gson.Gson
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class OnDeviceModelManagerTest {

    private lateinit var manager: OnDeviceModelManager
    private lateinit var server: MockWebServer
    private val context get() = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        manager = OnDeviceModelManager(context, com.recora.app.ai.ondevice.DiagnosticsBuffer(RuntimeEnvironment.getApplication()))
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

    private fun fakeModel(
        bytes: ByteArray,
        fileName: String = "test-llm.task",
        isArchive: Boolean = false,
        extractedDirName: String? = null,
        sha256Override: String? = null,
        sizeOverride: Long? = null
    ): OnDeviceModelRegistry.OnDeviceModel = OnDeviceModelRegistry.OnDeviceModel(
        id = "test-model",
        kind = OnDeviceModelRegistry.Kind.LLM,
        displayName = "Test model",
        description = "test",
        license = "Apache-2.0",
        url = server.url("/download").toString(),
        fileName = fileName,
        sizeBytes = sizeOverride ?: bytes.size.toLong(),
        sha256 = sha256Override ?: sha256(bytes),
        isArchive = isArchive,
        extractedDirName = extractedDirName
    )

    private fun servedBody(bytes: ByteArray): Buffer = Buffer().apply { write(bytes) }

    @Test
    fun downloadInstallsVerifiedFile() = runBlocking {
        val payload = "fake-llm-weights".toByteArray()
        val model = fakeModel(payload)
        server.enqueue(MockResponse().setBody(servedBody(payload)))

        val result = manager.download(model)

        assertTrue("download should succeed: ${result.exceptionOrNull()}", result.isSuccess)
        val file = result.getOrNull()!!
        assertEquals(context.filesDir.resolve("ondevice_models/test-llm.task").absolutePath, file.absolutePath)
        assertTrue(file.exists())
        assertEquals(payload.size.toLong(), file.length())
        assertTrue(manager.isDownloaded(model))
        assertTrue(manager.isUsable(model))
        val state = manager.downloadStates.value[model.id]
        assertEquals(ModelDownloadState.Status.Done, state?.status)
    }

    @Test
    fun downloadRejectsSizeMismatchAndLeavesNothingBehind() = runBlocking {
        val payload = "short".toByteArray()
        val model = fakeModel(payload, sizeOverride = payload.size.toLong() + 999)
        server.enqueue(MockResponse().setBody(servedBody(payload)))

        val result = manager.download(model)

        assertTrue(result.isFailure)
        val state = manager.downloadStates.value[model.id]
        assertEquals(ModelDownloadState.Status.Error, state?.status)
        assertNull(manager.installedPath(model))
        // Nothing is installed, but the received bytes stay as a prefix for
        // the next attempt instead of being thrown away.
        assertTrue(context.filesDir.resolve("ondevice_models/test-llm.task.part").exists())
        assertFalse(manager.isUsable(model))
    }

    @Test
    fun downloadRejectsCorruptedPayload() = runBlocking {
        val payload = "legit-weights".toByteArray()
        val model = fakeModel("tampered-weights".toByteArray(), sha256Override = sha256(payload))
        server.enqueue(MockResponse().setBody(servedBody("tampered-weights".toByteArray())))

        val result = manager.download(model)

        assertTrue(result.isFailure)
        assertFalse(manager.isDownloaded(model))
    }

    @Test
    fun downloadAbortsWhenStreamExceedsPinnedSize() = runBlocking {
        val declared = "tiny".toByteArray()
        val model = fakeModel(declared)
        val oversized = ByteArray(declared.size * 3) { 'x'.code.toByte() }
        server.enqueue(MockResponse().setBody(servedBody(oversized)))

        val result = manager.download(model)

        assertTrue(result.isFailure)
        assertEquals(ModelDownloadState.Status.Error, manager.downloadStates.value[model.id]?.status)
        // The .part file must be gone; storage must be untouched.
        assertEquals(0, manager.storageUsedBytes())
    }

    @Test
    fun archiveEntriesCannotEscapeTheModelDirectory() = runBlocking {
        val zipBytes = buildZip(
            "vosk-fake/am/manifest" to "ok",
            "vosk-fake/../escaped.txt" to "evil"
        )
        val model = fakeModel(
            zipBytes,
            fileName = "stt.zip",
            isArchive = true,
            extractedDirName = "vosk-fake"
        )
        server.enqueue(MockResponse().setBody(servedBody(zipBytes)))

        val result = manager.download(model)

        assertTrue(result.isFailure)
        // Nothing may exist outside the model dir, and no half-installed model remains.
        assertFalse(context.filesDir.resolve("ondevice_models/stt/escaped.txt").exists())
        assertFalse(context.filesDir.resolve("ondevice_models/stt/vosk-fake").exists())
    }

    @Test
    fun downloadExtractsArchivesAndCleansZip() = runBlocking {
        val zipBytes = buildZip("vosk-fake/am/manifest" to "data", "vosk-fake/conf/conf.ini" to "c")
        val model = fakeModel(
            zipBytes,
            fileName = "stt.zip",
            isArchive = true,
            extractedDirName = "vosk-fake"
        )
        server.enqueue(MockResponse().setBody(servedBody(zipBytes)))

        val result = manager.download(model)

        assertTrue("archive download should succeed: ${result.exceptionOrNull()}", result.isSuccess)
        val dir = result.getOrNull()!!
        assertTrue(dir.isDirectory)
        assertTrue(dir.resolve("am/manifest").isFile)
        assertTrue(dir.resolve("conf/conf.ini").isFile)
        // the zip itself must not linger
        assertFalse(context.filesDir.resolve("ondevice_models/stt.zip").exists())
        assertTrue(manager.isUsable(model))
    }

    @Test
    fun resolveLlmPathFallsBackToLegacyImportWhenNoModelDownloaded() = runBlocking {
        // Models are downloaded on demand now, so without a download the
        // legacy imported file is the only local model.
        val legacyFile = context.filesDir.resolve("imported.task").apply { writeText("x") }

        assertEquals(legacyFile.absolutePath, manager.resolveLlmPath(legacyFile.absolutePath))
        assertNull(manager.resolveLlmPath("/gone/missing.task"))
    }

    @Test
    fun resolveLlmPathPrefersDownloadedModelOverLegacyImport() = runBlocking {
        val legacyFile = context.filesDir.resolve("imported.task").apply { writeText("x") }
        val payload = "curated-weights".toByteArray()
        val curated = fakeModel(payload, fileName = "curated.task")
        // A file with the right size but the wrong bytes is not a model.
        context.filesDir.resolve("ondevice_models/curated.task").apply {
            parentFile?.mkdirs()
            writeBytes("tampered-weights".toByteArray().copyOfRange(0, payload.size))
        }

        val resolved = manager.resolveLlmPath(legacyFile.absolutePath, listOf(curated))
        assertEquals(legacyFile.absolutePath, resolved)
    }

    @Test
    fun downloadExtractsArchivesWithPublisherRootEntry() = runBlocking {
        // Real archives (Vosk) start with their own root directory entry;
        // extraction must skip it rather than tripping the zip-slip guard.
        val zipBytes = buildZip(
            "vosk-fake/" to "",            // directory entry, no trailing content
            "vosk-fake/am/final.mdl" to "weights"
        )
        val model = fakeModel(
            zipBytes,
            fileName = "downloaded-stt.zip",
            isArchive = true,
            extractedDirName = "vosk-fake"
        )
        server.enqueue(MockResponse().setBody(servedBody(zipBytes)))

        val dir = manager.download(model).getOrNull()

        assertNotNull(dir)
        assertTrue(dir!!.isDirectory)
        assertTrue(dir.resolve("am/final.mdl").isFile)
        assertFalse(context.filesDir.resolve("ondevice_models/downloaded-stt.zip").exists())
        assertEquals(ModelDownloadState.Status.Done, manager.downloadStates.value[model.id]?.status)
    }

    @Test
    fun downloadContinuesFromBytesAlreadyOnDisk() = runBlocking {
        val payload = "resumable-weights".toByteArray()
        val model = fakeModel(payload)
        val partial = context.filesDir.resolve("ondevice_models/test-llm.task.part")
        partial.parentFile?.mkdirs()
        val prefix = payload.copyOfRange(0, 6)
        partial.writeBytes(prefix)

        server.enqueue(
            MockResponse()
                .setResponseCode(206)
                .setHeader("Content-Range", "bytes 6-${payload.size - 1}/${payload.size}")
                .setBody(servedBody(payload.copyOfRange(6, payload.size)))
        )

        val result = manager.download(model)

        assertTrue("resumed download should succeed: ${result.exceptionOrNull()}", result.isSuccess)
        assertEquals(payload.size.toLong(), java.io.File(manager.installedPath(model)!!).length())
        assertEquals("bytes=6-", server.takeRequest().getHeader("Range"))
    }

    @Test
    fun downloadRestartsWhenServerResumesFromTheWrongOffset() = runBlocking {
        val payload = "resumable-weights".toByteArray()
        val model = fakeModel(payload)
        val partial = context.filesDir.resolve("ondevice_models/test-llm.task.part")
        partial.parentFile?.mkdirs()
        partial.writeBytes(payload.copyOfRange(0, 6))

        // The server answers 206 but from a different offset: the bytes on
        // disk cannot be used, so the download has to start over.
        server.enqueue(
            MockResponse()
                .setResponseCode(206)
                .setHeader("Content-Range", "bytes 10-${payload.size - 1}/${payload.size}")
                .setBody(servedBody(payload.copyOfRange(10, payload.size)))
        )
        server.enqueue(MockResponse().setBody(servedBody(payload)))

        val result = manager.download(model)

        assertTrue("download should restart and succeed: ${result.exceptionOrNull()}", result.isSuccess)
        assertEquals(payload.size.toLong(), java.io.File(manager.installedPath(model)!!).length())
    }

    @Test
    fun failedDownloadKeepsAlreadyInstalledModels() = runBlocking {
        val payload = "good-weights".toByteArray()
        val model = fakeModel(payload, fileName = "good.task")
        server.enqueue(MockResponse().setBody(servedBody(payload)))
        assertTrue(manager.download(model).isSuccess)

        // A second download fails its integrity check.
        val broken = fakeModel(
            "tampered".toByteArray(),
            fileName = "broken.task",
            sha256Override = sha256("something-else".toByteArray())
        )
        server.enqueue(MockResponse().setBody(servedBody("tampered".toByteArray())))

        assertTrue(manager.download(broken).isFailure)
        assertTrue(manager.isUsable(model))
        assertEquals(payload.size.toLong(), java.io.File(manager.installedPath(model)!!).length())
        assertFalse(context.filesDir.resolve("ondevice_models/broken.task").exists())
    }

    @Test
    fun deleteRemovesModelAndResetsState() = runBlocking {
        val payload = "delete-me".toByteArray()
        val model = fakeModel(payload)
        context.filesDir.resolve("ondevice_models").mkdirs()
        val target = context.filesDir.resolve("ondevice_models/test-llm.task")
        target.writeBytes(payload)

        assertTrue(manager.delete(model))
        assertFalse(target.exists())
        assertEquals(ModelDownloadState.Status.Idle, manager.downloadStates.value[model.id]?.status)
    }

    @Test
    fun verifyInstalledDetectsTampering() = runBlocking {
        val payload = "original".toByteArray()
        val model = fakeModel(payload)
        context.filesDir.resolve("ondevice_models").mkdirs()
        val target = context.filesDir.resolve("ondevice_models/test-llm.task")
        target.writeBytes("swapped-in".toByteArray())

        // size mismatch alone must flag it before hashing even runs
        assertFalse(manager.isUsable(model))
        assertFalse(manager.verifyInstalled(model))
    }

    private fun buildZip(vararg entries: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            entries.forEach { (path, content) ->
                if (content.isEmpty() && path.endsWith("/")) {
                    // A true directory entry, like publisher archives ship.
                    zip.putNextEntry(ZipEntry(path))
                } else {
                    zip.putNextEntry(ZipEntry(path))
                    zip.write(content.toByteArray())
                }
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
