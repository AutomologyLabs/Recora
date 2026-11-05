package com.recora.app.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import androidx.exifinterface.media.ExifInterface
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
import java.io.FileInputStream
import java.util.Objects
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val TAG = "FileUtils"
private const val MAX_IMAGE_DOWNLOAD_BYTES = 10L * 1024 * 1024 // 10 MB
private val UNSAFE_FILE_CHARS = Regex("[\\\\/:*?\"<>|]")

/** The app-private directory that holds the gallery thumbnails. */
const val THUMBNAIL_DIRECTORY = "thumbnails"

/** The longest edge of a gallery thumbnail. */
const val THUMBNAIL_MAX_EDGE = 512

/** The quality of a gallery thumbnail. */
private const val THUMBNAIL_QUALITY = 85

/**
 * The power of two a bitmap is sampled down by, so the decoded image stays
 * around the requested edge length.
 */
internal fun thumbnailSampleSize(width: Int, height: Int, maxEdge: Int): Int {
    var sample = 1
    var longest = maxOf(width, height)
    while (longest / 2 >= maxEdge) {
        sample *= 2
        longest /= 2
    }
    return sample
}

/**
 * The photo picker reports the media id with the extension of the file.
 *
 * The id is not a name: the name of that photo lives in the gallery row with
 * the same id.
 */
