package com.recora.app.data.local.model

import com.recora.app.domain.MemorySummary

/**
 * The gallery listing of one memory.
 *
 * It carries what a tile needs and nothing else: the embedding, the OCR text
 * and the chat export stay in the database, where the gallery never reads
 * them.
 */
data class GalleryMemory(
    override val id: Int,
    val imageUri: String?,
    val imageUris: List<String>?,
    val audioFilePath: String?,
    val userText: String?,
    val userTitle: String?,
    val aiTitle: String?,
    val aiSummary: String?,
    val aiTags: List<String>?,
    val aiAudioTranscription: String?,
    val bookmarkUrl: String?,
    val bookmarkTitle: String?,
    val bookmarkImageUrl: String?,
    val sourceName: String?,
    val thumbnailUri: String?,
    override val creationTimestamp: Long,
    override val status: String,
    val type: String
) : MemorySummary
