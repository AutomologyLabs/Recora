package com.recora.app.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import com.recora.app.ai.ondevice.OnDeviceEnricher
import com.recora.app.ai.dto.AiAnalysisDto
import com.recora.app.data.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "MemoryAnalysisService"

/** Longest edge of the image copy handed to the on-device perception step. */
private const val MAX_IMAGE_DIMENSION = 1024

/**
 * Turns a stored memory into an on-device analysis.
 *
 * Everything here stays on the phone: the bytes are read from the app's own
 * storage and handed to the local engine, which runs LiteRT-LM, ML Kit and
 * Vosk locally.
 */
@Singleton
class MemoryAnalysisService @Inject constructor(
    @ApplicationContext private val context: Context,
    private val enricher: OnDeviceEnricher,
    private val settingsRepository: SettingsRepository
) {

    suspend fun processMemory(
        imageUris: List<String> = emptyList(),
        audioUri: String?,
        userText: String?,
        bookmarkUrl: String?,
        bookmarkTitle: String?,
        bookmarkDescription: String?,
        existingCollections: List<String> = emptyList(),
        photoLocation: String? = null
    ): Result<AiAnalysisDto> = withContext(Dispatchers.IO) {
        try {
            val imageBytesList = imageUris.mapNotNull { uriString ->
                runCatching { readResizedImage(uriString) }.getOrNull()
            }
            val audioBytes = audioUri?.let { uriString ->
                runCatching { readBytes(uriString) }.getOrElse { e ->
                    Log.e(TAG, "Could not read audio file: $uriString", e)
                    null
                }
            }

            Log.d(TAG, "Enriching memory with ${imageBytesList.size} images on device")

            enricher.processMemory(
                imageBytesList = imageBytesList,
                audioBytes = audioBytes,
                userText = userText,
                bookmarkUrl = bookmarkUrl,
                bookmarkTitle = bookmarkTitle,
                bookmarkDescription = bookmarkDescription,
                existingCollections = existingCollections,
                userSystemPrompt = settingsRepository.userSystemPromptFlow.first(),
                photoLocation = photoLocation
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error processing memory", e)
            Result.failure(e)
        }
    }

    private fun readResizedImage(uriString: String): ByteArray? {
        val bytes = readBytes(uriString) ?: return null
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val resized = resizeBitmap(bitmap, MAX_IMAGE_DIMENSION)
        val outputStream = ByteArrayOutputStream()
        resized.compress(Bitmap.CompressFormat.JPEG, 80, outputStream)
        if (resized !== bitmap) resized.recycle()
        bitmap.recycle()
        return outputStream.toByteArray()
    }

    private fun readBytes(uriString: String): ByteArray? {
        val uri = Uri.parse(uriString)
        return when (uri.scheme) {
            "content" -> context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            "file" -> uri.path?.let { path ->
                val requested = java.io.File(path)
                val canonical = requested.canonicalFile.path
                val privateRoot = context.filesDir.canonicalFile.path
                val cacheRoot = context.cacheDir.canonicalFile.path
                if (canonical.startsWith(privateRoot) || canonical.startsWith(cacheRoot)) {
                    requested.readBytes()
                } else null
            }
            else -> throw IOException("Unsupported URI scheme: ${uri.scheme}")
        }
    }

    private fun resizeBitmap(bitmap: Bitmap, maxDimension: Int): Bitmap {
        val originalWidth = bitmap.width
        val originalHeight = bitmap.height
        var resizedWidth = originalWidth
        var resizedHeight = originalHeight

        if (originalWidth > maxDimension || originalHeight > maxDimension) {
            if (originalWidth > originalHeight) {
                resizedWidth = maxDimension
                resizedHeight = (originalHeight * (maxDimension.toFloat() / originalWidth)).toInt()
            } else {
                resizedHeight = maxDimension
                resizedWidth = (originalWidth * (maxDimension.toFloat() / originalHeight)).toInt()
            }
        }

        return Bitmap.createScaledBitmap(bitmap, resizedWidth, resizedHeight, false)
    }
}
