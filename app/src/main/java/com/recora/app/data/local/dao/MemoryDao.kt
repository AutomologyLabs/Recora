package com.recora.app.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.recora.app.data.local.entity.MemoryEntity
import com.recora.app.data.local.model.GalleryMemory
import com.recora.app.data.local.model.PulseMemory
import com.recora.app.data.local.model.RelatedMemory
import com.recora.app.data.local.model.SearchDocumentRow
import kotlinx.coroutines.flow.Flow

@Dao
interface MemoryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMemory(memory: MemoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMemories(memories: List<MemoryEntity>): List<Long>


    @Update
    suspend fun updateMemory(memory: MemoryEntity)

    @Delete
    suspend fun deleteMemory(memory: MemoryEntity)

    @Query("SELECT * FROM memories WHERE trashedAt IS NULL ORDER BY creationTimestamp DESC, id DESC")
    fun getAllMemories(): Flow<List<MemoryEntity>>

    /**
     * The gallery listing.
     *
     * Only the columns a tile needs are read: the embedding, the OCR text and
     * the chat export stay in the database, so the gallery never loads them.
     */
    @Query("""
        SELECT id, imageUri, imageUris, audioFilePath, userText, userTitle, aiTitle, aiSummary,
               aiTags, aiAudioTranscription, bookmarkUrl, bookmarkTitle, bookmarkImageUrl,
               sourceName, thumbnailUri, creationTimestamp, status, type
        FROM memories
        WHERE trashedAt IS NULL
        ORDER BY creationTimestamp DESC, id DESC
    """)
    fun getGalleryMemories(): Flow<List<GalleryMemory>>

    /** The same listing for the trash, where the items are ordered by when they were trashed. */
    @Query("""
        SELECT id, imageUri, imageUris, audioFilePath, userText, userTitle, aiTitle, aiSummary,
               aiTags, aiAudioTranscription, bookmarkUrl, bookmarkTitle, bookmarkImageUrl,
               sourceName, thumbnailUri, creationTimestamp, status, type
        FROM memories
        WHERE trashedAt IS NOT NULL
        ORDER BY trashedAt DESC
    """)
    fun getTrashedGalleryMemories(): Flow<List<GalleryMemory>>

    /** The fields the related-memories list of the detail screen needs. */
    @Query("""
        SELECT id, imageUri, userTitle, aiTitle, sourceName, aiTags, embedding
        FROM memories
        WHERE trashedAt IS NULL
    """)
    fun getRelatedMemories(): Flow<List<RelatedMemory>>

    /**
     * The searchable text of the live memories.
     *
     * The rows are read while a search is active; the prepared words and the
     * decoded embeddings are cached, so a new query does not rebuild them.
     */
    @Query("""
        SELECT id, userTitle, aiTitle, sourceName, userText, aiSummary, ocrText, aiTags, type, embedding
        FROM memories
        WHERE trashedAt IS NULL
    """)
    fun getSearchDocuments(): Flow<List<SearchDocumentRow>>

    /** The live memories whose image has no thumbnail yet. */
    @Query("""
        SELECT id, imageUri FROM memories
        WHERE trashedAt IS NULL AND imageUri IS NOT NULL AND thumbnailUri IS NULL
    """)
    suspend fun getMemoriesWithoutThumbnail(): List<ThumbnailRef>

    /**
     * Writes the preview of one memory.
     *
     * Only the preview column is touched: the row may have been written by
     * another worker while the preview was generated.
     */
    @Query("UPDATE memories SET thumbnailUri = :thumbnailUri WHERE id = :id")
    suspend fun updateThumbnailUri(id: Int, thumbnailUri: String)

    /**
     * The live memories that still wait for their enrichment.
     *
     * The worker drains these rows; it must not read the whole library to
     * find them.
     */
    @Query("""
        SELECT * FROM memories
        WHERE trashedAt IS NULL AND (status = 'PENDING' OR status = 'FAILED')
    """)
    suspend fun getPendingMemories(): List<MemoryEntity>

    /**
     * The source references of the live memories, used by the capture
     * backfill scan.
     */
    @Query("""
        SELECT id, originalMediaUri, sourceModifiedAt, sourceSizeBytes, status
        FROM memories
        WHERE trashedAt IS NULL
    """)
    suspend fun getLiveMemorySources(): List<MemorySourceRef>

    @Query("SELECT * FROM memories ORDER BY creationTimestamp DESC")
    fun getAllMemoriesForExport(): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories WHERE trashedAt IS NOT NULL ORDER BY trashedAt DESC")
    fun getTrashedMemories(): Flow<List<MemoryEntity>>

    /**
     * Ids of the live memories that come before the given one in gallery
     * order (newest first). Bounded on purpose: the viewer pages through the
     * gallery without loading the whole library.
     */
    @Query("""
        SELECT id FROM memories
        WHERE trashedAt IS NULL
          AND (creationTimestamp > :timestamp OR (creationTimestamp = :timestamp AND id > :id))
        ORDER BY creationTimestamp DESC, id DESC
        LIMIT :limit
    """)
    suspend fun getMemoryIdsBefore(timestamp: Long, id: Int, limit: Int): List<Int>

    /**
     * Ids of the live memories that come after the given one in gallery order.
     */
    @Query("""
        SELECT id FROM memories
        WHERE trashedAt IS NULL
          AND (creationTimestamp < :timestamp OR (creationTimestamp = :timestamp AND id < :id))
        ORDER BY creationTimestamp DESC, id DESC
        LIMIT :limit
    """)
    suspend fun getMemoryIdsAfter(timestamp: Long, id: Int, limit: Int): List<Int>

    /** Capture time of one memory, used as the gallery ordering key. */
    @Query("SELECT creationTimestamp FROM memories WHERE id = :id")
    suspend fun getCreationTimestamp(id: Int): Long?

    /**
     * Live memories whose source is a MediaStore row. Used to reconcile the
     * library when the user deletes captures outside Recora: a missing
     * MediaStore row means the memory must move to trash instead of being
     * read and re-processed forever. Only external-volume rows are matched;
     * photo-picker grants and other apps' providers are excluded so an
     * expired grant can never trash a memory.
     */
    @Query("SELECT id, originalMediaUri FROM memories WHERE trashedAt IS NULL AND originalMediaUri LIKE 'content://media/external/%'")
    suspend fun getLiveMemoriesWithMediaStoreSources(): List<MediaStoreSourceRef>

    @Query("UPDATE memories SET trashedAt = :timestamp WHERE id = :id AND trashedAt IS NULL")
    suspend fun moveToTrash(id: Int, timestamp: Long): Int

    @Query("UPDATE memories SET trashedAt = NULL WHERE id = :id")
    suspend fun restoreFromTrash(id: Int): Int

    @Query("SELECT * FROM memories WHERE id = :id")
    fun getMemoryById(id: Int): Flow<MemoryEntity?>

    @Query("SELECT * FROM memories WHERE id IN (:ids) AND trashedAt IS NULL")
    fun getMemoriesByIds(ids: List<Int>): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories WHERE originalMediaUri = :uri")
    suspend fun getMemoriesByOriginalUri(uri: String): List<MemoryEntity>

    @Query("SELECT * FROM memories WHERE sourceFingerprint = :fingerprint")
    suspend fun getMemoriesBySourceFingerprint(fingerprint: String): List<MemoryEntity>

    @Query("UPDATE memories SET status = 'PROCESSING' WHERE id = :id AND (status = 'PENDING' OR status = 'FAILED')")
    suspend fun markAsProcessing(id: Int): Int

    @Query("UPDATE memories SET status = 'PENDING' WHERE status = 'PROCESSING'")
    suspend fun reclaimInterruptedProcessing(): Int

    @Query("""
        SELECT m.*, t.dueDate as taskDueDate, t.dueTime as taskDueTime 
        FROM memories as m
        INNER JOIN tasks as t ON m.id = t.memoryId
        WHERE t.dueDate >= :currentDate
        AND t.isCompleted = 0
        AND m.trashedAt IS NULL
        ORDER BY t.dueDate ASC, t.dueTime ASC
        LIMIT 10
    """)
    suspend fun getPulseMemories(currentDate: String): List<com.recora.app.data.local.model.PulseMemory>

    @Query("SELECT creationTimestamp FROM memories WHERE trashedAt IS NULL")
    fun getAllCreationTimestamps(): Flow<List<Long>>
}

/** Lightweight projection for source-reconciliation sweeps. */
data class MediaStoreSourceRef(val id: Int, val originalMediaUri: String)

/** Lightweight projection for the thumbnail backfill. */
data class ThumbnailRef(val id: Int, val imageUri: String?)

/** Lightweight projection for the capture backfill scan. */
data class MemorySourceRef(
    val id: Int,
    val originalMediaUri: String?,
    val sourceModifiedAt: Long?,
    val sourceSizeBytes: Long?,
    val status: String
)
