package com.example.recora.data.local.database

import android.database.Cursor
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppDatabaseMigrationTest {
    private val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory()
    )

    @Test
    fun migration17To18PreservesMemoryAndAddsFingerprintIndex() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase(TEST_DATABASE_NAME)
        try {
            helper.createDatabase(TEST_DATABASE_NAME, 17).use { database ->
                database.execSQL(
                    """INSERT INTO memories
                        (id, userText, originalMediaUri, creationTimestamp, status, isHidden, type)
                        VALUES (42, 'keep original', 'content://media/images/7', 123456, 'COMPLETED', 0, 'MEMORY')"""
                )
            }

            helper.runMigrationsAndValidate(
                TEST_DATABASE_NAME,
                18,
                true,
                AppDatabase.MIGRATION_17_18
            ).use { database ->
                database.query(
                    "SELECT userText, originalMediaUri, contentFingerprint FROM memories WHERE id = 42"
                ).use { cursor: Cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("keep original", cursor.getString(0))
                    assertEquals("content://media/images/7", cursor.getString(1))
                    assertTrue(cursor.isNull(2))
                }
                database.query("PRAGMA index_list(memories)").use { cursor ->
                    var hasFingerprintIndex = false
                    while (cursor.moveToNext()) {
                        if (cursor.getString(cursor.getColumnIndexOrThrow("name")) ==
                            "index_memories_contentFingerprint"
                        ) {
                            hasFingerprintIndex = true
                        }
                    }
                    assertTrue(hasFingerprintIndex)
                }
            }
        } finally {
            context.deleteDatabase(TEST_DATABASE_NAME)
        }
    }

    private companion object {
        const val TEST_DATABASE_NAME = "recora-migration-17-18"
    }
}
