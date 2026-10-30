package com.recora.app.domain

/**
 * The bounded slice of a browsing list the viewer keeps in memory.
 *
 * [ids] are in context order; [anchorIndex] points at the memory the viewer
 * was opened on, or -1 when that memory is gone.
 */
data class ViewerWindow(
    val ids: List<Int>,
    val anchorIndex: Int,
    val hasMoreBefore: Boolean,
    val hasMoreAfter: Boolean
) {
    val anchorId: Int? get() = ids.getOrNull(anchorIndex)

    companion object {
        val EMPTY = ViewerWindow(emptyList(), -1, false, false)
    }
}

/** A chunk of neighbouring ids and whether the list continues behind it. */
data class ViewerChunk(val ids: List<Int>, val hasMore: Boolean)

/**
 * Neighbour lookup for a browsing context.
 *
 * Database-backed contexts resolve the neighbours with bounded queries; a
 * context whose order is known up front (a search) returns the whole order
 * once and derives the neighbours from it.
 */
interface ViewerOrderSource {
    /** The full ordered id list, or null when the order lives in the database. */
    suspend fun orderedIds(): List<Int>?

    /** The ids that come before [memoryId] in the context order. */
    suspend fun idsBefore(memoryId: Int, limit: Int): ViewerChunk

    /** The ids that come after [memoryId] in the context order. */
    suspend fun idsAfter(memoryId: Int, limit: Int): ViewerChunk
}

/**
 * Resolves the bounded window of a browsing context and grows it when the
 * user pages past its edge.
 */
object ViewerWindowResolver {

    /** Neighbours kept on each side of the current item. */
    const val RADIUS = 25

    /** Upper bound of the ids the viewer holds in memory at once. */
    const val MAX_WINDOW = 100

    /**
     * Builds the window around the context's memory. A memory that no longer
     * exists yields an empty window, which the caller turns into the
     * single-item fallback.
     */
    suspend fun resolve(context: ViewerContext, source: ViewerOrderSource): ViewerWindow {
        val ordered = source.orderedIds()
        if (ordered != null) {
            val anchor = ordered.indexOf(context.memoryId)
            if (anchor < 0) return ViewerWindow.EMPTY
            val start = (anchor - RADIUS).coerceAtLeast(0)
            val end = (anchor + RADIUS + 1).coerceAtMost(ordered.size)
            return ViewerWindow(
                ids = ordered.subList(start, end).toList(),
                anchorIndex = anchor - start,
                hasMoreBefore = start > 0,
                hasMoreAfter = end < ordered.size
            )
        }

        val before = source.idsBefore(context.memoryId, RADIUS)
        val after = source.idsAfter(context.memoryId, RADIUS)
        val ids = buildList {
            addAll(before.ids)
            add(context.memoryId)
            addAll(after.ids)
        }
        return ViewerWindow(
            ids = ids,
            anchorIndex = before.ids.size,
            hasMoreBefore = before.hasMore,
            hasMoreAfter = after.hasMore
        )
    }

    /**
     * Grows the window by one chunk. [forward] extends towards the end of the
     * list; otherwise the window grows towards its start.
     *
     * [currentId] is the memory the user is looking at. It always stays in
     * the window, so a long paging session slides the window instead of
     * growing it without bound.
     */
    suspend fun extend(
        window: ViewerWindow,
        source: ViewerOrderSource,
        forward: Boolean,
        currentId: Int? = null
    ): ViewerWindow {
        if (window.ids.isEmpty()) return window
        return if (forward) {
            if (!window.hasMoreAfter) return window
            val more = source.idsAfter(window.ids.last(), RADIUS)
            if (more.ids.isEmpty()) {
                window.copy(hasMoreAfter = false)
            } else {
                val merged = window.ids + more.ids
                val currentIndex = currentId?.let { merged.indexOf(it) } ?: -1
                val keep = if (currentIndex >= 0) currentIndex else merged.size - 1
                val overflow = (merged.size - MAX_WINDOW).coerceAtLeast(0)
                if (overflow > keep) {
                    // Growing would push the visible memory out of the window.
                    return window
                }
                window.copy(
                    ids = merged.drop(overflow),
                    anchorIndex = if (window.anchorIndex >= 0) {
                        window.anchorIndex - overflow
                    } else {
                        -1
                    },
                    hasMoreAfter = more.hasMore
                )
            }
        } else {
            if (!window.hasMoreBefore) return window
            val more = source.idsBefore(window.ids.first(), RADIUS)
            if (more.ids.isEmpty()) {
                window.copy(hasMoreBefore = false)
            } else {
                val merged = more.ids + window.ids
                val currentIndex = currentId?.let { merged.indexOf(it) } ?: -1
                val keep = if (currentIndex >= 0) merged.size - 1 - currentIndex else 0
                val overflow = (merged.size - MAX_WINDOW).coerceAtLeast(0)
                if (overflow > keep) {
                    return window
                }
                window.copy(
                    ids = merged.dropLast(overflow),
                    anchorIndex = if (window.anchorIndex >= 0) {
                        window.anchorIndex + more.ids.size - overflow
                    } else {
                        -1
                    },
                    hasMoreBefore = more.hasMore
                )
            }
        }
    }
}

/** A context with exactly one memory: no neighbours, no paging. */
class SingleViewerOrderSource(private val memoryId: Int) : ViewerOrderSource {
    override suspend fun orderedIds(): List<Int>? = listOf(memoryId)
    override suspend fun idsBefore(memoryId: Int, limit: Int) = ViewerChunk(emptyList(), false)
    override suspend fun idsAfter(memoryId: Int, limit: Int) = ViewerChunk(emptyList(), false)
}

/**
 * A context whose neighbours are resolved with bounded database queries.
 * The two lookups return the ids before and after a memory in context order.
 */
class DatabaseViewerOrderSource(
    private val before: suspend (memoryId: Int, limit: Int) -> List<Int>,
    private val after: suspend (memoryId: Int, limit: Int) -> List<Int>
) : ViewerOrderSource {
    override suspend fun orderedIds(): List<Int>? = null

    override suspend fun idsBefore(memoryId: Int, limit: Int): ViewerChunk {
        val ids = before(memoryId, limit)
        return ViewerChunk(ids, ids.size == limit)
    }

    override suspend fun idsAfter(memoryId: Int, limit: Int): ViewerChunk {
        val ids = after(memoryId, limit)
        return ViewerChunk(ids, ids.size == limit)
    }
}

/** A context whose order is already known, such as a search result list. */
class OrderedViewerOrderSource(private val ordered: List<Int>) : ViewerOrderSource {
    override suspend fun orderedIds(): List<Int>? = ordered

    override suspend fun idsBefore(memoryId: Int, limit: Int): ViewerChunk {
        val index = ordered.indexOf(memoryId)
        if (index <= 0) return ViewerChunk(emptyList(), false)
        val start = (index - limit).coerceAtLeast(0)
        return ViewerChunk(ordered.subList(start, index).toList(), start > 0)
    }

    override suspend fun idsAfter(memoryId: Int, limit: Int): ViewerChunk {
        val index = ordered.indexOf(memoryId)
        if (index < 0) return ViewerChunk(emptyList(), false)
        val end = (index + 1 + limit).coerceAtMost(ordered.size)
        return ViewerChunk(ordered.subList(index + 1, end).toList(), end < ordered.size)
    }
}
