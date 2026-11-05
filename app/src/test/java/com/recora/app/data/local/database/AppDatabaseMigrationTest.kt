package com.recora.app.data.local.database

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import com.recora.app.data.local.entity.MemoryEntity
import com.recora.app.search.LexicalSearchEngine
import com.recora.app.search.toIndexedContent
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class AppDatabaseMigrationTest {
    @Test
    fun migration17To21PreservesMemoryAndAddsSourceIndexes() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase(TEST_DATABASE_NAME)
        try {
            createDatabaseFromSchema(
                context,
                version = 17,
                insertSql = """INSERT INTO memories
                    (id, userText, originalMediaUri, creationTimestamp, status, isHidden, type)
                    VALUES (42, 'keep original', 'content://media/images/7', 123456, 'COMPLETED', 0, 'MEMORY')"""
            )

            val roomDatabase = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                TEST_DATABASE_NAME
            ).addMigrations(
                AppDatabase.MIGRATION_17_18,
                AppDatabase.MIGRATION_18_19,
                AppDatabase.MIGRATION_19_20,
                AppDatabase.MIGRATION_20_21,
                AppDatabase.MIGRATION_21_22,
                AppDatabase.MIGRATION_22_23,
                AppDatabase.MIGRATION_23_24,
                AppDatabase.MIGRATION_24_25,
                AppDatabase.MIGRATION_25_26,
                AppDatabase.MIGRATION_26_27,
                AppDatabase.MIGRATION_27_28,
                AppDatabase.MIGRATION_28_29,
                AppDatabase.MIGRATION_29_30
            ).build()
            try {
                val database = roomDatabase.openHelper.writableDatabase
                database.query(
                    "SELECT userText, originalMediaUri, sourceFingerprint, sourceModifiedAt, sourceSizeBytes, " +
                        "ocrText, ocrProcessorVersion FROM memories WHERE id = 42"
                ).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("keep original", cursor.getString(0))
                    assertEquals("content://media/images/7", cursor.getString(1))
                    assertTrue(cursor.isNull(2))
                    assertTrue(cursor.isNull(3))
                    assertTrue(cursor.isNull(4))
                    assertTrue(cursor.isNull(5))
                    assertTrue(cursor.isNull(6))
                }
                database.query("PRAGMA index_list(memories)").use { cursor ->
                    var hasFingerprintIndex = false
                    while (cursor.moveToNext()) {
                        if (cursor.getString(cursor.getColumnIndexOrThrow("name")) ==
                            "index_memories_sourceFingerprint"
                        ) {
                            hasFingerprintIndex = true
                        }
                    }
                    assertTrue(hasFingerprintIndex)
                }
            } finally {
                roomDatabase.close()
            }
        } finally {
            context.deleteDatabase(TEST_DATABASE_NAME)
        }
    }

    @Test
    fun migration18To21PreservesFingerprintAndAddsSourceMetadata() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase(TEST_DATABASE_NAME)
        try {
            createDatabaseFromSchema(
                context,
                version = 18,
                insertSql = """INSERT INTO memories
                    (id, userText, originalMediaUri, sourceFingerprint, creationTimestamp, status, isHidden, type)
                    VALUES (43, 'preserve revision', 'content://media/images/8',
                        'ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad',
                        123457, 'COMPLETED', 0, 'MEMORY')"""
            )

            val roomDatabase = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                TEST_DATABASE_NAME
            ).addMigrations(AppDatabase.MIGRATION_18_19, AppDatabase.MIGRATION_19_20, AppDatabase.MIGRATION_20_21, AppDatabase.MIGRATION_21_22, AppDatabase.MIGRATION_22_23, AppDatabase.MIGRATION_23_24, AppDatabase.MIGRATION_24_25, AppDatabase.MIGRATION_25_26, AppDatabase.MIGRATION_26_27, AppDatabase.MIGRATION_27_28, AppDatabase.MIGRATION_28_29, AppDatabase.MIGRATION_29_30).build()
            try {
                val database = roomDatabase.openHelper.writableDatabase
                database.query(
                    "SELECT userText, originalMediaUri, sourceFingerprint, sourceModifiedAt, sourceSizeBytes " +
                        "FROM memories WHERE id = 43"
                ).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("preserve revision", cursor.getString(0))
                    assertEquals("content://media/images/8", cursor.getString(1))
                    assertEquals(
                        "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                        cursor.getString(2)
                    )
                    assertTrue(cursor.isNull(3))
                    assertTrue(cursor.isNull(4))
                }
                database.query("PRAGMA index_list(memories)").use { cursor ->
                    var hasSourceReferenceIndex = false
                    while (cursor.moveToNext()) {
                        if (cursor.getString(cursor.getColumnIndexOrThrow("name")) ==
                            "index_memories_originalMediaUri"
                        ) {
                            hasSourceReferenceIndex = true
                        }
                    }
                    assertTrue(hasSourceReferenceIndex)
                }
            } finally {
                roomDatabase.close()
            }
        } finally {
            context.deleteDatabase(TEST_DATABASE_NAME)
        }
    }

    @Test
    fun migration19To21PreservesSourceMetadataAndAddsOcrColumns() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase(TEST_DATABASE_NAME)
        try {
            createDatabaseFromSchema(
                context,
                version = 19,
                insertSql = """INSERT INTO memories
                    (id, userText, originalMediaUri, sourceFingerprint, creationTimestamp, status, isHidden, type)
                    VALUES (44, 'preserve ocr baseline', 'content://media/images/9',
                        'ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad',
                        123458, 'COMPLETED', 0, 'MEMORY')"""
            )

            val roomDatabase = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                TEST_DATABASE_NAME
            ).addMigrations(AppDatabase.MIGRATION_19_20, AppDatabase.MIGRATION_20_21, AppDatabase.MIGRATION_21_22, AppDatabase.MIGRATION_22_23, AppDatabase.MIGRATION_23_24, AppDatabase.MIGRATION_24_25, AppDatabase.MIGRATION_25_26, AppDatabase.MIGRATION_26_27, AppDatabase.MIGRATION_27_28, AppDatabase.MIGRATION_28_29, AppDatabase.MIGRATION_29_30).build()
            try {
                val database = roomDatabase.openHelper.writableDatabase
                database.query(
                    "SELECT userText, sourceFingerprint, ocrText, ocrProcessorVersion " +
                        "FROM memories WHERE id = 44"
                ).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("preserve ocr baseline", cursor.getString(0))
                    assertEquals(
                        "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                        cursor.getString(1)
                    )
                    assertTrue(cursor.isNull(2))
                    assertTrue(cursor.isNull(3))
                }
            } finally {
                roomDatabase.close()
            }
        } finally {
            context.deleteDatabase(TEST_DATABASE_NAME)
        }
    }

    @Test
    fun migration20To21PreservesOcrAndAddsEmbeddingColumns() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase(TEST_DATABASE_NAME)
        try {
            createDatabaseFromSchema(
                context,
                version = 20,
                insertSql = """INSERT INTO memories
                    (id, userText, originalMediaUri, sourceFingerprint, ocrText, creationTimestamp, status, isHidden, type)
                    VALUES (45, 'preserve embedding baseline', 'content://media/images/10',
                        'ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad',
                        'extracted text', 123459, 'COMPLETED', 0, 'MEMORY')"""
            )

            val roomDatabase = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                TEST_DATABASE_NAME
            ).addMigrations(AppDatabase.MIGRATION_20_21, AppDatabase.MIGRATION_21_22, AppDatabase.MIGRATION_22_23, AppDatabase.MIGRATION_23_24, AppDatabase.MIGRATION_24_25, AppDatabase.MIGRATION_25_26, AppDatabase.MIGRATION_26_27, AppDatabase.MIGRATION_27_28, AppDatabase.MIGRATION_28_29, AppDatabase.MIGRATION_29_30).build()
            try {
                val database = roomDatabase.openHelper.writableDatabase
                database.query(
                    "SELECT userText, ocrText, embedding, embeddingModelVersion " +
                        "FROM memories WHERE id = 45"
                ).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("preserve embedding baseline", cursor.getString(0))
                    assertEquals("extracted text", cursor.getString(1))
                    assertTrue(cursor.isNull(2))
                    assertTrue(cursor.isNull(3))
                }
            } finally {
                roomDatabase.close()
            }
        } finally {
            context.deleteDatabase(TEST_DATABASE_NAME)
        }
    }

    @Test
    fun migration21To22PreservesEmbeddingsAndAddsTitleColumns() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase(TEST_DATABASE_NAME)
        try {
            createDatabaseFromSchema(
                context,
                version = 21,
                insertSql = """INSERT INTO memories
                    (id, userText, originalMediaUri, sourceFingerprint, ocrText, creationTimestamp, status, isHidden, type)
                    VALUES (46, 'preserve title baseline', 'content://media/images/11',
                        'ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad',
                        'extracted text', 123460, 'COMPLETED', 0, 'MEMORY')"""
            )

            val roomDatabase = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                TEST_DATABASE_NAME
            ).addMigrations(AppDatabase.MIGRATION_21_22, AppDatabase.MIGRATION_22_23, AppDatabase.MIGRATION_23_24, AppDatabase.MIGRATION_24_25, AppDatabase.MIGRATION_25_26, AppDatabase.MIGRATION_26_27, AppDatabase.MIGRATION_27_28, AppDatabase.MIGRATION_28_29, AppDatabase.MIGRATION_29_30).build()
            try {
                val database = roomDatabase.openHelper.writableDatabase
                database.query(
                    "SELECT userText, ocrText, userTitle, sourceName FROM memories WHERE id = 46"
                ).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("preserve title baseline", cursor.getString(0))
                    assertEquals("extracted text", cursor.getString(1))
                    assertTrue(cursor.isNull(2))
                    assertTrue(cursor.isNull(3))
                }
            } finally {
                roomDatabase.close()
            }
        } finally {
            context.deleteDatabase(TEST_DATABASE_NAME)
        }
    }

    @Test
    fun migration22To23PreservesTitlesAndAddsVideoColumn() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase(TEST_DATABASE_NAME)
        try {
            createDatabaseFromSchema(
                context,
                version = 22,
                insertSql = """INSERT INTO memories
                    (id, userText, originalMediaUri, sourceFingerprint, ocrText, userTitle, sourceName, creationTimestamp, status, isHidden, type)
                    VALUES (47, 'preserve video baseline', 'content://media/video/12',
                        'ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad',
                        'extracted text', 'My clip', 'VID_1.mp4', 123461, 'COMPLETED', 0, 'MEMORY')"""
            )

            val roomDatabase = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                TEST_DATABASE_NAME
            ).addMigrations(AppDatabase.MIGRATION_22_23, AppDatabase.MIGRATION_23_24, AppDatabase.MIGRATION_24_25, AppDatabase.MIGRATION_25_26, AppDatabase.MIGRATION_26_27, AppDatabase.MIGRATION_27_28, AppDatabase.MIGRATION_28_29, AppDatabase.MIGRATION_29_30).build()
            try {
                val database = roomDatabase.openHelper.writableDatabase
                database.query(
                    "SELECT userTitle, sourceName, videoFilePath FROM memories WHERE id = 47"
                ).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("My clip", cursor.getString(0))
                    assertEquals("VID_1.mp4", cursor.getString(1))
                    assertTrue(cursor.isNull(2))
                }
            } finally {
                roomDatabase.close()
            }
        } finally {
            context.deleteDatabase(TEST_DATABASE_NAME)
        }
    }

    @Test
    fun migration23To24PreservesVideoAndKeepsTheRows() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase(TEST_DATABASE_NAME)
        try {
            createDatabaseFromSchema(
                context,
                version = 23,
                insertSql = """INSERT INTO memories
                    (id, userText, originalMediaUri, videoFilePath, creationTimestamp, status, isHidden, type)
                    VALUES (48, 'preserve video baseline', 'content://media/video/13',
                        'videos/VID_2.mp4', 123462, 'COMPLETED', 0, 'MEMORY')"""
            )

            val roomDatabase = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                TEST_DATABASE_NAME
            ).addMigrations(AppDatabase.MIGRATION_23_24, AppDatabase.MIGRATION_24_25, AppDatabase.MIGRATION_25_26, AppDatabase.MIGRATION_26_27, AppDatabase.MIGRATION_27_28, AppDatabase.MIGRATION_28_29, AppDatabase.MIGRATION_29_30).build()
            try {
                val database = roomDatabase.openHelper.writableDatabase
                database.query(
                    "SELECT videoFilePath, userText FROM memories WHERE id = 48"
                ).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("videos/VID_2.mp4", cursor.getString(0))
                    assertEquals("preserve video baseline", cursor.getString(1))
                }
            } finally {
                roomDatabase.close()
            }
        } finally {
            context.deleteDatabase(TEST_DATABASE_NAME)
        }
    }

    @Test
    fun migration24To25PreservesTheRowsAndAddsTrashColumn() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase(TEST_DATABASE_NAME)
        try {
            createDatabaseFromSchema(
                context,
                version = 24,
                insertSql = """INSERT INTO memories
                    (id, userText, originalMediaUri, allowCloudProcessing, creationTimestamp, status, isHidden, type)
                    VALUES (49, 'preserve trash baseline', 'content://media/images/14',
                        1, 123463, 'COMPLETED', 0, 'MEMORY')"""
            )

            val roomDatabase = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                TEST_DATABASE_NAME
            ).addMigrations(AppDatabase.MIGRATION_24_25, AppDatabase.MIGRATION_25_26, AppDatabase.MIGRATION_26_27, AppDatabase.MIGRATION_27_28, AppDatabase.MIGRATION_28_29, AppDatabase.MIGRATION_29_30).build()
            try {
                val database = roomDatabase.openHelper.writableDatabase
                database.query(
                    "SELECT userText, trashedAt FROM memories WHERE id = 49"
                ).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("preserve trash baseline", cursor.getString(0))
                    assertTrue(cursor.isNull(1))
                }
            } finally {
                roomDatabase.close()
            }
        } finally {
            context.deleteDatabase(TEST_DATABASE_NAME)
        }
    }

    @Test
    fun migration25To26PreservesTrashAndAddsAutoCaptureColumn() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase(TEST_DATABASE_NAME)
        try {
            createDatabaseFromSchema(
                context,
                version = 25,
                insertSql = """INSERT INTO memories
                    (id, userText, originalMediaUri, trashedAt, creationTimestamp, status, isHidden, type)
                    VALUES (51, 'preserve capture baseline', 'content://media/images/15',
                        123456, 123464, 'COMPLETED', 0, 'MEMORY')"""
            )

            val roomDatabase = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                TEST_DATABASE_NAME
            ).addMigrations(AppDatabase.MIGRATION_25_26, AppDatabase.MIGRATION_26_27, AppDatabase.MIGRATION_27_28, AppDatabase.MIGRATION_28_29, AppDatabase.MIGRATION_29_30).build()
            try {
                val database = roomDatabase.openHelper.writableDatabase
                database.query(
                    "SELECT userText, trashedAt, isAutoCapture FROM memories WHERE id = 51"
                ).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("preserve capture baseline", cursor.getString(0))
                    assertEquals(123456L, cursor.getLong(1))
                    assertEquals(0, cursor.getInt(2))
                }
            } finally {
                roomDatabase.close()
            }
        } finally {
            context.deleteDatabase(TEST_DATABASE_NAME)
        }
    }

    @Test
    fun migration26To27FoldsChatExportSafelyAndDropsChatTables() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase(TEST_DATABASE_NAME)
        try {
            createDatabaseFromSchema(
                context,
                version = 26,
                insertSql = """INSERT INTO memories
                    (id, userText, chatExport, creationTimestamp, status, isHidden, isAutoCapture, type)
                    VALUES
                    (100, NULL, 'user: how much did the GPU cost?
assistant: the RTX 4090 cost 1499 dollars', 123470, 'COMPLETED', 0, 0, 'CHAT'),
                    (101, '', 'blank userText chat transcript', 123471, 'COMPLETED', 0, 0, 'CHAT'),
                    (102, '   ', 'whitespace userText chat transcript', 123472, 'COMPLETED', 0, 0, 'CHAT'),
                    (103, 'user authored note about kittens', 'assistant rambles about GPU prices', 123473, 'COMPLETED', 0, 0, 'CHAT'),
                    (104, NULL, NULL, 123474, 'COMPLETED', 0, 0, 'CHAT'),
                    (105, NULL, '   ', 123475, 'COMPLETED', 0, 0, 'CHAT'),
                    (106, 'plain memory about groceries', NULL, 123476, 'COMPLETED', 0, 0, 'MEMORY')"""
            )

            // Unrelated data that must survive the migration untouched is
            // covered by the second v26->27 test below.

            val roomDatabase = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                TEST_DATABASE_NAME
            ).addMigrations(AppDatabase.MIGRATION_26_27, AppDatabase.MIGRATION_27_28, AppDatabase.MIGRATION_28_29, AppDatabase.MIGRATION_29_30).build()
            try {
                val database = roomDatabase.openHelper.writableDatabase

                // Guarded fold: NULL/empty/whitespace userText takes chatExport
                database.query(
                    "SELECT userText, chatExport FROM memories WHERE id = 100"
                ).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals(
                        "user: how much did the GPU cost?\nassistant: the RTX 4090 cost 1499 dollars",
                        cursor.getString(0)
                    )
                }
                database.query("SELECT userText FROM memories WHERE id = 101").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("blank userText chat transcript", cursor.getString(0))
                }
                database.query("SELECT userText FROM memories WHERE id = 102").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("whitespace userText chat transcript", cursor.getString(0))
                }
                // Meaningful userText is never overwritten or duplicated
                database.query("SELECT userText, chatExport FROM memories WHERE id = 103").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("user authored note about kittens", cursor.getString(0))
                    assertEquals("assistant rambles about GPU prices", cursor.getString(1))
                }
                // NULL/blank chatExport rows untouched
                database.query("SELECT userText FROM memories WHERE id = 104").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertTrue(cursor.isNull(0))
                }
                database.query("SELECT userText FROM memories WHERE id = 105").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertTrue(cursor.isNull(0))
                }
                // Unrelated memory type untouched
                database.query("SELECT userText, type FROM memories WHERE id = 106").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("plain memory about groceries", cursor.getString(0))
                    assertEquals("MEMORY", cursor.getString(1))
                }

                // Chat tables are gone
                database.query(
                    "SELECT name FROM sqlite_master WHERE type = 'table' AND name IN ('chats','chat_messages')"
                ).use { cursor ->
                    assertFalse(cursor.moveToFirst())
                }
            } finally {
                roomDatabase.close()
            }
        } finally {
            context.deleteDatabase(TEST_DATABASE_NAME)
        }
    }

    @Test
    fun migration26To27PreservesTasksAndCollectionsAndChatRowsStaySearchable() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase(TEST_DATABASE_NAME)
        try {
            createDatabaseFromSchema(
                context,
                version = 26,
                insertSql = """INSERT INTO memories
                    (id, userText, chatExport, aiTitle, creationTimestamp, status, isHidden, isAutoCapture, type)
                    VALUES
                    (200, NULL, 'the WernerVGA DAC cost 89 dollars at the electronics fair', NULL, 123480, 'COMPLETED', 0, 0, 'CHAT'),
                    (201, 'handwritten recipe for lasagna bolognese', 'ignored chat export', NULL, 123481, 'COMPLETED', 0, 0, 'CHAT')"""
            )
            createDatabaseWithExtraRows(
                context,
                version = 26,
                extraSql = listOf(
                    """INSERT INTO tasks
                        (id, memoryId, title, description, isCompleted, priority, status, isApproved, type, isRecurring, creationTimestamp)
                        VALUES (7, 200, 'Buy a DAC', 'Order the WernerVGA DAC', 0, 'HIGH', 'PENDING', 1, 'TODO', 0, 123482)""",
                    """INSERT INTO collections (id, name, description, creationTimestamp)
                        VALUES (8, 'Electronics', 'Hardware buys', 123483)""",
                    """INSERT INTO memory_collection_cross_ref (memoryId, collectionId) VALUES (200, 8)""",
                    """INSERT INTO chats (id, title, summary, timestamp, isSavedAsMemory) VALUES (9, 'Old chat', NULL, 1, 0)""",
                    """INSERT INTO chat_messages (id, chatId, role, content, timestamp) VALUES (10, 9, 'user', 'hello', 1)"""
                )
            )

            val roomDatabase = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                TEST_DATABASE_NAME
            ).addMigrations(AppDatabase.MIGRATION_26_27, AppDatabase.MIGRATION_27_28, AppDatabase.MIGRATION_28_29, AppDatabase.MIGRATION_29_30).build()
            try {
                val database = roomDatabase.openHelper.writableDatabase

                // Tasks, collections, cross-refs survive
                database.query("SELECT title, description, priority FROM tasks WHERE id = 7").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("Buy a DAC", cursor.getString(0))
                    assertEquals("Order the WernerVGA DAC", cursor.getString(1))
                    assertEquals("HIGH", cursor.getString(2))
                }
                database.query("SELECT name, description FROM collections WHERE id = 8").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("Electronics", cursor.getString(0))
                    assertEquals("Hardware buys", cursor.getString(1))
                }
                database.query(
                    "SELECT memoryId, collectionId FROM memory_collection_cross_ref"
                ).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals(200, cursor.getInt(0))
                    assertEquals(8, cursor.getInt(1))
                }

                // Searchability proof: the migrated rows go through the real
                // indexing mapping and lexical engine used by the gallery.
                val memories = mutableListOf<MemoryEntity>()
                database.query(
                    "SELECT id, userText, chatExport, type, status FROM memories ORDER BY id"
                ).use { cursor ->
                    while (cursor.moveToNext()) {
                        memories.add(
                            MemoryEntity(
                                id = cursor.getInt(0),
                                userText = cursor.getString(1),
                                imageUri = null,
                                audioFilePath = null,
                                aiTitle = null,
                                aiSummary = null,
                                aiTags = null,
                                aiImageAnalysis = null,
                                aiAudioTranscription = null,
                                aiActions = null,
                                creationTimestamp = 0L,
                                status = cursor.getString(4),
                                type = cursor.getString(3)
                            )
                        )
                    }
                }
                assertEquals(2, memories.size)

                val indexed = memories.map { it.toIndexedContent() }
                // Folded chat transcript is found by the real search pipeline
                val chatHits = LexicalSearchEngine.search("wernervga dac", indexed)
                assertTrue(
                    "folded chatExport must be searchable, got $chatHits",
                    chatHits.any { it.id == "200" }
                )
                // User-authored text kept its own words and stays searchable
                val recipeHits = LexicalSearchEngine.search("lasagna bolognese", indexed)
                assertTrue(
                    "user-authored text must remain searchable, got $recipeHits",
                    recipeHits.any { it.id == "201" }
                )
                // The ignored export never leaked into the preserved row
                assertEquals(
                    "handwritten recipe for lasagna bolognese",
                    memories.first { it.id == 201 }.userText
                )
            } finally {
                roomDatabase.close()
            }
        } finally {
            context.deleteDatabase(TEST_DATABASE_NAME)
        }
    }

    @Test
    fun migration27To28DropsTheHiddenFlagAndKeepsTheRows() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase(TEST_DATABASE_NAME)
        try {
            createDatabaseFromSchema(
                context,
                version = 27,
                insertSql = """INSERT INTO memories
                    (id, userText, creationTimestamp, status, isHidden, isAutoCapture, type)
                    VALUES
                    (300, 'was hidden', 123500, 'COMPLETED', 1, 0, 'MEMORY'),
                    (301, 'was visible', 123501, 'COMPLETED', 0, 0, 'MEMORY')"""
            )

            val roomDatabase = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                TEST_DATABASE_NAME
            ).addMigrations(AppDatabase.MIGRATION_27_28, AppDatabase.MIGRATION_28_29, AppDatabase.MIGRATION_29_30).build()
            try {
                val database = roomDatabase.openHelper.writableDatabase

                // The flag is gone from the schema.
                database.query("PRAGMA table_info(memories)").use { cursor ->
                    val columnIndex = cursor.getColumnIndexOrThrow("name")
                    while (cursor.moveToNext()) {
                        assertFalse(cursor.getString(columnIndex) == "isHidden")
                    }
                }
                // The rows survive: a memory that was hidden becomes a normal
                // memory instead of disappearing with the feature.
                database.query("SELECT userText FROM memories ORDER BY id").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("was hidden", cursor.getString(0))
                    assertTrue(cursor.moveToNext())
                    assertEquals("was visible", cursor.getString(0))
                    assertFalse(cursor.moveToNext())
                }
            } finally {
                roomDatabase.close()
            }
        } finally {
            context.deleteDatabase(TEST_DATABASE_NAME)
        }
    }

    @Test
    fun migration27To28RepairsTheScreenshotLabelsOfTheExistingMemories() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase(TEST_DATABASE_NAME)
        try {
            createDatabaseFromSchema(
                context,
                version = 27,
                insertSql = """INSERT INTO memories
                    (id, userText, sourceName, aiTags, aiTitle, creationTimestamp, status, isHidden, isAutoCapture, type)
                    VALUES
                    (310, 'a photo', 'IMG_20261101_120000.jpg',
                        '["screenshot","receipt"]', 'Screenshot of a receipt',
                        123510, 'COMPLETED', 0, 0, 'MEMORY'),
                    (311, 'a photo with the photo label', 'IMG_20261101_120100.jpg',
                        '["screenshot","photo"]', 'Screenshot',
                        123511, 'COMPLETED', 0, 0, 'MEMORY'),
                    (312, 'a screenshot', 'Screenshot_2026-11-01-12-00-00.png',
                        '["screenshot"]', 'Screenshot',
                        123512, 'COMPLETED', 0, 0, 'MEMORY'),
                    (313, 'a memory without a source', NULL,
                        '["screenshot"]', 'Screenshot',
                        123513, 'COMPLETED', 0, 0, 'MEMORY')"""
            )

            val roomDatabase = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                TEST_DATABASE_NAME
            ).addMigrations(AppDatabase.MIGRATION_27_28, AppDatabase.MIGRATION_28_29, AppDatabase.MIGRATION_29_30).build()
            try {
                val database = roomDatabase.openHelper.writableDatabase
                database.query("SELECT id, aiTags, aiTitle FROM memories ORDER BY id").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals(310, cursor.getInt(0))
                    assertEquals(listOf("receipt", "photo"), tagsOf(cursor.getString(1)))
                    assertEquals("Photo of a receipt", cursor.getString(2))

                    assertTrue(cursor.moveToNext())
                    assertEquals(311, cursor.getInt(0))
                    assertEquals(listOf("photo"), tagsOf(cursor.getString(1)))
                    assertEquals("Photo", cursor.getString(2))

                    // A real screenshot keeps its label.
                    assertTrue(cursor.moveToNext())
                    assertEquals(312, cursor.getInt(0))
                    assertEquals(listOf("screenshot"), tagsOf(cursor.getString(1)))
                    assertEquals("Screenshot", cursor.getString(2))

                    // Without a source name nothing is proven, so nothing changes.
                    assertTrue(cursor.moveToNext())
                    assertEquals(313, cursor.getInt(0))
                    assertEquals(listOf("screenshot"), tagsOf(cursor.getString(1)))
                    assertEquals("Screenshot", cursor.getString(2))
                    assertFalse(cursor.moveToNext())
                }
            } finally {
                roomDatabase.close()
            }
        } finally {
            context.deleteDatabase(TEST_DATABASE_NAME)
        }
    }

    @Test
    fun migration28To29DropsTheCloudConsentColumnAndKeepsTheRows() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase(TEST_DATABASE_NAME)
        try {
            createDatabaseFromSchema(
                context,
                version = 28,
                insertSql = """INSERT INTO memories
                    (id, userText, allowCloudProcessing, creationTimestamp, status, isAutoCapture, type)
                    VALUES (320, 'keep the memory', 1, 123520, 'COMPLETED', 0, 'MEMORY')"""
            )

            val roomDatabase = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                TEST_DATABASE_NAME
            ).addMigrations(AppDatabase.MIGRATION_28_29, AppDatabase.MIGRATION_29_30).build()
            try {
                val database = roomDatabase.openHelper.writableDatabase

                // The cloud consent flag is gone from the schema.
                database.query("PRAGMA table_info(memories)").use { cursor ->
                    val columnIndex = cursor.getColumnIndexOrThrow("name")
                    while (cursor.moveToNext()) {
                        assertFalse(cursor.getString(columnIndex) == "allowCloudProcessing")
                    }
                }
                // The memory itself survives the migration.
                database.query("SELECT userText FROM memories WHERE id = 320").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("keep the memory", cursor.getString(0))
                }
            } finally {
                roomDatabase.close()
            }
        } finally {
            context.deleteDatabase(TEST_DATABASE_NAME)
        }
    }

    @Test
    fun migration29To30AddsTheThumbnailColumnAndTheGalleryIndex() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase(TEST_DATABASE_NAME)
        try {
            createDatabaseFromSchema(
                context,
                version = 29,
                insertSql = """INSERT INTO memories
                    (id, userText, imageUri, creationTimestamp, status, isAutoCapture, type)
                    VALUES (330, 'keep the memory', 'file:///images/a.jpg', 123530, 'COMPLETED', 0, 'MEMORY')"""
            )

            val roomDatabase = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                TEST_DATABASE_NAME
            ).addMigrations(AppDatabase.MIGRATION_29_30).build()
            try {
                val database = roomDatabase.openHelper.writableDatabase

                // The thumbnail column is there and empty for the old rows.
                database.query("PRAGMA table_info(memories)").use { cursor ->
                    val columnIndex = cursor.getColumnIndexOrThrow("name")
                    var found = false
                    while (cursor.moveToNext()) {
                        if (cursor.getString(columnIndex) == "thumbnailUri") found = true
                    }
                    assertTrue("the thumbnail column is missing", found)
                }
                // The index the gallery query uses is there.
                database.query("PRAGMA index_list(memories)").use { cursor ->
                    val nameIndex = cursor.getColumnIndexOrThrow("name")
                    var found = false
                    while (cursor.moveToNext()) {
                        if (cursor.getString(nameIndex) == "index_memories_trashedAt_creationTimestamp_id") {
                            found = true
                        }
                    }
                    assertTrue("the gallery index is missing", found)
                }
                // The memory itself survives the migration.
                database.query("SELECT userText, thumbnailUri FROM memories WHERE id = 330").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("keep the memory", cursor.getString(0))
                    assertTrue(cursor.isNull(1))
                }
            } finally {
                roomDatabase.close()
            }
        } finally {
            context.deleteDatabase(TEST_DATABASE_NAME)
        }
    }

    /** The tags of a memory, as the list the app stores them in. */
    private fun tagsOf(stored: String?): List<String> {
        if (stored.isNullOrBlank()) return emptyList()
        val type = object : com.google.gson.reflect.TypeToken<List<String>>() {}.type
        return com.google.gson.Gson().fromJson<List<String>>(stored, type) ?: emptyList()
    }

    private fun createDatabaseWithExtraRows(
        context: Context,
        version: Int,
        extraSql: List<String>
    ) {
        // The schema fixture helper closes its database after the seed
        // insert, so this opens the existing v26 database again and adds the
        // remaining rows (tasks/collections/chat fixtures).
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(TEST_DATABASE_NAME)
                .callback(object : SupportSQLiteOpenHelper.Callback(version) {
                    override fun onCreate(database: SupportSQLiteDatabase) {
                        error("Database should already exist at version $version")
                    }

                    override fun onUpgrade(
                        database: SupportSQLiteDatabase,
                        oldVersion: Int,
                        newVersion: Int
                    ) {
                        error("Unexpected fixture migration $oldVersion to $newVersion")
                    }
                })
                .build()
        )
        try {
            helper.writableDatabase.use { database ->
                extraSql.forEach { database.execSQL(it) }
            }
        } finally {
            helper.close()
        }
    }

    private fun createDatabaseFromSchema(context: Context, version: Int, insertSql: String) {
        val schemaResource =
            "com.recora.app.data.local.database.AppDatabase/$version.json"
        val schemaText = javaClass.classLoader?.getResourceAsStream(schemaResource)?.use {
            it.bufferedReader().readText()
        }
        assertNotNull("Missing exported Room v$version schema resource", schemaText)
        val databaseSchema = JSONObject(schemaText!!).getJSONObject("database")
        val entities = databaseSchema.getJSONArray("entities")
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(TEST_DATABASE_NAME)
                .callback(object : SupportSQLiteOpenHelper.Callback(version) {
                    override fun onCreate(database: SupportSQLiteDatabase) {
                        for (index in 0 until entities.length()) {
                            val entity = entities.getJSONObject(index)
                            val tableName = entity.getString("tableName")
                            database.execSQL(
                                entity.getString("createSql").replace("\${TABLE_NAME}", tableName)
                            )
                            // A table without indexes has no "indices" key at all.
                            val indices = entity.optJSONArray("indices")
                            for (index in 0 until (indices?.length() ?: 0)) {
                                val createIndex = indices.getJSONObject(index).getString("createSql")
                                database.execSQL(createIndex.replace("\${TABLE_NAME}", tableName))
                            }
                        }
                        val setupQueries = databaseSchema.getJSONArray("setupQueries")
                        for (index in 0 until setupQueries.length()) {
                            database.execSQL(setupQueries.getString(index))
                        }
                    }

                    override fun onUpgrade(
                        database: SupportSQLiteDatabase,
                        oldVersion: Int,
                        newVersion: Int
                    ) {
                        error("Unexpected fixture migration $oldVersion to $newVersion")
                    }
                })
                .build()
        )
        try {
            helper.writableDatabase.use { database ->
                database.execSQL(insertSql)
            }
        } finally {
            helper.close()
        }
    }

    private companion object {
        const val TEST_DATABASE_NAME = "recora-migration-17-18"
    }
}
