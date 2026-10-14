package com.recora.app.ai.ondevice

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeler
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "OnDeviceVision"

/**
 * Lightweight on-device vision: ML Kit image labelling gives the local LLM
 * real understanding of photo content for a fraction of the cost of a
 * multimodal model. Bundled model is a few MB and runs in tens of ms.
 */
@Singleton
class OnDeviceImageAnalyzer @Inject constructor() {

    data class ImageContext(
        val labels: List<String>,
        val hasContent: Boolean
    )

    private var labeler: ImageLabeler? = null

    suspend fun analyze(jpegBytes: ByteArray): Result<ImageContext> = withContext(Dispatchers.Default) {
        try {
            val bitmap = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size)
                ?: return@withContext Result.success(ImageContext(emptyList(), false))
            val result = analyzeBitmap(bitmap)
            bitmap.recycle()
            result
        } catch (e: Exception) {
            Log.w(TAG, "Image analysis failed: ${e.message}")
            Result.success(ImageContext(emptyList(), false))
        }
    }

    suspend fun analyzeBitmap(bitmap: Bitmap): Result<ImageContext> = withContext(Dispatchers.Default) {
        try {
            val activeLabeler = labeler ?: ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS).also {
                labeler = it
            }
            val labels = activeLabeler.process(InputImage.fromBitmap(bitmap, 0)).await()
                .filter { it.confidence >= 0.4f }
                .take(10)
                .map { "${it.text.replaceFirstChar { c -> c.uppercase() }} (${"%.2f".format(it.confidence)})" }
            Result.success(ImageContext(labels, labels.isNotEmpty()))
        } catch (e: Exception) {
            Log.w(TAG, "Image labeling failed: ${e.message}")
            Result.success(ImageContext(emptyList(), false))
        }
    }

    fun close() {
        try {
            labeler?.close()
        } catch (e: Exception) {
            Log.w(TAG, "Error closing labeler: ${e.message}")
        }
        labeler = null
    }
}
