package com.example.recora.data.local.model

import androidx.room.Embedded
import com.example.recora.data.local.entity.MemoryEntity

data class PulseMemory(
    @Embedded
    val memory: MemoryEntity,
    val taskDueDate: String?,
    val taskDueTime: String?
)
