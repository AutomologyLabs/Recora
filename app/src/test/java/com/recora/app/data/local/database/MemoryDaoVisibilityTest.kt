package com.recora.app.data.local.database

import androidx.room.Room
import com.recora.app.data.local.entity.MemoryEntity
import com.recora.app.data.local.model.PulseMemory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [35])
class MemoryDaoVisibilityTest {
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
    fun hiddenMemoriesQueryReturnsOnlyHiddenNotTrashed() = runBlocking {
        insertMemory(id = 1, hidden = false)
        insertMemory(id = 2, hidden = true)
        insertMemory(id = 3, hidden = true, trashedAt = 5_000L)

        val hidden = database.memoryDao().getHiddenMemories().first()

        assertEquals(listOf(2), hidden.map { it.id })
    }

    @Test
    fun creationTimestampsExcludeTrashedAndHidden() = runBlocking {
        insertMemory(id = 1)
        insertMemory(id = 2, hidden = true)
        insertMemory(id = 3, trashedAt = 5_000L)

        val timestamps = database.memoryDao().getAllCreationTimestamps().first()

        assertEquals(listOf(1L), timestamps)
    }

    @Test
    fun liveMemoriesWithMediaStoreSourcesListsOnlyNonTrashed() = runBlocking {
        insertMemory(id = 1, originalUri = "content://media/external/images/media/10")
        insertMemory(id = 2, originalUri = "content://media/external/images/media/11", trashedAt = 5_000L)
        insertMemory(id = 3, originalUri = "content://com.other.app/files/img.jpg")
        insertMemory(id = 4, originalUri = null)

        val rows = database.memoryDao().getLiveMemoriesWithMediaStoreSources()

        assertEquals(listOf(1), rows.map { it.id })
        assertEquals("content://media/external/images/media/10", rows.first().originalMediaUri)
    }

    @Test
    fun pulseQueryExcludesHiddenAndTrashed() = runBlocking {
        insertMemory(id = 1)
        insertMemory(id = 2, hidden = true)
        insertMemory(id = 3, trashedAt = 5_000L)
        val dueDate = "2030-01-01"
        database.taskDao().insertTask(
            com.recora.app.data.local.entity.TaskEntity(
                memoryId = 1,
                title = "task one",
                description = "",
                dueDate = dueDate,
                dueTime = null,
                priority = "MEDIUM",
                status = "PENDING",
                type = "TODO"
            )
        )
        database.taskDao().insertTask(
            com.recora.app.data.local.entity.TaskEntity(
                memoryId = 2,
                title = "task two",
                description = "",
                dueDate = dueDate,
                dueTime = null,
                priority = "MEDIUM",
                status = "PENDING",
                type = "TODO"
            )
        )
        database.taskDao().insertTask(
            com.recora.app.data.local.entity.TaskEntity(
                memoryId = 3,
                title = "task three",
                description = "",
                dueDate = dueDate,
                dueTime = null,
                priority = "MEDIUM",
                status = "PENDING",
                type = "TODO"
            )
        )

        val pulses: List<PulseMemory> = database.memoryDao().getPulseMemories(dueDate)

        assertEquals(listOf(1), pulses.map { it.memory.id })
        assertTrue(pulses.first().taskDueDate == dueDate)
    }

    private suspend fun insertMemory(
        id: Int,
        hidden: Boolean = false,
        trashedAt: Long? = null,
        originalUri: String? = null
    ) {
        database.memoryDao().insertMemory(
            MemoryEntity(
                userText = null,
                imageUri = null,
                audioFilePath = null,
                aiTitle = "Item $id",
                aiSummary = null,
                aiTags = null,
                aiImageAnalysis = null,
                aiAudioTranscription = null,
                aiActions = null,
                creationTimestamp = id.toLong(),
                status = "COMPLETED",
                isHidden = hidden,
                trashedAt = trashedAt,
                originalMediaUri = originalUri
            )
        )
    }

    private companion object {
        const val DATABASE_NAME = "recora-visibility-test"
    }
}
