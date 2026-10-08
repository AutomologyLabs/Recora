package com.recora.app.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.recora.app.data.repository.MemoryRepository
import com.recora.app.data.local.entity.MemoryEntity
import com.recora.app.search.EmbeddedContent
import com.recora.app.search.HybridSearchEngine
import com.recora.app.search.IndexedContent
import com.recora.app.search.LexicalSearchEngine
import com.recora.app.ai.MediaPipeTextEmbedder
import com.recora.app.utils.PinHasher
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class GalleryViewModel @Inject constructor(
    private val memoryRepository: MemoryRepository,
    private val settingsRepository: com.recora.app.data.repository.SettingsRepository,
    private val textEmbedder: MediaPipeTextEmbedder,
    private val gson: com.google.gson.Gson
) : ViewModel() {

    private val _searchText = MutableStateFlow("")
    val searchText = _searchText.asStateFlow()

    private val _selectedFilter = MutableStateFlow("All")
    val selectedFilter = _selectedFilter.asStateFlow()

    private val _highlightTag = MutableStateFlow<String?>(null)
    val highlightTag = _highlightTag.asStateFlow()

    private val _highlightMemories = MutableStateFlow<List<MemoryEntity>>(emptyList())
    val highlightMemories = _highlightMemories.asStateFlow()

    private val _selectionModeActive = MutableStateFlow(false)
    val selectionModeActive = _selectionModeActive.asStateFlow()

    private val _selectedMemoryIds = MutableStateFlow(emptySet<Int>())
    val selectedMemoryIds = _selectedMemoryIds.asStateFlow()

    private val _pendingDeletionIntent = MutableStateFlow<android.app.PendingIntent?>(null)
    val pendingDeletionIntent = _pendingDeletionIntent.asStateFlow()
    
    // Heatmap Data derived from timestamps
    // We fetch Flow<List<Long>> and convert to Map<LocalDate, Int>
    val heatMapData: StateFlow<Map<java.time.LocalDate, Int>> = memoryRepository.getAllCreationTimestamps()
        .map { timestamps ->
            timestamps.map { timestamp ->
                java.time.Instant.ofEpochMilli(timestamp)
                    .atZone(java.time.ZoneId.systemDefault())
                    .toLocalDate()
            }
            .groupingBy { it }
            .eachCount()
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyMap()
        )

    val collections = memoryRepository.getAllCollections()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val trashedMemories: StateFlow<List<MemoryEntity>> = memoryRepository.getTrashedMemories()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val hiddenMemories: StateFlow<List<MemoryEntity>> = memoryRepository.getHiddenMemories()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val _memories = memoryRepository.getMemories()

    @OptIn(FlowPreview::class)
    val memories: StateFlow<List<MemoryEntity>> = combine(
        // Debounce typing so the hybrid ranker (embedding decode + scoring over
        // the whole corpus) does not run on every keystroke; clearing searches
        // still applies immediately.
        _searchText.debounce { if (it.isBlank()) 0L else 250L },
        _memories,
        _selectedFilter,
        trashedMemories,
        hiddenMemories
    ) { text, allMemories, filter, trashed, hidden ->
        val filteredBySearch = if (text.isBlank()) {
            allMemories
        } else {
            val items = allMemories.map { memory ->
                IndexedContent(
                    id = memory.id.toString(),
                    title = com.recora.app.domain.displayTitle(
                        userTitle = memory.userTitle,
                        aiTitle = memory.aiTitle,
                        sourceName = memory.sourceName
                    ).takeIf { it != "Untitled" },
                    body = listOfNotNull(
                        memory.userText,
                        memory.aiSummary,
                        memory.ocrText,
                        memory.sourceName,
                        memory.aiTags?.joinToString(" ")
                    ).joinToString(" ").takeIf { it.isNotBlank() },
                    kind = memory.type
                )
            }
            val embeddedItems = allMemories.mapNotNull { memory ->
                val vector = memory.embedding?.let { decodeEmbedding(it) } ?: return@mapNotNull null
                EmbeddedContent(memory.id.toString(), vector)
            }
            val queryVector = if (embeddedItems.isNotEmpty()) {
                withContext(Dispatchers.IO) {
                    embedQuery(text)
                }
            } else null

            val ranked = HybridSearchEngine.search(text, queryVector, items, embeddedItems)
            val rankById = ranked.withIndex().associate { it.value.id to it.index }
            allMemories
                .filter { rankById.containsKey(it.id.toString()) }
                .sortedBy { rankById[it.id.toString()] }
        }

        when (filter) {
            "Images" -> filteredBySearch.filter { it.imageUri != null }
            "Notes" -> filteredBySearch.filter { !it.userText.isNullOrBlank() }
            "Audio" -> filteredBySearch.filter { it.audioFilePath != null }
            "Bookmarks" -> filteredBySearch.filter { it.bookmarkUrl != null }
            "Trash" -> trashed
            "Hidden" -> hidden
            "Collections" -> emptyList() // Handled by UI to show collection list
            "All" -> filteredBySearch
            else -> filteredBySearch // Should not happen with defined filters
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private fun embedQuery(query: String): FloatArray? {
        if (query.isBlank()) return null
        val modelPath = runBlocking { settingsRepository.embeddingModelPathFlow.first() } ?: return null
        if (!textEmbedder.isModelAvailable(modelPath)) return null
        return textEmbedder.embed(query, modelPath).getOrNull()
    }

    private fun decodeEmbedding(json: String): FloatArray? = try {
        gson.fromJson(json, FloatArray::class.java)
    } catch (_: Exception) {
        null
    }

    fun createCollection(name: String, description: String, memoriesToAdd: List<Int> = emptyList()) {
        viewModelScope.launch {
            val collectionId = memoryRepository.createCollection(name, description)
            if (memoriesToAdd.isNotEmpty()) {
                memoriesToAdd.forEach { memoryId ->
                    memoryRepository.addMemoryToCollection(memoryId, collectionId.toInt())
                }
                clearSelection()
            }
        }
    }

    fun addSelectedMemoriesToCollection(collectionId: Int) {
        viewModelScope.launch {
            _selectedMemoryIds.value.forEach { memoryId ->
                memoryRepository.addMemoryToCollection(memoryId, collectionId)
            }
            clearSelection()
        }
    }

    fun onSearchTextChange(text: String) {
        _searchText.value = text
    }

    fun onFilterSelected(filter: String) {
        _selectedFilter.value = filter
    }

    fun toggleSelectionMode() {
        _selectionModeActive.value = !_selectionModeActive.value
        if (!_selectionModeActive.value) {
            _selectedMemoryIds.value = emptySet() // Clear selection when exiting mode
        }
    }

    fun toggleMemorySelection(memoryId: Int) {
        _selectedMemoryIds.value = if (_selectedMemoryIds.value.contains(memoryId)) {
            _selectedMemoryIds.value - memoryId
        } else {
            _selectedMemoryIds.value + memoryId
        }
    }

    fun clearSelection() {
        _selectedMemoryIds.value = emptySet()
        _selectionModeActive.value = false
    }

    fun deleteSelectedMemories() {
        viewModelScope.launch {
            val iterator = _selectedMemoryIds.value.iterator()
            while (iterator.hasNext()) {
                val memoryId = iterator.next()
                try {
                    val memoryToDelete = memoryRepository.getMemory(memoryId).first()
                    memoryToDelete?.let { memoryRepository.deleteMemory(it) }
                } catch (e: Exception) {
                     if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q && 
                        e is android.app.RecoverableSecurityException) {
                        _pendingDeletionIntent.value = e.userAction.actionIntent
                        // Stop batch deletion to handle permission one by one (limitation of this simple approach)
                        break 
                    }
                }
            }
            clearSelection()
        }
    }

    fun deleteMedia(memoryId: Int, deleteImage: Boolean, deleteAudio: Boolean) {
        viewModelScope.launch {
            memoryRepository.updateMemoryMedia(memoryId, deleteImage, deleteAudio)
        }
    }

    fun deleteFullMemory(memoryId: Int) {
        viewModelScope.launch {
            try {
                memoryRepository.trashMemory(memoryId)
            } catch (e: Exception) {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q &&
                    e is android.app.RecoverableSecurityException) {
                    _pendingDeletionIntent.value = e.userAction.actionIntent
                } else {
                    // Log error or show snackbar
                }
            }
        }
    }

    fun restoreFromTrash(memoryId: Int) {
        viewModelScope.launch {
            memoryRepository.restoreMemory(memoryId)
        }
    }

    fun unhideMemory(memoryId: Int) {
        viewModelScope.launch {
            memoryRepository.hideMemory(memoryId, false)
        }
    }

    // ==================== HIDDEN VIEW GATE ====================

    // True once the user has set a PIN or chosen device-lock auth. Refreshed
    // on demand when the gate opens; the underlying prefs flow is a cold
    // one-shot emitter and would otherwise never reflect later writes.
    private val _hiddenHasPin = MutableStateFlow(false)
    val hiddenHasPin = _hiddenHasPin.asStateFlow()

    val hiddenUseDeviceLock: StateFlow<Boolean> = settingsRepository.hiddenUseDeviceLockFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private val _hiddenUnlocked = MutableStateFlow(false)
    val hiddenUnlocked = _hiddenUnlocked.asStateFlow()

    private var cachedPinSalt: String? = null
    private var cachedPinHash: String? = null

    /**
     * Re-reads the PIN state from storage. Called whenever the Hidden gate is
     * about to show so a freshly created PIN is picked up without waiting for
     * a new ViewModel.
     */
    suspend fun refreshHiddenPinState() {
        cachedPinSalt = settingsRepository.hiddenPinSaltFlow.first()
        cachedPinHash = settingsRepository.hiddenPinHashFlow.first()
        _hiddenHasPin.value = !cachedPinHash.isNullOrBlank()
    }

    /**
     * Creates the Hidden PIN. Returns null on success or a message key when
     * validation fails: "format" for a non 6 digit pin, "mismatch" when the
     * confirmation does not match.
     */
    fun setHiddenPin(pin: String, confirm: String): String? {
        if (!PinHasher.isValidPin(pin)) return "format"
        if (pin != confirm) return "mismatch"
        val salt = PinHasher.newSalt()
        viewModelScope.launch {
            settingsRepository.saveHiddenPin(salt, PinHasher.hash(pin, salt))
            cachedPinSalt = salt
            cachedPinHash = PinHasher.hash(pin, salt)
            _hiddenHasPin.value = true
            _hiddenUnlocked.value = true
        }
        return null
    }

    /** Checks an entered PIN. Unlocks the view when it matches. */
    fun checkHiddenPin(pin: String): Boolean {
        val salt = cachedPinSalt ?: return false
        val hash = cachedPinHash ?: return false
        val ok = PinHasher.hash(pin, salt) == hash
        if (ok) _hiddenUnlocked.value = true
        return ok
    }

    /** The device lock confirmed the user; unlock without the PIN. */
    fun unlockHiddenWithDeviceLock() {
        _hiddenUnlocked.value = true
    }

    fun setHiddenUseDeviceLock(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setHiddenUseDeviceLock(enabled)
            if (enabled) _hiddenUnlocked.value = true
        }
    }

    fun lockHidden() {
        if (_hiddenUnlocked.value) _hiddenUnlocked.value = false
    }

    /**
     * Forgot-PIN reset: permanently deletes every hidden item and clears the
     * PIN so the next visit starts over. Returns how many items were purged.
     */
    suspend fun forgotHiddenPin(): Int {
        settingsRepository.clearHiddenPin()
        cachedPinSalt = null
        cachedPinHash = null
        _hiddenHasPin.value = false
        val purged = memoryRepository.purgeAllHiddenMemories()
        _hiddenUnlocked.value = false
        return purged
    }

    fun deletePermanently(memoryId: Int) {
        viewModelScope.launch {
            try {
                val memoryToDelete = memoryRepository.getMemory(memoryId).first()
                memoryToDelete?.let { memoryRepository.deletePermanently(it) }
            } catch (e: Exception) {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q &&
                    e is android.app.RecoverableSecurityException) {
                    _pendingDeletionIntent.value = e.userAction.actionIntent
                }
            }
        }
    }

    fun clearPendingDeletionIntent() {
        _pendingDeletionIntent.value = null
    }

    fun hideMemory(memoryId: Int) {
        viewModelScope.launch {
            memoryRepository.hideMemory(memoryId, true)
        }
    }

    init {
        viewModelScope.launch {
            combine(
                _memories,
                settingsRepository.showHighlightsFlow
            ) { allMemories, showHighlights ->
                if (showHighlights && allMemories.isNotEmpty()) {
                    updateHighlight(allMemories)
                } else {
                    _highlightTag.value = null
                    _highlightMemories.value = emptyList()
                }
            }.collect {}
        }
    }

    private fun updateHighlight(allMemories: List<MemoryEntity>) {
        val allTags = allMemories.flatMap { it.aiTags.orEmpty() }.distinct()
        if (allTags.isNotEmpty()) {
            val randomTag = allTags.random()
            _highlightTag.value = randomTag
            _highlightMemories.value = allMemories.filter { it.aiTags?.contains(randomTag) == true }
        } else {
            _highlightTag.value = null
            _highlightMemories.value = emptyList()
        }
    }
}
