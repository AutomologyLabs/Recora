package com.recora.app.ai.ondevice

/**
 * Rules for downloading a model file over HTTP, kept separate from the
 * manager so they can be checked without a device.
 */
object ModelDownloadSupport {

    /** A parsed `Content-Range: bytes <start>-<end>/<total>` header. */
    data class ContentRange(val start: Long, val end: Long, val total: Long)

    /**
     * Parses a `Content-Range` header. Returns null when the header is
     * missing or does not have the expected shape, which means the resume
     * cannot be trusted.
     */
    fun parseContentRange(header: String?): ContentRange? {
        val value = header?.trim() ?: return null
        if (!value.startsWith("bytes", ignoreCase = true)) return null
        val spec = value.substringAfter("bytes", "").trim()
        val range = spec.substringBefore('/').trim()
        val total = spec.substringAfter('/', "").trim().toLongOrNull() ?: return null
        val parts = range.split('-')
        if (parts.size != 2) return null
        val start = parts[0].trim().toLongOrNull() ?: return null
        val end = parts[1].trim().toLongOrNull() ?: return null
        if (start < 0 || end < start) return null
        return ContentRange(start, end, total)
    }

    /** True when bytes already on disk can be continued. */
    fun shouldResume(downloadedBytes: Long, expectedTotal: Long): Boolean =
        downloadedBytes in 1 until expectedTotal

    /**
     * True when the server confirmed exactly the bytes we asked for. A
     * mismatch means the file on disk cannot be trusted as a prefix, so the
     * download has to restart.
     */
    fun isValidResume(range: ContentRange?, requestedOffset: Long, expectedTotal: Long): Boolean =
        range != null && range.start == requestedOffset && range.total == expectedTotal
}
