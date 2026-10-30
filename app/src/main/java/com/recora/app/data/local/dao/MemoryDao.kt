package com.recora.app.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.recora.app.data.local.entity.MemoryEntity
import com.recora.app.data.local.model.PulseMemory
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

    @Query("SELECT * FROM memories WHERE isHidden = 0 AND trashedAt IS NULL ORDER BY creationTimestamp DESC, id DESC")
    fun getAllMemories(): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories WHERE trashedAt IS NULL ORDER BY creationTimestamp DESC, id DESC")
    fun getAllMemoriesIncludingHidden(): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories ORDER BY creationTimestamp DESC")
    fun getAllMemoriesForExport(): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories WHERE trashedAt IS NOT NULL ORDER BY trashedAt DESC")
    fun getTrashedMemories(): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories WHERE isHidden = 1 AND trashedAt IS NULL ORDER BY creationTimestamp DESC, id DESC")
    fun getHiddenMemories(): Flow<List<MemoryEntity>>

    /**
     * Ids of the live memories that come before the given one in gallery
     * order (newest first). Bounded on purpose: the viewer pages through the
     * gallery without loading the whole library.
     */
    @Query("""
        SELECT id FROM memories
        WHERE isHidden = 0 AND trashedAt IS NULL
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
        WHERE isHidden = 0 AND trashedAt IS NULL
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

    @Query("SELECT * FROM memories WHERE id IN (:ids) AND isHidden = 0 AND trashedAt IS NULL")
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
        AND m.isHidden = 0
        AND m.trashedAt IS NULL
        ORDER BY t.dueDate ASC, t.dueTime ASC
        LIMIT 10
    """)
    suspend fun getPulseMemories(currentDate: String): List<com.recora.app.data.local.model.PulseMemory>

    @Query("SELECT creationTimestamp FROM memories WHERE isHidden = 0 AND trashedAt IS NULL")
    fun getAllCreationTimestamps(): Flow<List<Long>>
}

/** Lightweight projection for source-reconciliation sweeps. */
data class MediaStoreSourceRef(val id: Int, val originalMediaUri: String)
