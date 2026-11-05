package com.recora.app.search

/**
 * One memory as the search engines see it: the text they match against and
 * the stored embedding they compare.
 *
 * The embedding is kept as the stored JSON; decoding it is the expensive part
 * and happens once per memory in the search index cache.
 */
data class SearchSource(
    val id: String,
    val title: String?,
    val body: String?,
    val kind: String?,
    val embedding: String?
)
