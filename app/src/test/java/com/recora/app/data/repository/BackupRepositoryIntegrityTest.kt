package com.recora.app.data.repository

import android.app.Application
import android.net.Uri
import kotlinx.coroutines.flow.first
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

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class BackupRepositoryIntegrityTest {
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
        val file = File.createTempFile("integrity-test", ".zip", context.cacheDir)
        file.writeBytes(bytes)
        return file
    }

    private fun repo(context: android.content.Context) = BackupRepository(
        context,
        TestDaoHolder.memoryDao(context),
        TestDaoHolder.taskDao(context),
        TestDaoHolder.collectionDao(context),
        com.google.gson.Gson()
    )

    private val memoriesPayload =
        """[{"id":1,"userText":"integrity check","status":"COMPLETED","type":"MEMORY","isHidden":false,"creationTimestamp":1704067200000}]"""

    @Test
    fun importFailsWhenChecksumDoesNotMatch() {
        val context = RuntimeEnvironment.getApplication()
        val manifest = """{"format":3,"exportedAt":"2024-01-01T00:00:00Z","appVersion":"0.3.0",
            "memoriesChecksum":"0000000000000000000000000000000000000000000000000000000000000000"}"""
        val zipFile = writeZipToFile(
            context,
            zipOf(
                listOf(
                    "manifest.json" to manifest.toByteArray(),
                    "memories.json" to memoriesPayload.toByteArray(),
                    "tasks.json" to "[]".toByteArray(),
                    "collections.json" to "[]".toByteArray(),
                    "cross_refs.json" to "[]".toByteArray()
                )
            )
        )
        try {
            val result = kotlinx.coroutines.runBlocking {
                repo(context).importBackup(Uri.fromFile(zipFile)).first()
            }
            assertTrue(
                "Tampered backup must fail integrity: ${result.exceptionOrNull()?.message}",
                result.isFailure
            )
        } finally {
            zipFile.delete()
        }
    }

    @Test
    fun importSucceedsWhenChecksumMatches() {
        val context = RuntimeEnvironment.getApplication()
        val checksum = java.security.MessageDigest.getInstance("SHA-256")
            .digest(memoriesPayload.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        val manifest = """{"format":3,"exportedAt":"2024-01-01T00:00:00Z","appVersion":"0.3.0",
            "memoriesChecksum":"$checksum"}"""
        val zipFile = writeZipToFile(
            context,
            zipOf(
                listOf(
                    "manifest.json" to manifest.toByteArray(),
                    "memories.json" to memoriesPayload.toByteArray(),
                    "tasks.json" to "[]".toByteArray(),
                    "collections.json" to "[]".toByteArray(),
                    "cross_refs.json" to "[]".toByteArray()
                )
            )
        )
        try {
            val result = kotlinx.coroutines.runBlocking {
                repo(context).importBackup(Uri.fromFile(zipFile)).first()
            }
            assertTrue(
                "Valid backup should import: ${result.exceptionOrNull()?.message}",
                result.isSuccess
            )
        } finally {
            zipFile.delete()
        }
    }
}

/** Lazily resolves Robolectric Room DAOs backed by an in-memory database. */
private object TestDaoHolder {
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
