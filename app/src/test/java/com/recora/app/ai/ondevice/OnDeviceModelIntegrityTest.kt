package com.recora.app.ai.ondevice

import android.app.Application
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Integrity rules for installed on-device models: a file on disk is only a
 * usable model when it matches the catalogue entry that describes it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class OnDeviceModelIntegrityTest {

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

    private fun model(
        bytes: ByteArray,
        id: String = "test-model",
        fileName: String = "test-llm.task",
        isArchive: Boolean = false,
        extractedDirName: String? = null,
        sha256Override: String? = null,
        sizeOverride: Long? = null
    ): OnDeviceModelRegistry.OnDeviceModel = OnDeviceModelRegistry.OnDeviceModel(
        id = id,
        kind = if (isArchive) OnDeviceModelRegistry.Kind.STT else OnDeviceModelRegistry.Kind.LLM,
        displayName = "Test model",
        description = "test",
        license = "Apache-2.0",
        url = server.url("/$fileName").toString(),
        fileName = fileName,
        sizeBytes = sizeOverride ?: bytes.size.toLong(),
        sha256 = sha256Override ?: sha256(bytes),
        isArchive = isArchive,
        extractedDirName = extractedDirName
    )

    private fun serve(bytes: ByteArray) {
        server.enqueue(MockResponse().setBody(Buffer().apply { write(bytes) }))
    }

    private fun installedFile(fileName: String): File =
        context.filesDir.resolve("ondevice_models/$fileName")

    @Test
    fun validInstalledModelIsReusedWithoutASecondDownload() = runBlocking {
        val payload = "verified-weights".toByteArray()
        val m = model(payload)
        serve(payload)

        assertTrue(manager.download(m).isSuccess)
        val requestsAfterInstall = server.requestCount

        val second = manager.download(m)

        assertTrue(second.isSuccess)
        assertEquals(requestsAfterInstall, server.requestCount)
        assertEquals(payload.size.toLong(), java.io.File(manager.installedPath(m)!!).length())
    }

    @Test
    fun existingFileWithWrongSizeIsNotTreatedAsInstalled() = runBlocking {
        val payload = "verified-weights".toByteArray()
        val m = model(payload)
        installedFile(m.fileName).apply {
            parentFile?.mkdirs()
            writeBytes(payload.copyOfRange(0, payload.size - 2))
        }

        assertFalse(manager.verifyInstalled(m))
        assertFalse(manager.isUsable(m))
        assertEquals(
            OnDeviceModelManager.InstallState.Corrupt,
            manager.installState(m)
        )
    }

    @Test
    fun existingFileWithWrongDigestIsNotTreatedAsInstalled() = runBlocking {
        val payload = "verified-weights".toByteArray()
        val m = model(payload)
        // Same length, different bytes: only the digest can tell them apart.
        installedFile(m.fileName).apply {
            parentFile?.mkdirs()
            writeBytes("tampered-weights".toByteArray().copyOfRange(0, payload.size))
        }

        assertFalse(manager.verifyInstalled(m))
        assertEquals(
            OnDeviceModelManager.InstallState.Corrupt,
            manager.installState(m)
        )
    }

    @Test
    fun missingModelIsReportedAsNotInstalled() = runBlocking {
        val m = model("weights".toByteArray())

        assertNull(manager.installedPath(m))
        assertFalse(manager.verifyInstalled(m))
        assertEquals(
            OnDeviceModelManager.InstallState.NotInstalled,
            manager.installState(m)
        )
    }

    @Test
    fun tamperedExtractedArchiveIsRejected() = runBlocking {
        val zip = buildZip("vosk-fake/am/final.mdl" to "weights")
        val m = model(
            zip,
            id = "vosk-fake",
            fileName = "stt.zip",
            isArchive = true,
            extractedDirName = "vosk-fake"
        )
        serve(zip)
        assertTrue(manager.download(m).isSuccess)
        assertTrue(manager.isUsable(m))

        // Someone swaps a file inside the unpacked model.
        val installed = File(manager.installedPath(m)!!)
        installed.resolve("am/final.mdl").writeText("tampered")

        assertFalse(manager.isUsable(m))
        assertEquals(
            OnDeviceModelManager.InstallState.Corrupt,
            manager.installState(m)
        )
    }

    @Test
    fun failedReplacementKeepsThePreviousModelOnDisk() = runBlocking {
        val good = "good-weights".toByteArray()
        val m = model(good, fileName = "model.task")
        serve(good)
        assertTrue(manager.download(m).isSuccess)

        // The catalogue entry changes (new revision) and the replacement
        // download fails its integrity check.
        val revised = model(
            "new-weights".toByteArray(),
            fileName = "model.task",
            sha256Override = sha256("expected-weights".toByteArray())
        )
        serve("tampered-weights".toByteArray())

        assertTrue(manager.download(revised).isFailure)
        // The previous file is still there; a failed download never leaves the
        // user without a model.
        assertEquals(good.size.toLong(), installedFile("model.task").length())
        assertTrue(manager.isUsable(m))
    }

    @Test
    fun unchangedModelStaysValidForANewManagerInstance() = runBlocking {
        val payload = "stable-weights".toByteArray()
        val m = model(payload)
        serve(payload)
        assertTrue(manager.download(m).isSuccess)
        val requestsAfterInstall = server.requestCount

        // A fresh manager stands in for a restarted app process: readiness
        // must not depend on anything held in memory.
        val restarted = OnDeviceModelManager(context, DiagnosticsBuffer(context))

        assertEquals(OnDeviceModelManager.InstallState.Verified, restarted.installState(m))
        assertTrue(restarted.download(m).isSuccess)
        assertEquals(requestsAfterInstall, server.requestCount)
    }

    @Test
    fun catalogueRevisionChangeForcesARedownload() = runBlocking {
        val payload = "old-weights".toByteArray()
        val m = model(payload)
        serve(payload)
        assertTrue(manager.download(m).isSuccess)

        val revised = model(
            "new-weights".toByteArray(),
            fileName = m.fileName,
            sha256Override = sha256("new-weights".toByteArray())
        )
        serve("new-weights".toByteArray())

        assertEquals(OnDeviceModelManager.InstallState.Corrupt, manager.installState(revised))
        assertTrue(manager.download(revised).isSuccess)
        assertEquals(OnDeviceModelManager.InstallState.Verified, manager.installState(revised))
    }

    @Test
    fun missingOptionalModelKeepsCoreRetrievalWorking() = runBlocking {
        val legacy = context.filesDir.resolve("imported.task").apply { writeText("legacy") }
        val broken = model("broken-weights".toByteArray(), fileName = "broken.task")
        installedFile("broken.task").apply {
            parentFile?.mkdirs()
            writeBytes("other-content!".toByteArray())
        }

        // A broken curated model must not block the legacy local model.
        assertEquals(legacy.absolutePath, manager.resolveLlmPath(legacy.absolutePath, listOf(broken)))
        // Without any usable curated model there is simply no LLM path.
        assertNull(manager.resolveLlmPath(null, listOf(broken)))
        // A missing optional speech model does not break the LLM path.
        assertTrue(manager.resolveSttPaths().isEmpty())
    }

    @Test
    fun concurrentDownloadsLeaveOneValidModel() = runBlocking {
        val payload = "concurrent-weights".toByteArray()
        val m = model(payload)
        serve(payload)
        serve(payload)

        val results = coroutineScope {
            (1..2).map { async { manager.download(m) } }.awaitAll()
        }

        assertTrue(results.all { it.isSuccess })
        assertTrue(manager.isUsable(m))
        assertEquals(payload.size.toLong(), installedFile(m.fileName).length())
        // The second download reuses the verified file instead of fetching it.
        assertEquals(1, server.requestCount)
    }

    @Test
    fun verifiedModelIsPreferredOverALegacyImport() = runBlocking {
        val payload = "curated-weights".toByteArray()
        val m = model(payload)
        serve(payload)
        assertTrue(manager.download(m).isSuccess)
        val legacy = context.filesDir.resolve("imported.task").apply { writeText("legacy") }

        val resolved = manager.resolveLlmPath(legacy.absolutePath, listOf(m))

        assertNotNull(resolved)
        assertTrue(resolved!!.endsWith(m.fileName))
    }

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
}
