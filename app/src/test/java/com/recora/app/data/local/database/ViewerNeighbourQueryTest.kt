package com.recora.app.data.local.database

import androidx.room.Room
import com.recora.app.data.local.entity.CollectionEntity
import com.recora.app.data.local.entity.MemoryCollectionCrossRef
import com.recora.app.data.local.entity.MemoryEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The full-screen viewer pages through the gallery and through a collection
 * with bounded queries. Those queries have to return the same order as the
 * list the user was looking at, otherwise the viewer walks into memories
 * that are not in the list.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [35])
class ViewerNeighbourQueryTest {

    private lateinit var database: AppDatabase

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase(DATABASE_NAME)
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
        RuntimeEnvironment.getApplication().deleteDatabase(DATABASE_NAME)
    }

    @Test
    fun galleryNeighboursFollowTheGalleryOrder() = runBlocking {
        insertMemory(1, 100L)
        insertMemory(2, 300L)
        insertMemory(3, 200L)
        insertMemory(4, 400L)

        val gallery = database.memoryDao().getAllMemories().first().map { it.id }
        assertEquals(listOf(4, 2, 3, 1), gallery)

        // The anchor is the third memory of the gallery.
        assertEquals(
            listOf(4, 2),
            database.memoryDao().getMemoryIdsBefore(timestamp = 200L, id = 3, limit = 10)
        )
        assertEquals(
            listOf(1),
            database.memoryDao().getMemoryIdsAfter(timestamp = 200L, id = 3, limit = 10)
        )
    }

    @Test
    fun galleryNeighboursUseTheIdAsTieBreak() = runBlocking {
        insertMemory(1, 100L)
        insertMemory(2, 100L)

        val gallery = database.memoryDao().getAllMemories().first().map { it.id }
        assertEquals(listOf(2, 1), gallery)
        assertEquals(
            listOf(2),
            database.memoryDao().getMemoryIdsBefore(timestamp = 100L, id = 1, limit = 10)
        )
        assertEquals(
            emptyList<Int>(),
            database.memoryDao().getMemoryIdsAfter(timestamp = 100L, id = 1, limit = 10)
        )
    }

    @Test
    fun galleryNeighboursSkipTrashedAndHiddenMemories() = runBlocking {
        insertMemory(1, 100L)
        insertMemory(2, 200L, hidden = true)
        insertMemory(3, 300L, trashedAt = 5_000L)
        insertMemory(4, 400L)

        assertEquals(
            listOf(4),
            database.memoryDao().getMemoryIdsBefore(timestamp = 100L, id = 1, limit = 10)
        )
        // The hidden and the trashed memory are older than the anchor, so
        // they would be in the list if they were not skipped.
        assertEquals(
            listOf(1),
            database.memoryDao().getMemoryIdsAfter(timestamp = 400L, id = 4, limit = 10)
        )
    }

    @Test
    fun collectionNeighboursFollowTheCollectionOrder() = runBlocking {
        val collectionId = createCollection("Receipts")
        insertMemory(1, 100L)
        insertMemory(2, 300L)
        insertMemory(3, 200L)
        insertMemory(4, 400L)
        listOf(1, 2, 3, 4).forEach { addToCollection(it, collectionId) }

        val collection = database.collectionDao().getMemoriesForCollection(collectionId).first().map { it.id }
        assertEquals(listOf(4, 2, 3, 1), collection)

        assertEquals(
            listOf(4, 2),
            database.collectionDao().getCollectionMemoryIdsBefore(collectionId, 200L, 3, 10)
        )
        assertEquals(
            listOf(1),
            database.collectionDao().getCollectionMemoryIdsAfter(collectionId, 200L, 3, 10)
        )
    }

    @Test
    fun collectionListAndCollectionNeighboursAgree() = runBlocking {
        val collectionId = createCollection("Receipts")
        insertMemory(1, 100L)
        insertMemory(2, 200L, hidden = true)
        insertMemory(3, 300L, trashedAt = 5_000L)
        insertMemory(4, 400L)
        listOf(1, 2, 3, 4).forEach { addToCollection(it, collectionId) }

        // A trashed or hidden memory is not part of the collection list, and
        // the viewer must not page into it either.
        val collection = database.collectionDao().getMemoriesForCollection(collectionId).first().map { it.id }
        assertEquals(listOf(4, 1), collection)

        assertEquals(
            listOf(4),
            database.collectionDao().getCollectionMemoryIdsBefore(collectionId, 100L, 1, 10)
        )
        // The hidden and the trashed memory are older than the anchor, so
        // they would be in the list if they were not skipped.
        assertEquals(
            listOf(1),
            database.collectionDao().getCollectionMemoryIdsAfter(collectionId, 400L, 4, 10)
        )
    }

    @Test
    fun aMemoryThatIsGoneHasNoNeighbours() = runBlocking {
        insertMemory(1, 100L)

        assertEquals(null, database.collectionDao().getCreationTimestamp(99))
        assertEquals(
            emptyList<Int>(),
            database.memoryDao().getMemoryIdsAfter(timestamp = 100L, id = 1, limit = 10)
        )
    }

    private suspend fun createCollection(name: String): Int =
        database.collectionDao().insertCollection(
            CollectionEntity(name = name, description = "", creationTimestamp = 1_000L)
        ).toInt()

    private suspend fun addToCollection(memoryId: Int, collectionId: Int) {
        database.collectionDao().addMemoryToCollection(
            MemoryCollectionCrossRef(memoryId = memoryId, collectionId = collectionId)
        )
    }

    private suspend fun insertMemory(
        id: Int,
        timestamp: Long,
        hidden: Boolean = false,
        trashedAt: Long? = null
    ) {
        database.memoryDao().insertMemory(
            MemoryEntity(
                id = id,
                userText = null,
                imageUri = null,
                audioFilePath = null,
                aiTitle = "Item $id",
                aiSummary = null,
                aiTags = null,
                aiImageAnalysis = null,
                aiAudioTranscription = null,
                aiActions = null,
                creationTimestamp = timestamp,
                status = "COMPLETED",
                isHidden = hidden,
                trashedAt = trashedAt
            )
        )
    }

    private companion object {
        const val DATABASE_NAME = "recora-viewer-neighbour-test"
    }
}
