package com.recora.app.domain

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Where the full-screen viewer is browsing.
 *
 * The descriptor is deliberately tiny: it names the source of the list and
 * the item the user is on, never the list itself. A gallery with tens of
 * thousands of memories must not travel through a navigation route or the
 * saved-state bundle.
 */
enum class ViewerContextType {
    /** The whole gallery, newest first. */
    GALLERY,

    /** A gallery filtered by a search query and the active content filter. */
    SEARCH,

    /** One collection, in the collection's own order. */
    COLLECTION,

    /** No list to page through: only the selected memory. */
    SINGLE;

    companion object {
        fun fromName(name: String?): ViewerContextType? =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
    }
}

/**
 * The browsing context of the full-screen viewer.
 *
 * [memoryId] and [attachmentIndex] are the selection to restore; the type and
 * the identifier are enough to ask the database for the neighbouring items.
 */
data class ViewerContext(
    val type: ViewerContextType,
    /** Stable context id: the collection id, or the type name for lists. */
    val contextId: String = "",
    /** Search query, for a search context. */
    val query: String? = null,
    /** Active content filter ("All", "Images", "Notes", ...), for a search context. */
    val filter: String? = null,
    /** The memory the viewer is on. */
    val memoryId: Int = 0,
    /** The attachment of that memory the viewer is on. */
    val attachmentIndex: Int = 0,
    /** Descriptor format version, so an old saved argument is ignored. */
    val version: Int = VERSION
) {
    companion object {
        const val VERSION = 1

        /** The plain gallery, newest first. */
        fun gallery(memoryId: Int, attachmentIndex: Int = 0) =
            ViewerContext(ViewerContextType.GALLERY, contextId = "gallery", memoryId = memoryId, attachmentIndex = attachmentIndex)

        /** A gallery filtered by a search query. */
        fun search(
            memoryId: Int,
            query: String,
            filter: String? = null,
            attachmentIndex: Int = 0
        ) = ViewerContext(
            type = ViewerContextType.SEARCH,
            contextId = "search",
            query = query,
            filter = filter,
            memoryId = memoryId,
            attachmentIndex = attachmentIndex
        )

        /** One collection. */
        fun collection(memoryId: Int, collectionId: Int, attachmentIndex: Int = 0) =
            ViewerContext(
                type = ViewerContextType.COLLECTION,
                contextId = collectionId.toString(),
                memoryId = memoryId,
                attachmentIndex = attachmentIndex
            )

        /** Only this memory: the fallback when no list can be reconstructed. */
        fun single(memoryId: Int, attachmentIndex: Int = 0) =
            ViewerContext(ViewerContextType.SINGLE, contextId = "single", memoryId = memoryId, attachmentIndex = attachmentIndex)

        /**
         * Encodes the descriptor for a navigation argument. The result is a
         * short string: a few fields and two numbers, never a list of ids.
         *
         * The descriptor is base64url encoded on top of the field encoding,
         * because the navigation route decodes its query arguments once: a
         * plain url-encoded string would be decoded twice and a query with a
         * "+" in it would come back changed.
         */
        fun encode(context: ViewerContext): String {
            val parts = listOf(
                "v${context.version}",
                context.type.name,
                context.contextId,
                context.query.orEmpty(),
                context.filter.orEmpty(),
                context.memoryId.toString(),
                context.attachmentIndex.toString()
            )
            val raw = parts.joinToString("|") { encodePart(it) }
            return java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString(raw.toByteArray(Charsets.UTF_8))
        }

        /**
         * Decodes a descriptor. Anything unexpected yields null, so a broken
         * argument falls back to the single-item viewer instead of crashing.
         */
        fun decode(encoded: String?): ViewerContext? {
            if (encoded.isNullOrBlank()) return null
            val raw = runCatching {
                String(java.util.Base64.getUrlDecoder().decode(encoded), Charsets.UTF_8)
            }.getOrNull() ?: return null
            val parts = raw.split("|").map { decodePart(it) }
            if (parts.size < 7) return null
            val version = parts[0].removePrefix("v").toIntOrNull() ?: return null
            if (version != VERSION) return null
            val type = ViewerContextType.fromName(parts[1]) ?: return null
            val memoryId = parts[5].toIntOrNull() ?: return null
            val attachmentIndex = parts[6].toIntOrNull()?.coerceAtLeast(0) ?: 0
            return ViewerContext(
                type = type,
                contextId = parts[2],
                query = parts[3].takeIf { it.isNotBlank() },
                filter = parts[4].takeIf { it.isNotBlank() },
                memoryId = memoryId,
                attachmentIndex = attachmentIndex,
                version = version
            )
        }

        private fun encodePart(value: String): String =
            URLEncoder.encode(value, Charsets.UTF_8.name())

        private fun decodePart(value: String): String =
            runCatching { URLDecoder.decode(value, Charsets.UTF_8.name()) }.getOrDefault(value)
    }
}
