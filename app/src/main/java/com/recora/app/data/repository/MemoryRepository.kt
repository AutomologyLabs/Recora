package com.recora.app.data.repository

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.recora.app.data.local.dao.MemoryDao
import com.recora.app.data.local.entity.MemoryEntity
import com.recora.app.ai.MemoryAnalysisService
import com.recora.app.service.MemoryProcessingWorker
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import androidx.exifinterface.media.ExifInterface


import com.recora.app.utils.FileUtils
import com.recora.app.data.repository.SettingsRepository
import com.recora.app.ui.widget.WidgetRefreshManager
import com.recora.app.domain.identity.ContentFingerprint
import com.recora.app.domain.identity.ContentIdentityResolution
import com.recora.app.domain.identity.ContentIdentityResolver
import com.recora.app.domain.identity.TrackedContent
import com.recora.app.importer.ImageStaging
import com.recora.app.importer.SeparateImportBatch
import com.recora.app.importer.SeparateImportOutcome
import com.recora.app.importer.StagedImport
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "MemoryRepository"

// Trash retention: items are purged permanently after 30 days
private const val TRASH_RETENTION_MS = 30L * 24 * 60 * 60 * 1000

// The shortest time between two source sweeps.
private const val SOURCE_SWEEP_INTERVAL_MS = 60_000L

private data class SourceMetadataSnapshot(
    val modifiedAt: Long?,
    val sizeBytes: Long?
)

