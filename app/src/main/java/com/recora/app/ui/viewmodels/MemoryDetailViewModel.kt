package com.recora.app.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.recora.app.data.local.entity.MemoryEntity
import com.recora.app.data.repository.MemoryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import android.media.MediaPlayer
import com.recora.app.search.toIndexedContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class MemoryDetailViewModel @Inject constructor(
    private val memoryRepository: MemoryRepository,
    private val hiddenGate: com.recora.app.domain.HiddenGateController,
    private val settingsRepository: com.recora.app.data.repository.SettingsRepository,
    private val textEmbedder: com.recora.app.ai.MediaPipeTextEmbedder
) : ViewModel() {

    private val _memory = MutableStateFlow<MemoryEntity?>(null)
    val memory: StateFlow<MemoryEntity?> = _memory.asStateFlow()

    // ==================== HIDDEN VIEW GATE ====================
    // Deep links (recora://detail/{id}) can land on a hidden memory; the
    // shared gate state enforces the same PIN / device-lock check here.

    val hiddenUnlocked = hiddenGate.unlocked
    val hiddenHasPin = hiddenGate.hasPin
    val hiddenUseDeviceLock = hiddenGate.useDeviceLock

    suspend fun refreshHiddenGate() {
        hiddenGate.refresh()
    }

    fun checkHiddenPin(pin: String): Boolean = hiddenGate.verify(pin)

    fun unlockHiddenWithDeviceLock() {
        hiddenGate.unlockWithDeviceLock()
    }


    val relatedMemories: StateFlow<List<MemoryEntity>> =
        combine(
            _memory,
            memoryRepository.getMemories()
        ) { current, allMemories ->
            val others = allMemories.filter { it.id != current?.id }
            if (current == null || others.isEmpty()) return@combine emptyList()

            val embedding = current.embedding?.let { decodeEmbedding(it) }
            if (embedding != null) {
                val embeddedOthers = others.mapNotNull { other ->
                    val vector = other.embedding?.let { decodeEmbedding(it) } ?: return@mapNotNull null
                    com.recora.app.search.EmbeddedContent(other.id.toString(), vector)
                }
                val ranked = com.recora.app.search.SemanticSearchEngine.search(embedding, embeddedOthers)
                    .take(RELATED_LIMIT)
                val scoreById = ranked.associate { it.id to it.similarity }
                others
                    .filter { scoreById.containsKey(it.id.toString()) }
                    .sortedByDescending { scoreById[it.id.toString()] }
            } else {
                val ranked = com.recora.app.domain.rankRelatedTags(
                    tags = current.aiTags.orEmpty(),
                    candidates = others.map { other ->
                        com.recora.app.domain.TrackedTagsItem(other.id.toLong(), other.aiTags.orEmpty())
                    },
                    excludeId = current.id.toLong()
                ).take(RELATED_LIMIT)
                val orderById = ranked.withIndex().associate { it.value.itemId to it.index }
                others
                    .filter { orderById.containsKey(it.id.toLong()) }
                    .sortedBy { orderById[it.id.toLong()] }
            }
        }.stateIn(
            scope = viewModelScope,
            started = kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private fun decodeEmbedding(json: String): FloatArray? = try {
        com.google.gson.Gson().fromJson(json, FloatArray::class.java)
    } catch (_: Exception) {
        null
    }

    private companion object {
        const val RELATED_LIMIT = 6
    }

    private val _pendingDeletionIntent = MutableStateFlow<android.app.PendingIntent?>(null)
    val pendingDeletionIntent = _pendingDeletionIntent.asStateFlow()

    private val _deletionComplete = MutableStateFlow(false)
    val deletionComplete = _deletionComplete.asStateFlow()

    // Audio Playback State
    private var mediaPlayer: MediaPlayer? = null
    private var playbackJob: Job? = null

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying = _isPlaying.asStateFlow()

    private val _audioProgress = MutableStateFlow(0f)
    val audioProgress = _audioProgress.asStateFlow()

    private val _audioCurrentTime = MutableStateFlow("00:00")
    val audioCurrentTime = _audioCurrentTime.asStateFlow()

    private val _audioTotalTime = MutableStateFlow("00:00")
    val audioTotalTime = _audioTotalTime.asStateFlow()

    private var loadJob: Job? = null

    fun loadMemory(id: Int) {
        // Only one memory may be observed at a time; a stale collector would
        // keep overwriting the current memory.
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            memoryRepository.getMemory(id).collect {
                _memory.value = it
            }
        }
    }

    // ==================== VIEWER CONTEXT ====================
    // The viewer pages through a bounded window of the browsing context. The
    // context itself is a small descriptor (gallery, search, collection or a
    // single memory), never the whole list of ids.

    private val _viewerWindow = MutableStateFlow(com.recora.app.domain.ViewerWindow.EMPTY)
    val viewerWindow: StateFlow<com.recora.app.domain.ViewerWindow> = _viewerWindow.asStateFlow()

    private val _viewerMemories = MutableStateFlow<List<MemoryEntity>>(emptyList())
    val viewerMemories: StateFlow<List<MemoryEntity>> = _viewerMemories.asStateFlow()

    private val _viewerVisibleMemoryId = MutableStateFlow<Int?>(null)
    val viewerVisibleMemoryId: StateFlow<Int?> = _viewerVisibleMemoryId.asStateFlow()

    private var viewerOrderSource: com.recora.app.domain.ViewerOrderSource? = null
    private var viewerEntitiesJob: Job? = null

    /**
     * Resolves the browsing window of a viewer context. A context that cannot
     * be rebuilt (the memory is gone, the collection was deleted) falls back
     * to a valid single-item viewer instead of an empty one.
     */
    fun loadViewerContext(context: com.recora.app.domain.ViewerContext) {
        viewerOrderSource = null
        _viewerWindow.value = com.recora.app.domain.ViewerWindow.EMPTY
        _viewerMemories.value = emptyList()
        viewModelScope.launch {
            val source = buildOrderSource(context)
            viewerOrderSource = source
            val window = com.recora.app.domain.ViewerWindowResolver.resolve(context, source)
            if (window.ids.isEmpty()) {
                applyViewerWindow(
                    com.recora.app.domain.ViewerWindow(
                        ids = listOf(context.memoryId),
                        anchorIndex = 0,
                        hasMoreBefore = false,
                        hasMoreAfter = false
                    )
                )
                return@launch
            }
            applyViewerWindow(window)
        }
    }

    /** The memory the viewer is showing; the details panel follows it. */
    fun onViewerPageChanged(page: com.recora.app.domain.ViewerPage) {
        _viewerVisibleMemoryId.value = page.memoryId
    }

    /** Grows the browsing window when the user pages past its edge. */
    fun extendViewerWindow(forward: Boolean) {
        val source = viewerOrderSource ?: return
        val window = _viewerWindow.value
        if (forward && !window.hasMoreAfter) return
        if (!forward && !window.hasMoreBefore) return
        viewModelScope.launch {
            val extended = com.recora.app.domain.ViewerWindowResolver.extend(
                window = window,
                source = source,
                forward = forward,
                currentId = _viewerVisibleMemoryId.value
            )
            if (extended.ids != window.ids) applyViewerWindow(extended)
        }
    }

    private fun applyViewerWindow(window: com.recora.app.domain.ViewerWindow) {
        _viewerWindow.value = window
        loadViewerEntities(window.ids)
    }

    private fun loadViewerEntities(ids: List<Int>) {
        viewerEntitiesJob?.cancel()
        if (ids.isEmpty()) {
            _viewerMemories.value = emptyList()
            return
        }
        viewerEntitiesJob = viewModelScope.launch {
            memoryRepository.getMemoriesByIds(ids).collect { memories ->
                val byId = memories.associateBy { it.id }
                _viewerMemories.value = ids.mapNotNull { byId[it] }
            }
        }
    }

    private suspend fun buildOrderSource(
        context: com.recora.app.domain.ViewerContext
    ): com.recora.app.domain.ViewerOrderSource = when (context.type) {
        com.recora.app.domain.ViewerContextType.GALLERY ->
            com.recora.app.domain.DatabaseViewerOrderSource(
                before = { id, limit -> memoryRepository.getMemoryIdsBefore(id, limit) },
                after = { id, limit -> memoryRepository.getMemoryIdsAfter(id, limit) }
            )

        com.recora.app.domain.ViewerContextType.COLLECTION -> {
            val collectionId = context.contextId.toIntOrNull()
            if (collectionId == null) {
                com.recora.app.domain.SingleViewerOrderSource(context.memoryId)
            } else {
                com.recora.app.domain.DatabaseViewerOrderSource(
                    before = { id, limit ->
                        memoryRepository.getCollectionMemoryIdsBefore(collectionId, id, limit)
                    },
                    after = { id, limit ->
                        memoryRepository.getCollectionMemoryIdsAfter(collectionId, id, limit)
                    }
                )
            }
        }

        com.recora.app.domain.ViewerContextType.SEARCH ->
            com.recora.app.domain.OrderedViewerOrderSource(searchOrderIds(context))

        com.recora.app.domain.ViewerContextType.SINGLE ->
            com.recora.app.domain.SingleViewerOrderSource(context.memoryId)
    }

    /**
     * Rebuilds the order of a search result list with the same hybrid search
     * the gallery uses, so the viewer pages through the list the user was
     * looking at. Only the ids are kept; the window holds the memories.
     */
    private suspend fun searchOrderIds(context: com.recora.app.domain.ViewerContext): List<Int> {
        val query = context.query?.takeIf { it.isNotBlank() } ?: return emptyList()
        val all = memoryRepository.getMemories().first()
        if (all.isEmpty()) return emptyList()
        // The ranking runs over the whole corpus, so it stays off the main
        // thread exactly like the gallery search does.
        return withContext(Dispatchers.Default) {
            val items = all.map { it.toIndexedContent() }
            val embedded = all.mapNotNull { memory ->
                memory.embedding?.let { decodeEmbedding(it) }?.let { vector ->
                    com.recora.app.search.EmbeddedContent(memory.id.toString(), vector)
                }
            }
            val queryVector = if (embedded.isNotEmpty()) {
                withContext(Dispatchers.IO) { embedQuery(query) }
            } else null
            val ranked = com.recora.app.search.HybridSearchEngine.search(query, queryVector, items, embedded)
            val rankById = ranked.withIndex().associate { it.value.id to it.index }
            val ordered = all
                .filter { rankById.containsKey(it.id.toString()) }
                .sortedBy { rankById[it.id.toString()] }
            applyContentFilter(ordered, context.filter).map { it.id }
        }
    }

    private fun applyContentFilter(
        memories: List<MemoryEntity>,
        filter: String?
    ): List<MemoryEntity> = when (filter) {
        "Images" -> memories.filter { it.imageUri != null }
        "Notes" -> memories.filter { !it.userText.isNullOrBlank() }
        "Audio" -> memories.filter { it.audioFilePath != null }
        "Bookmarks" -> memories.filter { it.bookmarkUrl != null }
        else -> memories
    }

    private suspend fun embedQuery(query: String): FloatArray? {
        val modelPath = settingsRepository.embeddingModelPathFlow.first() ?: return null
        if (!textEmbedder.isModelAvailable(modelPath)) return null
        return textEmbedder.embed(query, modelPath).getOrNull()
    }

    fun renameMemory(userTitle: String) {
        val memory = _memory.value ?: return
        viewModelScope.launch {
            memoryRepository.updateMemory(memory.copy(userTitle = userTitle.takeIf { it.isNotBlank() }))
        }
    }

    fun createTask(
        memoryId: Int,
        title: String,
        description: String,
        date: String?,
        time: String?,
        type: String
    ) {
        viewModelScope.launch {
            val task = com.recora.app.data.local.entity.TaskEntity(
                memoryId = memoryId,
                title = title,
                description = description,
                dueDate = date,
                dueTime = time,
                type = type,
                status = "PENDING",
                priority = "MEDIUM",
                isApproved = true
            )
            memoryRepository.createTask(task)
        }
    }

    fun deleteMemory(memory: MemoryEntity) {
        viewModelScope.launch {
            try {
                memoryRepository.deleteMemory(memory)
                _deletionComplete.value = true
                _pendingDeletionIntent.value = null
            } catch (e: Exception) {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q && 
                    e is android.app.RecoverableSecurityException) {
                    _pendingDeletionIntent.value = e.userAction.actionIntent
                } else {
                    android.util.Log.e("MemoryDetailViewModel", "Failed to delete memory", e)
                }
            }
        }
    }

    fun clearPendingDeletionIntent() {
        _pendingDeletionIntent.value = null
    }

    fun onDeletionConfirmedExternally() {
        // Called after the user approves the system dialog
        memory.value?.let { deleteMemory(it) }
    }
    fun playAudio(path: String) {
        if (_isPlaying.value) {
            pauseAudio()
            return
        }
        
        stopAudio() // Stop any previous playback
        
        try {
            mediaPlayer = MediaPlayer().apply {
                val uri = android.net.Uri.parse(path)
                setDataSource(if (uri.scheme == "file") uri.path ?: path else path)
                prepare()
                start()
                setOnCompletionListener {
                    stopAudio()
                }
            }
            _isPlaying.value = true
            
            // Start progress polling
            startProgressPolling()
        } catch (e: Exception) {
            android.util.Log.e("MemoryDetailViewModel", "Failed to play audio", e)
            stopAudio()
        }
    }
    
    fun pauseAudio() {
        mediaPlayer?.let {
            if (it.isPlaying) {
                it.pause()
                _isPlaying.value = false
            }
        }
    }
    
    fun stopAudio() {
        try {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        } catch (e: Exception) {
            // Ignore
        }
        mediaPlayer = null
        _isPlaying.value = false
        _audioProgress.value = 0f
        _audioCurrentTime.value = "00:00"
        playbackJob?.cancel()
    }
    
    private fun startProgressPolling() {
        playbackJob?.cancel()
        playbackJob = viewModelScope.launch {
            while (_isPlaying.value && mediaPlayer != null) {
                try {
                    val current = mediaPlayer!!.currentPosition
                    val total = mediaPlayer!!.duration
                    if (total > 0) {
                        _audioProgress.value = current.toFloat() / total.toFloat()
                        _audioCurrentTime.value = formatTime(current)
                        _audioTotalTime.value = formatTime(total)
                    }
                } catch (e: Exception) {
                    // Handle illegal state
                }
                delay(100)
            }
        }
    }
    
    fun seekAudio(progress: Float) {
        mediaPlayer?.let { player ->
            if (player.isPlaying || _isPlaying.value) {
                val newPos = (player.duration * progress).toInt()
                player.seekTo(newPos)
                _audioProgress.value = progress
            }
        }
    }
    
    private fun formatTime(ms: Int): String {
        val seconds = (ms / 1000) % 60
        val minutes = (ms / (1000 * 60)) % 60
        return String.format("%02d:%02d", minutes, seconds)
    }

    override fun onCleared() {
        super.onCleared()
        stopAudio()
    }
}
