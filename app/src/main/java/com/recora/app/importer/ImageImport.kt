package com.recora.app.importer

/**
 * How a multi-image selection is turned into memories.
 */
enum class ImportMode {
    /** All selected images become ordered attachments of a single memory. */
    GROUP,

    /** Every selected image becomes its own memory. */
    SEPARATE
}

/** A decision the user can make in the import sheet. */
enum class ImportChoice {
    GROUP,
    SEPARATE
}

/** Images staged for an import. */
data class StagedImport(
    val uris: List<String>,
    val failedCount: Int = 0
)

/** The choice sheet is only needed when more than one image was selected. */
fun needsImportChoice(selectedCount: Int): Boolean = selectedCount > 1

/**
 * Editing an existing memory never spawns a batch of independent memories,
 * so the separate option is not offered there.
 */
fun availableImportChoices(isEditing: Boolean): List<ImportChoice> =
    if (isEditing) listOf(ImportChoice.GROUP) else listOf(ImportChoice.GROUP, ImportChoice.SEPARATE)