@Singleton
class MemoryRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val memoryDao: MemoryDao,
    private val taskDao: com.recora.app.data.local.dao.TaskDao,
    private val collectionDao: com.recora.app.data.local.dao.CollectionDao,
    private val analysisService: MemoryAnalysisService,
    private val fileUtils: FileUtils,
    private val settingsRepository: SettingsRepository,
    private val urlMetadataExtractor: com.recora.app.utils.UrlMetadataExtractor
) {
    // Lazy so the repository can be created during Application injection;
    // eager WorkManager init here would read hiltWorkerFactory before injection.
    private val workManager by lazy { WorkManager.getInstance(context) }

    // The source sweep is throttled, so a burst of captures does not start
    // one sweep per capture.
    private val sourceSweepThrottle = com.recora.app.utils.SourceSweepThrottle(SOURCE_SWEEP_INTERVAL_MS)
    private val sourceSweepLock = Mutex()

    fun getMemories(): Flow<List<MemoryEntity>> {
        return memoryDao.getAllMemories()
    }

    /**
     * The gallery listing: the light projection every tile needs.
     *
     * One shared read serves the grid, the sections, the counters and the
     * highlights, so a changed memory does not reload the library several
     * times.
     */
    fun getGalleryMemories(): Flow<List<com.recora.app.data.local.model.GalleryMemory>> {
        return memoryDao.getGalleryMemories()
    }

    /** The gallery listing of the trash. */
    fun getTrashedGalleryMemories(): Flow<List<com.recora.app.data.local.model.GalleryMemory>> {
        return memoryDao.getTrashedGalleryMemories()
    }

    /** The fields the related-memories list of the detail screen needs. */
    fun getRelatedMemories(): Flow<List<com.recora.app.data.local.model.RelatedMemory>> {
        return memoryDao.getRelatedMemories()
    }

    /** The searchable text of the live memories, read while a search is active. */
    fun getSearchDocuments(): Flow<List<com.recora.app.data.local.model.SearchDocumentRow>> {
        return memoryDao.getSearchDocuments()
    }

    fun getTrashedMemories(): Flow<List<MemoryEntity>> {
        return memoryDao.getTrashedMemories()
    }

    fun getMemory(id: Int): Flow<MemoryEntity?> {
        return memoryDao.getMemoryById(id)
    }

    fun getMemoriesByIds(ids: List<Int>): Flow<List<MemoryEntity>> {
        return memoryDao.getMemoriesByIds(ids)
    }

    /**
     * Neighbour ids in gallery order (newest first). Bounded queries, so the
     * full-screen viewer can page through a large library without loading it.
     */
    suspend fun getMemoryIdsBefore(id: Int, limit: Int): List<Int> {
        val memory = memoryDao.getMemoryById(id).first() ?: return emptyList()
        return memoryDao.getMemoryIdsBefore(memory.creationTimestamp, id, limit)
    }

    suspend fun getMemoryIdsAfter(id: Int, limit: Int): List<Int> {
        val memory = memoryDao.getMemoryById(id).first() ?: return emptyList()
        return memoryDao.getMemoryIdsAfter(memory.creationTimestamp, id, limit)
    }

    /** Neighbour ids in the order of one collection. */
    suspend fun getCollectionMemoryIdsBefore(collectionId: Int, id: Int, limit: Int): List<Int> {
        val timestamp = collectionDao.getCreationTimestamp(id) ?: return emptyList()
        return collectionDao.getCollectionMemoryIdsBefore(collectionId, timestamp, id, limit)
    }

    suspend fun getCollectionMemoryIdsAfter(collectionId: Int, id: Int, limit: Int): List<Int> {
        val timestamp = collectionDao.getCreationTimestamp(id) ?: return emptyList()
        return collectionDao.getCollectionMemoryIdsAfter(collectionId, timestamp, id, limit)
    }

    fun getAllCreationTimestamps(): Flow<List<Long>> {
        return memoryDao.getAllCreationTimestamps()
    }

    // Collection Methods
    fun getAllCollections(): Flow<List<com.recora.app.data.local.entity.CollectionEntity>> {
        return collectionDao.getAllCollections()
    }

    fun getMemoriesForCollection(collectionId: Int): Flow<List<MemoryEntity>> {
        return collectionDao.getMemoriesForCollection(collectionId)
    }

    suspend fun createCollection(name: String, description: String): Long {
        val collection = com.recora.app.data.local.entity.CollectionEntity(
            name = name,
            description = description
        )
        return collectionDao.insertCollection(collection)
    }

    suspend fun deleteCollection(collectionId: Int) {
        collectionDao.deleteCollection(collectionId)
    }

    suspend fun addMemoryToCollection(memoryId: Int, collectionId: Int) {
        collectionDao.addMemoryToCollection(
            com.recora.app.data.local.entity.MemoryCollectionCrossRef(memoryId, collectionId)
        )
    }

    suspend fun removeMemoryFromCollection(memoryId: Int, collectionId: Int) {
        collectionDao.removeMemoryFromCollection(
            com.recora.app.data.local.entity.MemoryCollectionCrossRef(memoryId, collectionId)
        )
    }

    suspend fun savePendingMemory(
        imageUris: List<String> = emptyList(),
        videoUris: List<String> = emptyList(),
        audioUri: String?,
        userText: String?,
        bookmarkUrl: String? = null,
        tags: List<String> = emptyList()
    ): Result<Long> = try {
        Log.d(TAG, "savePendingMemory called with imageUris count: ${imageUris.size}")

        // Extract URL metadata if bookmarkUrl is present
        var bookmarkTitle: String? = null
        var bookmarkDescription: String? = null
        var bookmarkImageUrl: String? = null
        var bookmarkFaviconUrl: String? = null

        if (bookmarkUrl != null) {
            try {
                val metadata = urlMetadataExtractor.extract(bookmarkUrl)
                bookmarkTitle = metadata.title
                bookmarkDescription = metadata.description
                
                // Download bookmark image if available
                if (metadata.imageUrl != null) {
                    val downloadedUri = fileUtils.downloadImageFromUrl(metadata.imageUrl)
                    if (downloadedUri != null) {
                        bookmarkImageUrl = downloadedUri.toString()
                        Log.d(TAG, "Bookmark image downloaded")
                    }
                }
                
                bookmarkFaviconUrl = metadata.faviconUrl
                Log.d(TAG, "Bookmark metadata extracted (title=${metadata.title != null}, image=${metadata.imageUrl != null})")
            } catch (e: Exception) {
                Log.w(TAG, "Bookmark metadata extraction failed (${e.javaClass.simpleName})")
                // Continue with saving even if metadata extraction fails
                bookmarkTitle = bookmarkUrl
                bookmarkDescription = "Failed to load page metadata"
            }
        }

        // Create permanent copies for storage
        val permanentImageUris = mutableListOf<String>()
        var sourceFingerprint: String? = null
        val sourceMetadata = imageUris.firstOrNull()?.let { readSourceMetadata(Uri.parse(it)) }
        
        for (uriString in imageUris) {
            try {
                Log.d(TAG, "Copying image to internal storage")
                val newUri = if (imageUris.size == 1) {
                    fileUtils.copyFileToInternalStorageWithFingerprint(Uri.parse(uriString), "image")
                        ?.also { sourceFingerprint = it.fingerprint.sha256 }
                        ?.uri
                } else {
                    fileUtils.copyFileToInternalStorage(Uri.parse(uriString), "image")
                }
                if (newUri != null) {
                    Log.d(TAG, "Image copied to: $newUri")
                    permanentImageUris.add(newUri.toString())
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to copy image (${e.javaClass.simpleName})")
            }
        }

        // If no main images provided but we have a bookmark image, use it as a main image
        if (permanentImageUris.isEmpty() && bookmarkImageUrl != null) {
             permanentImageUris.add(bookmarkImageUrl)
             Log.d(TAG, "Using bookmark image as main image")
        }
        
        val primaryImageUri = permanentImageUris.firstOrNull()

        val permanentAudioUri = audioUri?.let {
            Log.d(TAG, "Copying audio to internal storage")
            val newUri = fileUtils.copyFileToInternalStorage(Uri.parse(it), "audio")
            Log.d(TAG, "Audio copied")
            newUri?.toString()
        }

        val permanentVideoUri = videoUris.firstOrNull()?.let {
            Log.d(TAG, "Copying video to internal storage")
            val newUri = fileUtils.copyFileToInternalStorage(Uri.parse(it), "video")
            Log.d(TAG, "Video copied")
            newUri?.toString()
        }

        val memoryEntity = MemoryEntity(
            userText = userText,
            imageUri = primaryImageUri,
            imageUris = permanentImageUris,
            audioFilePath = permanentAudioUri,
            videoFilePath = permanentVideoUri,
            originalMediaUri = imageUris.firstOrNull(), // Store the first input URI as the original source
            sourceFingerprint = sourceFingerprint,
            sourceModifiedAt = sourceMetadata?.modifiedAt,
            sourceSizeBytes = sourceMetadata?.sizeBytes,
            sourceName = imageUris.firstOrNull()?.let { readSourceDisplayName(Uri.parse(it)) },
            bookmarkUrl = bookmarkUrl,
            bookmarkTitle = bookmarkTitle,
            bookmarkDescription = bookmarkDescription,
            bookmarkImageUrl = bookmarkImageUrl,
            bookmarkFaviconUrl = bookmarkFaviconUrl,
            aiTitle = null, // Will be filled by AI
            aiSummary = null, // Will be filled by AI
            // Seed searchable metadata tags from the capture time and, best
            // effort, the source EXIF location so search works before AI runs.
            aiTags = deriveSeedTags(imageUris, tags),
            aiImageAnalysis = null,
            aiAudioTranscription = null,
            aiActions = null,
            // Memories carry the source media's capture time when it is a
            // gallery import, so the timeline reflects when it was taken.
            creationTimestamp = imageUris.firstOrNull()
                ?.let { readSourceTimestamp(Uri.parse(it)) }
                ?: System.currentTimeMillis(),
            status = "PENDING"
        )
        Log.d(TAG, "Inserting new pending memory")
        val memoryId = memoryDao.insertMemory(memoryEntity)
        Log.d(TAG, "Successfully saved memory with ID: $memoryId")
        enqueueMemoryProcessing()
        // Instant Widget Refresh
        WidgetRefreshManager.refreshWidget(context)
        Result.success(memoryId)
    } catch (e: Exception) {
        Log.e(TAG, "Failed to save pending memory", e)
        Result.failure(e)
    }

    /**
     * Copies picked images into app-private storage so the selection survives
     * the temporary picker URI grant and process death.
     *
     * The original capture time is kept on the staged file so the timeline
     * still shows when the content was taken.
     */
    suspend fun stageImageUris(
        uris: List<Uri>,
        onProgress: (processed: Int, total: Int) -> Unit = { _, _ -> }
    ): StagedImport = ImageStaging.run(uris, onProgress) { uri ->
        val copied = fileUtils.copyFileToInternalStorage(uri, "image")
        if (copied == null) {
            null
        } else {
            val sourceTimestamp = readSourceTimestamp(uri)
            copied.path?.let { path ->
                File(path).takeIf { it.exists() }?.setLastModified(sourceTimestamp)
            }
            copied.toString()
        }
    }

    /**
     * Creates one independent memory per image.
     *
     * A single failing image does not abort the batch, and content that was
     * already imported is skipped, so a repeated submission cannot create
     * duplicate memories.
     */
    suspend fun savePendingMemoriesSeparately(
        imageUris: List<String>,
        userText: String?,
        tags: List<String> = emptyList()
    ): SeparateImportOutcome = SeparateImportBatch.run(
        uris = imageUris,
        saveOne = { uri ->
            savePendingMemory(
                imageUris = listOf(uri),
                videoUris = emptyList(),
                audioUri = null,
                userText = userText,
                bookmarkUrl = null,
                tags = tags
            )
        },
        isDuplicate = { uri -> isAlreadyImported(uri) }
    )

    /** True when a memory with the same content already exists. */
    private suspend fun isAlreadyImported(uriString: String): Boolean {
        val fingerprint = fingerprintOfFile(uriString) ?: return false
        return memoryDao.getMemoriesBySourceFingerprint(fingerprint).isNotEmpty()
    }

    private fun fingerprintOfFile(uriString: String): String? = try {
        val uri = Uri.parse(uriString)
        if (uri.scheme != "file") {
            null
        } else {
            uri.path?.let { path ->
                File(path).takeIf { it.exists() }?.inputStream()?.use {
                    ContentFingerprint.from(it).sha256
                }
            }
        }
    } catch (_: Exception) {
        null
    }

    suspend fun processMemoryWithAI(
        memoryId: Int,
        imageUris: List<String> = emptyList(),
        audioUri: String?,
        userText: String?,
        bookmarkUrl: String? = null,
        bookmarkTitle: String? = null,
        bookmarkDescription: String? = null,
        photoLocation: String? = null
    ): Result<com.recora.app.ai.dto.AiAnalysisDto> {
        Log.d(TAG, "processMemoryWithAI started for memoryId: $memoryId with ${imageUris.size} images")

        val existingCollections = collectionDao.getAllCollections().first().map { "${it.name}: ${it.description}" }

        val analysisResult = analysisService.processMemory(
            imageUris = imageUris,
            audioUri = audioUri,
            userText = userText,
            bookmarkUrl = bookmarkUrl,
            bookmarkTitle = bookmarkTitle,
            bookmarkDescription = bookmarkDescription,
            existingCollections = existingCollections,
            photoLocation = photoLocation
        )

        analysisResult.onFailure {
            Log.e(TAG, "AI processing failed for memoryId: $memoryId", it)
        }

        return analysisResult.map { aiAnalysis ->
            val existingMemory = memoryDao.getMemoryById(memoryId).first() // Get the existing memory
            existingMemory?.let {
                // The source knows what the media is; the enrichment only
                // guesses, so a photo must not keep a screenshot label.
                val isScreenshot = com.recora.app.domain.isScreenshotName(it.sourceName)
                val updatedMemory = it.copy(
                    aiTitle = com.recora.app.domain.correctedImageTitle(aiAnalysis.title, isScreenshot),
                    aiSummary = aiAnalysis.summary,
                    // Merge so metadata-derived seed tags (time, location) survive
                    // alongside the AI-generated content tags for search.
                    aiTags = com.recora.app.domain.correctedTags(
                        mergeTags(it.aiTags, aiAnalysis.tags),
                        isScreenshot
                    ),
                    aiImageAnalysis = aiAnalysis.imageAnalysis,
                    aiAudioTranscription = aiAnalysis.audioTranscription,
                    aiActions = aiAnalysis.actions,
                    status = "COMPLETED"
                )
                memoryDao.updateMemory(updatedMemory)
                Log.d(TAG, "Memory $memoryId updated with AI analysis.")

                // Instant Widget Refresh
                WidgetRefreshManager.refreshWidget(context)

                // Handle Suggested Collections
                aiAnalysis.suggestedCollections?.forEach { collectionName ->
                    val collection = collectionDao.getCollectionByName(collectionName)
                    if (collection != null) {
                        addMemoryToCollection(memoryId, collection.id)
                        Log.d(TAG, "Auto-added memory $memoryId to collection: ${collection.name}")
                    }
                }

                // Extract and save tasks
                aiAnalysis.actions?.let { actions ->
                    val autoRemindersEnabled = settingsRepository.autoRemindersEnabledFlow.first()
                    
                    if (autoRemindersEnabled) {
                        val tasks = actions.map { action ->
                            com.recora.app.data.local.entity.TaskEntity(
                                memoryId = memoryId,
                                title = action.description.take(50), // Use first 50 chars as title
                                description = action.description,
                                dueDate = action.date,
                                dueTime = action.time,
                                priority = "MEDIUM", // Default
                                status = "PENDING",
                                type = action.type ?: "TODO"
                            )
                        }
                        taskDao.insertTasks(tasks)
                        Log.d(TAG, "Inserted ${tasks.size} tasks for memory $memoryId")
                        WidgetRefreshManager.refreshWidget(context)
                    } else {
                        Log.d(TAG, "Auto-reminders disabled - skipping task creation")
                    }
                }

            } ?: run {
                Log.e(TAG, "Memory with ID $memoryId not found for AI processing.")
                throw IllegalStateException("Memory with ID $memoryId not found for AI processing.")
            }
            aiAnalysis
        }
    }

    suspend fun deleteMemory(memory: MemoryEntity) {
        // Deleting moves the item to trash so it can be restored; app-owned
        // files and source references are removed only at purge time.
        trashMemory(memory.id)
    }

    suspend fun trashMemory(memoryId: Int) {
        memoryDao.moveToTrash(memoryId, System.currentTimeMillis())
        WidgetRefreshManager.refreshWidget(context)
    }

    suspend fun restoreMemory(memoryId: Int) {
        memoryDao.restoreFromTrash(memoryId)
        WidgetRefreshManager.refreshWidget(context)
    }

    suspend fun purgeExpiredTrash() {
        val cutoff = System.currentTimeMillis() - TRASH_RETENTION_MS
        val expired = memoryDao.getTrashedMemories().first().filter { (it.trashedAt ?: 0) < cutoff }
        for (memory in expired) {
            memory.imageUri?.let { uriString ->
                Uri.parse(uriString).takeIf { it.scheme == "file" }?.let(fileUtils::deleteFile)
            }
            memory.audioFilePath?.let { uriString ->
                Uri.parse(uriString).takeIf { it.scheme == "file" }?.let(fileUtils::deleteFile)
            }
            memory.videoFilePath?.let { uriString ->
                Uri.parse(uriString).takeIf { it.scheme == "file" }?.let(fileUtils::deleteFile)
            }
            fileUtils.deleteThumbnail(memory.thumbnailUri)
            memoryDao.deleteMemory(memory)
        }
        if (expired.isNotEmpty()) {
            Log.d(TAG, "Purged ${expired.size} expired trash items")
            WidgetRefreshManager.refreshWidget(context)
        }
    }

    suspend fun deletePermanently(memory: MemoryEntity) {
        // Every app-owned copy goes, not only the cover image: a grouped
        // memory keeps its other images in imageUris.
        val appOwnedFiles = ((memory.imageUris ?: listOfNotNull(memory.imageUri)) +
            listOfNotNull(memory.audioFilePath, memory.videoFilePath)).distinct()
        for (uriString in appOwnedFiles) {
            val uri = Uri.parse(uriString)
            if (uri.scheme == "file") { // Only delete app-internal files
                fileUtils.deleteFile(uri)
            }
        }
        // The preview of a memory that is gone for good goes with it.
        fileUtils.deleteThumbnail(memory.thumbnailUri)
        
        // Synchronized Deletion Logic
        try {
            val isSyncDeletionEnabled = settingsRepository.syncDeletionEnabledFlow.first()
            if (isSyncDeletionEnabled && !memory.originalMediaUri.isNullOrBlank()) {
                val originalUri = Uri.parse(memory.originalMediaUri)
                Log.d(TAG, "Attempting synchronized deletion")
                
                // Only attempt to delete content:// URIs (external files)
                if (originalUri.scheme == "content") {
                    try {
                        val rows = context.contentResolver.delete(originalUri, null, null)
                        if (rows > 0) {
                            Log.d(TAG, "Successfully deleted original file")
                        } else {
                            Log.w(TAG, "Could not delete original file (0 rows affected). Permission might be required.")
                        }
                    } catch (e: Exception) {
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q && 
                            e is android.app.RecoverableSecurityException) {
                            Log.d(TAG, "Permission required for synchronized deletion")
                            throw e // Pass up to the ViewModel to handle UI flow
                        }
                        Log.e(TAG, "Failed to delete original file: ${e.message}")
                        // For other exceptions, we don't block app deletion
                    }
                }
            }
        } catch (e: android.app.RecoverableSecurityException) {
            // Must re-throw to allow ViewModel to handle the permission UI
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Error in synchronized deletion logic", e)
        }

        memoryDao.deleteMemory(memory)
        WidgetRefreshManager.refreshWidget(context)
    }

    suspend fun updateMemory(memory: MemoryEntity) {
        memoryDao.updateMemory(memory)
        WidgetRefreshManager.refreshWidget(context)
    }

    suspend fun updateMemoryMedia(memoryId: Int, deleteImage: Boolean, deleteAudio: Boolean) {
        val existingMemory = memoryDao.getMemoryById(memoryId).first()
        existingMemory?.let { memory ->
            var updatedImageUri = memory.imageUri
            var updatedAudioFilePath = memory.audioFilePath
            var updatedThumbnailUri = memory.thumbnailUri

            if (deleteImage && memory.imageUri != null) {
                val uri = Uri.parse(memory.imageUri)
                if (uri.scheme == "file") { // Only delete app-internal files
                    fileUtils.deleteFile(uri)
                }
                fileUtils.deleteThumbnail(memory.thumbnailUri)
                updatedImageUri = null
                updatedThumbnailUri = null
            }

            if (deleteAudio && memory.audioFilePath != null) {
                val uri = Uri.parse(memory.audioFilePath)
                if (uri.scheme == "file") { // Only delete app-internal files
                    fileUtils.deleteFile(uri)
                }
                updatedAudioFilePath = null
            }

            val updatedMemory = memory.copy(
                imageUri = updatedImageUri,
                audioFilePath = updatedAudioFilePath,
                thumbnailUri = updatedThumbnailUri
            )
            memoryDao.updateMemory(updatedMemory)
            WidgetRefreshManager.refreshWidget(context)
        }
    }

    /**
     * Moves live memories to trash when their MediaStore source row is gone,
     * i.e. the user deleted the capture from the system gallery. A deleted
     * source must not keep feeding search, chat tools, or re-processing.
     *
     * The ids are asked for in batches, so a library with thousands of
     * captures costs a handful of queries instead of one per memory. Only
     * MediaStore URIs are considered; a failed or unavailable query is
     * treated as "temporarily unreachable" and skipped so a temporarily
     * unmounted volume never trashes memories.
     */
    suspend fun trashMemoriesWithMissingSources(): Int {
        // Without the media permission the collection only shows the photos
        // the user picked, so a source that is missing from it is not a
        // deleted source: nothing may be trashed.
        if (!hasFullMediaAccess()) return 0
        val live = memoryDao.getLiveMemoriesWithMediaStoreSources()
        if (live.isEmpty()) return 0
        val references = live.map { it.id to it.originalMediaUri }

        val existingByCollection = HashMap<String, Set<Long>>()
        com.recora.app.utils.groupMediaStoreIds(references).forEach { group ->
            val found = HashSet<Long>()
            var complete = true
            for (chunk in com.recora.app.utils.chunkIds(group.ids)) {
                val ids = existingMediaStoreIds(group.collectionUri, chunk)
                if (ids == null) {
                    // The collection could not be read: nothing is known
                    // about its rows, so none of them may be trashed.
                    complete = false
                    break
                }
                found.addAll(ids)
            }
            if (complete) existingByCollection[group.collectionUri] = found
        }

        val missing = com.recora.app.utils.missingSourceMemoryIds(references, existingByCollection)
        if (missing.isEmpty()) return 0
        val timestamp = System.currentTimeMillis()
        missing.forEach { memoryId -> memoryDao.moveToTrash(memoryId, timestamp) }
        Log.d(TAG, "Moved ${missing.size} memories to trash: source deleted externally")
        WidgetRefreshManager.refreshWidget(context)
        return missing.size
    }

    /**
     * Reconciles the library with the system gallery, but not more than once
     * per minute.
     *
     * A burst of screenshots is one group of captures, so it must not start
     * one sweep per capture.
     */
    suspend fun reconcileMissingSources(force: Boolean = false): Int = sourceSweepLock.withLock {
        val now = System.currentTimeMillis()
        if (!force && !sourceSweepThrottle.shouldRun(now)) return@withLock 0
        val trashed = trashMemoriesWithMissingSources()
        // The window starts after the sweep: a sweep that failed does not
        // hold back the next one.
        sourceSweepThrottle.markRun(now)
        return@withLock trashed
    }

    /**
     * Makes sure the memory has a thumbnail for the gallery and returns the
     * current row.
     *
     * The full-size image stays where it is: the viewer shows the original.
     */
    suspend fun ensureThumbnail(memory: MemoryEntity): MemoryEntity {
        val imageUri = memory.imageUri ?: return memory
        val existing = memory.thumbnailUri
        if (existing != null && fileUtils.fileExists(Uri.parse(existing))) return memory
        val thumbnail = fileUtils.createThumbnail(Uri.parse(imageUri)) ?: return memory
        // Only the preview column is written: the row may have been changed
        // by another worker while the preview was generated.
        memoryDao.updateThumbnailUri(memory.id, thumbnail.toString())
        return memory.copy(thumbnailUri = thumbnail.toString())
    }

    /**
     * True when the app may read the whole gallery.
     *
     * The selected-photos permission only shows the photos the user picked,
     * so it is not enough to tell a deleted capture from a hidden one.
     */
    private fun hasFullMediaAccess(): Boolean =
        androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.READ_MEDIA_IMAGES
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED

    /**
     * The ids of a batch that are still in the collection.
     *
     * Null means the collection could not be read - a missing permission, an
     * unmounted volume or a MediaStore failure - and nothing may be trashed
     * because of it.
     */
    private fun existingMediaStoreIds(collectionUri: String, ids: List<Long>): Set<Long>? = try {
        val selection = "${MediaStore.MediaColumns._ID} IN (${ids.joinToString(",") { "?" }})"
        val args = ids.map { it.toString() }.toTypedArray()
        context.contentResolver.query(
            Uri.parse(collectionUri),
            arrayOf(MediaStore.MediaColumns._ID),
            selection,
            args,
            null
        )?.use { cursor ->
            val idIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val found = HashSet<Long>()
            while (cursor.moveToNext()) {
                found.add(cursor.getLong(idIndex))
            }
            found
        }
    } catch (_: Exception) {
        null
    }
    
    suspend fun createTask(task: com.recora.app.data.local.entity.TaskEntity): Long {
        // Manually created tasks are approved by default
        return taskDao.insertTask(task.copy(isApproved = true))
    }


    // TODO: This is a simplified version. The full AI processing should be triggered.
    suspend fun createMemoryFromUri(uri: Uri) {
        Log.d(TAG, "Creating memory from source")
        val storedFile = fileUtils.copyFileToInternalStorageWithFingerprint(uri, "image")

        if (storedFile == null) {
            Log.e(TAG, "Failed to copy image. Aborting memory creation.")
            return
        }

        val fingerprint = storedFile.fingerprint
        val sourceUri = uri.toString()
        val sourceMetadata = readSourceMetadata(uri)
        val sourceMatches = memoryDao.getMemoriesByOriginalUri(sourceUri)
        val fingerprintMatches = memoryDao.getMemoriesBySourceFingerprint(fingerprint.sha256)
        val trackedContent = (sourceMatches + fingerprintMatches)
            .distinctBy { it.id }
            .map { memory ->
                TrackedContent(
                    itemId = memory.id,
                    sourceReference = memory.originalMediaUri,
                    fingerprint = memory.sourceFingerprint?.let {
                        runCatching { ContentFingerprint.fromHex(it) }.getOrNull()
                    }
                )
            }

        when (val identity = ContentIdentityResolver.resolve(sourceUri, fingerprint, trackedContent)) {
            is ContentIdentityResolution.ExistingReference -> {
                val existing = sourceMatches.singleOrNull { it.id == identity.itemId }
                if (existing != null && !identity.contentChanged) {
                    val needsRecovery = existing.status == "PENDING" || existing.status == "PROCESSING"
                    val updated = existing.copy(
                        sourceModifiedAt = sourceMetadata.modifiedAt ?: existing.sourceModifiedAt,
                        sourceSizeBytes = sourceMetadata.sizeBytes ?: existing.sourceSizeBytes,
                        status = if (needsRecovery) "PENDING" else existing.status
                    )
                    if (updated != existing) memoryDao.updateMemory(updated)
                    fileUtils.deleteFile(storedFile.uri)
                    if (needsRecovery) enqueueMemoryProcessing()
                    return
                }
                if (existing != null) {
                    updateMemoryFromChangedSource(
                        existing,
                        storedFile.uri,
                        fingerprint.sha256,
                        sourceMetadata
                    )
                    return
                }
            }
            is ContentIdentityResolution.ExistingFingerprint -> {
                val existing = fingerprintMatches.singleOrNull { it.id == identity.itemId }
                if (existing != null && !isSourceReferenceAvailable(existing.originalMediaUri)) {
                    memoryDao.updateMemory(
                        existing.copy(
                            originalMediaUri = sourceUri,
                            sourceModifiedAt = sourceMetadata.modifiedAt ?: existing.sourceModifiedAt,
                            sourceSizeBytes = sourceMetadata.sizeBytes ?: existing.sourceSizeBytes
                        )
                    )
                    fileUtils.deleteFile(storedFile.uri)
                    return
                }
            }
            is ContentIdentityResolution.AmbiguousFingerprint,
            is ContentIdentityResolution.AmbiguousReference,
            ContentIdentityResolution.NewContent -> Unit
        }

        val memoryEntity = MemoryEntity(
            userText = null,
            imageUri = storedFile.uri.toString(),
            audioFilePath = null,
            originalMediaUri = sourceUri,
            sourceFingerprint = fingerprint.sha256,
            sourceModifiedAt = sourceMetadata.modifiedAt,
            sourceSizeBytes = sourceMetadata.sizeBytes,
            sourceName = readSourceDisplayName(uri),
            isAutoCapture = true,
            aiTitle = null,
            aiSummary = null,
            aiTags = deriveSeedTags(listOf(sourceUri), emptyList()),
            aiImageAnalysis = null,
            aiAudioTranscription = null,
            aiActions = null,
            creationTimestamp = readSourceTimestamp(uri),
            status = "PENDING"
        )
        memoryDao.insertMemory(memoryEntity)
        Log.d(TAG, "Inserted new pending memory")
        enqueueMemoryProcessing()
    }

    private fun readSourceDisplayName(uri: Uri): String? {
        return try {
            when (uri.scheme) {
                "content" -> context.contentResolver.query(
                    uri,
                    arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME))
                    } else null
                } ?: null
                "file" -> uri.lastPathSegment?.takeIf { it.isNotBlank() }
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun readSourceTimestamp(uri: Uri): Long {
        val now = System.currentTimeMillis()
        if (uri.scheme != "content") {
            return uri.path?.let { path -> File(path).takeIf { it.exists() }?.lastModified() }
                ?.takeIf { it > 0 } ?: now
        }
        return try {
            context.contentResolver.query(
                uri,
                arrayOf(MediaStore.Images.Media.DATE_TAKEN, MediaStore.MediaColumns.DATE_ADDED),
                null, null, null
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@use now
                val takenIndex = cursor.getColumnIndex(MediaStore.Images.Media.DATE_TAKEN)
                val addedIndex = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
                val taken = if (takenIndex >= 0) cursor.getLong(takenIndex) else 0L
                val added = if (addedIndex >= 0) cursor.getLong(addedIndex) else 0L
                resolveSourceTimestamp(taken, added, now)
            } ?: now
        } catch (_: Exception) {
            now
        }
    }

    /**
     * Seed tags for a new memory: any user tags plus deterministic time tags
     * derived from the source capture time and, when the source carries GPS
     * EXIF, a best-effort locality tag via the platform geocoder. Everything
     * fails open — no tag rather than a failed save.
     */
    private fun deriveSeedTags(sourceUris: List<String>, userTags: List<String>): List<String> {
        val tags = userTags.toMutableList()
        val sourceUri = sourceUris.firstOrNull()?.let(Uri::parse)

        if (sourceUri != null) {
            val timestamp = readSourceTimestamp(sourceUri)
            tags.addAll(deriveTimeTags(timestamp, ZoneId.systemDefault()))
            readSourceLocationTag(sourceUri)?.let { location ->
                if (!tags.contains(location)) tags.add(location)
            }
        } else {
            tags.addAll(deriveTimeTags(System.currentTimeMillis(), ZoneId.systemDefault()))
        }

        return tags.distinct().ifEmpty { emptyList() }
    }

    fun readSourceLocationTag(uri: Uri): String? {
        if (uri.scheme != "content" && uri.scheme != "file") return null
        return try {
            // ExifInterface over a plain content InputStream fails silently on
            // streams that do not support mark/reset (seen live on MIUI: the
            // same photo read via FileDescriptor carries GPS, via InputStream
            // it does not). FileDescriptor is the reliable path for content.
            val exif = if (uri.scheme == "content") {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    ExifInterface(java.io.FileInputStream(pfd.fileDescriptor))
                } ?: return null
            } else {
                val path = uri.path ?: return null
                val file = java.io.File(path).takeIf { it.exists() } ?: return null
                ExifInterface(file)
            }
            run {
                val latLong = exif.latLong ?: return null
                val lat = latLong[0]
                val lon = latLong[1]
                if (lat == 0.0 && lon == 0.0) return null

                val geocoder = android.location.Geocoder(context, Locale.ENGLISH)
                val addresses = geocoder.getFromLocation(lat, lon, 1)
                val locality = addresses?.firstOrNull()?.locality
                    ?: addresses?.firstOrNull()?.subLocality
                locality?.lowercase(Locale.ENGLISH)?.takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun updateMemoryFromChangedSource(
        existing: MemoryEntity,
        updatedImageUri: Uri,
        fingerprint: String,
        sourceMetadata: SourceMetadataSnapshot
    ) {
        val existingImages = existing.imageUris ?: listOfNotNull(existing.imageUri)
        val oldImageUri = existingImages.firstOrNull()
        val updatedImages = if (existingImages.isEmpty()) {
            listOf(updatedImageUri.toString())
        } else {
            existingImages.toMutableList().apply { this[0] = updatedImageUri.toString() }
        }
        memoryDao.updateMemory(
            existing.copy(
                imageUri = updatedImageUri.toString(),
                imageUris = updatedImages,
                sourceFingerprint = fingerprint,
                sourceModifiedAt = sourceMetadata.modifiedAt ?: existing.sourceModifiedAt,
                sourceSizeBytes = sourceMetadata.sizeBytes ?: existing.sourceSizeBytes,
                aiTitle = null,
                aiSummary = null,
                aiTags = null,
                aiImageAnalysis = null,
                aiAudioTranscription = null,
                aiActions = null,
                status = "PENDING"
            )
        )
        oldImageUri?.let { oldUri ->
            Uri.parse(oldUri).takeIf { it.scheme == "file" }?.let(fileUtils::deleteFile)
        }
        enqueueMemoryProcessing()
    }

    private fun readSourceMetadata(uri: Uri): SourceMetadataSnapshot {
        return try {
            when (uri.scheme) {
                "content" -> context.contentResolver.query(
                    uri,
                    arrayOf(MediaStore.MediaColumns.DATE_MODIFIED, MediaStore.MediaColumns.SIZE),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        SourceMetadataSnapshot(
                            modifiedAt = cursor.getLong(
                                cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                            ),
                            sizeBytes = cursor.getLong(
                                cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                            )
                        )
                    } else {
                        SourceMetadataSnapshot(null, null)
                    }
                } ?: SourceMetadataSnapshot(null, null)
                "file" -> uri.path?.let { path ->
                    val file = java.io.File(path)
                    SourceMetadataSnapshot(file.lastModified(), file.length())
                } ?: SourceMetadataSnapshot(null, null)
                else -> SourceMetadataSnapshot(null, null)
            }
        } catch (_: Exception) {
            SourceMetadataSnapshot(null, null)
        }
    }

    private fun isSourceReferenceAvailable(sourceReference: String?): Boolean {
        if (sourceReference.isNullOrBlank()) return false
        val sourceUri = Uri.parse(sourceReference)
        return try {
            when (sourceUri.scheme) {
                "content" -> context.contentResolver.openInputStream(sourceUri)?.use { true } ?: false
                "file" -> sourceUri.path?.let { java.io.File(it).exists() } ?: false
                else -> false
            }
        } catch (_: Exception) {
            false
        }
    }

    suspend fun reprocessMemory(memoryId: Int) {
        Log.d(TAG, "Reprocessing memory $memoryId")
        val existingMemory = memoryDao.getMemoryById(memoryId).first()
        existingMemory?.let { memory ->
            // Update status to PENDING to trigger worker
            val updatedMemory = memory.copy(
                status = "PENDING"
            )
            memoryDao.updateMemory(updatedMemory)
            Log.d(TAG, "Memory $memoryId status set to PENDING for reprocessing")
            enqueueMemoryProcessing()
        }
    }

    private fun enqueueMemoryProcessing() {
        // Network constraints removed to allow background processing
        // Android restricts background network access (API 24+), causing WorkManager
        // to report isConnected=false even when WiFi is active, preventing execution
        // Network errors are handled by MemoryProcessingWorker.isNetworkError()
        // which triggers automatic retry via Result.retry()
        val workRequest = OneTimeWorkRequestBuilder<MemoryProcessingWorker>()
            .setBackoffCriteria(
                androidx.work.BackoffPolicy.EXPONENTIAL,
                60,
                java.util.concurrent.TimeUnit.SECONDS
            )
            .setExpedited(androidx.work.OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        // One pending worker is enough: it drains every PENDING memory.
        // REPLACE instead of KEEP: repeated saves still collapse into one
        // worker, but a new save must never inherit the exponential backoff
        // of a previous run that died to a background process kill, which
        // otherwise leaves fresh memories sitting unprocessed for up to an
        // hour after a few kills.
        workManager.enqueueUniqueWork(
            PROCESSING_WORK_NAME,
            androidx.work.ExistingWorkPolicy.REPLACE,
            workRequest
        )
        Log.d(TAG, "Enqueued MemoryProcessingWorker for background execution")
    }
}

private const val PROCESSING_WORK_NAME = "memory-processing"

/**
 * Picks the best available capture timestamp. MediaStore keeps DATE_TAKEN in
 * milliseconds and DATE_ADDED in seconds; both default to 0 when unknown.
 */
internal fun resolveSourceTimestamp(dateTakenMs: Long, dateAddedSec: Long, now: Long): Long = when {
    dateTakenMs > 0 -> dateTakenMs
    dateAddedSec > 0 -> dateAddedSec * 1000L
    else -> now
}

/**
 * Searchable metadata tags derived from the capture time: month-year,
 * weekday, and a coarse time of day. Deterministic, offline, and merges
 * with whatever the AI later adds.
 */
internal fun deriveTimeTags(timestampMillis: Long, zone: ZoneId): List<String> {
    val local = Instant.ofEpochMilli(timestampMillis).atZone(zone)
    val monthYear = local.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
        .lowercase(Locale.ENGLISH) + " " + local.year
    val weekday = local.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
        .lowercase(Locale.ENGLISH)
    val hour = local.hour
    val timeOfDay = when (hour) {
        in 5..11 -> "morning"
        in 12..16 -> "afternoon"
        in 17..22 -> "evening"
        else -> "night"
    }
    return listOf(monthYear, weekday, timeOfDay)
}

/** Union of seed and AI tags preserving seed order; drops duplicates. */
internal fun mergeTags(seed: List<String>?, fresh: List<String>?): List<String> =
    (seed.orEmpty() + fresh.orEmpty()).distinct()
