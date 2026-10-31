package com.recora.app.importer

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Holds the staged image URIs of an import that is still in flight.
 *
 * The list is written to app-private storage so it survives process death.
 * Navigation routes only carry the image count, never the URI list itself.
 */
@Singleton
class PendingImportStore @Inject constructor(
    @ApplicationContext private val context: Context
) {

    private val file: File
        get() = File(context.filesDir, FILE_NAME)

    /** Stores the staged URIs, replacing any previous pending import. */
    suspend fun put(uris: List<String>) = withContext(Dispatchers.IO) {
        if (uris.isEmpty()) {
            file.delete()
        } else {
            file.writeText(uris.joinToString("\n"))
        }
    }

    /** Reads the staged URIs of the pending import, in selection order. */
    suspend fun get(): List<String> = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext emptyList()
        try {
            file.readLines().map { it.trim() }.filter { it.isNotEmpty() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Drops the pending import, for example after it was consumed. */
    suspend fun clear() = withContext(Dispatchers.IO) {
        file.delete()
        Unit
    }

    private companion object {
        const val FILE_NAME = "pending_import.txt"
    }
}
