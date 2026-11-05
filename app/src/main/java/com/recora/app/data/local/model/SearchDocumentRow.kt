package com.recora.app.data.local.model

/**
 * The searchable text of one memory.
 *
 * The rows carry the raw columns; the search engines get them as a
 * [com.recora.app.search.SearchSource] with the title and the body already
 * joined.
 */
data class SearchDocumentRow(
    val id: Int,
    val userTitle: String?,
    val aiTitle: String?,
    val sourceName: String?,
    val userText: String?,
    val aiSummary: String?,
    val ocrText: String?,
    val aiTags: List<String>?,
    val type: String,
    val embedding: String?
)
