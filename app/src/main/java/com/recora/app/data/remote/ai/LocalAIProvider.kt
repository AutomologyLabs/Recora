package com.recora.app.data.remote.ai

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.ThinkingConfig
import com.google.gson.Gson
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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "OnDeviceAIProvider"

/**
 * Fully offline AI provider. Everything runs on the phone:
 *  - Qwen 3 (curated LiteRT-LM model, bundled in the APK) for text generation
 *  - Vosk for audio transcription
 *  - ML Kit image labelling + OCR for vision
 * No network request is made; no byte of user data leaves the device.
 *
 * The LLM runs on Google's LiteRT-LM engine (com.google.ai.edge.litertlm),
 * the production runtime Chrome and the AI Edge Gallery use for these
 * models. The earlier MediaPipe tasks-genai runtime segfaulted during
 * generation with the litert-community model files; this engine is the one
 * they are built for.
 */
@Singleton
class LocalAIProvider @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val gson: Gson,
    private val modelManager: OnDeviceModelManager,
    private val transcriber: OnDeviceSpeechTranscriber,
    private val imageAnalyzer: OnDeviceImageAnalyzer,
    private val ocrTextExtractor: OcrTextExtractor,
    private val diagnostics: com.recora.app.ai.ondevice.DiagnosticsBuffer
) : AIProvider {

    companion object {
        /** Upper bound of images fed to on-device vision per memory. */
        private const val MAX_IMAGES_PER_MEMORY = 3
        private const val MAX_CONTEXT_CHARS = 6000
        private const val CONTEXT_BATCH_CHARS = 2500

        // Must mirror the parser caps: merged fields re-entering the DTO
        // from deterministic signals keep the same limits as model output.
        private const val MAX_TRANSCRIPTION_CHARS = 8000
        private const val MAX_IMAGE_ANALYSIS_CHARS = 4000

        /** Enrichment JSON fits well under this. */
        private const val ENRICHMENT_MAX_OUTPUT_TOKENS = 1024
        private const val CHAT_MAX_OUTPUT_TOKENS = 2048

        /** Qwen 3 thinking output adds minutes on a phone; disable it. */
        private val THINKING_OFF = ThinkingConfig(enableThinking = false, thinkingTokenBudget = 0)

        /** Some models emit think tags regardless of config; strip them. */
        private val THINK_BLOCK: Regex = run {
            val lt = Char(60)
            val gt = Char(62)
            val openTag = buildString { append(lt); append("think"); append(gt) }
            val closeTag = buildString { append(lt); append('/'); append("think"); append(gt) }
            Regex(Regex.escape(openTag) + "[\\s\\S]*?" + Regex.escape(closeTag))
        }
    }

    override val providerName: String = "Recorai (On-Device)"

    private var engine: Engine? = null
    private var engineModelPath: String? = null
    private val loadMutex = Mutex()

    /** LiteRT-LM runs one inference at a time; serialize every generation. */
    private val inferenceMutex = Mutex()

    override fun initialize(apiKey: String) {
        // Model resolution happens lazily on first use via the model manager.
        Log.i(TAG, "On-device provider ready; models resolve lazily")
    }

    /**
     * Resolves the active LLM: curated downloaded model first (bigger model
     * wins), then the bundled APK model, then the legacy user-imported path.
     */
    private suspend fun resolveModelPath(): String? {
        val legacy = settingsRepository.localModelPathFlow.first()
        return modelManager.resolveLlmPath(legacy)
    }

    private suspend fun ensureEngine(): Engine? = loadMutex.withLock {
        val modelPath = resolveModelPath()
        if (modelPath.isNullOrBlank()) {
            Log.w(TAG, "No on-device LLM installed; deterministic-only enrichment in effect")
            return null
        }
        if (engine != null && engineModelPath == modelPath) {
            return engine
        }
        runCatching { engine?.close() }
        engine = null
        return try {
            val config = EngineConfig(
                modelPath = modelPath,
                backend = Backend.CPU(),
                cacheDir = context.cacheDir.path
            )
            val created = Engine(config)
            created.initialize()
            engine = created
            engineModelPath = modelPath
            Log.i(TAG, "On-device LLM loaded (${File(modelPath).length() / 1024 / 1024}MB)")
            created
        } catch (e: Throwable) {
            engineModelPath = null
            Log.e(TAG, "On-device LLM load failed (${e.javaClass.simpleName}): ${e.message}")
            diagnostics.log("Recorai.LLM", "Engine load failed for $modelPath", e)
            null
        }
    }

    override fun isEnabled(): Boolean = true

    override fun disable() {
        try {
            engine?.close()
        } catch (e: Exception) {
            Log.w(TAG, "Error closing engine", e)
        }
        engine = null
        engineModelPath = null
        transcriber.close()
        imageAnalyzer.close()
        Log.i(TAG, "On-device provider unloaded; memory returned to the phone")
    }

    /**
     * Unload the LLM once a processing burst is done. On 6 GB phones the
     * resident model makes Recora the first target of the low memory killer
     * and drags the whole device, so the model must not stay resident after
     * work. Reloading takes a few seconds when the next request arrives.
     */
    override suspend fun releaseMemory() {
        // Same lock order as generation (inference, then load) so this can
        // never free an engine a live generation is still using.
        inferenceMutex.withLock {
            loadMutex.withLock {
                try {
                    engine?.close()
                } catch (e: Exception) {
                    Log.w(TAG, "Error unloading engine after burst", e)
                }
                if (engine != null) {
                    Log.i(TAG, "LLM unloaded after processing; memory returned")
                }
                engine = null
                engineModelPath = null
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
        val temp = File.createTempFile("ondevice_stt_", ".m4a", context.cacheDir)
        return try {
            temp.writeBytes(bytes)
            transcriber.transcribe(temp).getOrNull()?.takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            Log.w(TAG, "On-device transcription failed: ${e.message}")
            diagnostics.log("Recorai.STT", "Transcription failed", e)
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

    /**
     * Reads EXIF GPS from the first image that carries it and resolves the
     * locality, so enrichment can name the place the photo was taken.
     */
    private fun photoLocationOf(imageDataList: List<ImageData>): String? {
        if (imageDataList.isEmpty()) return null
        return try {
            for (image in imageDataList.take(MAX_IMAGES_PER_MEMORY)) {
                val exif = androidx.exifinterface.media.ExifInterface(
                    java.io.ByteArrayInputStream(image.bytes)
                )
                val latLong = exif.latLong ?: continue
                val geocoder = android.location.Geocoder(context, java.util.Locale.ENGLISH)
                val addresses = geocoder.getFromLocation(latLong[0], latLong[1], 1)
                val locality = addresses?.firstOrNull()?.locality
                    ?: addresses?.firstOrNull()?.subLocality
                    ?: continue
                return locality.trim()
            }
            null
        } catch (e: Exception) {
            null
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

    // --- Generation core ---

    /**
     * One-shot generation on a fresh conversation. The native call runs
     * non-cancellable: WorkManager cancels a worker on every fresh save, and
     * tearing into a live inference is what segfaulted the previous runtime.
     */
    private suspend fun generateOnce(
        prompt: String,
        systemInstruction: String?,
        maxOutputTokens: Int
    ): String? {
        val activeEngine = ensureEngine() ?: return null
        return inferenceMutex.withLock {
            withContext(NonCancellable) {
                try {
                    val config = ConversationConfig(
                        systemInstruction = systemInstruction?.let { Contents.of(Content.Text(it)) },
                        maxOutputToken = maxOutputTokens,
                        thinkingConfig = THINKING_OFF
                    )
                    activeEngine.createConversation(config).use { conversation ->
                        val response = conversation.sendMessage(prompt)
                        response.plainText()
                    }
                } catch (e: Throwable) {
                    Log.e(TAG, "On-device generation failed (${e.javaClass.simpleName}): ${e.message}")
                    diagnostics.log("Recorai.LLM", "Generation failed (${e.javaClass.simpleName})", e)
                    null
                }
            }
        }
    }

    private fun Message.plainText(): String {
        // In litertlm 0.16.x, Message.contents is a Contents wrapper whose
        // own contents list holds the Content items.
        val items = contents.contents
        val parts = ArrayList<String>(items.size)
        for (item in items) {
            if (item is Content.Text) parts.add(item.text)
        }
        return THINK_BLOCK.replace(parts.joinToString("\n"), "").trim()
    }

    // --- Chat ---

    override suspend fun sendMessage(
        conversationHistory: String,
        message: String,
        systemPrompt: String,
        toolExecutor: ToolExecutor?
    ): Result<String> = withContext(Dispatchers.IO) {
        val prompt = buildChatPrompt(conversationHistory, message)
        val response = generateOnce(
            prompt = prompt,
            systemInstruction = OnDevicePrompts.chatSystemPrompt(),
            maxOutputTokens = CHAT_MAX_OUTPUT_TOKENS
        )
        if (response.isNullOrBlank()) {
            Result.failure(IllegalStateException(if (response == null) "No on-device AI model installed. Download one in Settings." else "Empty response from on-device model"))
        } else {
            Result.success(response)
        }
    }

    override fun sendMessageStream(
        conversationHistory: String,
        message: String,
        systemPrompt: String,
        toolExecutor: ToolExecutor?
    ): Flow<ChatStreamEvent> = callbackFlow {
        launch(Dispatchers.IO) {
            val activeEngine = ensureEngine()
            if (activeEngine == null) {
                trySend(ChatStreamEvent.Error(IllegalStateException("No on-device AI model installed. Download one in Settings.")))
                close()
                return@launch
            }

            val prompt = buildChatPrompt(conversationHistory, message)
            var lastLength = 0

            inferenceMutex.withLock {
                val config = ConversationConfig(
                    systemInstruction = Contents.of(Content.Text(OnDevicePrompts.chatSystemPrompt())),
                    maxOutputToken = CHAT_MAX_OUTPUT_TOKENS,
                    thinkingConfig = THINKING_OFF
                )
                activeEngine.createConversation(config).use { conversation ->
                    try {
                        // Streaming with the LiteRT-LM callback flow; each
                        // emission is the message so far, so emit deltas.
                        withContext(NonCancellable) {
                            conversation.sendMessageAsync(prompt).collect { partial ->
                                val text = partial.plainText()
                                if (text.length > lastLength) {
                                    trySend(ChatStreamEvent.Content(text.substring(lastLength)))
                                    lastLength = text.length
                                }
                            }
                        }
                        trySend(ChatStreamEvent.Done)
                        close()
                    } catch (e: Throwable) {
                        trySend(ChatStreamEvent.Error(e))
                        close()
                    }
                }
            }
        }
        awaitClose { }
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
    ): Flow<ChatStreamEvent> = callbackFlow {
        launch(Dispatchers.IO) {
            val mediaPreamble = buildMediaPreamble(audioData, imageData)
            val userMessage = buildString {
                append(mediaPreamble ?: "")
                append(message ?: "(see attached media)")
            }
            sendMessageStream(conversationHistory, userMessage, systemPrompt, toolExecutor)
                .collect { trySend(it) }
            close()
        }
        awaitClose { }
    }

    private fun buildChatPrompt(conversationHistory: String, message: String): String =
        buildString {
            if (conversationHistory.isNotBlank()) {
                append(conversationHistory.take(MAX_CONTEXT_CHARS))
                append("\n\n")
            }
            val trimmed = message.trim()
            append("User: ")
            append(trimmed)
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
        responseSchemaJson: String,
        photoLocation: String?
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
        val resolvedLocation = photoLocation
            ?: if (imageDataList.isNotEmpty()) photoLocationOf(imageDataList) else null
        val prompt = OnDevicePrompts.enrichmentPrompt(
            userText = userText,
            ocrText = ocrText,
            imageLabels = imageLabels,
            transcription = transcription,
            bookmarkTitle = bookmarkTitle,
            bookmarkDescription = bookmarkDescription,
            bookmarkUrl = bookmarkUrl,
            existingCollections = existingCollections,
            photoLocation = resolvedLocation
        )

        val response = generateOnce(
            prompt = prompt,
            systemInstruction = null,
            maxOutputTokens = ENRICHMENT_MAX_OUTPUT_TOKENS
        )
        if (response == null) {
            Log.i(TAG, "Enrichment completed with deterministic on-device signals only")
            return@withContext Result.success(fallback)
        }

        val parsed = OnDeviceJsonParser.parse(response, gson)
        if (parsed == null) {
            Log.w(TAG, "On-device LLM output unusable; using deterministic enrichment")
            diagnostics.log("Recorai.Enrich", "Model output unparseable, fell back to deterministic enrichment")
            return@withContext Result.success(fallback)
        }
        var merged = parsed.copy(
            audioTranscription = (transcription ?: parsed.audioTranscription ?: fallback.audioTranscription)
                ?.take(MAX_TRANSCRIPTION_CHARS),
            imageAnalysis = (parsed.imageAnalysis ?: fallback.imageAnalysis)
                ?.take(MAX_IMAGE_ANALYSIS_CHARS)
        )
        // Ground the model tags in this memory's own material so invented
        // or misspelled terms never reach the database; whatever survives
        // joins the deterministic labels instead of replacing them.
        val sourceMaterial = listOf(
            userText, ocrText, transcription, bookmarkTitle, bookmarkDescription, resolvedLocation
        ).filterNotNull().joinToString("\n")
        val grounded = OnDeviceJsonParser.groundedTags(
            merged.tags,
            sourceMaterial,
            imageLabels.joinToString(", ") { it.substringBefore(" (") }
        )
        val groundedTags = (grounded + fallback.tags).distinct().take(8)
        merged = merged.copy(tags = groundedTags)
        if (merged.tags.isEmpty()) {
            merged = merged.copy(tags = fallback.tags)
        }
        Result.success(merged)
    }

    // --- User context profile ---

    override suspend fun generateUserContext(memoryText: String): Result<String> = withContext(Dispatchers.IO) {
        if (memoryText.isBlank()) return@withContext Result.success("")

        if (memoryText.length <= CONTEXT_BATCH_CHARS) {
            val summary = generateOnce(memoryText, OnDevicePrompts.userContextPrompt(), ENRICHMENT_MAX_OUTPUT_TOKENS)
            Result.success(summary ?: memoryText.take(600))
        } else {
            // Map-reduce: small models degrade badly past a couple of
            // thousand tokens, so summarize in batches then merge.
            val batches = memoryText.chunked(CONTEXT_BATCH_CHARS)
            val partials = batches.mapNotNull { batch ->
                generateOnce(batch, OnDevicePrompts.userContextPrompt(), ENRICHMENT_MAX_OUTPUT_TOKENS)
                    ?.takeIf { it.isNotBlank() }
            }
            if (partials.isEmpty()) return@withContext Result.success(memoryText.take(600))
            val merged = generateOnce(
                OnDevicePrompts.userContextMergePrompt(partials),
                OnDevicePrompts.userContextPrompt(),
                ENRICHMENT_MAX_OUTPUT_TOKENS
            )
            Result.success(merged ?: memoryText.take(600))
        }
    }
}
