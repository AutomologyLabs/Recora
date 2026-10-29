package com.recora.app.domain

/** One image of one memory, as shown in the full-screen viewer. */
data class ViewerPage(
    val memoryId: Int,
    val uri: String,
    val title: String,
    val timestamp: Long,
    /** Position of this image inside its own memory. */
    val attachmentIndex: Int
)

/** A memory with its images, in the order the active list shows it. */
data class ViewerEntry(
    val memoryId: Int,
    val uris: List<String>,
    val title: String,
    val timestamp: Long
)

/**
 * Flattens the entries into viewer pages: every image of every memory, in the
 * order the memories appear in the gallery, search result or collection.
 * Memories without images contribute no pages.
 */
fun buildViewerPages(entries: List<ViewerEntry>): List<ViewerPage> =
    entries.flatMap { entry ->
        entry.uris.mapIndexed { index, uri ->
            ViewerPage(
                memoryId = entry.memoryId,
                uri = uri,
                title = entry.title,
                timestamp = entry.timestamp,
                attachmentIndex = index
            )
        }
    }
