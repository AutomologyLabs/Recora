package com.example.recora.data.local.database

import android.app.Application
import androidx.room.Room
import com.example.recora.data.local.entity.MemoryEntity
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class MemoryDaoRecoveryTest {
    private lateinit var database: AppDatabase

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase(RECOVERY_DATABASE_NAME)
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
        RuntimeEnvironment.getApplication().deleteDatabase(RECOVERY_DATABASE_NAME)
    }

    @Test
    fun reclaimsOnlyInterruptedProcessingRows() = runBlocking {
        seedMemory(1, "PROCESSING")
        seedMemory(2, "PENDING")
        seedMemory(3, "COMPLETED")
        seedMemory(4, "PROCESSING")

        val reclaimed = database.memoryDao().reclaimInterruptedProcessing()

        assertEquals(2, reclaimed)
        val statuses = database.memoryDao().getAllMemoriesIncludingHidden()
            .firstOrNull()
            .orEmpty()
            .associate { it.id to it.status }
        assertEquals("PENDING", statuses[1])
        assertEquals("PENDING", statuses[2])
        assertEquals("COMPLETED", statuses[3])
        assertEquals("PENDING", statuses[4])
    }

    @Test
    fun reclaimWithNoInterruptedRowsChangesNothing() = runBlocking {
        seedMemory(1, "PENDING")
        seedMemory(2, "COMPLETED")

        val reclaimed = database.memoryDao().reclaimInterruptedProcessing()

        assertEquals(0, reclaimed)
    }

    private suspend fun seedMemory(id: Int, status: String) {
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
                status = status
            )
        )
    }

    private companion object {
        const val RECOVERY_DATABASE_NAME = "recora-recovery-test"
    }
}
