package com.recora.app.importer

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A separate import creates one memory per image, keeps going when a single
 * image fails and never creates the same memory twice.
 */
class SeparateImportBatchTest {

    @Test
    fun everyImageBecomesItsOwnMemoryInSelectionOrder() = runBlocking {
        val saved = mutableListOf<String>()

        val outcome = SeparateImportBatch.run(
            uris = listOf("a", "b", "c"),
            saveOne = { uri ->
                saved += uri
                Result.success(saved.size.toLong())
            }
        )

        assertEquals(listOf("a", "b", "c"), saved)
        assertEquals(3, outcome.importedCount)
        assertEquals(0, outcome.failedCount)
        assertEquals(0, outcome.skippedCount)
    }

    @Test
    fun oneFailingImageDoesNotAbortTheBatch() = runBlocking {
        val saved = mutableListOf<String>()

        val outcome = SeparateImportBatch.run(
            uris = listOf("a", "bad", "c"),
            saveOne = { uri ->
                if (uri == "bad") Result.failure(IllegalStateException("unreadable"))
                else {
                    saved += uri
                    Result.success(saved.size.toLong())
                }
            }
        )

        assertEquals(listOf("a", "c"), saved)
        assertEquals(listOf("a", "c"), outcome.imported)
        assertEquals(listOf("bad"), outcome.failed)
    }

    @Test
    fun retryingFailedImagesDoesNotDuplicateSuccessfulOnes() = runBlocking {
        val imported = mutableSetOf<String>()
        val failFirst = mutableSetOf("bad")

        suspend fun save(uri: String): Result<Long> = if (uri in failFirst) {
            Result.failure(IllegalStateException("unreadable"))
        } else {
            imported += uri
            Result.success(imported.size.toLong())
        }

        val first = SeparateImportBatch.run(listOf("a", "bad", "c"), ::save)
        assertEquals(listOf("a", "c"), first.imported)
        assertEquals(listOf("bad"), first.failed)

        // The image becomes readable on the retry.
        failFirst.clear()
        val second = SeparateImportBatch.run(first.failed, ::save)

        assertEquals(listOf("bad"), second.imported)
        assertEquals(setOf("a", "c", "bad"), imported)
    }

    @Test
    fun alreadyImportedImagesAreSkipped() = runBlocking {
        val imported = mutableSetOf<String>()
        var saveCalls = 0

        val outcome = SeparateImportBatch.run(
            uris = listOf("a", "b"),
            saveOne = { uri ->
                saveCalls++
                imported += uri
                Result.success(imported.size.toLong())
            },
            isDuplicate = { uri -> uri in imported }
        )

        assertEquals(2, saveCalls)
        assertEquals(2, outcome.importedCount)
        assertTrue(outcome.skippedDuplicates.isEmpty())

        // Running the same batch again must not create new memories.
        val again = SeparateImportBatch.run(
            uris = listOf("a", "b"),
            saveOne = { uri ->
                saveCalls++
                imported += uri
                Result.success(imported.size.toLong())
            },
            isDuplicate = { uri -> uri in imported }
        )

        assertEquals(2, saveCalls)
        assertEquals(0, again.importedCount)
        assertEquals(2, again.skippedCount)
    }
}
