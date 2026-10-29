package com.recora.app.data.local.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.recora.app.data.local.entity.MemoryEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeviceDatabaseTest {
    private lateinit var database: AppDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(DEVICE_TEST_DB)
        database = Room.databaseBuilder(context, AppDatabase::class.java, DEVICE_TEST_DB)
            .addMigrations(
                AppDatabase.MIGRATION_17_18,
                AppDatabase.MIGRATION_18_19,
                AppDatabase.MIGRATION_19_20,
                AppDatabase.MIGRATION_20_21,
                AppDatabase.MIGRATION_21_22,
                AppDatabase.MIGRATION_22_23,
                AppDatabase.MIGRATION_23_24,
                AppDatabase.MIGRATION_24_25
            )
            .build()
    }

    @After
    fun tearDown() {
        database.close()
        ApplicationProvider.getApplicationContext<Context>().deleteDatabase(DEVICE_TEST_DB)
    }

    @Test
    fun databaseOpensAtCurrentVersionAndPersistsMemory() = runBlocking {
        assertEquals(27, database.openHelper.readableDatabase.version)

        database.memoryDao().insertMemory(
            MemoryEntity(
                userText = "device persistence check",
                imageUri = null,
                audioFilePath = null,
                aiTitle = "Device item",
                aiSummary = null,
                aiTags = null,
                aiImageAnalysis = null,
                aiAudioTranscription = null,
                aiActions = null,
                creationTimestamp = 1L,
                status = "COMPLETED"
            )
        )

        val memories = database.memoryDao().getAllMemories().first()
        assertEquals(1, memories.size)
        assertEquals("device persistence check", memories.single().userText)
        assertTrue(database.memoryDao().reclaimInterruptedProcessing() >= 0)
    }

    private companion object {
        const val DEVICE_TEST_DB = "recora-device-test"
    }
}
