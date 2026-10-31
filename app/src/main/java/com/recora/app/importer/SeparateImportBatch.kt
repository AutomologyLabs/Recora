package com.recora.app.importer

/**
 * Result of a separate-memory import: one memory per image.
 */
data class SeparateImportOutcome(
    /** Images that produced a memory. */
    val imported: List<String>,

    /** Images that were skipped because the same content was already imported. */
    val skippedDuplicates: List<String>,

    /** Images that could not be imported; they can be retried. */
    val failed: List<String>
) {
    val importedCount: Int get() = imported.size
    val skippedCount: Int get() = skippedDuplicates.size
    val failedCount: Int get() = failed.size
}

/**
 * Creates one memory per image and keeps going when a single image fails.
 *
 * [isDuplicate] is consulted before every save, so submitting the same batch
 * twice (double tap, retry after a partial failure) never creates the same
 * memory twice.
 */
object SeparateImportBatch {

    suspend fun run(
        uris: List<String>,
        saveOne: suspend (String) -> Result<Long>,
        isDuplicate: suspend (String) -> Boolean = { false }
    ): SeparateImportOutcome {
        val imported = mutableListOf<String>()
        val skipped = mutableListOf<String>()
        val failed = mutableListOf<String>()

        for (uri in uris) {
            if (isDuplicate(uri)) {
                skipped += uri
                continue
            }
            val result = saveOne(uri)
            if (result.isSuccess) {
                imported += uri
            } else {
                failed += uri
            }
        }

        return SeparateImportOutcome(imported, skipped, failed)
    }
}
