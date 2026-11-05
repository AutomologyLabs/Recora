package com.recora.app.search

import com.recora.app.data.local.entity.MemoryEntity
import com.recora.app.data.local.model.SearchDocumentRow
import com.recora.app.domain.displayTitle

/**
 * Maps a memory row to the indexed document the lexical ranker searches over.
 * Shared by the gallery view model and tests so the exact fields that make a
 * memory searchable are defined in one place.
 */
fun MemoryEntity.toIndexedContent(): IndexedContent = IndexedContent(
    id = id.toString(),
    title = displayTitle(
        userTitle = userTitle,
        aiTitle = aiTitle,
        sourceName = sourceName
    ).takeIf { it != "Untitled" },
    body = listOfNotNull(
        userText,
        aiSummary,
        ocrText,
        sourceName,
        aiTags?.joinToString(" ")
    ).joinToString(" ").takeIf { it.isNotBlank() },
    kind = type
)

/**
 * Maps the searchable columns of a memory to the document the search engines
 * work with. The same fields make a memory searchable as in
 * [toIndexedContent].
 */
fun SearchDocumentRow.toSearchSource(): SearchSource = SearchSource(
    id = id.toString(),
    title = displayTitle(
        userTitle = userTitle,
        aiTitle = aiTitle,
        sourceName = sourceName
    ).takeIf { it != "Untitled" },
    body = listOfNotNull(
        userText,
        aiSummary,
        ocrText,
        sourceName,
        aiTags?.joinToString(" ")
    ).joinToString(" ").takeIf { it.isNotBlank() },
    kind = type,
    embedding = embedding
)
