package com.recora.app.data.local.database

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import org.json.JSONObject
import org.junit.Assert.assertEquals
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
                AppDatabase.MIGRATION_25_26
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
            ).addMigrations(AppDatabase.MIGRATION_18_19, AppDatabase.MIGRATION_19_20, AppDatabase.MIGRATION_20_21, AppDatabase.MIGRATION_21_22, AppDatabase.MIGRATION_22_23, AppDatabase.MIGRATION_23_24, AppDatabase.MIGRATION_24_25, AppDatabase.MIGRATION_25_26).build()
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
            ).addMigrations(AppDatabase.MIGRATION_19_20, AppDatabase.MIGRATION_20_21, AppDatabase.MIGRATION_21_22, AppDatabase.MIGRATION_22_23, AppDatabase.MIGRATION_23_24, AppDatabase.MIGRATION_24_25, AppDatabase.MIGRATION_25_26).build()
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
            ).addMigrations(AppDatabase.MIGRATION_20_21, AppDatabase.MIGRATION_21_22, AppDatabase.MIGRATION_22_23, AppDatabase.MIGRATION_23_24, AppDatabase.MIGRATION_24_25, AppDatabase.MIGRATION_25_26).build()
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
            ).addMigrations(AppDatabase.MIGRATION_21_22, AppDatabase.MIGRATION_22_23, AppDatabase.MIGRATION_23_24, AppDatabase.MIGRATION_24_25, AppDatabase.MIGRATION_25_26).build()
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
            ).addMigrations(AppDatabase.MIGRATION_22_23, AppDatabase.MIGRATION_23_24, AppDatabase.MIGRATION_24_25, AppDatabase.MIGRATION_25_26).build()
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
    fun migration23To24PreservesVideoAndAddsCloudConsentColumn() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase(TEST_DATABASE_NAME)
        try {
            createDatabaseFromSchema(
                context,
                version = 23,
                insertSql = """INSERT INTO memories
                    (id, userText, originalMediaUri, videoFilePath, creationTimestamp, status, isHidden, type)
                    VALUES (48, 'preserve consent baseline', 'content://media/video/13',
                        'videos/VID_2.mp4', 123462, 'COMPLETED', 0, 'MEMORY')"""
            )

            val roomDatabase = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                TEST_DATABASE_NAME
            ).addMigrations(AppDatabase.MIGRATION_23_24, AppDatabase.MIGRATION_24_25, AppDatabase.MIGRATION_25_26).build()
            try {
                val database = roomDatabase.openHelper.writableDatabase
                database.query(
                    "SELECT videoFilePath, allowCloudProcessing FROM memories WHERE id = 48"
                ).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("videos/VID_2.mp4", cursor.getString(0))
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
    fun migration24To25PreservesConsentAndAddsTrashColumn() {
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
            ).addMigrations(AppDatabase.MIGRATION_24_25, AppDatabase.MIGRATION_25_26).build()
            try {
                val database = roomDatabase.openHelper.writableDatabase
                database.query(
                    "SELECT userText, allowCloudProcessing, trashedAt FROM memories WHERE id = 49"
                ).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("preserve trash baseline", cursor.getString(0))
                    assertEquals(1, cursor.getInt(1))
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
            ).addMigrations(AppDatabase.MIGRATION_25_26).build()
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
                            val indices = entity.getJSONArray("indices")
                            for (index in 0 until indices.length()) {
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
