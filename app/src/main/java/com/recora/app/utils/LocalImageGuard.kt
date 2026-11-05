package com.recora.app.utils

import android.net.Uri
import java.io.File

/** The app-private directories that hold the media the app wrote itself. */
private val APP_MEDIA_DIRECTORIES = listOf("images", "thumbnails")

/**
 * Restricts persisted memory images to files owned under the app's media
 * directories.
 *
 * The check touches the disk: it resolves the canonical path and asks
 * whether the file is there. Use it off the main thread.
 */
internal fun safeAppImagePath(filesDir: File, value: String?): String? {
    val path = appImagePath(filesDir, value) ?: return null
    return runCatching {
        val imageFile = File(path).canonicalFile
        val roots = APP_MEDIA_DIRECTORIES.map { File(filesDir, it).canonicalFile.path + File.separator }
        imageFile.takeIf { file -> roots.any { file.path.startsWith(it) } && file.isFile }?.path
    }.getOrNull()
}

/**
 * The same check without touching the disk.
 *
 * The path is compared as text, so no file system call sits on the path of a
 * composition. A file that is gone is left to the image loader, which shows
 * its error state instead.
 */
internal fun appImagePath(filesDir: File, value: String?): String? {
    if (value.isNullOrBlank()) return null
    val uri = runCatching { Uri.parse(value) }.getOrNull() ?: return null
    val path = when (uri.scheme) {
        "file" -> {
            if (!uri.authority.isNullOrEmpty() || uri.query != null || uri.fragment != null) return null
            uri.path
        }
        null -> value.takeIf { File(it).isAbsolute }
        else -> null
    } ?: return null

    val normalized = normalizePath(path)
    val roots = APP_MEDIA_DIRECTORIES.map { normalizePath(File(filesDir, it).absolutePath) }
    return normalized.takeIf { candidate ->
        roots.any { root -> candidate.startsWith(root + File.separator) }
    }
}

/**
 * The path without its `.` and `..` segments.
 *
 * Pure string work: the result never points outside the directory it started
 * in, so a path that walks out of the app storage is rejected.
 */
internal fun normalizePath(path: String): String {
    val segments = ArrayDeque<String>()
    path.split('/').forEach { segment ->
        when (segment) {
            "", "." -> Unit
            ".." -> if (segments.isNotEmpty()) segments.removeLast()
            else -> segments.addLast(segment)
        }
    }
    return "/" + segments.joinToString("/")
}
