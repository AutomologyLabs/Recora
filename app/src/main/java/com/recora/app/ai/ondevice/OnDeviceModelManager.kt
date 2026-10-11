package com.recora.app.ai.ondevice

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "OnDeviceModelManager"

data class ModelDownloadState(
    val status: Status = ModelDownloadState.Status.Idle,
    val progress: Float = 0f,
    val error: String? = null
) {
    enum class Status { Idle, Downloading, Verifying, Done, Error }

    companion object {
        val Idle = ModelDownloadState()
        val Done = ModelDownloadState(status = Status.Done)
    }
}

/**
 * Downloads curated on-device AI models, verifies them byte-for-byte, and
 * stores them in app-private storage. All models ship from their upstream
 * open-source publishers directly to the phone — nothing is proxied and no
 * telemetry ever leaves the device.
 */
@Singleton
class OnDeviceModelManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        private const val MODELS_DIR = "ondevice_models"
        private const val STT_DIR = "stt"
        private const val READ_CHUNK = 64 * 1024
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val downloadMutex = Mutex()

    private val _downloadStates = MutableStateFlow<Map<String, ModelDownloadState>>(emptyMap())
    val downloadStates: StateFlow<Map<String, ModelDownloadState>> = _downloadStates.asStateFlow()

    val modelsDir: File
        get() = File(context.filesDir, MODELS_DIR).apply { mkdirs() }

    private val sttDir: File
        get() = File(modelsDir, STT_DIR).apply { mkdirs() }

    /** Absolute path of an installed model, or null when it is not present. */
    fun installedPath(model: OnDeviceModelRegistry.OnDeviceModel): String? {
        val target = if (model.isArchive) {
            model.extractedDirName?.let { File(sttDir, it) } ?: return null
        } else {
            File(modelsDir, model.fileName)
        }
        return if (target.exists()) target.absolutePath else null
    }

    fun isDownloaded(model: OnDeviceModelRegistry.OnDeviceModel): Boolean =
        installedPath(model) != null

    /** True when the extracted/archive payload passes integrity spot checks. */
    fun isUsable(model: OnDeviceModelRegistry.OnDeviceModel): Boolean {
        val path = installedPath(model) ?: return false
        val target = File(path)
        return if (model.isArchive) {
            target.isDirectory && target.listFiles()?.isNotEmpty() == true
        } else {
            target.isFile && target.length() == model.sizeBytes
        }
    }

    /**
     * Resolves the active LLM to load: a verified curated download, or the
     * legacy user-imported path from settings when one exists.
     */
    fun resolveLlmPath(legacyCustomPath: String?): String? {
        val curated = OnDeviceModelRegistry.llmModels
            .filter { isUsable(it) }
            .maxByOrNull { it.sizeBytes } // prefer the bigger (smarter) model
        if (curated != null) return installedPath(curated)
        if (!legacyCustomPath.isNullOrBlank() && File(legacyCustomPath).exists()) {
            return legacyCustomPath
        }
        return null
    }

    /** Resolves the installed STT model directory, if any. */
    fun resolveSttPath(): String? =
        OnDeviceModelRegistry.sttModels.firstOrNull { isUsable(it) }?.let { installedPath(it) }

    fun storageUsedBytes(): Long {
        val files = modelsDir.walkTopDown().filter { it.isFile }.toList()
        return files.sumOf { it.length() }
    }

    suspend fun delete(model: OnDeviceModelRegistry.OnDeviceModel): Boolean =
        downloadMutex.withLock {
            try {
                val target = if (model.isArchive) {
                    model.extractedDirName?.let { File(sttDir, it) }
                } else {
                    File(modelsDir, model.fileName)
                }
                val removed = when {
                    target == null -> false
                    target.isDirectory -> target.deleteRecursively()
                    else -> target.delete()
                }
                _downloadStates.update { it + (model.id to ModelDownloadState.Idle) }
                removed
            } catch (e: Exception) {
                Log.w(TAG, "Failed to delete model ${model.id}: ${e.message}")
                false
            }
        }

    /**
     * Downloads a model over HTTPS, verifies its SHA-256 digest and installs
     * it atomically. Progress is published through [downloadStates].
     */
    suspend fun download(model: OnDeviceModelRegistry.OnDeviceModel): Result<File> =
        withContext(Dispatchers.IO) {
            downloadMutex.withLock {
                try {
                    installedPath(model)?.let { return@withContext Result.success(File(it)) }

                    _downloadStates.update { it + (model.id to ModelDownloadState(status = ModelDownloadState.Status.Downloading, progress = 0f)) }

                    val result = if (model.isArchive) {
                        downloadAndExtract(model)
                    } else {
                        downloadAndVerify(model)
                    }

                    result.fold(
                        onSuccess = { file ->
                            _downloadStates.update { it + (model.id to ModelDownloadState.Done) }
                            Result.success(file)
                        },
                        onFailure = { e ->
                            Log.e(TAG, "Model download failed: ${model.id}", e)
                            _downloadStates.update {
                                it + (model.id to ModelDownloadState(status = ModelDownloadState.Status.Error, error = e.message))
                            }
                            Result.failure(e)
                        }
                    )
                } catch (e: Exception) {
                    _downloadStates.update {
                        it + (model.id to ModelDownloadState(status = ModelDownloadState.Status.Error, error = e.message))
                    }
                    Result.failure(e)
                }
            }
        }

    private fun publishProgress(id: String, read: Long, total: Long) {
        val progress = if (total > 0) read.toFloat() / total else 0f
        _downloadStates.update {
            it + (id to ModelDownloadState(status = ModelDownloadState.Status.Downloading, progress = progress.coerceIn(0f, 1f)))
        }
    }

    private fun downloadAndVerify(model: OnDeviceModelRegistry.OnDeviceModel): Result<File> {
        val target = File(modelsDir, model.fileName)
        val partial = File(modelsDir, model.fileName + ".part")
        val digest = MessageDigest.getInstance("SHA-256")
        var read = 0L

        try {
            val response = client.newCall(
                Request.Builder().url(model.url).build()
            ).execute()

            response.use { resp ->
                if (!resp.isSuccessful) {
                    return Result.failure(IllegalStateException("Download failed: HTTP ${resp.code}"))
                }
                val body = resp.body ?: return Result.failure(IllegalStateException("Empty download body"))

                partial.delete()

                partial.outputStream().use { out ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(READ_CHUNK)
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                            digest.update(buffer, 0, n)
                            read += n
                            // A pinned-size model must never stream unbounded
                            // data into app storage; abort the moment we know.
                            if (read > model.sizeBytes) {
                                partial.delete()
                                return Result.failure(IllegalStateException(
                                    "Download exceeds expected size for ${model.id}"
                                ))
                            }
                            publishProgress(model.id, read, model.sizeBytes)
                        }
                    }
                }
            }

            if (read != model.sizeBytes) {
                partial.delete()
                return Result.failure(IllegalStateException(
                    "Size mismatch: expected ${model.sizeBytes} bytes, got $read"
                ))
            }

            val actualHash = digestToString(digest)
            if (!actualHash.equals(model.sha256, ignoreCase = true)) {
                partial.delete()
                return Result.failure(IllegalStateException("Integrity check failed for ${model.id}"))
            }

            if (target.exists()) target.delete()
            if (!partial.renameTo(target)) {
                partial.delete()
                return Result.failure(IllegalStateException("Could not finalize download"))
            }

            Log.i(TAG, "Installed on-device model ${model.id} (${read / 1024 / 1024}MB)")
            return Result.success(target)
        } catch (e: Exception) {
            partial.delete()
            return Result.failure(e)
        }
    }

    private fun downloadAndExtract(model: OnDeviceModelRegistry.OnDeviceModel): Result<File> {
        val zip = File(modelsDir, model.fileName)
        val zipResult = downloadAndVerify(model)
        return zipResult.fold(
            onSuccess = {
                try {
                    val extractedDir = File(sttDir, model.extractedDirName!!)
                    if (extractedDir.exists()) extractedDir.deleteRecursively()

                    val root = model.extractedDirName!!
                    java.util.zip.ZipFile(zip).use { archive ->
                        val entries = archive.entries()
                        while (entries.hasMoreElements()) {
                            val entry = entries.nextElement()
                            // Archives from the publisher usually contain the
                            // model root directory; strip it to avoid nesting
                            // stt/<root>/<root>/... which would break Vosk.
                            val entryName = entry.name.removePrefix("$root/")
                            val out = File(extractedDir, entryName)
                            // Zip-slip guard: every output must stay inside this
                            // model's own directory, not merely inside stt/
                            val modelRoot = extractedDir.canonicalPath + File.separator
                            if (!out.canonicalPath.startsWith(modelRoot)) {
                                throw SecurityException("Archive entry escapes model dir: ${entry.name}")
                            }
                            if (entry.isDirectory) {
                                out.mkdirs()
                            } else {
                                out.parentFile?.mkdirs()
                                archive.getInputStream(entry).use { input ->
                                    FileOutputStream(out).use { output -> input.copyTo(output) }
                                }
                            }
                        }
                    }
                    zip.delete()

                    if (!extractedDir.isDirectory || extractedDir.listFiles()?.isEmpty() != false) {
                        extractedDir.deleteRecursively()
                        return Result.failure(IllegalStateException("Archive extraction failed"))
                    }
                    Log.i(TAG, "Installed on-device STT model ${model.id}")
                    Result.success(extractedDir)
                } catch (e: Exception) {
                    File(sttDir, model.extractedDirName!!).deleteRecursively()
                    Result.failure(e)
                }
            },
            onFailure = { zip.delete(); Result.failure(it) }
        )
    }

    /** Slow-path digest verification for already-installed files. */
    fun verifyInstalled(model: OnDeviceModelRegistry.OnDeviceModel): Boolean {
        return try {
            val path = installedPath(model) ?: return false
            if (model.isArchive) return isUsable(model)
            val file = File(path)
            if (file.length() != model.sizeBytes) return false
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buffer = ByteArray(READ_CHUNK)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    digest.update(buffer, 0, n)
                }
            }
            digestToString(digest).equals(model.sha256, ignoreCase = true)
        } catch (e: Exception) {
            Log.w(TAG, "Verification failed for ${model.id}: ${e.message}")
            false
        }
    }

    private fun digestToString(digest: MessageDigest): String =
        digest.digest().joinToString("") { "%02x".format(it) }
}
