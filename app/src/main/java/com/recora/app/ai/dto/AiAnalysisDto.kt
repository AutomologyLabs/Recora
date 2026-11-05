package com.recora.app.ai.dto

import com.google.gson.annotations.SerializedName

/**
 * The structured analysis of one memory. Produced on the phone by the
 * on-device model (or by the deterministic fallback when no model is
 * installed) and stored as JSON.
 */
data class AiAnalysisDto(
    @SerializedName("title")
    val title: String,

    @SerializedName("summary")
    val summary: String,

    @SerializedName("tags")
    val tags: List<String>,

    @SerializedName("image_analysis")
    val imageAnalysis: String?, // Nullable as it's only present for image inputs

    @SerializedName("audio_transcription")
    val audioTranscription: String?, // Nullable as it's only present for audio inputs

    @SerializedName("actions")
    val actions: List<ActionDto>? = null,

    @SerializedName("suggested_collections")
    val suggestedCollections: List<String>? = null
)
