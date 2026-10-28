package com.recora.app.data.remote.ai

import android.util.Log
import com.recora.app.data.remote.dto.AiAnalysisDto
import com.google.gson.Gson
import com.groq.sdk.client.GroqClient
import com.groq.sdk.models.audio.TranscriptionRequest
import com.groq.sdk.models.chat.ChatCompletionRequest
import com.groq.sdk.models.chat.ChatMessage
import com.groq.sdk.models.vision.VisionRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.time.Duration
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "GroqProvider"

private const val AUDIO_MODEL_INTERNAL = "whisper-large-v3"

/**
 * Groq AI provider implementation.
 * Uses LLaMA 4 Maverick for vision (superior detail) and Scout for text-only chat.
 * Whisper for audio transcription.
 */
@Singleton
class GroqProvider @Inject constructor(
    private val gson: Gson,
    private val settingsRepository: com.recora.app.data.repository.SettingsRepository
) : AIProvider {

    override val providerName: String = "Groq"

    // Default fallback models
    private val DEFAULT_MODEL = "meta-llama/llama-4-maverick-17b-128e-instruct"

    private var client: GroqClient? = null

    override fun initialize(apiKey: String) {
        client = GroqClient.builder()
            .apiKey(apiKey)
            .timeout(Duration.ofSeconds(120))
            .maxRetries(3)
            .build()

        Log.i(TAG, "Groq client initialized")
    }

    override fun isEnabled(): Boolean = client != null

    override fun disable() {
        client = null
    }

    private suspend fun getSelectedModel(): String {
        return try {
            settingsRepository.groqModelIdFlow.first()
        } catch (e: Exception) {
            DEFAULT_MODEL
        }
    }

    override suspend fun validateApiKey(apiKey: String): Result<Boolean> = withContext(Dispatchers.IO) {
        try {
            val tempClient = GroqClient.builder()
                .apiKey(apiKey)
                .timeout(Duration.ofSeconds(10))
                .build()

            // Simple test message
            val message = ChatMessage("user", "test")
            val request = ChatCompletionRequest("llama-3.1-8b-instant", listOf(message))
            request.maxTokens = 5

            val response = tempClient.chat().createCompletion(request)
            if (response.isSuccessful) {
                Result.success(true)
            } else {
                Result.failure(Exception("API validation failed: ${response.statusCode}"))
            }
        } catch (e: Exception) {
            Log.e(TAG, "API key validation failed", e)
            Result.failure(e)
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
            IllegalStateException("Groq client is not initialized.")
        )

        try {
            // Step 1: Transcribe audio if present
            var audioTranscription: String? = null
            if (audioData != null) {
                Log.d(TAG, "Transcribing audio with Whisper")
                audioTranscription = transcribeAudio(localClient, audioData)
            }

            // Step 2: Build the prompt
            val promptBuilder = StringBuilder()
            promptBuilder.appendLine(systemPrompt)
            promptBuilder.appendLine()
            promptBuilder.appendLine("Please respond with valid JSON matching this schema:")
            promptBuilder.appendLine(responseSchemaJson)
            promptBuilder.appendLine()

            // Add comprehensive image analysis instructions - BE EXTREMELY DEMANDING
            if (imageDataList.isNotEmpty()) {
                promptBuilder.appendLine()
                promptBuilder.appendLine("=== CRITICAL IMAGE ANALYSIS INSTRUCTIONS ===")
                promptBuilder.appendLine()
                promptBuilder.appendLine("You are performing FORENSIC-LEVEL image analysis. This is a memory archiving system where NOTHING can be missed.")
                promptBuilder.appendLine()
                promptBuilder.appendLine("**MANDATORY ANALYSIS REQUIREMENTS:**")
                promptBuilder.appendLine()
                promptBuilder.appendLine("1. **OBJECTS & ELEMENTS**: List EVERY single object visible - furniture, devices, decorations, plants, containers, papers, food, drinks, tools, accessories, clothing items, etc. DO NOT SKIP ANYTHING.")
                promptBuilder.appendLine()
                promptBuilder.appendLine("2. **TEXT EXTRACTION**: Transcribe ALL text visible anywhere in the image - signs, labels, screens, documents, handwriting, logos, brands, dates, times, phone numbers, prices, addresses. BE EXHAUSTIVE.")
                promptBuilder.appendLine()
                promptBuilder.appendLine("3. **PEOPLE ANALYSIS**: For any people - describe their approximate age, gender, clothing (colors, styles, brands if visible), accessories (glasses, jewelry, watches), posture, facial expressions, activities, and relative positions.")
                promptBuilder.appendLine()
                promptBuilder.appendLine("4. **SPATIAL CONTEXT**: Describe the setting (indoor/outdoor, room type, establishment type), layout, relative positions of all elements, foreground/background distinction.")
                promptBuilder.appendLine()
                promptBuilder.appendLine("5. **VISUAL PROPERTIES**: Colors (be specific - not just 'blue' but 'navy blue', 'sky blue'), lighting conditions, time of day indicators, weather if visible, shadows, reflections.")
                promptBuilder.appendLine()
                promptBuilder.appendLine("6. **CONTEXT CLUES**: Any indications of occasion (birthday, holiday, work), season, location type (home, office, restaurant, outdoors), emotional mood of the scene.")
                promptBuilder.appendLine()
                promptBuilder.appendLine("=== TAGGING REQUIREMENTS ===")
                promptBuilder.appendLine()
                promptBuilder.appendLine("Generate **MINIMUM 15 tags, ideally 20-30 tags** for each memory. Tags must include:")
                promptBuilder.appendLine("- Objects: Every significant object (e.g., 'laptop', 'coffee mug', 'notebook', 'potted plant')")
                promptBuilder.appendLine("- People: If people present (e.g., 'person', 'group', 'selfie', 'portrait')")
                promptBuilder.appendLine("- Activities: What's happening (e.g., 'studying', 'dining', 'meeting', 'celebration')")
                promptBuilder.appendLine("- Location types: (e.g., 'cafe', 'office', 'living room', 'outdoors', 'beach')")
                promptBuilder.appendLine("- Emotions/mood: (e.g., 'happy', 'relaxed', 'busy', 'peaceful', 'festive')")
                promptBuilder.appendLine("- Time indicators: (e.g., 'morning', 'night', 'sunset', 'daytime')")
                promptBuilder.appendLine("- Colors: Dominant colors (e.g., 'blue', 'warm tones', 'colorful')")
                promptBuilder.appendLine("- Specific items: Brand names, food types, technology, etc.")
                promptBuilder.appendLine("- Abstract concepts: (e.g., 'productivity', 'leisure', 'travel', 'food', 'nature')")
                promptBuilder.appendLine()
                promptBuilder.appendLine("=== OUTPUT FIELD REQUIREMENTS ===")
                promptBuilder.appendLine()
                promptBuilder.appendLine("- **'image_analysis' field**: MUST contain the FULL exhaustive description (500-1500 words minimum). This is the PRIMARY output field.")
                promptBuilder.appendLine("- **'summary' field**: Brief 2-3 sentence narrative overview for quick reading.")
                promptBuilder.appendLine("- **'title' field**: Evocative, memorable title (not generic).")
                promptBuilder.appendLine("- **'tags' field**: Array of 15-30 lowercase tags.")
                promptBuilder.appendLine()
                promptBuilder.appendLine("DO NOT BE LAZY. COMPLETENESS IS MANDATORY.")
                promptBuilder.appendLine()
            }

            // Add bookmark info
            if (bookmarkImageUrl != null && imageDataList.isEmpty()) {
                promptBuilder.appendLine("The user bookmarked a page with this preview image URL: $bookmarkImageUrl.")
            }
            if (bookmarkUrl != null) {
                promptBuilder.appendLine("Analyze this bookmarked webpage: $bookmarkUrl.")
                if (!bookmarkTitle.isNullOrBlank()) promptBuilder.appendLine("Title: $bookmarkTitle.")
                if (!bookmarkDescription.isNullOrBlank()) promptBuilder.appendLine("Description: $bookmarkDescription.")
            }

            // Add audio transcription
            if (audioTranscription != null) {
                promptBuilder.appendLine()
                promptBuilder.appendLine("The user provided an audio recording. Transcription:")
                promptBuilder.appendLine(audioTranscription)
                promptBuilder.appendLine()
                promptBuilder.appendLine("Analyze this audio content and include the transcription in your response.")
            }

            // Add user text
            if (!userText.isNullOrBlank()) {
                promptBuilder.appendLine()
                promptBuilder.appendLine("User's note: \"$userText\"")
            }

            // Add collections info
            if (existingCollections.isNotEmpty()) {
                promptBuilder.appendLine()
                promptBuilder.appendLine("Existing Collections:")
                existingCollections.forEach { promptBuilder.appendLine("- $it") }
                promptBuilder.appendLine("If this memory fits, include their names in 'suggested_collections'.")
            }

            // Add timestamp
            val currentDateTime = java.time.LocalDateTime.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
            promptBuilder.appendLine()
            promptBuilder.appendLine("Current date and time: $currentDateTime")
            promptBuilder.appendLine()
            promptBuilder.appendLine("Generate the final JSON response:")

            val promptText = promptBuilder.toString()
            val modelId = getSelectedModel()

            // Step 3: Process with vision model if images present
            val responseText: String = if (imageDataList.isNotEmpty()) {
                Log.d(TAG, "Preparing vision request for ${imageDataList.size} images")

                // Use vision API with manual content construction for multiple images
                val contentParts = mutableListOf<com.groq.sdk.models.vision.VisionContentPart>()

                // Add text part first
                val textPart = com.groq.sdk.models.vision.VisionContentPart()
                textPart.type = "text"
                textPart.text = promptText
                contentParts.add(textPart)

                // Add all images
                imageDataList.forEachIndexed { index, imageData ->
                    val imagePart = com.groq.sdk.models.vision.VisionContentPart()
                    imagePart.type = "image_url"

                    val imageUrl = com.groq.sdk.models.vision.VisionImageUrl()
                    val base64Image = java.util.Base64.getEncoder().encodeToString(imageData.bytes)
                    imageUrl.url = "data:${imageData.mimeType};base64,$base64Image"

                    imagePart.imageUrl = imageUrl
                    contentParts.add(imagePart)
                    Log.d(TAG, "Added image $index to request content parts. Size: ${imageData.bytes.size} bytes")
                }

                Log.d(TAG, "Total content parts: ${contentParts.size}")

                // Create message with multiple parts
                val visionMessage = com.groq.sdk.models.vision.VisionMessage()
                visionMessage.role = "user"
                visionMessage.content = contentParts

                // Determine effective vision model
                // Only use selected model if it is known to support vision, otherwise fallback to Maverick
                val isVisionCapable = modelId.contains("maverick", ignoreCase = true) ||
                                     modelId.contains("scout", ignoreCase = true) ||
                                     modelId.contains("vision", ignoreCase = true)
                val effectiveVisionModel = if (isVisionCapable) modelId else DEFAULT_MODEL

                // Create VisionRequest
                val visionRequest = com.groq.sdk.models.vision.VisionRequest()
                visionRequest.model = effectiveVisionModel
                visionRequest.messages = listOf(visionMessage)
                visionRequest.maxTokens = 8192  // Increased for exhaustive analysis
                visionRequest.temperature = 0.4  // Slightly higher for more creative/detailed output

                val response = localClient.vision().createCompletion(visionRequest)
                if (response.isSuccessful) {
                    val content = response.data.choices[0].message.content
                    Log.d(TAG, "Groq Vision Response: ${content.length} chars")
                    if (content.isNullOrBlank()) {
                         Log.e(TAG, "Groq Vision returned empty content!")
                         "Failed to generate analysis."
                    } else {
                        content
                    }
                } else {
                    Log.e(TAG, "Vision API error: ${response.statusCode}")
                    throw Exception("Vision API error: ${response.statusCode}")
                }
            } else {
                // Text-only request (bookmarks, audio only)
                val message = ChatMessage("user", promptText)
                val request = ChatCompletionRequest(modelId, listOf(message))
                request.maxTokens = 8192
                request.temperature = 0.4

                val response = localClient.chat().createCompletion(request)
                if (response.isSuccessful) {
                    response.data.choices[0].message.content
                } else {
                    throw Exception("Chat API error: ${response.statusCode}")
                }
            }

            Log.d(TAG, "Received response from Groq API")
            parseJsonResponse(responseText, audioTranscription)
        } catch (e: Exception) {
            Log.e(TAG, "Error processing memory", e)
            Result.failure(e)
        }
    }

    // Helper: Transcribe audio using Whisper
    private fun transcribeAudio(localClient: GroqClient, audioData: AudioData): String? {
        val tempFile = File.createTempFile("audio_", getAudioExtension(audioData.mimeType))
        return try {
            // Write bytes to a temp file (SDK requires file path)
            FileOutputStream(tempFile).use { it.write(audioData.bytes) }

            val transcriptionRequest = TranscriptionRequest()
            transcriptionRequest.model = AUDIO_MODEL_INTERNAL
            transcriptionRequest.file = tempFile.absolutePath
            transcriptionRequest.language = "en"
            transcriptionRequest.temperature = 0.0

            val response = localClient.audio().createTranscription(transcriptionRequest)

            if (response.isSuccessful) {
                response.data.text
            } else {
                Log.e(TAG, "Transcription failed: ${response.statusCode}")
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error transcribing audio", e)
            null
        } finally {
            tempFile.delete()
        }
    }

    private fun getAudioExtension(mimeType: String): String {
        return when {
            mimeType.contains("m4a") -> ".m4a"
            mimeType.contains("mp3") -> ".mp3"
            mimeType.contains("wav") -> ".wav"
            mimeType.contains("ogg") -> ".ogg"
            mimeType.contains("flac") -> ".flac"
            else -> ".m4a"
        }
    }

    private fun parseJsonResponse(responseText: String, audioTranscription: String?): Result<AiAnalysisDto> {
        // 1. Remove thinking/reasoning blocks
        var cleanedText = responseText
        val thinkRegex = "<think>(.*?)</think>".toRegex(RegexOption.DOT_MATCHES_ALL)
        val reasoningRegex = "<reasoning>(.*?)</reasoning>".toRegex(RegexOption.DOT_MATCHES_ALL)

        cleanedText = thinkRegex.replace(cleanedText, "").trim()
        cleanedText = reasoningRegex.replace(cleanedText, "").trim()

        // 2. Extract JSON payload (find outermost braces)
        val startIndex = cleanedText.indexOf('{')
        val endIndex = cleanedText.lastIndexOf('}')

        if (startIndex == -1 || endIndex == -1 || startIndex >= endIndex) {
            // Do not embed raw response text - it may echo user memory content.
            return Result.failure(IllegalStateException("No valid JSON object found in AI response"))
        }

        val jsonContent = cleanedText.substring(startIndex, endIndex + 1)

        return try {
            val dto = gson.fromJson(jsonContent, AiAnalysisDto::class.java)

            // If we have audio transcription but the model didn't include it, add it
            val finalDto = if (audioTranscription != null && dto.audioTranscription.isNullOrBlank()) {
                dto.copy(audioTranscription = audioTranscription)
            } else {
                dto
            }

            Result.success(finalDto)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse JSON response", e)
            // Do not embed raw extracted JSON - it may echo user memory content.
            Result.failure(IllegalStateException(
                "Failed to parse AI analysis JSON: ${e.message}", e
            ))
        }
    }
}
