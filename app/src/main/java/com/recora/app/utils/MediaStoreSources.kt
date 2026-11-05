package com.recora.app.utils

/**
 * The MediaStore ids of one collection, ready to be asked for in one query.
 */
data class MediaStoreIdGroup(
    val collectionUri: String,
    val ids: List<Long>
)

/** How many ids one MediaStore query may ask for. */
const val MEDIA_STORE_BATCH_SIZE = 200

/**
 * Keeps the source sweep from running again right after it ran.
 *
 * A burst of screenshots is one group of captures: it must not start one
 * sweep per capture.
 */
internal class SourceSweepThrottle(private val intervalMs: Long) {
    private var lastRunAt = 0L

    /** True when the sweep may run now. */
    fun shouldRun(now: Long): Boolean =
        lastRunAt == 0L || now - lastRunAt >= intervalMs

    /** Remembers the time of a sweep that ran. */
    fun markRun(now: Long) {
        lastRunAt = now
    }
}

/**
 * The collection of a MediaStore uri: everything before the media id, e.g.
 * `content://media/external/images/media` for
 * `content://media/external/images/media/42`.
 */
fun mediaStoreCollection(uri: String): String? {
    val separator = uri.lastIndexOf('/')
    if (separator <= 0 || separator == uri.length - 1) return null
    return uri.substring(0, separator)
}

/** The media id of a MediaStore uri. */
fun mediaStoreId(uri: String): Long? {
    val separator = uri.lastIndexOf('/')
    if (separator <= 0 || separator == uri.length - 1) return null
    return uri.substring(separator + 1).toLongOrNull()
}

/**
 * Groups the MediaStore references of the live memories by their collection,
 * so many ids can be asked for in one query instead of one query per memory.
 */
fun groupMediaStoreIds(references: List<Pair<Int, String>>): List<MediaStoreIdGroup> {
    val groups = LinkedHashMap<String, MutableList<Long>>()
    references.forEach { (_, uri) ->
        val collection = mediaStoreCollection(uri) ?: return@forEach
        val id = mediaStoreId(uri) ?: return@forEach
        groups.getOrPut(collection) { mutableListOf() }.add(id)
    }
    return groups.map { (collection, ids) -> MediaStoreIdGroup(collection, ids.distinct()) }
}

/** Splits the ids into chunks of at most [batchSize] entries. */
fun chunkIds(ids: List<Long>, batchSize: Int = MEDIA_STORE_BATCH_SIZE): List<List<Long>> {
    if (ids.isEmpty()) return emptyList()
    return ids.chunked(batchSize)
}

/**
 * The memories whose MediaStore source row is gone.
 *
 * `existingByCollection` holds the ids that are still in each collection. A
 * collection that is not in the map could not be read - a missing permission
 * or a MediaStore failure - and nothing is trashed for it.
 */
fun missingSourceMemoryIds(
    references: List<Pair<Int, String>>,
    existingByCollection: Map<String, Set<Long>>
): List<Int> {
    val missing = mutableListOf<Int>()
    references.forEach { (memoryId, uri) ->
        val collection = mediaStoreCollection(uri) ?: return@forEach
        val id = mediaStoreId(uri) ?: return@forEach
        val existing = existingByCollection[collection] ?: return@forEach
        if (id !in existing) missing.add(memoryId)
    }
    return missing
}
