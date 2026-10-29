package com.recora.app.ai.ondevice

import android.app.ActivityManager
import android.content.Context
import android.os.StatFs
import android.util.Log
import com.google.gson.Gson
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
import java.util.concurrent.ConcurrentHashMap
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
    @ApplicationContext private val context: Context,
    private val diagnostics: com.recora.app.ai.ondevice.DiagnosticsBuffer
) {
    companion object {
        private const val MODELS_DIR = "ondevice_models"
        private const val STT_DIR = "stt"
        private const val READ_CHUNK = 64 * 1024
        /** Free storage kept aside so a download never fills the device up. */
        private const val RESERVED_STORAGE_BYTES = 200L * 1024 * 1024
        private const val MARKER_SUFFIX = ".recora-install.json"
    }

    /** How an installed model relates to the catalogue entry it must match. */
    enum class InstallState {
        /** Nothing on disk for this catalogue entry. */
        NotInstalled,

        /** On disk and matching the catalogue digest, size and revision. */
        Verified,

        /** On disk but not matching the catalogue: wrong bytes, size or version. */
        Corrupt
    }

    /** What this device can afford to run an on-device model. */
    data class DeviceCapabilities(
        val totalRamBytes: Long,
        val freeStorageBytes: Long
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val downloadMutex = Mutex()

    private val gson = Gson()

    /**
     * Verification verdicts keyed by the content signature of the installed
     * payload, so a full re-hash only happens when the bytes on disk changed.
     */
    private val verifiedCache = ConcurrentHashMap<String, Boolean>()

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

    /**
     * True when the installed payload matches the catalogue entry: identity,
     * revision (the pinned digest), expected size and content integrity.
     * A file that merely exists is never enough.
     */
    suspend fun isUsable(model: OnDeviceModelRegistry.OnDeviceModel): Boolean =
        verifyInstalled(model)

    /** Not installed, installed and verified, or installed but not trustworthy. */
    suspend fun installState(model: OnDeviceModelRegistry.OnDeviceModel): InstallState {
        val path = installedPath(model) ?: return InstallState.NotInstalled
        return if (verifyInstalled(model)) InstallState.Verified else InstallState.Corrupt
    }

    /**
     * Resolves the active LLM to load: a verified download first (bigger
     * model wins), then the legacy user-imported path. Models are no longer
     * part of the APK, so nothing works offline until a model is downloaded.
     */
    suspend fun resolveLlmPath(
        legacyCustomPath: String?,
        candidates: List<OnDeviceModelRegistry.OnDeviceModel> = OnDeviceModelRegistry.llmModels
    ): String? {
        val curated = candidates
            .filter { isUsable(it) }
            .maxByOrNull { it.sizeBytes } // prefer the bigger (smarter) model
        if (curated != null) return installedPath(curated)

        if (!legacyCustomPath.isNullOrBlank() && File(legacyCustomPath).exists()) {
            return legacyCustomPath
        }
        return null
    }

    suspend fun resolveSttPaths(): List<String> {
        val locale = java.util.Locale.getDefault()
        val preferred = locale.language
        val models = OnDeviceModelRegistry.sttModels.sortedByDescending { model ->
            when (model.languageCode) {
                preferred -> 2
                else -> 1
            }
        }

        val paths = mutableListOf<String>()
        for (model in models) {
            if (isUsable(model)) {
                installedPath(model)?.let { paths.add(it) }
            }
        }
        return paths.distinct()
    }

    /** Resolves the installed STT model directory. */
    suspend fun resolveSttPath(): String? = resolveSttPaths().firstOrNull()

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
                markerFile(model).delete()
                _downloadStates.update { it + (model.id to ModelDownloadState.Idle) }
                removed
            } catch (e: Exception) {
                Log.w(TAG, "Failed to delete model ${model.id}: ${e.message}")
                false
            }
        }

    /**
     * Downloads a model over HTTPS, verifies its SHA-256 digest and installs
     * it atomically. Progress is published through [downloadStates]. An
     * interrupted download continues from the bytes already on disk, but only
     * when the server confirms the exact range; anything else restarts from
     * zero.
     */
    suspend fun download(model: OnDeviceModelRegistry.OnDeviceModel): Result<File> =
        withContext(Dispatchers.IO) {
            downloadMutex.withLock {
                try {
                    // Reuse only what is already installed AND matches the
                    // catalogue. A file that merely exists may be truncated,
                    // tampered with or from another model revision.
                    val existing = installedPath(model)
                    if (existing != null && verifyInstalledLocked(model)) {
                        _downloadStates.update { it + (model.id to ModelDownloadState.Done) }
                        return@withContext Result.success(File(existing))
                    }

                    _downloadStates.update { it + (model.id to ModelDownloadState(status = ModelDownloadState.Status.Downloading, progress = 0f)) }

                    val partial = File(modelsDir, model.fileName + ".part")
                    val result = fetchIntoPartial(model, partial).fold(
                        onSuccess = { file ->
                            if (model.isArchive) extractArchive(model, file) else installVerifiedFile(model, file)
                        },
                        onFailure = { Result.failure(it) }
                    )

                    result.fold(
                        onSuccess = { file ->
                            _downloadStates.update { it + (model.id to ModelDownloadState.Done) }
                            Result.success(file)
                        },
                        onFailure = { e ->
                            Log.e(TAG, "Model download failed: ${model.id}", e)
                            diagnostics.log("Recorai.ModelManager", "Download failed: ${model.id}: ${e.message}")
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

    /**
     * Streams the model into [partial]. A previous attempt is continued with
     * a byte range request, but only when the server answers with 206 and a
     * Content-Range that matches the bytes already on disk. Anything else
     * restarts the download from zero.
     */
    private fun fetchIntoPartial(
        model: OnDeviceModelRegistry.OnDeviceModel,
        partial: File
    ): Result<File> {
        var offset = if (partial.exists()) partial.length() else 0L
        if (!ModelDownloadSupport.shouldResume(offset, model.sizeBytes)) {
            partial.delete()
            offset = 0L
        }

        var restart = true
        while (restart) {
            restart = false
            val request = Request.Builder().url(model.url).apply {
                if (offset > 0) header("Range", "bytes=$offset-")
            }.build()
            client.newCall(request).execute().use { response ->
                val body = response.body
                if (!response.isSuccessful || body == null) {
                    throw IllegalStateException("Download failed: HTTP ${response.code}")
                }
                if (response.code == 206) {
                    val range = ModelDownloadSupport.parseContentRange(response.header("Content-Range"))
                    if (!ModelDownloadSupport.isValidResume(range, offset, model.sizeBytes)) {
                        // The server continued from a different place, so the
                        // bytes on disk cannot be used as a prefix.
                        partial.delete()
                        offset = 0L
                        restart = true
                        return@use
                    }
                    appendToPartial(model, partial, body.byteStream(), offset)
                } else {
                    // No range support: the body is the complete file.
                    partial.delete()
                    offset = 0L
                    appendToPartial(model, partial, body.byteStream(), 0L)
                }
            }
        }

        if (partial.length() != model.sizeBytes) {
            throw IllegalStateException("Size mismatch: expected ${model.sizeBytes} bytes, got ${partial.length()}")
        }
        if (!digestOf(partial).equals(model.sha256, ignoreCase = true)) {
            partial.delete()
            throw IllegalStateException("Integrity check failed for ${model.id}")
        }
        return Result.success(partial)
    }

    /** Appends the response body to the partial file, enforcing the pinned size. */
    private fun appendToPartial(
        model: OnDeviceModelRegistry.OnDeviceModel,
        partial: File,
        input: java.io.InputStream,
        offset: Long
    ) {
        FileOutputStream(partial, offset > 0).use { out ->
            val buffer = ByteArray(READ_CHUNK)
            var read = offset
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                read += n
                // A pinned-size model must never stream unbounded data into
                // app storage; abort the moment we know. The bytes are no
                // longer a valid prefix, so the partial file is dropped.
                if (read > model.sizeBytes) {
                    partial.delete()
                    throw IllegalStateException("Stream exceeds expected size for ${model.id}")
                }
                publishProgress(model.id, read, model.sizeBytes)
            }
        }
    }

    /**
     * Moves a verified download into place. A model that is already installed
     * is kept until the new file is in place, so a failed install never leaves
     * the app without a working model.
     */
    private fun installVerifiedFile(
        model: OnDeviceModelRegistry.OnDeviceModel,
        verified: File
    ): Result<File> {
        val target = File(modelsDir, model.fileName)
        val backup = File(modelsDir, model.fileName + ".previous")
        backup.delete()
        val hadPrevious = target.exists()
        if (hadPrevious && !target.renameTo(backup)) {
            return Result.failure(IllegalStateException("Could not set aside previous model ${model.id}"))
        }
        if (!verified.renameTo(target)) {
            if (hadPrevious) backup.renameTo(target)
            return Result.failure(IllegalStateException("Could not finalize model ${model.id}"))
        }
        backup.delete()
        Log.i(TAG, "Installed on-device model ${model.id} (${target.length()} bytes)")
        return Result.success(target)
    }

    /** SHA-256 of a file on disk. */
    private fun digestOf(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(READ_CHUNK)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digestToString(digest)
    }

    /** RAM and free storage of this device, used to judge which models can run. */
    fun deviceCapabilities(): DeviceCapabilities {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memoryInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memoryInfo)
        val stat = StatFs(context.filesDir.path)
        return DeviceCapabilities(
            totalRamBytes = memoryInfo.totalMem,
            freeStorageBytes = stat.availableBytes
        )
    }

    /** True when this device has the RAM and the free storage the model needs. */
    fun isSupported(model: OnDeviceModelRegistry.OnDeviceModel): Boolean {
        val capabilities = deviceCapabilities()
        return capabilities.totalRamBytes >= model.minimumRamBytes &&
            capabilities.freeStorageBytes >= model.sizeBytes + RESERVED_STORAGE_BYTES
    }

    private fun publishProgress(id: String, read: Long, total: Long) {
        val progress = if (total > 0) read.toFloat() / total else 0f
        _downloadStates.update {
            it + (id to ModelDownloadState(status = ModelDownloadState.Status.Downloading, progress = progress.coerceIn(0f, 1f)))
        }
    }

    /**
     * Extracts a verified archive into the STT dir and removes the zip. The
     * archive is unpacked next to the current model and only swapped in when
     * it is complete, so a broken archive never removes a working model.
     */
    private fun extractArchive(model: OnDeviceModelRegistry.OnDeviceModel, zip: File): Result<File> {
        val root = model.extractedDirName!!
        val extractedDir = File(sttDir, root)
        val stagingDir = File(sttDir, "$root.new")
        val backupDir = File(sttDir, "$root.previous")
        return try {
            stagingDir.deleteRecursively()
            backupDir.deleteRecursively()

            java.util.zip.ZipFile(zip).use { archive ->
                val entries = archive.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    // Archives from the publisher usually contain the
                    // model root directory; strip it to avoid nesting
                    // stt/<root>/<root>/... which would break Vosk.
                    val entryName = entry.name.removePrefix("$root/")
                    if (entryName.isBlank()) {
                        // The archive's own root directory entry: the model
                        // dir itself. Nothing to do.
                        continue
                    }
                    val out = File(stagingDir, entryName)
                    // Zip-slip guard: every output must stay inside this
                    // model's own directory, not merely inside stt/
                    val modelRoot = stagingDir.canonicalPath + File.separator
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

            if (!stagingDir.isDirectory || stagingDir.listFiles()?.isEmpty() != false) {
                stagingDir.deleteRecursively()
                return Result.failure(IllegalStateException("Archive extraction failed"))
            }

            val hadPrevious = extractedDir.exists()
            if (hadPrevious && !extractedDir.renameTo(backupDir)) {
                stagingDir.deleteRecursively()
                return Result.failure(IllegalStateException("Could not set aside previous model ${model.id}"))
            }
            if (!stagingDir.renameTo(extractedDir)) {
                if (hadPrevious) backupDir.renameTo(extractedDir)
                stagingDir.deleteRecursively()
                return Result.failure(IllegalStateException("Could not install model ${model.id}"))
            }
            backupDir.deleteRecursively()
            writeMarker(model, extractedDir)

            Log.i(TAG, "Installed on-device STT model ${model.id}")
            Result.success(extractedDir)
        } catch (e: Exception) {
            zip.delete()
            stagingDir.deleteRecursively()
            Result.failure(e)
        }
    }

    /**
     * Verifies the installed payload against the catalogue entry. Files are
     * checked by size and SHA-256; extracted archives are checked against the
     * install marker written when they were unpacked, which pins the archive
     * digest and a digest of the unpacked tree.
     */
    suspend fun verifyInstalled(model: OnDeviceModelRegistry.OnDeviceModel): Boolean =
        withContext(Dispatchers.IO) {
            downloadMutex.withLock { verifyInstalledLocked(model) }
        }

    private fun verifyInstalledLocked(model: OnDeviceModelRegistry.OnDeviceModel): Boolean {
        val path = installedPath(model) ?: return false
        return if (model.isArchive) {
            verifyExtractedArchive(model, File(path))
        } else {
            verifyModelFile(model, File(path))
        }
    }

    private fun verifyModelFile(model: OnDeviceModelRegistry.OnDeviceModel, file: File): Boolean {
        if (!file.isFile) return false
        if (file.length() != model.sizeBytes) return false
        val key = "${file.absolutePath}|${file.length()}|${file.lastModified()}|${model.sizeBytes}|${model.sha256}"
        verifiedCache[key]?.let { return it }
        val matches = digestOf(file).equals(model.sha256, ignoreCase = true)
        verifiedCache[key] = matches
        return matches
    }

    private fun verifyExtractedArchive(
        model: OnDeviceModelRegistry.OnDeviceModel,
        dir: File
    ): Boolean {
        if (!dir.isDirectory) return false
        val marker = readMarker(model) ?: return false
        if (!marker.modelId.equals(model.id, ignoreCase = true)) return false
        if (!marker.archiveSha256.equals(model.sha256, ignoreCase = true)) return false
        if (marker.archiveSizeBytes != model.sizeBytes) return false

        val tree = treeSignature(dir)
        val key = "${dir.absolutePath}|${marker.treeSha256}|${tree.bytes}|${tree.files}|${tree.newest}|${model.sha256}|${model.sizeBytes}"
        verifiedCache[key]?.let { return it }
        val matches = tree.bytes == marker.treeBytes &&
            tree.files == marker.treeFiles &&
            treeDigest(dir) == marker.treeSha256
        verifiedCache[key] = matches
        return matches
    }

    /**
     * Install marker for an extracted archive: which catalogue entry produced
     * it and what the unpacked tree looked like.
     */
    private data class InstallMarker(
        val modelId: String,
        val archiveSha256: String,
        val archiveSizeBytes: Long,
        val treeSha256: String,
        val treeBytes: Long,
        val treeFiles: Int
    )

    private fun markerFile(model: OnDeviceModelRegistry.OnDeviceModel): File {
        val root = model.extractedDirName ?: model.fileName
        return File(sttDir, root + MARKER_SUFFIX)
    }

    private fun readMarker(model: OnDeviceModelRegistry.OnDeviceModel): InstallMarker? = try {
        val file = markerFile(model)
        if (!file.isFile) null else gson.fromJson(file.readText(), InstallMarker::class.java)
    } catch (e: Exception) {
        Log.w(TAG, "Install marker unreadable for ${model.id}: ${e.message}")
        null
    }

    private fun writeMarker(model: OnDeviceModelRegistry.OnDeviceModel, dir: File) {
        val tree = treeSignature(dir)
        val marker = InstallMarker(
            modelId = model.id,
            archiveSha256 = model.sha256,
            archiveSizeBytes = model.sizeBytes,
            treeSha256 = treeDigest(dir),
            treeBytes = tree.bytes,
            treeFiles = tree.files
        )
        try {
            markerFile(model).writeText(gson.toJson(marker))
        } catch (e: Exception) {
            Log.w(TAG, "Could not write install marker for ${model.id}: ${e.message}")
        }
    }

    /** Cheap description of an extracted tree: size, file count, newest file. */
    private data class TreeSignature(val bytes: Long, val files: Int, val newest: Long)

    private fun treeSignature(dir: File): TreeSignature {
        var bytes = 0L
        var files = 0
        var newest = 0L
        for (file in dir.walkTopDown().filter { it.isFile }) {
            bytes += file.length()
            files++
            newest = maxOf(newest, file.lastModified())
        }
        return TreeSignature(bytes, files, newest)
    }

    /** SHA-256 over the sorted relative paths and contents of a directory. */
    private fun treeDigest(dir: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val files = dir.walkTopDown().filter { it.isFile }
            .sortedBy { it.relativeTo(dir).path }
        for (file in files) {
            digest.update(file.relativeTo(dir).path.toByteArray())
            FileInputStream(file).use { input ->
                val buffer = ByteArray(READ_CHUNK)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    digest.update(buffer, 0, n)
                }
            }
        }
        return digestToString(digest)
    }

    private fun digestToString(digest: MessageDigest): String =
        digest.digest().joinToString("") { "%02x".format(it) }
}
