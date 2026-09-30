package com.recora.app.utils

import android.net.Uri
import java.io.File

/** Restricts persisted memory thumbnails to files owned under the app images directory. */
internal fun safeAppImagePath(filesDir: File, value: String?): String? {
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

    return runCatching {
        val imagesRoot = File(filesDir, "images").canonicalFile
        val imageFile = File(path).canonicalFile
        val rootPrefix = imagesRoot.path + File.separator
        imageFile.takeIf {
            it.path.startsWith(rootPrefix) && it.isFile
        }?.path
    }.getOrNull()
}
