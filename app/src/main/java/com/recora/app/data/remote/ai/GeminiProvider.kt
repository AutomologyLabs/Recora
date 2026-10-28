package com.recora.app.data.remote.ai

import android.content.Context
import android.util.Log
import com.recora.app.data.remote.dto.AiAnalysisDto
import com.recora.app.data.remote.dto.GeminiModelsListResponse
import com.recora.app.data.repository.SettingsRepository
import com.google.genai.Client
import com.google.genai.types.Content
import com.google.genai.types.GenerateContentConfig
import com.google.genai.types.HttpOptions
import com.google.genai.types.HttpRetryOptions
import com.google.genai.types.Part
import com.google.genai.types.Schema
import com.google.gson.Gson
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "GeminiProvider"
private const val FALLBACK_MODEL_NAME = "gemini-3.1-flash-lite"

/**
 * Google Gemini AI provider implementation.
 * This extracts the existing Gemini logic into the AIProvider interface.
 */
@Singleton
class GeminiProvider @Inject constructor(
    @ApplicationContext private val context: Context,
    private val gson: Gson,
    private val settingsRepository: SettingsRepository
) : AIProvider {

    override val providerName: String = "Gemini"

    private var client: Client? = null

    private suspend fun currentModel(): String =
        settingsRepository.geminiModelIdFlow.first().ifBlank { FALLBACK_MODEL_NAME }

    override fun initialize(apiKey: String) {
        val httpOptions = HttpOptions.builder()
            .retryOptions(
                HttpRetryOptions.builder()
                    .attempts(3)
                    .httpStatusCodes(408, 429)
                    .build()
            )
            .build()
        
        client = Client.builder()
            .apiKey(apiKey)
            .httpOptions(httpOptions)
            .build()
        
        Log.i(TAG, "Gemini client initialized with retry options")
    }
    
    override fun isEnabled(): Boolean = client != null
    
    override fun disable() {
        client = null
    }
    
    override suspend fun validateApiKey(apiKey: String): Result<Boolean> = withContext(Dispatchers.IO) {
        // Validate account access independently of selected model availability/quota.
        listAvailableModels(apiKey.trim()).fold(
            onSuccess = { Result.success(true) },
            onFailure = { error ->
                Log.e(TAG, "Gemini API connection validation failed (${error.javaClass.simpleName})")
                Result.failure(error)
            }
        )
    }

    /**
     * Fetch the list of Gemini models available to the given API key, filtered to those
     * that support generateContent. Strips the `models/` prefix from each name.
     */
    suspend fun listAvailableModels(apiKey: String): Result<List<String>> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models")
                .addHeader("x-goog-api-key", apiKey.trim())
                .build()
            OkHttpClient().newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        apiHttpError(response.code, response.body?.string())
                    )
                }
                val body = response.body?.string()
                    ?: return@withContext Result.failure(IOException("Empty response body"))
                val parsed = gson.fromJson(body, GeminiModelsListResponse::class.java)
                val names = parsed.models
                    .orEmpty()
                    .filter { it.supportedGenerationMethods.orEmpty().contains("generateContent") }
                    .mapNotNull { it.name?.removePrefix("models/") }
                    .filter { it.startsWith("gemini-") }
                    .sorted()
                Result.success(names)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to list Gemini models (${e.javaClass.simpleName})")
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
        val localClient = client ?: return@withContext Result.failure(
            IllegalStateException("Gemini client is not initialized.")
        )
        
        try {
            val responseSchema = Schema.fromJson(responseSchemaJson)
            val systemInstructionContent = Content.fromParts(Part.fromText(systemPrompt))
            
            val config = GenerateContentConfig.builder()
                .responseMimeType("application/json")
                .responseSchema(responseSchema)
                .systemInstruction(systemInstructionContent)
                .build()
            
            val parts = mutableListOf<Part>()
            val promptBuilder = StringBuilder()
            
            // Add images
            if (imageDataList.isNotEmpty()) {
                Log.d(TAG, "Processing ${imageDataList.size} images")
                imageDataList.forEach { imageData ->
                    parts.add(Part.fromBytes(imageData.bytes, imageData.mimeType))
                }
                promptBuilder.append("Analyze the provided images in detail. ")
            }
            
            // Add bookmark image reference if no local images
            if (bookmarkImageUrl != null && imageDataList.isEmpty()) {
                promptBuilder.append("The user bookmarked a page with this preview image URL: $bookmarkImageUrl. ")
            }
            
            // Add bookmark info
            if (bookmarkUrl != null) {
                promptBuilder.append("Analyze this bookmarked webpage: $bookmarkUrl. ")
                if (!bookmarkTitle.isNullOrBlank()) promptBuilder.append("Title: $bookmarkTitle. ")
                if (!bookmarkDescription.isNullOrBlank()) promptBuilder.append("Description: $bookmarkDescription. ")
            }
            
            // Add audio
            if (audioData != null) {
                Log.d(TAG, "Processing audio")
                parts.add(Part.fromBytes(audioData.bytes, audioData.mimeType))
                promptBuilder.append("Transcribe the provided audio recording verbatim and analyze its content. ")
            }
            
            // Add user text
            if (!userText.isNullOrBlank()) {
                promptBuilder.append("Incorporate the following user's note into your analysis: \"$userText\". ")
            }
            
            // Add timestamp
            val currentDateTime = java.time.LocalDateTime.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
            promptBuilder.append("The current date and time is $currentDateTime. Use this context to determine if events are past or future. ")
            promptBuilder.append("\n\nBased on all the provided content, generate the final JSON response.")
            
            parts.add(0, Part.fromText(promptBuilder.toString()))
            
            val multimodalContent = Content.fromParts(*parts.toTypedArray())
            Log.d(TAG, "Sending request to Gemini API with ${parts.size} parts")
            
            val response = localClient.models.generateContent(currentModel(), multimodalContent, config)
            val textResponse = response.text() ?: throw Exception("Empty response from API")

            parseJsonResponse(textResponse)
        } catch (e: Exception) {
            Log.e(TAG, "Error processing memory", e)
            Result.failure(e)
        }
    }
    
    private fun parseJsonResponse(responseText: String): Result<AiAnalysisDto> {
        val cleanedResponseText = responseText
            .removePrefix("```json")
            .removeSuffix("```")
            .trim()
        return try {
            Result.success(gson.fromJson(cleanedResponseText, AiAnalysisDto::class.java))
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse JSON response", e)
            Result.failure(IllegalStateException(
                "Failed to parse AI analysis JSON: ${e.message}", e
            ))
        }
    }
}
