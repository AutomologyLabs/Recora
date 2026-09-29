package com.recora.app.data.repository

import android.content.Context
import android.net.Uri
import android.util.Log
import com.recora.app.data.local.dao.CollectionDao
import com.recora.app.data.local.dao.MemoryDao
import com.recora.app.data.local.dao.TaskDao
import com.recora.app.data.local.entity.CollectionEntity
import com.recora.app.data.local.entity.MemoryCollectionCrossRef
import com.recora.app.data.local.entity.MemoryEntity
import com.recora.app.data.local.entity.TaskEntity
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.first
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "BackupRepository"

// File names inside the zip
private const val MANIFEST_FILENAME = "manifest.json"
private const val MEMORIES_JSON = "memories.json"
private const val TASKS_JSON = "tasks.json"
private const val COLLECTIONS_JSON = "collections.json"
private const val CROSS_REFS_JSON = "cross_refs.json"
private const val ASSETS_DIR = "assets/"
private const val IMAGES_DIR = "assets/images/"
private const val AUDIO_DIR = "assets/audio/"
private const val VIDEO_DIR = "assets/videos/"

// Bumped any time the export schema changes in a way the importer must branch on.
// 1 = Recora v0.2.0 / v0.3.0: memories.json + assets only
// 2 = Recora v0.3.1+: + tasks.json, collections.json, cross_refs.json, manifest.json
private const val FORMAT_VERSION = 2

// Import hardening limits. Backup files come from arbitrary sources (other apps,
// downloads, other users), so the importer must not trust the archive contents.
// - Entry names must match a flat, safe charset with a known media/text extension
//   (no traversal, no subdirectories, no arbitrary file overwrites)
// - Total extracted bytes are capped to limit zip-bomb disk exhaustion
// - Entry count is capped to limit resource exhaustion
private const val MAX_IMPORT_ENTRIES = 20_000
private const val MAX_IMPORT_TOTAL_BYTES = 2L * 1024 * 1024 * 1024 // 2 GB
private const val MAX_JSON_ENTRY_BYTES = 64 * 1024 * 1024 // 64 MB per JSON entry
private const val MAX_IMPORT_JSON_BYTES = 128L * 1024 * 1024
private val SAFE_ASSET_ENTRY = Regex(
    """^assets/(images|audio|videos)/[A-Za-z0-9._\-]+\.(jpg|jpeg|png|webp|gif|m4a|mp4|mp3|wav|txt|pdf|bin)$""",
    RegexOption.IGNORE_CASE
)

/**
 * Manifest written at the root of the export so future importers can branch on the format.
 * Older backups (v1) won't have this file; the importer treats its absence as format = 1.
 */
data class BackupManifest(
    val format: Int,
    val exportedAt: String,
    val appVersion: String,
    val memoriesChecksum: String? = null
)

