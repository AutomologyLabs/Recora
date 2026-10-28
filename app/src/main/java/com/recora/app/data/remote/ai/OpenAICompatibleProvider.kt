package com.recora.app.data.remote.ai

import android.content.Context
import android.util.Log
import com.recora.app.data.remote.dto.AiAnalysisDto
import com.recora.app.data.repository.SettingsRepository
import com.google.gson.Gson
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "OpenAIProvider"

/**
 * AI Provider for OpenAI-compatible endpoints (e.g. LocalAI, Ollama, vLLM, or actual OpenAI).
 * Allows custom Base URL and Model Name.
 */
@Singleton
class OpenAICompatibleProvider @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val gson: Gson
) : AIProvider {

    override val providerName: String = "OpenAI Compatible"

    private val client = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private var apiKey: String? = null

    override fun initialize(apiKey: String) {
        this.apiKey = apiKey.trim()
        Log.i(TAG, "OpenAI Compatible provider initialized")
    }

    override fun isEnabled(): Boolean = !apiKey.isNullOrBlank()

    override fun disable() {
        apiKey = null
    }

    // Helper to get current config
    private suspend fun getConfig(): Triple<String, String, String> {
        val baseUrl = settingsRepository.customBaseUrlFlow.first().trim().removeSuffix("/")
        val modelName = settingsRepository.customModelNameFlow.first().trim()
        val key = apiKey ?: settingsRepository.customApiKeyFlow.first().orEmpty()
        return Triple(baseUrl, modelName, key)
    }

    override suspend fun validateApiKey(apiKey: String): Result<Boolean> = validateCustomSettings(
        apiKey = apiKey,
        baseUrl = settingsRepository.customBaseUrlFlow.first(),
        modelName = settingsRepository.customModelNameFlow.first()
    )

    suspend fun validateCustomSettings(
        apiKey: String,
        baseUrl: String,
        modelName: String
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        try {
            require(modelName.isNotBlank()) { "Enter a model ID." }
            val finalUrl = openAiChatCompletionsUrl(baseUrl)

            val jsonBody = JSONObject().apply {
                put("model", modelName.trim())
                put("messages", JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", "Hello")
                    })
                })
                put("max_tokens", 5)
            }

            val requestBuilder = Request.Builder()
                .url(finalUrl)
                .addHeader("Content-Type", "application/json")
                .post(jsonBody.toString().toRequestBody("application/json".toMediaType()))
            if (apiKey.isNotBlank()) requestBuilder.header("Authorization", "Bearer ${apiKey.trim()}")
            val request = requestBuilder.build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    Result.success(true)
                } else {
                    Result.failure(apiHttpError(response.code, response.body?.string()))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Custom settings validation failed", e)
            Result.failure(IOException(apiConnectionError(e), e))
        }
    }

    override suspend fun processMemory(
        imageDataList: List<ImageData>,
        audioData: AudioData?,
        userText: String?,
        bookmarkUrl: String?,
        bookmarkTitle: String?,
        bookmarkDescription: String?,
        bookmarkImageUrl: String?,
        existingCollections: List<String>,
        systemPrompt: String,
        responseSchemaJson: String,
        photoLocation: String?
    ): Result<AiAnalysisDto> = withContext(Dispatchers.IO) {
        try {
            val (baseUrl, modelName, key) = getConfig()
            val finalUrl = openAiChatCompletionsUrl(baseUrl).toString()

            // Build content list for multimodal input
            val contentList = JSONArray()

            // 1. Text Prompt construction
            val promptBuilder = StringBuilder()
            promptBuilder.append(systemPrompt).append("\n\n")

            if (bookmarkUrl != null) {
                promptBuilder.append("Analyze this bookmark: $bookmarkUrl\n")
                if (!bookmarkTitle.isNullOrBlank()) promptBuilder.append("Title: $bookmarkTitle\n")
                if (!bookmarkDescription.isNullOrBlank()) promptBuilder.append("Desc: $bookmarkDescription\n")
            }
            if (!userText.isNullOrBlank()) {
                promptBuilder.append("User Note: $userText\n")
            }
            promptBuilder.append("Return ONLY valid JSON matching the schema provided.")

            contentList.put(JSONObject().apply {
                put("type", "text")
                put("text", promptBuilder.toString())
            })

            // 2. Images (base64)
            imageDataList.forEach { img ->
                val base64Params = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                   Base64.getEncoder().encodeToString(img.bytes)
                } else {
                   android.util.Base64.encodeToString(img.bytes, android.util.Base64.NO_WRAP)
                }

                contentList.put(JSONObject().apply {
                    put("type", "image_url")
                    put("image_url", JSONObject().apply {
                        put("url", "data:${img.mimeType};base64,$base64Params")
                    })
                })
            }

            // 3. Construct Request Body
            // NOTE: Audio is not standard in OpenAI Chat Completions (usually Whisper API).
            // We'll skip raw audio bytes here or handle via separate call if needed,
            // but for "Compatible" providers, text+vision is safest overlap.
            // If audioData exists, we ideally need to transcribe it first.
            // For now, we'll append a note if audio was dropped or implement transcription later.

            val jsonBody = JSONObject().apply {
                put("model", modelName)
                put("messages", JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", contentList)
                    })
                })
                put("response_format", JSONObject().apply { put("type", "json_object") }) // Force JSON if supported
            }

            val request = Request.Builder()
                .url(finalUrl)
                .addHeader("Authorization", "Bearer $key")
                .post(jsonBody.toString().toRequestBody("application/json".toMediaType()))
                .build()

            client.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string()
                if (!response.isSuccessful || bodyStr == null) {
                    throw if (!response.isSuccessful) apiHttpError(response.code, bodyStr)
                    else IOException("API returned an empty response")
                }

                val jsonResponse = JSONObject(bodyStr)
                val choices = jsonResponse.getJSONArray("choices")
                val content = choices.getJSONObject(0).getJSONObject("message").getString("content")

                // Parse the JSON content - robustly handle potential markdown wrapping
                val cleanContent = content.trim().run {
                    if (startsWith("```json")) {
                        removePrefix("```json").removeSuffix("```").trim()
                    } else if (startsWith("```")) {
                        removePrefix("```").removeSuffix("```").trim()
                    } else {
                        this
                    }
                }

                // Parse the JSON content
                try {
                    val resultDto = gson.fromJson(content, AiAnalysisDto::class.java)
                    Result.success(resultDto)
                } catch (e: Exception) {
                    // Do not embed raw AI content in the error message - it may echo user memories.
                    Result.failure(Exception("Failed to parse JSON from AI response", e))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Process memory failed", e)
            Result.failure(e)
        }
    }

}
