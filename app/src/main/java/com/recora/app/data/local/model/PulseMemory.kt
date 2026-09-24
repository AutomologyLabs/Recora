package com.recora.app.data.local.model

import androidx.room.Embedded
import com.recora.app.data.local.entity.MemoryEntity

data class PulseMemory(
    @Embedded
    val memory: MemoryEntity,
    val taskDueDate: String?,
    val taskDueTime: String?
)
