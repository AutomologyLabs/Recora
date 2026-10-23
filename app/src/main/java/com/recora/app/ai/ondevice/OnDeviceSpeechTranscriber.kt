package com.recora.app.ai.ondevice

import android.content.Context
import android.util.Log
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "OnDeviceSTT"

/** Wire shapes of Vosk result JSON. */
data class VoskWordResult(
    @SerializedName("start") val start: Double = 0.0,
    @SerializedName("end") val end: Double = 0.0,
    @SerializedName("word") val word: String = "",
    @SerializedName("conf") val conf: Double = 1.0
)

data class VoskResult(
    @SerializedName("text") val text: String = "",
    @SerializedName("result") val words: List<VoskWordResult>? = null
)

/**
 * Offline speech-to-text built on Vosk. Runs at faster-than-realtime on a
 * single phone core with ~50 MB of resident memory, entirely on-device.
 */
@Singleton
class OnDeviceSpeechTranscriber @Inject constructor(
    private val modelManager: OnDeviceModelManager,
    private val gson: Gson,
    private val diagnostics: com.recora.app.ai.ondevice.DiagnosticsBuffer
) {
    private var model: Model? = null
    private var modelPath: String? = null
    private val mutex = Mutex()

    /** Set when close() races an active transcription; the model is freed
     *  the moment the running transcribe() releases the mutex. */
    private val closeRequested = java.util.concurrent.atomic.AtomicBoolean(false)

    /** PCM chunk size fed to the recognizer per accept call. */
    private val feedChunkSamples = 8_192

    fun close() {
        if (mutex.tryLock()) {
            try {
                model?.close()
            } catch (e: Exception) {
                Log.w(TAG, "Error closing Vosk model", e)
            }
            model = null
            modelPath = null
            closeRequested.set(false)
            mutex.unlock()
        } else {
            // A transcription is running under the lock; defer the free so we
            // never yank the native Model out from under a live Recognizer.
            closeRequested.set(true)
        }
    }

    fun isAvailable(): Boolean {
        val sttPath = modelManager.resolveSttPath() ?: run {
            diagnostics.log("Recorai.STT", "No on-device speech model available")
            return false
        }
        return if (File(sttPath).isDirectory) {
            true
        } else {
            diagnostics.log("Recorai.STT", "STT path not a directory: $sttPath")
            false
        }
    }

    /**
     * Transcribes an audio file into timestamped text, mirroring the
     * cloud providers' transcript format.
     */
    suspend fun transcribe(audioFile: File): Result<String> = withContext(Dispatchers.IO) {
        val result = mutex.withLock {
            try {
                val sttPaths = modelManager.resolveSttPaths()
                if (sttPaths.isEmpty()) {
                    diagnostics.log("Recorai.STT", "No on-device speech model installed")
                    return@withContext Result.failure(IllegalStateException("No on-device speech model installed"))
                }

                var activeModel: Model? = null
                var lastError: Exception? = null
                for (sttPath in sttPaths) {
                    activeModel = ensureModelLoaded(sttPath)
                    if (activeModel != null) break
                    lastError = IllegalStateException("Vosk model failed to load from $sttPath")
                }

                val resolvedModel = activeModel
                    ?: return@withContext Result.failure(lastError ?: IllegalStateException("Vosk model failed to load"))

                val pcm = AudioPcmDecoder.decodeTo16kMono(audioFile).getOrNull()
                    ?: return@withContext Result.failure(IllegalStateException("Could not decode audio"))

                val recognizer = Recognizer(resolvedModel, 16_000.0f)
                try {
                    recognizer.setWords(true)

                    val words = ArrayList<TranscriptFormatter.TimedWord>()
                    val textParts = ArrayList<String>()
                    var offset = 0

                    while (offset < pcm.size) {
                        val len = minOf(feedChunkSamples, pcm.size - offset)
                        val chunk = pcm.copyOfRange(offset, offset + len)
                        val isLastChunk = offset + len >= pcm.size

                        val utteranceDone = recognizer.acceptWaveForm(chunk, chunk.size)
                        val json = if (utteranceDone) recognizer.finalResult else recognizer.result
                        appendResult(json, words, textParts)

                        if (isLastChunk) {
                            appendResult(recognizer.finalResult, words, textParts)
                        }
                        offset += len
                    }

                    val fallback = textParts.joinToString(" ").trim()
                    val formatted = TranscriptFormatter.format(words, fallback)
                    if (formatted.isEmpty()) {
                        Result.success("")
                    } else {
                        Result.success(formatted)
                    }
                } finally {
                    recognizer.close()
                }
            } catch (e: Exception) {
                Log.e(TAG, "On-device transcription failed", e)
                diagnostics.log("Recorai.STT", "Transcription run failed", e)
                Result.failure(e)
            }
        }
        maybeHandleDeferredClose()
        result
    }

    /** Frees the model if close() was requested while this transcribe held the mutex. */
    private fun maybeHandleDeferredClose() {
        if (closeRequested.compareAndSet(true, false)) {
            if (mutex.tryLock()) {
                try {
                    model?.close()
                } catch (_: Exception) {
                }
                model = null
                modelPath = null
                mutex.unlock()
            } else {
                closeRequested.set(true)
            }
        }
    }

    private fun ensureModelLoaded(sttPath: String): Model? {
        if (model != null && modelPath == sttPath) return model
        try {
            model?.close()
        } catch (_: Exception) {
        }
        return try {
            val loaded = Model(sttPath)
            model = loaded
            modelPath = sttPath
            Log.i(TAG, "Vosk model loaded")
            loaded
        } catch (e: Exception) {
            Log.e(TAG, "Vosk model load failed", e)
            diagnostics.log("Recorai.STT", "Vosk model load failed from $sttPath", e)
            null
        }
    }

    private fun appendResult(json: String, words: MutableList<TranscriptFormatter.TimedWord>, textParts: MutableList<String>) {
        if (json.isBlank()) return
        try {
            val parsed = gson.fromJson(json, VoskResult::class.java) ?: return
            if (parsed.text.isNotBlank()) textParts.add(parsed.text)
            parsed.words?.let { ws ->
                words.addAll(ws.map { TranscriptFormatter.TimedWord(it.start, it.end, it.word) })
            }
        } catch (e: Exception) {
            Log.w(TAG, "Skipping malformed Vosk chunk: ${e.message}")
        }
    }
}