internal fun isMediaId(name: String): Boolean {
    val trimmed = name.trim()
    val stem = trimmed.substringBeforeLast('.', trimmed)
    return stem.isNotBlank() && stem.all { it.isDigit() }
}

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

        // A file that already lives in this app's private storage is reused
        // instead of copied again, so a staged import is not duplicated.
        internalFileFor(uri, fileType)?.let { existing ->
            val digest = if (fingerprint) {
                runCatching { existing.inputStream().use { ContentFingerprint.from(it) } }.getOrNull()
            } else {
                null
            }
            return CopyResult(Uri.fromFile(existing), digest)
        }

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
                // The original name travels with the copy: it tells a
                // screenshot from a photo, and the uuid keeps the name unique.
                val originalStem = sourceStem(uri)
                val namePart = originalStem?.let { "_$it" } ?: ""
                val fileName = "${fileType.uppercase()}_${timeStamp}_${uuid}$namePart$fileExtension"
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
                Log.w(TAG, "Copy attempt ${attempt + 1}/$maxAttempts failed; retrying (${e.javaClass.simpleName})")
                attempt++
                if (attempt < maxAttempts) {
                    kotlinx.coroutines.delay(delayMs)
                }
            } catch (e: Exception) {
                Log.e(TAG, "File copy failed (${e.javaClass.simpleName})")
                return null
            }
        }
        Log.e(TAG, "Failed to copy file after $maxAttempts attempts.")
        return null
    }

    private data class CopyResult(val uri: Uri, val fingerprint: ContentFingerprint?)

    /**
     * The name of the source media without its extension.
     *
     * A picked file is copied into app storage before the memory exists, so
     * the original name is the only proof left of what the media was.
     */
    private fun sourceStem(uri: Uri): String? = try {
        val displayName = when (uri.scheme) {
            "content" -> displayNameOf(uri)?.takeIf { !isMediaId(it) } ?: displayNameFromMediaId(uri)
            "file" -> uri.lastPathSegment
            else -> null
        }
        val stem = displayName?.trim()?.let { it.substringBeforeLast('.', it) }
        stem
            ?.replace(UNSAFE_FILE_CHARS, "_")
            ?.trim()
            ?.take(60)
            ?.takeIf { it.isNotBlank() && !isMediaId(it) }
    } catch (_: Exception) {
        null
    }

    /** The display name a provider reports for a media row. */
    private fun displayNameOf(uri: Uri): String? =
        context.contentResolver.query(
            uri,
            arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val index = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
            if (index >= 0) cursor.getString(index) else null
        }

    /**
     * The display name of a picked photo.
     *
     * The picker serves its own URI, which reports the media id; the name of
     * that photo lives in the gallery row with the same id.
     */
    private fun displayNameFromMediaId(uri: Uri): String? {
        val id = uri.lastPathSegment?.toLongOrNull() ?: return null
        return displayNameOf(Uri.parse("${MediaStore.Images.Media.EXTERNAL_CONTENT_URI}/$id"))
    }

    /**
     * Returns the app-private file for [uri] when it already is one, so the
     * file is not copied a second time.
     */
    private fun internalFileFor(uri: Uri, fileType: String): File? {
        if (uri.scheme != "file") return null
        val path = uri.path ?: return null
        val file = File(path)
        if (!file.exists()) return null
        val root = when (fileType) {
            "image" -> File(context.filesDir, "images")
            "audio" -> File(context.filesDir, "audio")
            "video" -> File(context.filesDir, "videos")
            else -> context.filesDir
        }
        return try {
            file.takeIf { it.canonicalPath.startsWith(root.canonicalPath) }
        } catch (_: Exception) {
            null
        }
    }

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

    /**
     * A small preview of an image, stored in the app's private storage.
     *
     * The gallery shows the preview instead of the full-size image, so a PNG
     * screenshot is no longer unpacked in full for every tile. The original
     * stays where it is for the viewer.
     *
     * Returns null when the image cannot be read.
     */
    suspend fun createThumbnail(imageUri: Uri): Uri? = withContext(Dispatchers.IO) {
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(imageUri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            } ?: return@withContext null
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

            val options = BitmapFactory.Options().apply {
                inSampleSize = thumbnailSampleSize(bounds.outWidth, bounds.outHeight, THUMBNAIL_MAX_EDGE)
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val decoded = context.contentResolver.openInputStream(imageUri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            } ?: return@withContext null

            val scaled = scaleToFit(decoded, THUMBNAIL_MAX_EDGE)
            val oriented = rotateForExif(imageUri, scaled)
            val directory = File(context.filesDir, THUMBNAIL_DIRECTORY).apply {
                if (!exists()) mkdirs()
            }
            val target = File(directory, "THUMB_${java.util.UUID.randomUUID().toString().substring(0, 8)}.jpg")
            FileOutputStream(target).use { output ->
                oriented.compress(Bitmap.CompressFormat.JPEG, THUMBNAIL_QUALITY, output)
            }
            if (oriented !== scaled) oriented.recycle()
            if (scaled !== decoded) scaled.recycle()
            decoded.recycle()
            Uri.fromFile(target)
        } catch (e: Exception) {
            Log.w(TAG, "Thumbnail generation failed (${e.javaClass.simpleName})")
            null
        }
    }

    /** True when the file of the uri is there. */
    fun fileExists(uri: Uri): Boolean = try {
        when (uri.scheme) {
            "file" -> uri.path?.let { File(it).isFile } == true
            "content" -> context.contentResolver.openInputStream(uri)?.use { true } == true
            else -> false
        }
    } catch (_: Exception) {
        false
    }

    /** Deletes the thumbnail of a memory that is gone for good. */
    fun deleteThumbnail(thumbnailUri: String?) {
        thumbnailUri?.let { uriString ->
            val uri = Uri.parse(uriString)
            if (uri.scheme == "file") deleteFile(uri)
        }
    }

    private fun scaleToFit(bitmap: Bitmap, maxEdge: Int): Bitmap {
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest <= maxEdge) return bitmap
        val ratio = maxEdge.toFloat() / longest
        val width = maxOf(1, (bitmap.width * ratio).toInt())
        val height = maxOf(1, (bitmap.height * ratio).toInt())
        return Bitmap.createScaledBitmap(bitmap, width, height, true)
    }

    private fun rotateForExif(imageUri: Uri, bitmap: Bitmap): Bitmap {
        val matrix = Matrix()
        when (readExifOrientation(imageUri)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return try {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        } catch (_: Exception) {
            bitmap
        }
    }

    /**
     * The rotation the source asks for.
     *
     * A content uri is read through its file descriptor: on some devices the
     * EXIF data is only there (seen on MIUI).
     */
    private fun readExifOrientation(imageUri: Uri): Int = try {
        val exif = when (imageUri.scheme) {
            "file" -> imageUri.path
                ?.let { path -> File(path).takeIf { it.exists() } }
                ?.let { ExifInterface(it) }
            else -> context.contentResolver.openFileDescriptor(imageUri, "r")?.use { descriptor ->
                FileInputStream(descriptor.fileDescriptor).use { stream ->
                    ExifInterface(stream)
                }
            }
        }
        exif?.getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        ) ?: ExifInterface.ORIENTATION_NORMAL
    } catch (_: Exception) {
        ExifInterface.ORIENTATION_NORMAL
    }

    fun deleteFile(uri: Uri): Boolean {
        Log.d(TAG, "Attempting file deletion for URI scheme: ${uri.scheme}")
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
                    Log.w(TAG, "Attempted direct deletion of unsupported content URI")
                    false
                }
                else -> {
                    Log.w(TAG, "Unsupported URI scheme for deletion")
                    false
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "File deletion failed (${e.javaClass.simpleName})")
            false
        }
    }
    suspend fun downloadImageFromUrl(imageUrl: String): Uri? {
        Log.d(TAG, "Downloading image")
        return withContext(Dispatchers.IO) {
            var file: File? = null
            try {
                executePublicGet(imageUrl).use { safeResponse ->
                    val response = safeResponse.response
                    if (!response.isSuccessful) return@withContext null
                    val body = response.body
                    val contentType = body.contentType()?.toString()
                    if (contentType != null && !contentType.startsWith("image/", ignoreCase = true)) {
                        return@withContext null
                    }
                    if (body.contentLength() > MAX_IMAGE_DOWNLOAD_BYTES) return@withContext null

                    val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                    val uuid = java.util.UUID.randomUUID().toString().substring(0, 8)
                    val fileName = "DOWNLOAD_${timeStamp}_${uuid}.jpg"
                    val imageDir = File(context.filesDir, "images")
                    if (!imageDir.exists()) imageDir.mkdirs()
                    val downloadFile = File(imageDir, fileName)
                    file = downloadFile

                    body.byteStream().use { input ->
                        FileOutputStream(downloadFile).use { output ->
                            val buffer = ByteArray(64 * 1024)
                            var written = 0L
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
                }
                val newFileUri = Uri.fromFile(file)
                Log.d(TAG, "Image downloaded successfully")
                newFileUri
            } catch (e: Exception) {
                file?.delete()
                Log.w(TAG, "Image download failed (${e.javaClass.simpleName})")
                null
            }
        }
    }
}
