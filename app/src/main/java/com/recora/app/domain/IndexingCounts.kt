package com.recora.app.domain

import com.recora.app.data.local.entity.MemoryEntity

/**
 * Indexing progress across the library: how many memories are waiting, being
 * processed, already indexed, or failed (and therefore not searchable yet).
 */
data class IndexingCounts(
    val queued: Int = 0,
    val processing: Int = 0,
    val indexed: Int = 0,
    val failed: Int = 0
) {
    /** Items that are not searchable yet. */
    val outstanding: Int get() = queued + processing + failed

    val hasFailed: Boolean get() = failed > 0

    companion object {
        fun from(memories: List<MemoryEntity>): IndexingCounts = IndexingCounts(
            queued = memories.count { it.status == "PENDING" },
            processing = memories.count { it.status == "PROCESSING" },
            indexed = memories.count { it.status == "COMPLETED" },
            failed = memories.count { it.status == "FAILED" }
        )
    }
}
