package com.example.recora.processing

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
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

    suspend fun extractText(imageUri: Uri): Result<String> = withContext(Dispatchers.IO) {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val image = InputImage.fromFilePath(context, imageUri)
            val text = recognizer.process(image).await()
            Result.success(normalize(text.text) ?: "")
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            recognizer.close()
        }
    }
}
