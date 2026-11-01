package com.recora.app.ui

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Base64
import java.io.File

/**
 * Helpers for the device tests that read and seed the app database.
 *
 * The app watches the gallery on its own and indexes new photos as memories
 * of its own, and an import of content that is already known is skipped by
 * design. Both would hide the result of an import, so the tests start from
 * an empty memory table.
 */
object ImportTestSupport {

    /** The imported memories, oldest first. */
    fun importedMemories(context: Context): List<Triple<Int, String?, String?>> =
        open(context)?.use { db ->
            db.rawQuery(
                "select id, imageUris, isAutoCapture from memories " +
                    "where isAutoCapture = 0 order by id",
                null
            ).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add(Triple(cursor.getInt(0), cursor.getString(1), cursor.getString(2)))
                    }
                }
            }
        } ?: emptyList()

    /** Removes every memory, so an import is not skipped as a duplicate. */
    fun clearMemories(context: Context) {
        open(context)?.use { db -> db.execSQL("delete from memories") }
    }

    /**
     * Fills the gallery with plain memories, so the grid can be scrolled.
     *
     * The gesture tests need a grid that is longer than the screen; without
     * content there is nothing to scroll and the check would be meaningless.
     */
    fun seedMemories(context: Context, count: Int) {
        val image = seedImage(context)
        val now = System.currentTimeMillis()
        val db = open(context) ?: error("the app has no database yet")
        db.use {
            repeat(count) { index ->
                db.execSQL(
                    "insert into memories " +
                        "(userText, imageUri, imageUris, isAutoCapture, " +
                        "creationTimestamp, status, isHidden, type) " +
                        "values (?, ?, ?, 0, ?, 'COMPLETED', 0, 'MEMORY')",
                    arrayOf<Any>(
                        "seeded memory ${index + 1}",
                        image,
                        "[\"$image\"]",
                        now - index * 60_000L
                    )
                )
            }
        }
    }

    /**
     * The app database, opened in the journal mode the app itself uses.
     *
     * The app keeps the database open in WAL mode, so a test connection has
     * to use WAL as well; otherwise the switch of the journal mode needs a
     * lock the app is holding and every write fails.
     */
    private fun open(context: Context): SQLiteDatabase? {
        val path = context.getDatabasePath("recora_db")
        if (!path.exists()) return null
        val params = SQLiteDatabase.OpenParams.Builder()
            .setJournalMode("WAL")
            .build()
        return SQLiteDatabase.openDatabase(path, params)
    }

    /** A tiny image in the app's own storage, so the cards show content. */
    private fun seedImage(context: Context): String {
        val file = File(context.filesDir, "images/seed.png")
        if (!file.exists()) {
            file.parentFile?.mkdirs()
            file.writeBytes(Base64.decode(TINY_PNG, Base64.DEFAULT))
        }
        return file.toURI().toString()
    }

    /** A one pixel PNG. */
    private const val TINY_PNG =
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg=="
}
