package com.recora.app.data.remote.dto

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Gemini models.list response is parsed with Gson reflection in release
 * builds. This test pins the payload contract: constructor instantiation and
 * the @SerializedName mapping must keep working under R8 keep rules.
 */
class GeminiModelsListResponseTest {
    @Test
    fun parsesModelsListPayloadAndFiltersByGenerationMethod() {
        val payload = """
            {
              "models": [
                {
                  "name": "models/gemini-2.5-flash",
                  "supportedGenerationMethods": ["generateContent", "countTokens"]
                },
                {
                  "name": "models/text-embedding-004",
                  "supportedGenerationMethods": ["embedContent"]
                },
                {
                  "name": "models/gemini-2.5-pro",
                  "supportedGenerationMethods": ["generateContent"]
                }
              ]
            }
        """.trimIndent()

        val parsed = Gson().fromJson(payload, GeminiModelsListResponse::class.java)

        val generateContentModels = parsed.models.orEmpty()
            .filter { it.supportedGenerationMethods.orEmpty().contains("generateContent") }
            .mapNotNull { it.name?.removePrefix("models/") }

        assertEquals(2, generateContentModels.size)
        assertTrue(generateContentModels.contains("gemini-2.5-flash"))
        assertTrue(generateContentModels.contains("gemini-2.5-pro"))
    }

    @Test
    fun toleratesMissingOptionalFields() {
        val parsed = Gson().fromJson("{}", GeminiModelsListResponse::class.java)
        assertTrue(parsed.models.isNullOrEmpty())
    }
}
