package com.recora.app.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.recora.app.data.repository.MemoryRepository
import com.recora.app.data.local.model.GalleryMemory
import com.recora.app.domain.HighlightSelection
import com.recora.app.domain.selectHighlight
import com.recora.app.search.HybridSearchEngine
import com.recora.app.search.SearchIndexCache
import com.recora.app.search.SearchSource
import com.recora.app.search.toSearchSource
import com.recora.app.ai.MediaPipeTextEmbedder
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class GalleryViewModel @Inject constructor(
    private val memoryRepository: MemoryRepository,
    private val settingsRepository: com.recora.app.data.repository.SettingsRepository,
    private val textEmbedder: MediaPipeTextEmbedder,
    private val pendingImportStore: com.recora.app.importer.PendingImportStore,
    private val searchIndex: SearchIndexCache
) : ViewModel() {

    /**
     * Copies picked images into app-private storage so the selection survives
     * the temporary picker URI grant.
     */
    suspend fun stageImportImages(uris: List<android.net.Uri>): com.recora.app.importer.StagedImport =
        memoryRepository.stageImageUris(uris)

    /**
     * Keeps staged images available for the composer without putting a URI
     * list into the navigation route.
     */
    suspend fun savePendingImport(uris: List<String>) {
        pendingImportStore.put(uris)
    }

    // Gallery grid density (pinch), persisted in Settings
    val gridColumnsFlow = settingsRepository.gridColumnsFlow

    fun setGridColumns(columns: Int) {
        viewModelScope.launch {
            settingsRepository.setGridColumns(columns)
        }
    }

    private val _searchText = MutableStateFlow("")
    val searchText = _searchText.asStateFlow()

    private val _selectedFilter = MutableStateFlow("All")
    val selectedFilter = _selectedFilter.asStateFlow()

    // True while a query is being resolved: the UI shows a thin progress hint
    // instead of blocking the grid.
    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    // Recent queries live in the app's private DataStore (never leaves device).
    val recentQueries: StateFlow<List<String>> = settingsRepository.recentSearchQueriesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    /** True when a query or a non-default filter narrows the gallery. */
    val hasActiveSearch: StateFlow<Boolean> = combine(_searchText, _selectedFilter) { text, filter ->
        text.isNotBlank() || filter != "All"
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = false
    )

    private val _selectionModeActive = MutableStateFlow(false)
    val selectionModeActive = _selectionModeActive.asStateFlow()

    private val _selectedMemoryIds = MutableStateFlow(emptySet<Int>())
    val selectedMemoryIds = _selectedMemoryIds.asStateFlow()

    private val _pendingDeletionIntent = MutableStateFlow<android.app.PendingIntent?>(null)
    val pendingDeletionIntent = _pendingDeletionIntent.asStateFlow()

    /** The permanent delete that waits for the consent of the system dialog. */
    private val _pendingPermanentDeleteId = MutableStateFlow<Int?>(null)

    /**
     * One shared read of the gallery.
     *
     * The grid, the sections, the counters, the heat map and the highlight
     * all come from this flow, so a changed memory does not reload the
     * library once per part of the screen.
     */
    private val galleryMemories: StateFlow<List<GalleryMemory>> = memoryRepository.getGalleryMemories()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    // Heatmap Data derived from timestamps
    val heatMapData: StateFlow<Map<java.time.LocalDate, Int>> = galleryMemories
        .map { memories ->
            memories.map { memory ->
                java.time.Instant.ofEpochMilli(memory.creationTimestamp)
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

    /** The trash is only read while the trash view is open. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val trashedMemories: Flow<List<GalleryMemory>> = _selectedFilter
        .flatMapLatest { filter ->
            if (filter == "Trash") {
                memoryRepository.getTrashedGalleryMemories()
            } else {
                flowOf(emptyList())
            }
        }

    /**
     * The query the search works on.
     *
     * Typing is debounced, so the ranker does not run on every keystroke;
     * clearing a search still applies immediately.
     */
    @OptIn(FlowPreview::class)
    private val activeQuery: Flow<String> = _searchText
        .debounce { if (it.isBlank()) 0L else 250L }
        .distinctUntilChanged()

    /** The searchable text is only read while a query is active. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val searchSources: Flow<List<SearchSource>> = activeQuery
        .flatMapLatest { query ->
            if (query.isBlank()) {
                flowOf(emptyList())
            } else {
                memoryRepository.getSearchDocuments().map { rows -> rows.map { it.toSearchSource() } }
            }
        }
        // The rows are turned into search sources off the main thread: a large
        // library must not be copied on the thread that draws the screen.
        .flowOn(Dispatchers.Default)

    /** The memories the current query found, in rank order. Null without a query. */
    private val rankedMemoryIds = MutableStateFlow<List<Int>?>(null)

    val memories: StateFlow<List<GalleryMemory>> = combine(
        galleryMemories,
        rankedMemoryIds,
        _selectedFilter,
        trashedMemories
    ) { gallery, ranked, filter, trashed ->
        val searched = if (ranked == null) {
            gallery
        } else {
            val rankById = ranked.withIndex().associate { it.value to it.index }
            gallery
                .filter { rankById.containsKey(it.id) }
                .sortedBy { rankById[it.id] }
        }

        when (filter) {
            "Images" -> searched.filter { it.imageUri != null }
            "Notes" -> searched.filter { !it.userText.isNullOrBlank() }
            "Audio" -> searched.filter { it.audioFilePath != null }
            "Bookmarks" -> searched.filter { it.bookmarkUrl != null }
            "Trash" -> trashed
            "Collections" -> emptyList() // Handled by UI to show collection list
            "All" -> searched
            else -> searched // Should not happen with defined filters
        }
    }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    /** Indexing progress across all memories, used by search and status UI. */
    val indexingCounts: StateFlow<com.recora.app.domain.IndexingCounts> = galleryMemories
        .map { all -> com.recora.app.domain.IndexingCounts.from(all) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = com.recora.app.domain.IndexingCounts()
        )

    /** Memories whose indexing failed: not searchable until they are retried. */
    val failedMemories: StateFlow<List<GalleryMemory>> = galleryMemories
        .map { all -> all.filter { it.status == "FAILED" } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val backgroundProcessingPaused: StateFlow<Boolean> = settingsRepository.backgroundProcessingPausedFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    /** True when the on-device embedding model is installed and usable. */
    val localModelReady: StateFlow<Boolean> = settingsRepository.embeddingModelPathFlow
        .map { path -> textEmbedder.isModelAvailable(path) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    /** Re-queues every failed memory so the worker picks it up again. */
    fun retryFailedMemories() {
        viewModelScope.launch {
            failedMemories.value.forEach { memory ->
                runCatching { memoryRepository.reprocessMemory(memory.id) }
            }
        }
    }

    private suspend fun embedQuery(query: String): FloatArray? {
        if (query.isBlank()) return null
        val modelPath = settingsRepository.embeddingModelPathFlow.first() ?: return null
        if (!textEmbedder.isModelAvailable(modelPath)) return null
        return textEmbedder.embed(query, modelPath).getOrNull()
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
        _isSearching.value = text.isNotBlank()
    }

    fun onFilterSelected(filter: String) {
        _selectedFilter.value = filter
    }

    /** Clears the typed query but keeps the selected filter. */
    fun clearSearchQuery() {
        _searchText.value = ""
        _isSearching.value = false
    }

    /** Resets the filter to show everything. */
    fun clearFilters() {
        _selectedFilter.value = "All"
    }

    /** Clears both query and filter: the full gallery comes back. */
    fun clearSearchAndFilters() {
        _searchText.value = ""
        _selectedFilter.value = "All"
        _isSearching.value = false
    }

    /** Called when the user submits a query: remembers it locally. */
    fun submitSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            settingsRepository.addRecentSearchQuery(trimmed)
        }
    }

    fun clearRecentQueries() {
        viewModelScope.launch {
            settingsRepository.clearRecentSearchQueries()
        }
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

    fun deletePermanently(memoryId: Int) {
        viewModelScope.launch {
            try {
                val memoryToDelete = memoryRepository.getMemory(memoryId).first()
                memoryToDelete?.let { memoryRepository.deletePermanently(it) }
                _pendingPermanentDeleteId.value = null
            } catch (e: Exception) {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q &&
                    e is android.app.RecoverableSecurityException) {
                    // The original in the system gallery needs the user's
                    // consent; the delete is repeated once it is granted.
                    _pendingPermanentDeleteId.value = memoryId
                    _pendingDeletionIntent.value = e.userAction.actionIntent
                }
            }
        }
    }

    /** Repeats the permanent delete that waited for the user's consent. */
    fun retryPendingPermanentDelete() {
        val memoryId = _pendingPermanentDeleteId.value ?: return
        deletePermanently(memoryId)
    }

    fun clearPendingDeletionIntent() {
        _pendingDeletionIntent.value = null
        _pendingPermanentDeleteId.value = null
    }

    /**
     * The highlight of the gallery.
     *
     * The tag is picked deterministically from the shared gallery data, so
     * the card does not change when an unrelated memory is processed, and
     * the work stops when nothing watches the card.
     */
    private val highlightSelection: StateFlow<HighlightSelection?> = combine(
        galleryMemories,
        settingsRepository.showHighlightsFlow
    ) { memories, showHighlights ->
        if (!showHighlights || memories.isEmpty()) {
            null
        } else {
            selectHighlight(memories.map { it.id to it.aiTags.orEmpty() })
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = null
    )

    val highlightTag: StateFlow<String?> = highlightSelection
        .map { it?.tag }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null
        )

    val highlightMemories: StateFlow<List<GalleryMemory>> = combine(
        highlightSelection,
        galleryMemories
    ) { selection, memories ->
        if (selection == null) {
            emptyList()
        } else {
            memories.filter { it.id in selection.memoryIds }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    init {
        viewModelScope.launch {
            combine(activeQuery, searchSources) { query, sources -> query to sources }
                .collectLatest { (query, sources) ->
                    if (query.isBlank()) {
                        rankedQuery = null
                        rankedVersion = -1L
                        rankedMemoryIds.value = null
                        _isSearching.value = false
                        return@collectLatest
                    }
                    // The prepared search data is rebuilt on a background
                    // dispatcher, and only for the memories whose content
                    // changed.
                    val index = withContext(Dispatchers.Default) { searchIndex.update(sources) }
                    if (query == rankedQuery && index.version == rankedVersion) {
                        // The library changed, but not the searchable content
                        // of the query: the ranking still holds.
                        return@collectLatest
                    }
                    val queryVector = if (index.embedded.isNotEmpty()) {
                        withContext(Dispatchers.IO) { embedQuery(query) }
                    } else {
                        null
                    }
                    val ranked = withContext(Dispatchers.Default) {
                        HybridSearchEngine.searchPrepared(
                            query = query,
                            queryVector = queryVector,
                            documents = index.documents,
                            embedded = index.embedded
                        )
                    }
                    rankedQuery = query
                    rankedVersion = index.version
                    rankedMemoryIds.value = ranked.mapNotNull { it.id.toIntOrNull() }
                    _isSearching.value = false
                }
        }
    }

    /** The query the current ranking belongs to. */
    private var rankedQuery: String? = null

    /** The version of the prepared search data the current ranking belongs to. */
    private var rankedVersion = -1L
}
