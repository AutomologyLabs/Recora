package com.recora.app.data.local.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.recora.app.data.local.converters.TagListConverter
import com.recora.app.data.local.dao.MemoryDao
import com.recora.app.data.local.dao.TaskDao
import com.recora.app.data.local.entity.MemoryEntity
import com.recora.app.data.local.entity.TaskEntity

import com.recora.app.data.local.dao.CollectionDao
import com.recora.app.data.local.entity.CollectionEntity
import com.recora.app.data.local.entity.MemoryCollectionCrossRef

@Database(
    entities = [
        MemoryEntity::class,
        TaskEntity::class,
        CollectionEntity::class,
        MemoryCollectionCrossRef::class
    ],
    version = 30,
    exportSchema = true
)
@TypeConverters(TagListConverter::class, com.recora.app.data.local.converters.ActionListConverter::class, com.recora.app.data.local.converters.IntListConverter::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun memoryDao(): MemoryDao
    abstract fun taskDao(): TaskDao
    abstract fun collectionDao(): CollectionDao

    companion object {
        val MIGRATION_17_18 = object : androidx.room.migration.Migration(17, 18) {
            override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE memories ADD COLUMN sourceFingerprint TEXT")
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_memories_sourceFingerprint` " +
                        "ON `memories` (`sourceFingerprint`)"
                )
            }
        }

        val MIGRATION_18_19 = object : androidx.room.migration.Migration(18, 19) {
            override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE memories ADD COLUMN sourceModifiedAt INTEGER")
                database.execSQL("ALTER TABLE memories ADD COLUMN sourceSizeBytes INTEGER")
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_memories_originalMediaUri` " +
                        "ON `memories` (`originalMediaUri`)"
                )
            }
        }

        val MIGRATION_19_20 = object : androidx.room.migration.Migration(19, 20) {
            override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE memories ADD COLUMN ocrText TEXT")
                database.execSQL("ALTER TABLE memories ADD COLUMN ocrProcessorVersion TEXT")
            }
        }

        val MIGRATION_20_21 = object : androidx.room.migration.Migration(20, 21) {
            override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE memories ADD COLUMN embedding TEXT")
                database.execSQL("ALTER TABLE memories ADD COLUMN embeddingModelVersion TEXT")
            }
        }

        val MIGRATION_21_22 = object : androidx.room.migration.Migration(21, 22) {
            override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE memories ADD COLUMN userTitle TEXT")
                database.execSQL("ALTER TABLE memories ADD COLUMN sourceName TEXT")
            }
        }

        val MIGRATION_22_23 = object : androidx.room.migration.Migration(22, 23) {
            override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE memories ADD COLUMN videoFilePath TEXT")
            }
        }

        val MIGRATION_23_24 = object : androidx.room.migration.Migration(23, 24) {
            override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
                // Null means follow the global cloud-enrichment setting
                database.execSQL("ALTER TABLE memories ADD COLUMN allowCloudProcessing INTEGER")
            }
        }

        val MIGRATION_24_25 = object : androidx.room.migration.Migration(24, 25) {
            override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
                // Null means the item is not in the trash
                database.execSQL("ALTER TABLE memories ADD COLUMN trashedAt INTEGER")
            }
        }

        val MIGRATION_25_26 = object : androidx.room.migration.Migration(25, 26) {
            override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
                // Marks memories created by the capture observer so only they
                // trigger the tag-this-capture notification
                database.execSQL("ALTER TABLE memories ADD COLUMN isAutoCapture INTEGER NOT NULL DEFAULT 0")
            }
        }

        // Chat was removed from the product in v27. The chat tables are
        // dropped, and any chat session the user had saved as a memory keeps
        // its text: chatExport is folded into the (empty) userText column so
        // the transcript stays searchable through the normal indexing
        // pipeline. Rows whose userText already carries user-authored text
        // are left untouched, and the legacy `type`/`chatExport` columns stay
        // in the schema for backup compatibility.
        val MIGRATION_26_27 = object : androidx.room.migration.Migration(26, 27) {
            override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
                database.execSQL(
                    """
                    UPDATE memories SET userText = chatExport
                    WHERE type = 'CHAT'
                      AND chatExport IS NOT NULL AND TRIM(chatExport) != ''
                      AND (userText IS NULL OR TRIM(userText) = '')
                    """.trimIndent()
                )
                // Child table first: it holds the FK to chats
                database.execSQL("DROP TABLE IF EXISTS chat_messages")
                database.execSQL("DROP TABLE IF EXISTS chats")
            }
        }

        // The Hidden view was removed from the product. The flag is dropped,
        // so a memory that was hidden before becomes a normal memory again
        // instead of disappearing with the feature.
        val MIGRATION_27_28 = object : androidx.room.migration.Migration(27, 28) {
            override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE memories DROP COLUMN isHidden")
                // The source of the media decides whether it is a screenshot.
                // The memories that were enriched before that rule existed
                // keep the wrong label, so it is repaired here.
                database.execSQL(
                    """
                    UPDATE memories
                    SET aiTags = (
                        SELECT json_group_array(value) FROM (
                            SELECT value FROM json_each(memories.aiTags)
                            WHERE lower(value) <> 'screenshot'
                            UNION ALL
                            SELECT 'photo'
                            WHERE NOT EXISTS (
                                SELECT 1 FROM json_each(memories.aiTags)
                                WHERE lower(value) = 'photo'
                            )
                        )
                    )
                    WHERE aiTags IS NOT NULL
                      AND json_valid(aiTags)
                      AND $NOT_A_SCREENSHOT
                      AND EXISTS (
                          SELECT 1 FROM json_each(memories.aiTags)
                          WHERE lower(value) = 'screenshot'
                      )
                    """.trimIndent()
                )
                database.execSQL(
                    """
                    UPDATE memories
                    SET aiTitle = CASE
                        WHEN lower(aiTitle) = 'screenshot' THEN 'Photo'
                        WHEN lower(aiTitle) LIKE 'screenshot %' THEN 'Photo' || substr(aiTitle, 11)
                        ELSE aiTitle
                    END
                    WHERE aiTitle IS NOT NULL
                      AND (lower(aiTitle) = 'screenshot' OR lower(aiTitle) LIKE 'screenshot %')
                      AND $NOT_A_SCREENSHOT
                    """.trimIndent()
                )
            }
        }

        // Cloud AI is gone: every memory is enriched on the phone, so the
        // per-item cloud consent flag has no meaning any more and is dropped.
        val MIGRATION_28_29 = object : androidx.room.migration.Migration(28, 29) {
            override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE memories DROP COLUMN allowCloudProcessing")
            }
        }

        // The gallery loads a small preview instead of the full-size image, so
        // the memory keeps the thumbnail it was given. The gallery also reads
        // the live memories in one order, which the new index serves without
        // sorting the whole table.
        val MIGRATION_29_30 = object : androidx.room.migration.Migration(29, 30) {
            override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE memories ADD COLUMN thumbnailUri TEXT")
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_memories_trashedAt_creationTimestamp_id` " +
                        "ON `memories` (`trashedAt`, `creationTimestamp`, `id`)"
                )
            }
        }

        /**
         * The source of a memory proves that it is not a screenshot.
         *
         * A memory without a source name stays as it is: nothing proves
         * anything about it.
         */
        private const val NOT_A_SCREENSHOT =
            "sourceName IS NOT NULL AND NOT (" +
                "lower(sourceName) LIKE '%screenshot%' AND " +
                "lower(sourceName) NOT LIKE '%thumbnail%'" +
                ")"

        val MIGRATION_14_15 = object : androidx.room.migration.Migration(14, 15) {
            override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
                // Add imageUris column
                try {
                    database.execSQL("ALTER TABLE memories ADD COLUMN imageUris TEXT")
                    
                    // Migrate existing imageUri to imageUris as a JSON list
                    // We use a simple string concatenation assuming URIs don't contain double quotes
                    database.execSQL("UPDATE memories SET imageUris = '[\"' || imageUri || '\"]' WHERE imageUri IS NOT NULL AND imageUri != ''")
                } catch (e: Exception) {
                    android.util.Log.e("Migration_14_15", "Error migrating imageUris", e)
                }
            }
        }

        val MIGRATION_8_9 = object : androidx.room.migration.Migration(8, 9) {
            override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE memories ADD COLUMN bookmarkUrl TEXT")
                database.execSQL("ALTER TABLE memories ADD COLUMN bookmarkTitle TEXT")
                database.execSQL("ALTER TABLE memories ADD COLUMN bookmarkDescription TEXT")
                database.execSQL("ALTER TABLE memories ADD COLUMN bookmarkImageUrl TEXT")
                database.execSQL("ALTER TABLE memories ADD COLUMN bookmarkFaviconUrl TEXT")
            }
        }
        val MIGRATION_9_10 = object : androidx.room.migration.Migration(9, 10) {
            override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
                try {
                    database.execSQL("ALTER TABLE tasks ADD COLUMN creationTimestamp INTEGER NOT NULL DEFAULT 0")
                } catch (e: android.database.sqlite.SQLiteException) {
                    if (e.message?.contains("duplicate column name") == true) {
                        android.util.Log.w("Migration_9_10", "Column 'creationTimestamp' already exists. Skipping.")
                    } else {
                        throw e
                    }
                }
            }
        }
        val MIGRATION_10_11 = object : androidx.room.migration.Migration(10, 11) {
            override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
                // Add isApproved column to tasks, default to 1 (true) for existing tasks
                database.execSQL("ALTER TABLE tasks ADD COLUMN isApproved INTEGER NOT NULL DEFAULT 1")
                
                // Create collections table
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS `collections` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, 
                        `name` TEXT NOT NULL, 
                        `description` TEXT NOT NULL, 
                        `creationTimestamp` INTEGER NOT NULL
                    )
                """)
                
                // Create memory_collection_cross_ref table
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS `memory_collection_cross_ref` (
                        `memoryId` INTEGER NOT NULL, 
                        `collectionId` INTEGER NOT NULL, 
                        PRIMARY KEY(`memoryId`, `collectionId`),
                        FOREIGN KEY(`memoryId`) REFERENCES `memories`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION,
                        FOREIGN KEY(`collectionId`) REFERENCES `collections`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION
                    )
                """)
                
                // Create indices for cross ref
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_memory_collection_cross_ref_memoryId` ON `memory_collection_cross_ref` (`memoryId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_memory_collection_cross_ref_collectionId` ON `memory_collection_cross_ref` (`collectionId`)")
            }
        }

        val MIGRATION_11_12 = object : androidx.room.migration.Migration(11, 12) {
            override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
                // Add type, isRecurring, recurrenceRule to tasks if they don't exist
                // We use try-catch for each column to handle "duplicate column name" error 
                // which happens if user did a fresh install on v11 (which created table with these columns)
                // but DB version was 11, so now going to 12 checks this migration.

                val columns = listOf(
                    "ALTER TABLE tasks ADD COLUMN type TEXT NOT NULL DEFAULT 'TODO'",
                    "ALTER TABLE tasks ADD COLUMN isRecurring INTEGER NOT NULL DEFAULT 0",
                    "ALTER TABLE tasks ADD COLUMN recurrenceRule TEXT",
                    "ALTER TABLE tasks ADD COLUMN status TEXT NOT NULL DEFAULT 'PENDING'",
                    "ALTER TABLE tasks ADD COLUMN priority TEXT NOT NULL DEFAULT 'MEDIUM'"
                )

                for (sql in columns) {
                    try {
                        database.execSQL(sql)
                    } catch (e: android.database.sqlite.SQLiteException) {
                        // Check for duplicate column error (message varies by SQLite version/device, but usually contains "duplicate column name")
                        if (e.message?.contains("duplicate column name") == true) {
                            android.util.Log.w("Migration_11_12", "Column already exists, skipping: ${e.message}")
                        } else {
                            // Re-throw other errors
                            throw e
                        }
                    }
                }
            }
        }

        val MIGRATION_12_13 = object : androidx.room.migration.Migration(12, 13) {
            override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
                // Create chats table
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS `chats` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, 
                        `title` TEXT NOT NULL, 
                        `summary` TEXT, 
                        `timestamp` INTEGER NOT NULL, 
                        `isSavedAsMemory` INTEGER NOT NULL
                    )
                """)

                // Create chat_messages table
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS `chat_messages` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, 
                        `chatId` INTEGER NOT NULL, 
                        `role` TEXT NOT NULL, 
                        `content` TEXT NOT NULL, 
                        `timestamp` INTEGER NOT NULL, 
                        FOREIGN KEY(`chatId`) REFERENCES `chats`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """)

                // Create index for chat_messages
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_chat_messages_chatId` ON `chat_messages` (`chatId`)")

                // Add columns to memories table
                try {
                    database.execSQL("ALTER TABLE memories ADD COLUMN type TEXT NOT NULL DEFAULT 'MEMORY'")
                    database.execSQL("ALTER TABLE memories ADD COLUMN chatExport TEXT")
                } catch (e: android.database.sqlite.SQLiteException) {
                    if (e.message?.contains("duplicate column name") == true) {
                        android.util.Log.w("Migration_12_13", "Column already exists, skipping: ${e.message}")
                    } else {
                        throw e
                    }
                }
            }
        }

        val MIGRATION_13_14 = object : androidx.room.migration.Migration(13, 14) {
            override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
                // Add media columns to chat_messages table
                try {
                    database.execSQL("ALTER TABLE chat_messages ADD COLUMN audioFilePath TEXT")
                    database.execSQL("ALTER TABLE chat_messages ADD COLUMN imageUri TEXT")
                } catch (e: android.database.sqlite.SQLiteException) {
                    if (e.message?.contains("duplicate column name") == true) {
                        android.util.Log.w("Migration_13_14", "Column already exists, skipping: ${e.message}")
                    } else {
                        throw e
                    }
                }
            }
        }

        val MIGRATION_15_16 = object : androidx.room.migration.Migration(15, 16) {
            override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
                // Add displayedMemoryIds column to chat_messages table
                try {
                    database.execSQL("ALTER TABLE chat_messages ADD COLUMN displayedMemoryIds TEXT")
                } catch (e: android.database.sqlite.SQLiteException) {
                    if (e.message?.contains("duplicate column name") == true) {
                        android.util.Log.w("Migration_15_16", "Column already exists, skipping: ${e.message}")
                    } else {
                        throw e
                    }
                }
            }
        }

        val MIGRATION_16_17 = object : androidx.room.migration.Migration(16, 17) {
            override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
                // Add originalMediaUri column
                try {
                    database.execSQL("ALTER TABLE memories ADD COLUMN originalMediaUri TEXT")
                } catch (e: android.database.sqlite.SQLiteException) {
                    if (e.message?.contains("duplicate column name") == true) {
                        android.util.Log.w("Migration_16_17", "Column originalMediaUri already exists. Skipping.")
                    } else {
                        throw e
                    }
                }
            }
        }
    }
}
