package com.recora.app.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.recora.app.data.local.entity.MemoryEntity
import com.recora.app.data.repository.MemoryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import android.media.MediaPlayer
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MemoryDetailViewModel @Inject constructor(
    private val memoryRepository: MemoryRepository,
    private val hiddenGate: com.recora.app.domain.HiddenGateController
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

    private val _viewerSiblings = MutableStateFlow<List<MemoryEntity>>(emptyList())
    val viewerSiblings: StateFlow<List<MemoryEntity>> = _viewerSiblings.asStateFlow()

    /**
     * Loads the memories the viewer can page through, in the order the
     * gallery, search or collection shows them.
     */
    fun loadViewerSiblings(ids: List<Int>) {
        if (ids.isEmpty()) {
            _viewerSiblings.value = emptyList()
            return
        }
        viewModelScope.launch {
            memoryRepository.getMemoriesByIds(ids).collect { memories ->
                val byId = memories.associateBy { it.id }
                _viewerSiblings.value = ids.mapNotNull { byId[it] }
            }
        }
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
