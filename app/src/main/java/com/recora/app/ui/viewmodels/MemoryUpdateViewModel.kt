package com.recora.app.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.recora.app.data.local.entity.MemoryEntity
import com.recora.app.data.repository.MemoryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MemoryUpdateViewModel @Inject constructor(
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


    fun loadMemory(memoryId: Int) {
        viewModelScope.launch {
            memoryRepository.getMemory(memoryId).collect {
                _memory.value = it
            }
        }
    }

    fun updateMemory(memory: MemoryEntity) {
        viewModelScope.launch {
            memoryRepository.updateMemory(memory)
            memoryRepository.reprocessMemory(memory.id)
        }
    }
}
