package com.recora.app.processing

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class OcrTextExtractor @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        const val PROCESSOR_VERSION = "mlkit-text-recognition-16.0.1"

        fun normalize(raw: String?): String? =
            raw?.trim()?.replace(Regex("\\s+"), " ")?.takeIf { it.isNotEmpty() }
    }

    /**
     * The recognizer of the app.
     *
     * Loading it is expensive, so one client serves every image of a
     * processing burst. [release] closes it when the burst is over - but
     * only when no other worker is still reading with it.
     */
    private var recognizer: TextRecognizer? = null
    private var inFlight = 0
    private var closeWhenIdle = false

    private suspend fun <T> withClient(block: suspend (TextRecognizer) -> T): T {
        val client = synchronized(this) {
            inFlight++
            closeWhenIdle = false
            recognizer ?: TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                .also { recognizer = it }
        }
        try {
            return block(client)
        } finally {
            val close = synchronized(this) {
                inFlight--
                inFlight == 0 && closeWhenIdle
            }
            if (close) release()
        }
    }

    /** Closes the recognizer; the next extraction creates a new one. */
    fun release() {
        synchronized(this) {
            if (inFlight > 0) {
                // Another worker is still reading with it: it is closed when
                // that work is done.
                closeWhenIdle = true
                return
            }
            runCatching { recognizer?.close() }
            recognizer = null
        }
    }

    suspend fun extractText(imageUri: Uri): Result<String> = withContext(Dispatchers.IO) {
        try {
            val image = InputImage.fromFilePath(context, imageUri)
            val text = withClient { client -> client.process(image).await() }
            Result.success(normalize(text.text) ?: "")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * OCR over an in-memory bitmap, used by the on-device AI provider which
     * already holds decoded image bytes.
     */
    suspend fun extractTextFromBitmap(bitmap: Bitmap): Result<String> = withContext(Dispatchers.IO) {
        // ML Kit 16.0.1 Latin text recognition handles English and basic
        // Latin-script text. Hindi/Devanagari OCR requires the separate
        // text-recognition-devanagari Dynamite module which resolves at
        // runtime via Play Services; the dependency is declared but the
        // options class is not visible to the Kotlin compiler without the
        // full classpath. For now, Latin OCR covers English content and
        // the LLM can still describe Hindi images from vision labels.
        try {
            val text = withClient { client -> client.process(InputImage.fromBitmap(bitmap, 0)).await() }
            Result.success(normalize(text.text) ?: "")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