@Singleton
class BackupRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val memoryDao: MemoryDao,
    private val taskDao: TaskDao,
    private val collectionDao: CollectionDao,
    private val gson: Gson
) {

    fun exportBackup(uri: Uri): Flow<Result<Unit>> = flow<Result<Unit>> {
        try {
            emit(Result.success(Unit)) // Signal start

            val memories = memoryDao.getAllMemoriesForExport().first()
            val tasks = taskDao.getAllTasksRaw()
            val collections = collectionDao.getAllCollectionsRaw()
            val crossRefs = collectionDao.getAllCrossRefs()

            val memoriesToExport = mutableListOf<MemoryEntity>()
            val addedEntries = mutableSetOf<String>()

            context.contentResolver.openOutputStream(uri)?.use { outputStream ->
                ZipOutputStream(BufferedOutputStream(outputStream)).use { zipOut ->

                    // 1. Process memory media + rewrite paths to relative
                    for (memory in memories) {
                        var exportMemory = memory.copy()

                        memory.imageUri?.let { path ->
                            val fileName = File(path).name
                            val relativePath = "$IMAGES_DIR$fileName"
                            if (addFileToZip(zipOut, path, relativePath, addedEntries)) {
                                exportMemory = exportMemory.copy(imageUri = relativePath)
                            }
                        }

                        memory.imageUris?.let { uris ->
                            val newUris = mutableListOf<String>()
                            for (path in uris) {
                                val fileName = File(path).name
                                val relativePath = "$IMAGES_DIR$fileName"
                                if (addFileToZip(zipOut, path, relativePath, addedEntries)) {
                                    newUris.add(relativePath)
                                } else {
                                    newUris.add(path)
                                }
                            }
                            exportMemory = exportMemory.copy(imageUris = newUris)
                        }

                        memory.audioFilePath?.let { path ->
                            val fileName = File(path).name
                            val relativePath = "$AUDIO_DIR$fileName"
                            if (addFileToZip(zipOut, path, relativePath, addedEntries)) {
                                exportMemory = exportMemory.copy(audioFilePath = relativePath)
                            }
                        }

                        memory.videoFilePath?.let { path ->
                            val fileName = File(path).name
                            val relativePath = "$VIDEO_DIR$fileName"
                            if (addFileToZip(zipOut, path, relativePath, addedEntries)) {
                                exportMemory = exportMemory.copy(videoFilePath = relativePath)
                            }
                        }

                        memoriesToExport.add(exportMemory)
                    }

                    // 2. Manifest first so importers can early-detect the format
                    // 3. Entity tables. The memories payload is serialized once so
                    // its checksum can go into the manifest for integrity validation.
                    val memoriesPayload = gson.toJson(memoriesToExport).toByteArray(Charsets.UTF_8)
                    val memoriesChecksum = java.security.MessageDigest
                        .getInstance("SHA-256")
                        .digest(memoriesPayload)
                        .joinToString("") { "%02x".format(it) }

                    writeJsonEntry(zipOut, MANIFEST_FILENAME, BackupManifest(
                        format = FORMAT_VERSION,
                        exportedAt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US)
                            .format(Date()),
                        appVersion = appVersionName(),
                        memoriesChecksum = memoriesChecksum
                    ))

                    writeJsonEntry(zipOut, MEMORIES_JSON, memoriesToExport)
                    writeJsonEntry(zipOut, TASKS_JSON, tasks)
                    writeJsonEntry(zipOut, COLLECTIONS_JSON, collections)
                    writeJsonEntry(zipOut, CROSS_REFS_JSON, crossRefs)

                    Log.i(TAG, "Export complete: ${memoriesToExport.size} memories, " +
                        "${tasks.size} tasks, ${collections.size} collections, " +
                        "${crossRefs.size} cross-refs")
                }
            }
            emit(Result.success(Unit))
        } catch (e: Exception) {
            Log.e(TAG, "Export failed", e)
            emit(Result.failure(e))
        }
    }.flowOn(Dispatchers.IO)

    fun importBackup(uri: Uri): Flow<Result<Int>> = flow<Result<Int>> {
        val stagingDir = File(context.cacheDir, "backup-import-${java.util.UUID.randomUUID()}")
        try {
            // First pass: drain the zip into memory (JSON strings) and the filesystem (assets).
            // We can't seek a ZipInputStream, so we capture each entry as it appears, then
            // resolve dependencies in order afterwards.
            var manifestJson: String? = null
            var memoriesJson: String? = null
            var tasksJson: String? = null
            var collectionsJson: String? = null
            var crossRefsJson: String? = null
            val stagedAssets = linkedMapOf<String, File>()
            val seenEntries = mutableSetOf<String>()
            stagingDir.mkdirs()

            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                ZipInputStream(BufferedInputStream(inputStream)).use { zipIn ->
                    var entry: ZipEntry? = zipIn.nextEntry
                    var extractedEntries = 0
                    var extractedBytes = 0L
                    var extractedJsonBytes = 0L
                    while (entry != null) {
                        // Count every entry (JSON, assets, junk) so duplicate entries
                        // cannot bypass the cap with tiny compressed sizes.
                        extractedEntries++
                        if (extractedEntries >= MAX_IMPORT_ENTRIES || extractedBytes > MAX_IMPORT_TOTAL_BYTES) {
                            emit(Result.failure(IllegalStateException("Backup exceeds import limits")))
                            return@flow
                        }
                        val entryName = entry!!.name
                        if (!seenEntries.add(entryName)) {
                            emit(Result.failure(IllegalStateException("Backup contains duplicate entries")))
                            return@flow
                        }
                        fun readJsonEntry(): String? {
                            val payload = readJsonEntryLimited(zipIn) ?: return null
                            extractedJsonBytes += payload.toByteArray(Charsets.UTF_8).size
                            return payload.takeIf { extractedJsonBytes <= MAX_IMPORT_JSON_BYTES }
                        }
                        when (val name = entryName) {
                            MANIFEST_FILENAME -> manifestJson = readJsonEntry() ?: run { emit(Result.failure(IllegalStateException("Backup JSON data exceeds import limits"))); return@flow }
                            MEMORIES_JSON -> memoriesJson = readJsonEntry() ?: run { emit(Result.failure(IllegalStateException("Backup JSON data exceeds import limits"))); return@flow }
                            TASKS_JSON -> tasksJson = readJsonEntry() ?: run { emit(Result.failure(IllegalStateException("Backup JSON data exceeds import limits"))); return@flow }
                            COLLECTIONS_JSON -> collectionsJson = readJsonEntry() ?: run { emit(Result.failure(IllegalStateException("Backup JSON data exceeds import limits"))); return@flow }
                            CROSS_REFS_JSON -> crossRefsJson = readJsonEntry() ?: run { emit(Result.failure(IllegalStateException("Backup JSON data exceeds import limits"))); return@flow }
                            else -> {
                                // Only accept flat, safely-named assets. Reject everything else
                                // instead of draining untrusted entries from the zip stream.
                                if (SAFE_ASSET_ENTRY.matches(name)) {
                                    val stagedFile = File(stagingDir, name.removePrefix("assets/"))
                                    if (!stagedFile.parentFile?.mkdirs().let { it == true || stagedFile.parentFile?.isDirectory == true }) {
                                        emit(Result.failure(IllegalStateException("Could not stage backup asset")))
                                        return@flow
                                    }
                                    if (stagedFile.canonicalPath == stagingDir.canonicalPath ||
                                        !stagedFile.canonicalPath.startsWith(stagingDir.canonicalPath + File.separator)
                                    ) {
                                        emit(Result.failure(IllegalStateException("Invalid backup asset path")))
                                        return@flow
                                    }
                                    val copied = FileOutputStream(stagedFile).use { out ->
                                        copyWithLimit(zipIn, out, MAX_IMPORT_TOTAL_BYTES - extractedBytes)
                                    }
                                    extractedBytes += copied
                                    stagedAssets[name] = stagedFile
                                } else {
                                    emit(Result.failure(IllegalStateException("Backup contains an unsupported entry")))
                                    return@flow
                                }
                            }
                        }
                        zipIn.closeEntry()
                        entry = zipIn.nextEntry
                    }
                }
            }

            if (memoriesJson == null) {
                emit(Result.failure(IllegalStateException("Backup is missing $MEMORIES_JSON")))
                return@flow
            }

            val manifest = manifestJson
                ?.let { runCatching { gson.fromJson(it, BackupManifest::class.java) }.getOrNull() }
            val format = manifest?.format ?: 1
            Log.i(TAG, "Importing backup format=$format")

            // ---------- Integrity ----------
            // A manifest checksum that does not match the payload means the backup
            // was truncated or tampered with; refuse rather than import partial data.
            if (manifest?.memoriesChecksum != null) {
                val actualChecksum = java.security.MessageDigest
                    .getInstance("SHA-256")
                    .digest(memoriesJson.toByteArray(Charsets.UTF_8))
                    .joinToString("") { "%02x".format(it) }
                if (!actualChecksum.equals(manifest.memoriesChecksum, ignoreCase = true)) {
                    Log.w(TAG, "Backup integrity check failed")
                    emit(Result.failure(IllegalStateException("Backup integrity check failed")))
                    return@flow
                }
            }

            // ---------- Memories ----------
            val memoryListType = object : TypeToken<List<MemoryEntity>>() {}.type
            val parsedMemories: List<MemoryEntity> = gson.fromJson(memoriesJson, memoryListType)
            val parsedCollections: List<CollectionEntity> = if (format >= 2 && collectionsJson != null) {
                gson.fromJson(collectionsJson, object : TypeToken<List<CollectionEntity>>() {}.type)
            } else emptyList()
            val parsedTasks: List<TaskEntity> = if (format >= 2 && tasksJson != null) {
                gson.fromJson(tasksJson, object : TypeToken<List<TaskEntity>>() {}.type)
            } else emptyList()
            val parsedRefs: List<MemoryCollectionCrossRef> = if (format >= 2 && crossRefsJson != null) {
                gson.fromJson(crossRefsJson, object : TypeToken<List<MemoryCollectionCrossRef>>() {}.type)
            } else emptyList()

            val importedAssetPaths = installStagedAssets(stagedAssets)

            // oldId -> newId so we can rewrite foreign keys later
            val memoryIdMap = HashMap<Int, Int>(parsedMemories.size)
            var memoriesImported = 0

            for (memory in parsedMemories) {
                // Gson bypasses Kotlin defaults, so string/boolean non-null fields
                // (status, type, isHidden) arrive as null from hand-edited or truncated
                // backups and would hit Room NOT NULL constraints. Normalize them;
                // primitive Long timestamps default to 0 from Gson and are harmless.
                val normalized = memory.copy(
                    type = memory.type ?: "MEMORY",
                    isHidden = memory.isHidden ?: false,
                    status = memory.status ?: "PENDING"
                )
                val rewritten = rewriteMemoryAssetPaths(normalized, importedAssetPaths).copy(id = 0)
                val newId = memoryDao.insertMemory(rewritten).toInt()
                memoryIdMap[memory.id] = newId
                memoriesImported++
            }

            // ---------- Collections + tasks + cross-refs ----------
            // Counters used in the log line; they don't surface to the snackbar (which still shows
            // memory count for backwards compatibility), but they do show up in logcat for support.
            var tasksImported = 0
            var tasksOrphaned = 0
            var tasksReconstituted = 0
            var collectionsImported = 0
            var crossRefsImported = 0
            var crossRefsOrphaned = 0

            if (format >= 2) {
                // Collections
                val collectionIdMap = HashMap<Int, Int>()
                for (coll in parsedCollections) {
                    val newId = collectionDao.insertCollection(coll.copy(id = 0)).toInt()
                    collectionIdMap[coll.id] = newId
                    collectionsImported++
                }

                // Tasks (rewrite memoryId via map; drop if memoryId was set but unresolvable)
                for (task in parsedTasks) {
                    val mappedMemoryId = task.memoryId?.let { memoryIdMap[it] }
                    if (task.memoryId != null && mappedMemoryId == null) {
                        // Memory disappeared between export and import; skip orphaned task.
                        tasksOrphaned++
                        continue
                    }
                    taskDao.insertTask(task.copy(id = 0, memoryId = mappedMemoryId))
                    tasksImported++
                }

                // Cross-refs (drop any pair that can't resolve both sides)
                for (ref in parsedRefs) {
                    val newMem = memoryIdMap[ref.memoryId]
                    val newColl = collectionIdMap[ref.collectionId]
                    if (newMem != null && newColl != null) {
                        collectionDao.addMemoryToCollection(MemoryCollectionCrossRef(newMem, newColl))
                        crossRefsImported++
                    } else {
                        crossRefsOrphaned++
                    }
                }
            } else {
                // Format 1 (legacy v0.2.0 / v0.3.0): no separate task table in the backup.
                // Reconstitute AI-detected tasks from each memory's `aiActions` so users at least
                // get their events/to-dos/reminders back.
                for (memory in parsedMemories) {
                    val newMemoryId = memoryIdMap[memory.id] ?: continue
                    val actions = memory.aiActions.orEmpty()
                    if (actions.isEmpty()) continue
                    val tasks = actions.map { action ->
                        TaskEntity(
                            memoryId = newMemoryId,
                            title = action.description.take(50),
                            description = action.description,
                            dueDate = action.date,
                            dueTime = action.time,
                            priority = "MEDIUM",
                            status = "PENDING",
                            type = action.type ?: "TODO",
                            isApproved = true
                        )
                    }
                    taskDao.insertTasks(tasks)
                    tasksReconstituted += tasks.size
                }
            }

            Log.i(TAG, "Import complete (format=$format): " +
                "$memoriesImported memories, $collectionsImported collections, " +
                "$tasksImported tasks (orphaned: $tasksOrphaned, reconstituted from aiActions: $tasksReconstituted), " +
                "$crossRefsImported cross-refs (orphaned: $crossRefsOrphaned)")

            emit(Result.success(memoriesImported))
        } catch (e: Exception) {
            Log.e(TAG, "Import failed (${e.javaClass.simpleName})")
            emit(Result.failure(e))
        } finally {
            stagingDir.deleteRecursively()
        }
    }.flowOn(Dispatchers.IO)

    private fun installStagedAssets(stagedAssets: Map<String, File>): Map<String, String> {
        val installedPaths = mutableMapOf<String, String>()
        for ((entryName, stagedFile) in stagedAssets) {
            val kind = entryName.removePrefix(ASSETS_DIR).substringBefore('/')
            require(kind in setOf("images", "audio", "videos")) { "Unsupported backup asset type" }
            val targetDir = File(context.filesDir, kind)
            if (!targetDir.exists() && !targetDir.mkdirs()) throw IOException("Could not create asset directory")
            val target = File(targetDir, "IMPORT_${java.util.UUID.randomUUID()}_${stagedFile.name}")
            if (!target.createNewFile()) throw IOException("Could not allocate imported asset")
            try {
                stagedFile.inputStream().use { input ->
                    FileOutputStream(target).use { output -> input.copyTo(output) }
                }
                installedPaths[entryName] = target.absolutePath
            } catch (error: Exception) {
                target.delete()
                throw error
            }
        }
        return installedPaths
    }

    private fun rewriteMemoryAssetPaths(
        memory: MemoryEntity,
        importedAssetPaths: Map<String, String>
    ): MemoryEntity {
        fun mapped(path: String?, directory: String): String? =
            path?.takeIf { it.startsWith(directory) }?.let(importedAssetPaths::get)

        val images = memory.imageUris.orEmpty()
            .mapNotNull { mapped(it, IMAGES_DIR) }
            .takeIf { it.isNotEmpty() }

        return memory.copy(
            imageUri = mapped(memory.imageUri, IMAGES_DIR),
            imageUris = images,
            audioFilePath = mapped(memory.audioFilePath, AUDIO_DIR),
            videoFilePath = mapped(memory.videoFilePath, VIDEO_DIR),
            originalMediaUri = null,
            sourceFingerprint = null,
            bookmarkImageUrl = mapped(memory.bookmarkImageUrl, IMAGES_DIR),
            bookmarkFaviconUrl = null
        )
    }

    private fun writeJsonEntry(zipOut: ZipOutputStream, name: String, payload: Any) {
        val entry = ZipEntry(name)
        zipOut.putNextEntry(entry)
        zipOut.write(gson.toJson(payload).toByteArray(Charsets.UTF_8))
        zipOut.closeEntry()
    }

    /**
     * Copies at most [limit] bytes from [input] to [output].
     * Returns the number of bytes actually copied. Used to cap extraction
     * from untrusted backup archives (zip-bomb protection).
     */
    private fun copyWithLimit(input: java.io.InputStream, output: java.io.OutputStream, limit: Long): Long {
        require(limit > 0) { "Extraction limit reached" }
        val buffer = ByteArray(64 * 1024)
        var copied = 0L
        while (true) {
            val remaining = limit - copied
            if (remaining == 0L) {
                if (input.read() != -1) throw IOException("Backup exceeds import limits")
                return copied
            }
            val toRead = minOf(buffer.size.toLong(), remaining).toInt()
            val read = input.read(buffer, 0, toRead)
            if (read == -1) break
            output.write(buffer, 0, read)
            copied += read
        }
        return copied
    }

    /**
     * Reads a JSON zip entry fully but refuses entries above [MAX_JSON_ENTRY_BYTES].
     * Returns null when the entry is too large (zip-bomb / OOM protection).
     */
    private fun readJsonEntryLimited(input: java.io.InputStream): String? {
        val buffer = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(64 * 1024)
        var total = 0
        while (true) {
            val read = input.read(chunk)
            if (read == -1) break
            total += read
            if (total > MAX_JSON_ENTRY_BYTES) return null
            buffer.write(chunk, 0, read)
        }
        return String(buffer.toByteArray(), Charsets.UTF_8)
    }

    private fun appVersionName(): String = try {
        context.packageManager
            .getPackageInfo(context.packageName, 0)
            .versionName
            ?: "unknown"
    } catch (e: Exception) {
        "unknown"
    }

    private fun addFileToZip(
        zipOut: ZipOutputStream,
        filePath: String,
        entryName: String,
        addedEntries: MutableSet<String>
    ): Boolean {
        if (addedEntries.contains(entryName)) return true

        try {
            val entry = ZipEntry(entryName)
            zipOut.putNextEntry(entry)

            val inputCallback: ((java.io.InputStream) -> Unit) = { input ->
                input.copyTo(zipOut)
            }

            if (filePath.startsWith("content://")) {
                val uri = Uri.parse(filePath)
                context.contentResolver.openInputStream(uri)?.use(inputCallback) ?: return false
            } else if (filePath.startsWith("file://")) {
                val uri = Uri.parse(filePath)
                val path = uri.path ?: return false
                val file = File(path)
                if (!file.exists()) return false
                FileInputStream(file).use(inputCallback)
            } else {
                val file = File(filePath)
                if (file.exists()) {
                    FileInputStream(file).use(inputCallback)
                } else {
                    return false
                }
            }

            zipOut.closeEntry()
            addedEntries.add(entryName)
            return true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to add backup asset (${e.javaClass.simpleName})")
            return false
        }
    }
}
