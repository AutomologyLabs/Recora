package com.recora.app.data.local.model

/**
 * The fields the related-memories list of the detail screen needs: the card
 * of a related memory and the tags and embedding the ranking uses.
 */
data class RelatedMemory(
    val id: Int,
    val imageUri: String?,
    val userTitle: String?,
    val aiTitle: String?,
    val sourceName: String?,
    val aiTags: List<String>?,
    val embedding: String?
)
