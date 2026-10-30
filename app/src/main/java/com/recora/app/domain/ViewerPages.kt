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

/**
 * The page the viewer opens on: the restored selection of the browsing
 * context. A selection that no longer exists falls back to the first page.
 */
fun initialViewerPage(pages: List<ViewerPage>, memoryId: Int, attachmentIndex: Int): Int =
    pages.indexOfFirst { it.memoryId == memoryId && it.attachmentIndex == attachmentIndex }
        .takeIf { it >= 0 } ?: 0

/**
 * The page the viewer shows after its list of pages changed.
 *
 * A page the user already looked at wins, so the viewer keeps its place
 * when the browsing window grows. Before anything was shown, the restored
 * selection decides: the pages can arrive after the viewer opened.
 */
fun viewerTargetPage(pages: List<ViewerPage>, anchor: ViewerPage?, initialPage: Int): Int {
    if (pages.isEmpty()) return 0
    val anchored = anchor?.let { shown ->
        pages.indexOfFirst { it.memoryId == shown.memoryId && it.attachmentIndex == shown.attachmentIndex }
    }?.takeIf { it >= 0 }
    return anchored ?: initialPage.coerceIn(0, pages.lastIndex)
}
