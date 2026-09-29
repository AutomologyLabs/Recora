package com.recora.app.data.repository

import android.app.Application
import android.net.Uri
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Security regression tests for the backup importer.
 *
 * The importer consumes archives from arbitrary sources (other apps, downloads),
 * so it must neutralize zip-slip path traversal, cap extraction, and skip
 * unexpected entry names instead of writing them into the app's private dir.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class BackupRepositoryImportSecurityTest {

    private fun zipOf(entries: List<Pair<String, ByteArray>>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return bos.toByteArray()
    }

    private fun writeZipToFile(context: android.content.Context, bytes: ByteArray): File {
        val file = File.createTempFile("import-test", ".zip", context.cacheDir)
        file.writeBytes(bytes)
        return file
    }

    @Test
    fun importNeutralizesZipSlipTraversalEntries() {
        val context = RuntimeEnvironment.getApplication()
        val repo = BackupRepository(context, TestDaos.memoryDao(context), TestDaos.taskDao(context), TestDaos.collectionDao(context), com.google.gson.Gson())

        val payload = """[{"id":1,"userText":"hello"}]"""
        val evilZip = zipOf(
            listOf(
                "memories.json" to payload.toByteArray(),
                "assets/images/../../evil_traversal.txt" to "pwned".toByteArray(),
                "assets/audio/../../../escaped.bin" to "pwned".toByteArray(),
                "../direct_escape.txt" to "pwned".toByteArray()
            )
        )
        val zipFile = writeZipToFile(context, evilZip)
        try {
            val result = kotlinx.coroutines.runBlocking {
                repo.importBackup(Uri.fromFile(zipFile)).first()
            }
            // Import may fail overall (invalid entity JSON), but no file may escape filesDir
            val appDir = context.filesDir.parentFile
            val escaped = appDir?.listFiles()?.any {
                it.name == "evil_traversal.txt" || it.name == "escaped.bin" || it.name == "direct_escape.txt"
            } == true
            assertTrue("No file may escape filesDir", !escaped)
        } finally {
            zipFile.delete()
        }
    }

    @Test
    fun importSkipsUnexpectedEntryNames() {
        val context = RuntimeEnvironment.getApplication()
        val repo = BackupRepository(context, TestDaos.memoryDao(context), TestDaos.taskDao(context), TestDaos.collectionDao(context), com.google.gson.Gson())

        val payload = """[{"id":1,"userText":"hello"}]"""
        val zipFile = writeZipToFile(
            context,
            zipOf(
                listOf(
                    "memories.json" to payload.toByteArray(),
                    "assets/images/settings_dump.xml" to "pwned".toByteArray(),
                    "unexpected/random.txt" to "pwned".toByteArray()
                )
            )
        )
        try {
            kotlinx.coroutines.runBlocking {
                repo.importBackup(Uri.fromFile(zipFile)).first()
            }
            // Entry names outside the flat safe charset must not land in filesDir
            val dropped = File(context.filesDir, "settings_dump.xml")
            assertFalse("Unexpected entry names must not be written", dropped.exists())
        } finally {
            zipFile.delete()
        }
    }

    @Test
    fun importAcceptsLegitimateAssetEntries() {
        val context = RuntimeEnvironment.getApplication()
        val memoryDao = TestDaos.memoryDao(context)
        val repo = BackupRepository(context, memoryDao, TestDaos.taskDao(context), TestDaos.collectionDao(context), com.google.gson.Gson())

        val payload = """[{"id":1,"userText":"hello","imageUri":null,"audioFilePath":null,"aiTitle":"t","aiSummary":"s","aiTags":null,"aiImageAnalysis":null,"aiAudioTranscription":null,"aiActions":null,"creationTimestamp":1704067200000,"status":"COMPLETED","imageUris":["assets/images/IMAGE_20240101_120000_abcd1234.jpg"]}]"""
        val imageBytes = ByteArray(1024) { (it % 251).toByte() }
        val zipFile = writeZipToFile(
            context,
            zipOf(
                listOf(
                    "manifest.json" to """{"format":2,"exportedAt":"2024-01-01T00:00:00Z","appVersion":"0.1.0"}""".toByteArray(),
                    "memories.json" to payload.toByteArray(),
                    "tasks.json" to "[]".toByteArray(),
                    "collections.json" to "[]".toByteArray(),
                    "cross_refs.json" to "[]".toByteArray(),
                    "assets/images/IMAGE_20240101_120000_abcd1234.jpg" to imageBytes
                )
            )
        )
        try {
            kotlinx.coroutines.runBlocking {
                val result = repo.importBackup(Uri.fromFile(zipFile)).first()
                assertTrue(
                    "Legitimate import should succeed: ${result.exceptionOrNull()?.message}",
                    result.isSuccess
                )
            }
            val importedMemory = kotlinx.coroutines.runBlocking { memoryDao.getMemoryById(1).first() }
            val imported = File(requireNotNull(importedMemory?.imageUris?.firstOrNull()))
            assertTrue("Asset should be extracted", imported.exists())
            assertTrue(imageBytes.contentEquals(imported.readBytes()))
        } finally {
            zipFile.delete()
        }
    }

    @Test
    fun importDoesNotOverwriteAssetsOrRestoreUntrustedUris() {
        val context = RuntimeEnvironment.getApplication()
        val memoryDao = TestDaos.memoryDao(context)
        val repo = BackupRepository(context, memoryDao, TestDaos.taskDao(context), TestDaos.collectionDao(context), com.google.gson.Gson())
        val imageName = "IMAGE_20240101_120000_abcd1234.jpg"
        val existing = File(File(context.filesDir, "images"), imageName).apply {
            parentFile?.mkdirs()
            writeBytes("existing user's image".toByteArray())
        }
        val existingBytes = existing.readBytes()
        val payload = """[{"id":7,"userText":"note","originalMediaUri":"content://media/external/images/media/7","imageUri":"/data/user/0/com.recora.app/shared_prefs/secure_settings.xml","imageUris":["assets/images/$imageName"],"bookmarkImageUrl":"https://169.254.169.254/latest/meta-data/"}]"""
        val zipFile = writeZipToFile(
            context,
            zipOf(
                listOf(
                    "memories.json" to payload.toByteArray(),
                    "assets/images/$imageName" to "attacker image bytes".toByteArray(),
                    "tasks.json" to "[]".toByteArray(),
                    "collections.json" to "[]".toByteArray(),
                    "cross_refs.json" to "[]".toByteArray()
                )
            )
        )
        try {
            kotlinx.coroutines.runBlocking {
                val result = repo.importBackup(Uri.fromFile(zipFile)).toList().last()
                assertTrue("Import should succeed", result.isSuccess)
            }
            assertTrue("Existing app media must not be overwritten", existingBytes.contentEquals(existing.readBytes()))
            val imported = kotlinx.coroutines.runBlocking { memoryDao.getMemoryById(1).first() }
            assertTrue(imported != null)
            assertTrue("Untrusted source URI must not be retained", imported!!.originalMediaUri == null)
            assertTrue("Arbitrary local path must not be retained", imported.imageUri == null)
            assertTrue("Remote preview URL must not be retained", imported.bookmarkImageUrl == null)
            assertTrue("Imported media must use a new collision-free path", imported.imageUris?.singleOrNull() != existing.absolutePath)
        } finally {
            zipFile.delete()
            existing.delete()
        }
    }
}

/** Lazily resolves Robolectric Room DAOs backed by an in-memory database. */
private object TestDaos {
    fun memoryDao(context: android.content.Context): com.recora.app.data.local.dao.MemoryDao {
        val db = androidx.room.Room.inMemoryDatabaseBuilder(
            context,
            com.recora.app.data.local.database.AppDatabase::class.java
        ).allowMainThreadQueries().build()
        return db.memoryDao()
    }

    fun taskDao(context: android.content.Context): com.recora.app.data.local.dao.TaskDao {
        val db = androidx.room.Room.inMemoryDatabaseBuilder(
            context,
            com.recora.app.data.local.database.AppDatabase::class.java
        ).allowMainThreadQueries().build()
        return db.taskDao()
    }

    fun collectionDao(context: android.content.Context): com.recora.app.data.local.dao.CollectionDao {
        val db = androidx.room.Room.inMemoryDatabaseBuilder(
            context,
            com.recora.app.data.local.database.AppDatabase::class.java
        ).allowMainThreadQueries().build()
        return db.collectionDao()
    }
}
