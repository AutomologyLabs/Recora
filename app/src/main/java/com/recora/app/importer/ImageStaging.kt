package com.recora.app.importer

import android.net.Uri

/**
 * Copies the picked images into app-private storage, one after another.
 *
 * The copy of a single image can fail; the rest of the selection is still
 * staged and the failures are reported so the user can retry them.
 */
object ImageStaging {

    /**
     * @param copy stages one image and returns its stored URI, or null when
     *   the image could not be staged.
     */
    suspend fun run(
        uris: List<Uri>,
        onProgress: (processed: Int, total: Int) -> Unit = { _, _ -> },
        copy: suspend (Uri) -> String?
    ): StagedImport {
        val distinct = uris.distinct()
        val staged = mutableListOf<String>()
        var failed = 0
        var processed = 0

        for (uri in distinct) {
            val stored = copy(uri)
            if (stored == null) {
                failed++
            } else {
                staged += stored
            }
            processed++
            onProgress(processed, distinct.size)
        }

        return StagedImport(staged, failed)
    }
}
