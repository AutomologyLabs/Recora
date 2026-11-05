package com.recora.app.search

/**
 * A memory prepared for lexical search: its text is lower-cased and split
 * into words once, so every later query only has to match the words.
 */
class PreparedDocument(
    val id: String,
    val titleLower: String?,
    val bodyLower: String?,
    val kindLower: String?,
    val titleWords: Set<String>,
    val bodyWords: Set<String>,
    val kindWords: Set<String>
)
