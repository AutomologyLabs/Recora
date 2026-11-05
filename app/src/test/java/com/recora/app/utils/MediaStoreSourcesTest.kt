package com.recora.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaStoreSourcesTest {

    @Test
    fun theReferencesAreGroupedByTheirCollection() {
        val groups = groupMediaStoreIds(
            listOf(
                1 to "content://media/external/images/media/10",
                2 to "content://media/external/images/media/11",
                3 to "content://media/external/audio/media/12"
            )
        )

        assertEquals(2, groups.size)
        assertEquals("content://media/external/images/media", groups[0].collectionUri)
        assertEquals(listOf(10L, 11L), groups[0].ids)
        assertEquals("content://media/external/audio/media", groups[1].collectionUri)
        assertEquals(listOf(12L), groups[1].ids)
    }

    @Test
    fun aLargeLibraryIsAskedForInBatches() {
        val ids = (1..2_000).map { it.toLong() }

        val chunks = chunkIds(ids)

        assertEquals(10, chunks.size)
        assertTrue(chunks.all { it.size <= MEDIA_STORE_BATCH_SIZE })
        assertEquals(ids, chunks.flatten())
    }

    @Test
    fun theMissingSourcesAreFound() {
        val references = listOf(
            1 to "content://media/external/images/media/10",
            2 to "content://media/external/images/media/11",
            3 to "content://media/external/images/media/12"
        )

        val missing = missingSourceMemoryIds(
            references,
            mapOf("content://media/external/images/media" to setOf(10L, 12L))
        )

        assertEquals(listOf(2), missing)
    }

    @Test
    fun anUnreadableCollectionNeverTrashesAMemory() {
        val references = listOf(
            1 to "content://media/external/images/media/10",
            2 to "content://media/external/images/media/11"
        )

        // The collection is missing from the map: it could not be read.
        assertTrue(missingSourceMemoryIds(references, emptyMap()).isEmpty())
    }

    @Test
    fun theSweepDoesNotRunAgainRightAfterItRan() {
        val throttle = SourceSweepThrottle(intervalMs = 60_000L)

        // The first sweep of a group of captures runs.
        assertTrue(throttle.shouldRun(1_000L))
        throttle.markRun(1_000L)
        // The next capture of the same group must not start another sweep.
        assertTrue(!throttle.shouldRun(1_001L))
        assertTrue(!throttle.shouldRun(30_000L))
        // After the interval the next sweep is allowed again.
        assertTrue(throttle.shouldRun(61_000L))
    }

    @Test
    fun aReferenceWithoutAMediaIdIsLeftAlone() {
        val references = listOf(
            1 to "content://media/external/images/media/not-a-number",
            2 to "content://media/external/images/media/11"
        )

        val missing = missingSourceMemoryIds(
            references,
            mapOf("content://media/external/images/media" to setOf(11L))
        )

        assertTrue(missing.isEmpty())
    }
}
