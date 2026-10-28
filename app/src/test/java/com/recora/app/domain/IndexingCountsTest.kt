package com.recora.app.domain

import com.recora.app.data.local.entity.MemoryEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IndexingCountsTest {

    private fun memory(id: Int, status: String) = MemoryEntity(
        id = id,
        userText = null,
        imageUri = null,
        audioFilePath = null,
        aiTitle = null,
        aiSummary = null,
        aiTags = null,
        aiImageAnalysis = null,
        aiAudioTranscription = null,
        aiActions = null,
        creationTimestamp = 0L,
        status = status
    )

    @Test
    fun countsEveryStatusSeparately() {
        val counts = IndexingCounts.from(
            listOf(
                memory(1, "PENDING"),
                memory(2, "PENDING"),
                memory(3, "PROCESSING"),
                memory(4, "COMPLETED"),
                memory(5, "COMPLETED"),
                memory(6, "COMPLETED"),
                memory(7, "FAILED")
            )
        )

        assertEquals(2, counts.queued)
        assertEquals(1, counts.processing)
        assertEquals(3, counts.indexed)
        assertEquals(1, counts.failed)
        assertEquals(4, counts.outstanding)
        assertTrue(counts.hasFailed)
    }

    @Test
    fun emptyLibraryHasNoWork() {
        val counts = IndexingCounts.from(emptyList())

        assertEquals(0, counts.outstanding)
        assertFalse(counts.hasFailed)
    }
}
