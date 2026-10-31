package com.recora.app.ui.viewmodels

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.recora.app.R
import com.recora.app.data.repository.MemoryRepository
import com.recora.app.importer.ImportMode
import com.recora.app.importer.StagedImport
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface MemoryCreationUiState {
    object Idle : MemoryCreationUiState
    object Loading : MemoryCreationUiState
    data class Success(val newMemoryId: Long) : MemoryCreationUiState
    data class Error(val message: String) : MemoryCreationUiState
}

/** Progress of a separate-memory import (one memory per image). */
sealed interface ImportBatchState {
    object Idle : ImportBatchState
    data class Running(val processed: Int, val total: Int) : ImportBatchState
    data class Finished(
        val imported: Int,
        val skipped: Int,
        val failed: List<String>
    ) : ImportBatchState
}

/** Progress of copying picked images into app-private storage. */
sealed interface StagingState {
    object Idle : StagingState
    data class Running(val processed: Int, val total: Int) : StagingState
}

@HiltViewModel
class MemoryCreationViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val memoryRepository: MemoryRepository,
    private val urlMetadataExtractor: com.recora.app.utils.UrlMetadataExtractor,
    private val fileUtils: com.recora.app.utils.FileUtils,
    private val pendingImportStore: com.recora.app.importer.PendingImportStore
) : ViewModel() {

    private val _uiState = MutableStateFlow<MemoryCreationUiState>(MemoryCreationUiState.Idle)
    val uiState: StateFlow<MemoryCreationUiState> = _uiState.asStateFlow()

    private val _draftImageUris = MutableStateFlow<List<String>>(emptyList())
    val draftImageUris: StateFlow<List<String>> = _draftImageUris.asStateFlow()

    private val _draftAudioUri = MutableStateFlow<String?>(null)
    val draftAudioUri: StateFlow<String?> = _draftAudioUri.asStateFlow()

    private val _draftUserText = MutableStateFlow<String?>(null)
    val draftUserText: StateFlow<String?> = _draftUserText.asStateFlow()

    private val _draftBookmarkUrl = MutableStateFlow<String?>(null)
    val draftBookmarkUrl: StateFlow<String?> = _draftBookmarkUrl.asStateFlow()

    private val _draftTags = MutableStateFlow<List<String>>(emptyList())
    val draftTags: StateFlow<List<String>> = _draftTags.asStateFlow()

    private val _draftVideoUris = MutableStateFlow<List<String>>(emptyList())
    val draftVideoUris: StateFlow<List<String>> = _draftVideoUris.asStateFlow()

    /** How the draft images are turned into memories when saving. */
    private val _importMode = MutableStateFlow(ImportMode.GROUP)
    val importMode: StateFlow<ImportMode> = _importMode.asStateFlow()

    /** Progress and result of a separate-memory import. */
    private val _batchState = MutableStateFlow<ImportBatchState>(ImportBatchState.Idle)
    val batchState: StateFlow<ImportBatchState> = _batchState.asStateFlow()

    /** Progress of copying picked images into app-private storage. */
    private val _stagingState = MutableStateFlow<StagingState>(StagingState.Idle)
    val stagingState: StateFlow<StagingState> = _stagingState.asStateFlow()

    fun setImportMode(mode: ImportMode) {
        _importMode.value = mode
    }

    /**
     * Reads the staged images of a pending import. The store is kept until
     * the images are used or explicitly discarded.
     */
    suspend fun loadPendingImport(): List<String> = pendingImportStore.get()

    /** Forgets the pending import after its images entered the draft. */
    suspend fun clearPendingImport() {
        pendingImportStore.clear()
    }

    /** Drops the pending import and the staged copies it holds. */
    suspend fun discardPendingImport() {
        val pending = pendingImportStore.get()
        pendingImportStore.clear()
        pending.forEach { uri ->
            runCatching { fileUtils.deleteFile(Uri.parse(uri)) }
        }
    }

    /**
     * Copies picked images into app-private storage so the selection survives
     * the temporary picker URI grant.
     */
    suspend fun stageImages(uris: List<Uri>): StagedImport {
        _stagingState.value = StagingState.Running(0, uris.size)
        val staged = try {
            memoryRepository.stageImageUris(uris) { processed, total ->
                _stagingState.value = StagingState.Running(processed, total)
            }
        } finally {
            _stagingState.value = StagingState.Idle
        }
        return staged
    }

    fun setDraftVideoUris(uris: List<String>) {
        _draftVideoUris.value = uris
    }

    fun addDraftTag(tag: String) {
        val trimmed = tag.trim()
        if (trimmed.isEmpty() || _draftTags.value.any { it.equals(trimmed, ignoreCase = true) }) return
        _draftTags.value = _draftTags.value + trimmed
    }

    fun removeDraftTag(tag: String) {
        _draftTags.value = _draftTags.value.filterNot { it.equals(tag, ignoreCase = true) }
    }

    fun setDraftTags(tags: List<String>) {
        _draftTags.value = tags
    }

    fun addDraftImageUri(uri: String) {
        _draftImageUris.value = _draftImageUris.value + uri
    }

    fun removeDraftImageUri(uri: String) {
        _draftImageUris.value = _draftImageUris.value - uri
    }
    
    fun setDraftImageUris(uris: List<String>) {
        _draftImageUris.value = uris
    }

    fun setDraftAudioUri(uri: String?) {
        _draftAudioUri.value = uri
    }

    fun setDraftUserText(text: String?) {
        _draftUserText.value = text
    }

    fun setDraftBookmarkUrl(url: String?) {
        _draftBookmarkUrl.value = url
        if (!url.isNullOrBlank()) {
            viewModelScope.launch {
                try {
                    val metadata = urlMetadataExtractor.extract(url)
                    if (metadata.imageUrl != null && _draftImageUris.value.isEmpty()) {
                        val localUri = fileUtils.downloadImageFromUrl(metadata.imageUrl)
                        if (localUri != null) {
                            addDraftImageUri(localUri.toString())
                        }
                    }
                } catch (e: Exception) {
                }
            }
        }
    }

    fun createMemory() {
        val imageUris = _draftImageUris.value
        val videoUris = _draftVideoUris.value
        val audioUri = _draftAudioUri.value
        val userText = _draftUserText.value
        val bookmarkUrl = _draftBookmarkUrl.value
        val tags = _draftTags.value

        if (imageUris.isEmpty() && videoUris.isEmpty() && audioUri == null && userText.isNullOrBlank() && bookmarkUrl.isNullOrBlank()) {
            _uiState.value = MemoryCreationUiState.Error(context.getString(R.string.vm_memory_required))
            return
        }

        // One memory per image when the user asked for separate memories.
        if (_importMode.value == ImportMode.SEPARATE && imageUris.size > 1) {
            createSeparateMemories(imageUris)
            return
        }

        viewModelScope.launch {
            _uiState.value = MemoryCreationUiState.Loading

            val result = memoryRepository.savePendingMemory(
                imageUris = imageUris,
                videoUris = videoUris,
                audioUri = audioUri,
                userText = userText,
                bookmarkUrl = bookmarkUrl,
                tags = tags
            )

            result.onSuccess { newId ->
                _uiState.value = MemoryCreationUiState.Success(newId)
            }.onFailure { exception ->
                _uiState.value = MemoryCreationUiState.Error(exception.message ?: context.getString(R.string.vm_unknown_error))
            }
        }
    }

    /**
     * Creates one independent memory per image. Individual failures are kept
     * so they can be retried without importing the successful ones again.
     */
    private fun createSeparateMemories(imageUris: List<String>) {
        viewModelScope.launch {
            _uiState.value = MemoryCreationUiState.Loading
            val outcome = memoryRepository.savePendingMemoriesSeparately(
                imageUris = imageUris,
                userText = _draftUserText.value,
                tags = _draftTags.value
            )
            _batchState.value = ImportBatchState.Finished(
                imported = outcome.importedCount,
                skipped = outcome.skippedCount,
                failed = outcome.failed
            )
            if (outcome.failed.isEmpty()) {
                _uiState.value = MemoryCreationUiState.Success(outcome.importedCount.toLong())
            } else {
                // Keep only the failed images so a retry cannot duplicate the
                // memories that were created already.
                _draftImageUris.value = outcome.failed
                _uiState.value = MemoryCreationUiState.Idle
            }
        }
    }

    /** Retries the images that failed during the last separate import. */
    fun retryFailedImports() {
        val failed = (_batchState.value as? ImportBatchState.Finished)?.failed ?: return
        if (failed.isEmpty()) return
        createSeparateMemories(failed)
    }

    /**
     * Imports the given images as independent memories right away, used when
     * the user adds more images to a draft that already has content.
     */
    fun importImagesSeparately(imageUris: List<String>) {
        if (imageUris.isEmpty()) return
        viewModelScope.launch {
            _batchState.value = ImportBatchState.Running(0, imageUris.size)
            val outcome = memoryRepository.savePendingMemoriesSeparately(
                imageUris = imageUris,
                userText = _draftUserText.value,
                tags = _draftTags.value
            )
            _batchState.value = ImportBatchState.Finished(
                imported = outcome.importedCount,
                skipped = outcome.skippedCount,
                failed = outcome.failed
            )
        }
    }
    
    fun resetState() {
        _uiState.value = MemoryCreationUiState.Idle
        _draftImageUris.value = emptyList()
        _draftVideoUris.value = emptyList()
        _draftAudioUri.value = null
        _draftUserText.value = null
        _draftBookmarkUrl.value = null
        _draftTags.value = emptyList()
        _importMode.value = ImportMode.GROUP
        _batchState.value = ImportBatchState.Idle
    }
}
