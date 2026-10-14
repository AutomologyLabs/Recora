package com.recora.app.data.remote.ai

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Log
import com.google.common.util.concurrent.ListenableFuture
import com.google.gson.Gson
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.google.mediapipe.tasks.genai.llminference.ProgressListener
import com.recora.app.ai.ondevice.OnDeviceFallback
import com.recora.app.ai.ondevice.OnDeviceImageAnalyzer
import com.recora.app.ai.ondevice.OnDeviceJsonParser
import com.recora.app.ai.ondevice.OnDeviceModelManager
import com.recora.app.ai.ondevice.OnDevicePrompts
import com.recora.app.ai.ondevice.OnDeviceSpeechTranscriber
import com.recora.app.data.remote.ChatStreamEvent
import com.recora.app.data.remote.dto.AiAnalysisDto
import com.recora.app.data.repository.SettingsRepository
import com.recora.app.processing.OcrTextExtractor
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "OnDeviceAIProvider"

/**
 * Fully offline AI provider. Everything runs on the phone:
 *  - Qwen 2.5 (curated .task, downloaded on demand) for text generation
 *  - Vosk for audio transcription
 *  - ML Kit image labelling + OCR for vision
 * No network request is made; no byte of user data leaves the device.
 */
@Singleton
class LocalAIProvider @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val gson: Gson,
    private val modelManager: OnDeviceModelManager,
    private val transcriber: OnDeviceSpeechTranscriber,
    private val imageAnalyzer: OnDeviceImageAnalyzer,
    private val ocrTextExtractor: OcrTextExtractor
) : AIProvider {

    companion object {
        /** Upper bound of images fed to on-device vision per memory. */
        private const val MAX_IMAGES_PER_MEMORY = 3
        private const val MAX_CONTEXT_CHARS = 6000
        private const val CONTEXT_BATCH_CHARS = 2500

        // Must mirror the parser caps: merged fields re-entering the DTO
        // from deterministic signals keep the same limits as model output.
        private const val MAX_TRANSCRIPTION_CHARS = 8000
        private const val MAX_IMAGE_ANALYSIS_CHARS = 2000
    }

    override val providerName: String = "On-Device AI"

    private var llmInference: LlmInference? = null
    private var currentModelPath: String? = null
    private val loadMutex = Mutex()

    /** MediaPipe inference is single-session; serialize every generation. */
    private val inferenceMutex = Mutex()

    override fun initialize(apiKey: String) {
        // Model resolution happens lazily on first use via the model manager.
        Log.i(TAG, "On-device provider ready; models resolve lazily")
    }

    /**
     * Resolves the active LLM: curated downloaded model first, then the
     * legacy user-imported path. Returns null when neither exists.
     */
    private suspend fun resolveModelPath(): String? {
        val legacy = settingsRepository.localModelPathFlow.first()
        return modelManager.resolveLlmPath(legacy)
    }

    private suspend fun ensureModelLoaded(): LlmInference? = loadMutex.withLock {
        val modelPath = resolveModelPath()

        if (modelPath.isNullOrBlank()) {
            Log.w(TAG, "No on-device LLM installed; deterministic-only enrichment in effect")
            return null
        }

        if (llmInference != null && currentModelPath == modelPath) {
            return llmInference
        }

        try {
            llmInference?.close()
        } catch (e: Exception) {
            Log.w(TAG, "Error closing previous model", e)
        }
        llmInference = null

        val options = LlmInference.LlmInferenceOptions.builder()
            .setModelPath(modelPath)
            .setMaxTokens(2048)
            .build()
        return try {
            val inference = LlmInference.createFromOptions(context, options)
            currentModelPath = modelPath
            Log.i(TAG, "On-device LLM loaded (${File(modelPath).length() / 1024 / 1024}MB)")
            inference
        } catch (e: Exception) {
            currentModelPath = null
            Log.e(TAG, "On-device LLM load failed (${e.javaClass.simpleName}): ${e.message}")
            null
        }
    }

    override fun isEnabled(): Boolean = true

    override fun disable() {
        try {
            llmInference?.close()
        } catch (e: Exception) {
            Log.w(TAG, "Error closing model", e)
        }
        llmInference = null
        currentModelPath = null
        transcriber.close()
        imageAnalyzer.close()
        Log.i(TAG, "On-device provider unloaded; memory returned to the phone")
    }

    /**
     * Unload the LLM once a processing burst is done. On 6 GB phones the
     * ~520 MB resident model makes Recora the first target of the low
     * memory killer and drags the whole device, so the model must not stay
     * resident after work. Reloading takes about two seconds when the next
     * request arrives.
     */
    override suspend fun releaseMemory() {
        // Same lock order as processMemory (inference, then load) so this
        // can never free a model a live generation is still using.
        inferenceMutex.withLock {
            loadMutex.withLock {
                try {
                    llmInference?.close()
                } catch (e: Exception) {
                    Log.w(TAG, "Error unloading model after burst", e)
                }
                if (llmInference != null) {
                    Log.i(TAG, "LLM unloaded after processing; memory returned")
                }
                llmInference = null
                currentModelPath = null
            }
        }
        transcriber.close()
    }

    override suspend fun validateApiKey(apiKey: String): Result<Boolean> {
        // Curated downloads need no user-supplied path at all.
        if (modelManager.resolveLlmPath(null) != null) return Result.success(true)
        return try {
            if (apiKey.isBlank()) return Result.failure(IllegalStateException("No on-device model installed"))
            val file = File(apiKey)
            if (file.exists()) Result.success(true)
            else Result.failure(IllegalStateException("Model file not found"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- On-device perception helpers ---

    private suspend fun transcribeAudio(bytes: ByteArray): String? {
        val temp = File.createTempFile("ondevice_stt_", ".audio", context.cacheDir)
        return try {
            temp.writeBytes(bytes)
            transcriber.transcribe(temp).getOrNull()?.takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            Log.w(TAG, "On-device transcription failed: ${e.message}")
            null
        } finally {
            temp.delete()
        }
    }

    /** Returns (visual labels, OCR text) for one JPEG payload. */
    private suspend fun inspectImage(jpegBytes: ByteArray): Pair<List<String>, String?> {
        return try {
            val bitmap = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size)
                ?: return emptyList<String>() to null
            val labels = imageAnalyzer.analyzeBitmap(bitmap).getOrNull()?.labels ?: emptyList()
            val ocr = ocrTextExtractor.extractTextFromBitmap(bitmap).getOrNull()?.takeIf { it.isNotBlank() }
            bitmap.recycle()
            labels to ocr
        } catch (e: Exception) {
            Log.w(TAG, "On-device image inspection failed: ${e.message}")
            emptyList<String>() to null
        }
    }

    private suspend fun buildMediaPreamble(audioData: AudioData?, imageData: ImageData?): String? {
        var transcription: String? = null
        var labels: List<String> = emptyList()
        var ocr: String? = null

        audioData?.let { transcription = transcribeAudio(it.bytes) }
        imageData?.let {
            val (imageLabels, imageOcr) = inspectImage(it.bytes)
            labels = imageLabels
            ocr = imageOcr
        }
        return OnDevicePrompts.mediaPreamble(transcription, labels, ocr)
    }

    // --- Chat ---

    override suspend fun sendMessage(
        conversationHistory: String,
        message: String,
        systemPrompt: String,
        toolExecutor: ToolExecutor?
    ): Result<String> = withContext(Dispatchers.IO) {
        val inference = ensureModelLoaded()
            ?: return@withContext Result.failure(IllegalStateException("No on-device AI model installed. Download one in Settings."))

        val prompt = buildChatPrompt(conversationHistory, message)

        try {
            val response = inferenceMutex.withLock { inference.generateResponse(prompt) }
            if (response.isBlank()) {
                Result.failure(IllegalStateException("Empty response from on-device model"))
            } else {
                Result.success(response.trim())
            }
        } catch (e: Exception) {
            Log.e(TAG, "On-device chat failed", e)
            Result.failure(e)
        }
    }

    override fun sendMessageStream(
        conversationHistory: String,
        message: String,
        systemPrompt: String,
        toolExecutor: ToolExecutor?
    ): Flow<ChatStreamEvent> = callbackFlow {
        var futureRef: ListenableFuture<String>? = null

        launch(Dispatchers.IO) {
            val inference = ensureModelLoaded()
            if (inference == null) {
                trySend(ChatStreamEvent.Error(IllegalStateException("No on-device AI model installed. Download one in Settings.")))
                close()
                return@launch
            }

            val prompt = buildChatPrompt(conversationHistory, message)
            val lastResponse = AtomicReference("")

            try {
                // Hold the inference mutex for the whole generation so worker
                // enrichment and chat can never interleave inside MediaPipe.
                inferenceMutex.withLock {
                    val future = inference.generateResponseAsync(
                        prompt,
                        ProgressListener<String> { partial, _ ->
                            val current = partial ?: ""
                            val previous = lastResponse.get()
                            if (current.length > previous.length && current.startsWith(previous)) {
                                trySend(ChatStreamEvent.Content(current.substring(previous.length)))
                                lastResponse.set(current)
                            }
                        }
                    )
                    futureRef = future
                    val full = future.get()
                    val previous = lastResponse.get()
                    if (full.length > previous.length && full.startsWith(previous)) {
                        trySend(ChatStreamEvent.Content(full.substring(previous.length)))
                    }
                    trySend(ChatStreamEvent.Done)
                }
            } catch (e: Exception) {
                trySend(ChatStreamEvent.Error(e))
            } finally {
                close()
            }
        }

        awaitClose {
            runCatching { futureRef?.cancel(true) }
        }
    }

    override suspend fun sendMessageWithMedia(
        conversationHistory: String,
        message: String?,
        audioData: AudioData?,
        imageData: ImageData?,
        systemPrompt: String,
        toolExecutor: ToolExecutor?
    ): Result<String> = withContext(Dispatchers.IO) {
        val mediaPreamble = buildMediaPreamble(audioData, imageData)
        val userMessage = buildString {
            append(mediaPreamble ?: "")
            append(message ?: "(see attached media)")
        }
        sendMessage(conversationHistory, userMessage, systemPrompt, toolExecutor)
    }

    override fun sendMessageWithMediaStream(
        conversationHistory: String,
        message: String?,
        audioData: AudioData?,
        imageData: ImageData?,
        systemPrompt: String,
        toolExecutor: ToolExecutor?
    ): Flow<ChatStreamEvent> = flow {
        val mediaPreamble = buildMediaPreamble(audioData, imageData)
        val userMessage = buildString {
            append(mediaPreamble ?: "")
            append(message ?: "(see attached media)")
        }
        sendMessageStream(conversationHistory, userMessage, systemPrompt, toolExecutor)
            .collect { emit(it) }
    }.flowOn(Dispatchers.IO)

    private fun buildChatPrompt(conversationHistory: String, message: String): String =
        buildString {
            append(OnDevicePrompts.chatSystemPrompt())
            append("\n\n")
            if (conversationHistory.isNotBlank()) {
                append(conversationHistory.take(MAX_CONTEXT_CHARS))
                append("\n\n")
            }
            append("User: ").append(message.trim())
            append("\nAssistant:")
        }

    // --- Memory enrichment ---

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
        responseSchemaJson: String
    ): Result<AiAnalysisDto> = withContext(Dispatchers.IO) {

        // 1) Deterministic on-device perception — runs even without the LLM.
        val transcription = audioData?.let { transcribeAudio(it.bytes) }
        val imageLabels = ArrayList<String>()
        var ocrText: String? = null
        imageDataList.take(MAX_IMAGES_PER_MEMORY).forEach { image ->
            val (labels, ocr) = inspectImage(image.bytes)
            imageLabels.addAll(labels)
            ocrText = listOfNotNull(ocrText, ocr).joinToString("\n").take(2000)
        }

        val fallbackInputs = OnDeviceFallback.EnrichmentInputs(
            userText = userText,
            ocrText = ocrText,
            transcription = transcription,
            imageLabels = imageLabels,
            bookmarkTitle = bookmarkTitle,
            bookmarkDescription = bookmarkDescription,
            isImage = imageDataList.isNotEmpty(),
            isAudio = audioData != null
        )
        val fallback = OnDeviceFallback.enrich(fallbackInputs)

        // 2) LLM refinement when a model is installed.
        val inference = ensureModelLoaded()
        if (inference == null) {
            Log.i(TAG, "Enrichment completed with deterministic on-device signals only")
            return@withContext Result.success(fallback)
        }

        val prompt = OnDevicePrompts.enrichmentPrompt(
            userText = userText,
            ocrText = ocrText,
            imageLabels = imageLabels,
            transcription = transcription,
            bookmarkTitle = bookmarkTitle,
            bookmarkDescription = bookmarkDescription,
            bookmarkUrl = bookmarkUrl,
            existingCollections = existingCollections
        )

        try {
            val response = inferenceMutex.withLock { inference.generateResponse(prompt) }
            val parsed = OnDeviceJsonParser.parse(response, gson)
            if (parsed == null) {
                Log.w(TAG, "On-device LLM output unusable; using deterministic enrichment")
                return@withContext Result.success(fallback)
            }
            var merged = parsed.copy(
                audioTranscription = (transcription ?: parsed.audioTranscription ?: fallback.audioTranscription)
                    ?.take(MAX_TRANSCRIPTION_CHARS),
                imageAnalysis = (parsed.imageAnalysis ?: fallback.imageAnalysis)
                    ?.take(MAX_IMAGE_ANALYSIS_CHARS)
            )
            if (merged.tags.isEmpty()) {
                // A model answer without usable tags must not degrade the
                // memory below what the deterministic signals can give.
                merged = merged.copy(tags = fallback.tags)
            }
            Result.success(merged)
        } catch (e: Exception) {
            Log.e(TAG, "On-device enrichment failed; using deterministic fallback", e)
            Result.success(fallback)
        }
    }

    // --- User context profile ---

    override suspend fun generateUserContext(memoryText: String): Result<String> = withContext(Dispatchers.IO) {
        if (memoryText.isBlank()) return@withContext Result.success("")

        val inference = ensureModelLoaded()
            ?: return@withContext Result.success(memoryText.take(600))

        try {
            if (memoryText.length <= CONTEXT_BATCH_CHARS) {
                Result.success(summarize(inference, memoryText))
            } else {
                // Map-reduce: small models degrade badly past a couple of
                // thousand tokens, so summarize in batches then merge.
                val batches = memoryText.chunked(CONTEXT_BATCH_CHARS)
                val partials = batches.mapNotNull { batch ->
                    runCatching { summarize(inference, batch) }.getOrNull()
                        ?.takeIf { it.isNotBlank() }
                }
                if (partials.isEmpty()) return@withContext Result.success(memoryText.take(600))
                val merged = summarize(inference, OnDevicePrompts.userContextMergePrompt(partials))
                Result.success(merged)
            }
        } catch (e: Exception) {
            Log.e(TAG, "On-device user context failed", e)
            Result.success(memoryText.take(600))
        }
    }

    private suspend fun summarize(inference: LlmInference, text: String): String =
        inferenceMutex.withLock {
            val prompt = buildString {
                append(OnDevicePrompts.userContextPrompt())
                append('\n')
                append(text)
            }
            inference.generateResponse(prompt).trim()
        }
}
