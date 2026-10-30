package com.recora.app.data.local.dao

import androidx.room.*
import com.recora.app.data.local.entity.CollectionEntity
import com.recora.app.data.local.entity.MemoryCollectionCrossRef
import com.recora.app.data.local.entity.MemoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CollectionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCollection(collection: CollectionEntity): Long

    @Query("SELECT * FROM collections ORDER BY creationTimestamp DESC")
    fun getAllCollections(): Flow<List<CollectionEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addMemoryToCollection(crossRef: MemoryCollectionCrossRef)

    @Delete
    suspend fun removeMemoryFromCollection(crossRef: MemoryCollectionCrossRef)

    @Transaction
    @Query("""
        SELECT memories.* FROM memories 
        INNER JOIN memory_collection_cross_ref ON memories.id = memory_collection_cross_ref.memoryId 
        WHERE memory_collection_cross_ref.collectionId = :collectionId
          AND memories.trashedAt IS NULL AND memories.isHidden = 0
        ORDER BY creationTimestamp DESC, id DESC
    """)
    fun getMemoriesForCollection(collectionId: Int): Flow<List<MemoryEntity>>

    /**
     * Ids of the collection memories that come before the given one in the
     * collection order. Bounded, so a collection never has to be loaded whole.
     */
    @Query("""
        SELECT m.id FROM memories m
        INNER JOIN memory_collection_cross_ref c ON m.id = c.memoryId
        WHERE c.collectionId = :collectionId AND m.trashedAt IS NULL AND m.isHidden = 0
          AND (m.creationTimestamp > :timestamp OR (m.creationTimestamp = :timestamp AND m.id > :id))
        ORDER BY m.creationTimestamp DESC, m.id DESC
        LIMIT :limit
    """)
    suspend fun getCollectionMemoryIdsBefore(
        collectionId: Int,
        timestamp: Long,
        id: Int,
        limit: Int
    ): List<Int>

    /** Ids of the collection memories that come after the given one. */
    @Query("""
        SELECT m.id FROM memories m
        INNER JOIN memory_collection_cross_ref c ON m.id = c.memoryId
        WHERE c.collectionId = :collectionId AND m.trashedAt IS NULL AND m.isHidden = 0
          AND (m.creationTimestamp < :timestamp OR (m.creationTimestamp = :timestamp AND m.id < :id))
        ORDER BY m.creationTimestamp DESC, m.id DESC
        LIMIT :limit
    """)
    suspend fun getCollectionMemoryIdsAfter(
        collectionId: Int,
        timestamp: Long,
        id: Int,
        limit: Int
    ): List<Int>

    /** Capture time of one memory, used as the collection ordering key. */
    @Query("SELECT creationTimestamp FROM memories WHERE id = :id")
    suspend fun getCreationTimestamp(id: Int): Long?

    @Query("DELETE FROM collections WHERE id = :collectionId")
    suspend fun deleteCollection(collectionId: Int)
    
    @Query("SELECT * FROM collections WHERE name = :name LIMIT 1")
    suspend fun getCollectionByName(name: String): CollectionEntity?

    /** Backup: list every collection eagerly (one-shot, not Flow). */
    @Query("SELECT * FROM collections ORDER BY id ASC")
    suspend fun getAllCollectionsRaw(): List<CollectionEntity>

    /** Backup: list every memory↔collection link. */
    @Query("SELECT * FROM memory_collection_cross_ref")
    suspend fun getAllCrossRefs(): List<MemoryCollectionCrossRef>
}
