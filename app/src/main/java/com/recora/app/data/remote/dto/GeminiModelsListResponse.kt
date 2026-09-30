package com.recora.app.data.remote.dto

import com.google.gson.annotations.SerializedName

/**
 * Payload of the Gemini models.list API. Parsed with Gson reflection, so it
 * must stay in this package where the R8 keep rules preserve class and field
 * names in release builds.
 */
data class GeminiModelsListResponse(
    val models: List<GeminiModelInfo>?
)

data class GeminiModelInfo(
    val name: String?,
    @SerializedName("supportedGenerationMethods")
    val supportedGenerationMethods: List<String>?
)
