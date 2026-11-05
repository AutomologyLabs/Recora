package com.recora.app.data.local.database

import android.app.Application
import androidx.room.Room
import androidx.room.RoomDatabase
import com.recora.app.data.local.entity.MemoryEntity
import com.recora.app.data.local.model.GalleryMemory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
import java.util.Collections

/**
 * The gallery reads one light projection of the memories. The heavy columns
 * - the embedding, the OCR text and the chat export - stay in the database.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class GalleryProjectionTest {
    private lateinit var database: AppDatabase
    private val queries: MutableList<String> = Collections.synchronizedList(mutableListOf())

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase(DATABASE_NAME)
        queries.clear()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryCallback(
                object : RoomDatabase.QueryCallback {
                    override fun onQuery(sqlQuery: String, bindArgs: List<Any?>) {
                        queries.add(sqlQuery)
                    }
                },
                Runnable::run
            )
            .build()
    }

    @After
    fun tearDown() {
        database.close()
        RuntimeEnvironment.getApplication().deleteDatabase(DATABASE_NAME)
    }

    @Test
    fun theGalleryQueryDoesNotReadTheHeavyColumns() = runBlocking {
        insertMemory(id = 1)

        val gallery = database.memoryDao().getGalleryMemories().first()

        assertEquals(1, gallery.size)
        val select = queries.first { it.contains("FROM memories") && it.contains("thumbnailUri") }
        assertFalse("the gallery must not read the embeddings", select.contains("embedding"))
        assertFalse("the gallery must not read the OCR text", select.contains("ocrText"))
        assertFalse("the gallery must not read the chat export", select.contains("chatExport"))
    }

    @Test
    fun theGalleryCarriesWhatATileNeeds() = runBlocking {
        insertMemory(id = 1)

        val tile = database.memoryDao().getGalleryMemories().first().single()

        assertEquals(1, tile.id)
        assertEquals("file:///images/a.jpg", tile.imageUri)
        assertEquals("file:///thumbnails/a.jpg", tile.thumbnailUri)
        assertEquals("A title", tile.aiTitle)
        assertEquals(listOf("coffee"), tile.aiTags)
        assertEquals("COMPLETED", tile.status)
        assertEquals(42L, tile.creationTimestamp)
    }

    @Test
    fun theGalleryFollowsTheChanges() = runBlocking {
        insertMemory(id = 1)
        assertEquals("A title", database.memoryDao().getGalleryMemories().first().single().aiTitle)

        database.memoryDao().updateMemory(memory(id = 1).copy(aiTitle = "Another title"))

        assertEquals(
            "Another title",
            database.memoryDao().getGalleryMemories().first().single().aiTitle
        )
    }

    @Test
    fun aTrashedMemoryIsNotInTheGallery() = runBlocking {
        insertMemory(id = 1)
        insertMemory(id = 2, trashedAt = 5_000L)

        val gallery = database.memoryDao().getGalleryMemories().first()
        val trash = database.memoryDao().getTrashedGalleryMemories().first()

        assertEquals(listOf(1), gallery.map { it.id })
        assertEquals(listOf(2), trash.map { it.id })
    }

    @Test
    fun theGalleryIsOrderedNewestFirst() = runBlocking {
        insertMemory(id = 1, creationTimestamp = 100L)
        insertMemory(id = 2, creationTimestamp = 200L)

        val gallery = database.memoryDao().getGalleryMemories().first()

        assertEquals(listOf(2, 1), gallery.map { it.id })
    }

    @Test
    fun theSearchRowsCarryTheSearchableText() = runBlocking {
        insertMemory(id = 1)

        val row = database.memoryDao().getSearchDocuments().first().single()

        assertEquals(1, row.id)
        assertEquals("A title", row.aiTitle)
        assertEquals("read from the image", row.ocrText)
        assertEquals("[1.0,2.0]", row.embedding)
    }

    @Test
    fun thePendingMemoriesAreReadWithoutTheWholeLibrary() = runBlocking {
        insertMemory(id = 1, status = "COMPLETED")
        insertMemory(id = 2, status = "PENDING")
        insertMemory(id = 3, status = "FAILED")

        val pending = database.memoryDao().getPendingMemories()

        assertEquals(listOf(2, 3), pending.map { it.id }.sorted())
    }

    @Test
    fun theMemoriesWithoutThumbnailAreFound() = runBlocking {
        insertMemory(id = 1, thumbnailUri = null)
        insertMemory(id = 2, thumbnailUri = "file:///thumbnails/b.jpg")

        val missing = database.memoryDao().getMemoriesWithoutThumbnail()

        assertEquals(listOf(1), missing.map { it.id })
    }

    @Test
    fun writingThePreviewKeepsTheOtherColumns() = runBlocking {
        insertMemory(id = 1, thumbnailUri = null)

        // The preview is written while the memory may already have been
        // enriched: only the preview column may change.
        database.memoryDao().updateThumbnailUri(1, "file:///thumbnails/a.jpg")

        val memory = database.memoryDao().getMemoryById(1).first()
        assertEquals("file:///thumbnails/a.jpg", memory?.thumbnailUri)
        assertEquals("read from the image", memory?.ocrText)
        assertEquals("[1.0,2.0]", memory?.embedding)
        assertEquals("an old chat export", memory?.chatExport)
    }

    private suspend fun insertMemory(
        id: Int,
        trashedAt: Long? = null,
        status: String = "COMPLETED",
        creationTimestamp: Long = 42L,
        thumbnailUri: String? = "file:///thumbnails/a.jpg"
    ) {
        database.memoryDao().insertMemory(
            memory(id = id, trashedAt = trashedAt, status = status, creationTimestamp = creationTimestamp, thumbnailUri = thumbnailUri)
        )
    }

    private fun memory(
        id: Int,
        trashedAt: Long? = null,
        status: String = "COMPLETED",
        creationTimestamp: Long = 42L,
        thumbnailUri: String? = "file:///thumbnails/a.jpg"
    ) = MemoryEntity(
        id = id,
        userText = "a note",
        imageUri = "file:///images/a.jpg",
        audioFilePath = null,
        ocrText = "read from the image",
        embedding = "[1.0,2.0]",
        chatExport = "an old chat export",
        aiTitle = "A title",
        aiSummary = "a summary",
        aiTags = listOf("coffee"),
        aiImageAnalysis = null,
        aiAudioTranscription = null,
        aiActions = null,
        creationTimestamp = creationTimestamp,
        status = status,
        trashedAt = trashedAt,
        thumbnailUri = thumbnailUri
    )

    private companion object {
        const val DATABASE_NAME = "recora-gallery-projection-test"
    }
}
