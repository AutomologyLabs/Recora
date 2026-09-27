package com.recora.app.utils

import android.content.Context
import android.net.Uri
import android.util.Log
import com.recora.app.domain.identity.ContentFingerprint
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.DigestInputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

import androidx.core.content.FileProvider
import java.util.Objects
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val TAG = "FileUtils"
private const val MAX_IMAGE_DOWNLOAD_BYTES = 10L * 1024 * 1024 // 10 MB

data class FingerprintedFile(val uri: Uri, val fingerprint: ContentFingerprint)

@Singleton
class FileUtils @Inject constructor(@ApplicationContext private val context: Context) {

    suspend fun copyFileToInternalStorage(uri: Uri, fileType: String): Uri? =
        copyFileToInternalStorage(uri, fileType, fingerprint = false)?.uri

    suspend fun copyFileToInternalStorageWithFingerprint(uri: Uri, fileType: String): FingerprintedFile? {
        val copy = copyFileToInternalStorage(uri, fileType, fingerprint = true) ?: return null
        return FingerprintedFile(copy.uri, requireNotNull(copy.fingerprint))
    }

    private suspend fun copyFileToInternalStorage(
        uri: Uri,
        fileType: String,
        fingerprint: Boolean
    ): CopyResult? {
        Log.d(TAG, "Copying file to internal storage")
        var attempt = 0
        val maxAttempts = 5
        val delayMs = 500L

        while (attempt < maxAttempts) {
            try {
                val inputStream = when (uri.scheme) {
                    "content" -> {
                        Log.d(TAG, "URI scheme is 'content', using ContentResolver.")
                        context.contentResolver.openInputStream(uri)
                    }
                    "file" -> {
                        // Direct file reads are restricted to app-private storage;
                        // external file:// paths from other apps are rejected.
                        uri.path?.let { path ->
                            val requested = java.io.File(path)
                            val canonical = requested.canonicalFile.path
                            val privateRoot = context.filesDir.canonicalFile.path
                            val cacheRoot = context.cacheDir.canonicalFile.path
                            if (canonical.startsWith(privateRoot) || canonical.startsWith(cacheRoot)) {
                                requested.inputStream()
                            } else {
                                Log.w(TAG, "Rejected file path outside app storage")
                                null
                            }
                        }
                    }
                    else -> throw IllegalArgumentException("Unsupported URI scheme: ${uri.scheme}")
                } ?: return null

                val fileExtension = when (fileType) {
                    "image" -> ".jpg"
                    "audio" -> ".m4a"
                    "video" -> ".mp4"
                    else -> ""
                }
                val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val uuid = java.util.UUID.randomUUID().toString().substring(0, 8)
                val fileName = "${fileType.uppercase()}_${timeStamp}_${uuid}$fileExtension"
                // One folder per media kind keeps app-private storage organized
                val targetDir = when (fileType) {
                    "image" -> File(context.filesDir, "images")
                    "audio" -> File(context.filesDir, "audio")
                    "video" -> File(context.filesDir, "videos")
                    else -> context.filesDir
                }
                if (!targetDir.exists()) targetDir.mkdirs()
                val file = File(targetDir, fileName)
                Log.d(TAG, "Creating new file at: ${file.absolutePath}")
                val outputStream = FileOutputStream(file)
                val digest = if (fingerprint) MessageDigest.getInstance("SHA-256") else null

                inputStream.use { input ->
                    outputStream.use { output ->
                        if (digest == null) {
                            input.copyTo(output)
                        } else {
                            DigestInputStream(input, digest).copyTo(output)
                        }
                    }
                }
                val newFileUri = Uri.fromFile(file)
                Log.d(TAG, "File copied successfully")
                val contentFingerprint = digest?.digest()?.let(ContentFingerprint::fromDigest)
                return CopyResult(newFileUri, contentFingerprint)
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Failed to copy file (Attempt ${attempt + 1}/$maxAttempts): content is pending or trashed. Retrying...", e)
                attempt++
                if (attempt < maxAttempts) {
                    kotlinx.coroutines.delay(delayMs)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to copy file", e)
                return null
            }
        }
        Log.e(TAG, "Failed to copy file after $maxAttempts attempts.")
        return null
    }

    private data class CopyResult(val uri: Uri, val fingerprint: ContentFingerprint?)

    fun createImageUri(): Uri {
        val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val imageFileName = "JPEG_${timeStamp}_"
        val storageDir: File? = context.externalCacheDir
        val image = File.createTempFile(
            imageFileName,  /* prefix */
            ".jpg",         /* suffix */
            storageDir      /* directory */
        )
        return FileProvider.getUriForFile(
            Objects.requireNonNull(context),
            context.packageName + ".provider",
            image
        )
    }

    fun deleteFile(uri: Uri): Boolean {
        Log.d(TAG, "Attempting to delete file from URI: $uri")
        return try {
            when (uri.scheme) {
                "file" -> {
                    val file = File(uri.path!!)
                    if (file.exists()) {
                        file.delete().also {
                            Log.d(TAG, "File deleted: $it")
                        }
                    } else {
                        Log.d(TAG, "File does not exist")
                        false
                    }
                }
                "content" -> {
                    // For content URIs, we might not have direct file access or ownership.
                    // If the content URI points to a file copied by the app, its scheme would be "file".
                    // If it's from a media picker, it's managed by the system.
                    Log.w(TAG, "Attempted to delete content URI. Not supported for direct file deletion: $uri")
                    false
                }
                else -> {
                    Log.w(TAG, "Unsupported URI scheme for deletion: ${uri.scheme}")
                    false
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to delete file", e)
            false
        }
    }
    suspend fun downloadImageFromUrl(imageUrl: String): Uri? {
        Log.d(TAG, "Downloading image")
        return withContext(Dispatchers.IO) {
            var file: File? = null
            try {
                val url = java.net.URL(imageUrl)
                val protocol = url.protocol
                if (protocol != "http" && protocol != "https") return@withContext null
                val connection = url.openConnection() as? java.net.HttpURLConnection
                    ?: return@withContext null
                connection.connectTimeout = 10000
                connection.readTimeout = 10000
                connection.instanceFollowRedirects = false
                connection.connect()
                if (connection.responseCode !in 200..299) return@withContext null
                val contentType = connection.contentType
                if (contentType != null && !contentType.startsWith("image/")) return@withContext null
                // Cap download size to prevent disk exhaustion from a malicious URL.
                val contentLength = connection.contentLengthLong
                if (contentLength > MAX_IMAGE_DOWNLOAD_BYTES) return@withContext null
                val inputStream = connection.inputStream

                val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val uuid = java.util.UUID.randomUUID().toString().substring(0, 8)
                val fileName = "DOWNLOAD_${timeStamp}_${uuid}.jpg"
                val imageDir = File(context.filesDir, "images")
                if (!imageDir.exists()) imageDir.mkdirs()
                file = File(imageDir, fileName)
                val outputStream = FileOutputStream(file)

                var written = 0L
                inputStream.use { input ->
                    outputStream.use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            written += read
                            if (written > MAX_IMAGE_DOWNLOAD_BYTES) {
                                throw IOException("Image download exceeded size limit")
                            }
                            output.write(buffer, 0, read)
                        }
                    }
                }
                val newFileUri = Uri.fromFile(file)
                Log.d(TAG, "Image downloaded successfully")
                newFileUri
            } catch (e: Exception) {
                file?.delete()
                Log.e(TAG, "Failed to download image", e)
                null
            }
        }
    }
}
