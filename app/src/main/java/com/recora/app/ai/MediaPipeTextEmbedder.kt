package com.recora.app.ai

import android.content.Context
import android.util.Log
import com.google.mediapipe.tasks.text.textembedder.TextEmbedder
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MediaPipeTextEmbedder @Inject constructor(
    @ApplicationContext private val context: Context,
    private val diagnostics: com.recora.app.ai.ondevice.DiagnosticsBuffer
) {
    companion object {
        /** Bumped with the MediaPipe tasks-text version that produced the vectors. */
        const val PROCESSOR_VERSION = "mediapipe-text-embedder-1.2.2"
        private const val TAG = "MediaPipeTextEmbedder"
    }

    private var embedder: TextEmbedder? = null
    private var currentModelPath: String? = null

    fun isModelAvailable(modelPath: String?): Boolean =
        !modelPath.isNullOrBlank() && File(modelPath).exists()

    fun embed(text: String, modelPath: String): Result<FloatArray> {
        if (text.isBlank()) return Result.failure(IllegalArgumentException("Embedding text is empty"))

        return try {
            val activeEmbedder = ensureModelLoaded(modelPath)
                ?: return Result.failure(IllegalStateException("Embedding model not loaded at $modelPath"))

            val result = activeEmbedder.embed(text)
            val vector = result.embeddingResult().embeddings()
                .firstOrNull()
                ?.floatEmbedding()
                ?: return Result.failure(IllegalStateException("Embedding result contained no vectors"))
            Result.success(vector)
        } catch (e: Exception) {
            Log.e(TAG, "Embedding failed", e)
            Result.failure(e)
        }
    }

    fun close() {
        try {
            embedder?.close()
        } catch (e: Exception) {
            Log.w(TAG, "Error closing embedder", e)
        }
        embedder = null
        currentModelPath = null
    }

    private fun ensureModelLoaded(modelPath: String): TextEmbedder? {
        if (embedder != null && currentModelPath == modelPath) return embedder
        if (embedder != null) close()

        val file = File(modelPath)
        if (!file.exists()) {
            Log.e(TAG, "Model file not found at $modelPath")
            return null
        }

        return try {
            embedder = TextEmbedder.createFromFile(context, file)
            currentModelPath = modelPath
            embedder
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load embedding model (${e.javaClass.simpleName})")
            // A model imported for an older MediaPipe release cannot be
            // loaded any more. Record it: release builds strip logcat, and
            // the user needs to know why semantic search stopped working.
            diagnostics.log("Recorai.Embed", "Embedding model failed to load (${e.javaClass.simpleName})", e)
            null
        }
    }
}
