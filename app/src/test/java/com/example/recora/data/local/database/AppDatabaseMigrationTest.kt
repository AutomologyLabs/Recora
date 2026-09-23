package com.example.recora.data.local.database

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
    fun migration17To18PreservesMemoryAndAddsFingerprintIndex() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase(TEST_DATABASE_NAME)
        try {
            createVersion17Database(context)

            val roomDatabase = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                TEST_DATABASE_NAME
            ).addMigrations(AppDatabase.MIGRATION_17_18).build()
            try {
                val database = roomDatabase.openHelper.writableDatabase
                database.query(
                    "SELECT userText, originalMediaUri, sourceFingerprint FROM memories WHERE id = 42"
                ).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("keep original", cursor.getString(0))
                    assertEquals("content://media/images/7", cursor.getString(1))
                    assertTrue(cursor.isNull(2))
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

    private fun createVersion17Database(context: Context) {
        val schemaResource = "com.example.recora.data.local.database.AppDatabase/17.json"
        val schemaText = javaClass.classLoader?.getResourceAsStream(schemaResource)?.use {
            it.bufferedReader().readText()
        }
        assertNotNull("Missing exported Room v17 schema resource", schemaText)
        val databaseSchema = JSONObject(schemaText!!).getJSONObject("database")
        val entities = databaseSchema.getJSONArray("entities")
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(TEST_DATABASE_NAME)
                .callback(object : SupportSQLiteOpenHelper.Callback(17) {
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
                database.execSQL(
                    """INSERT INTO memories
                        (id, userText, originalMediaUri, creationTimestamp, status, isHidden, type)
                        VALUES (42, 'keep original', 'content://media/images/7', 123456, 'COMPLETED', 0, 'MEMORY')"""
                )
            }
        } finally {
            helper.close()
        }
    }

    private companion object {
        const val TEST_DATABASE_NAME = "recora-migration-17-18"
    }
}
