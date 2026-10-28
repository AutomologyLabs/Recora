package com.recora.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "memories",
    indices = [
        Index(value = ["sourceFingerprint"]),
        Index(value = ["originalMediaUri"])
    ]
)
data class MemoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,

    // User-provided inputs
    val userText: String?,
    val imageUri: String?, // Stores the local content URI of the image (Primary/Cover)
    val imageUris: List<String>? = null, // Stores all image URIs
    val audioFilePath: String?, // Stores the local file path of the recording
    val originalMediaUri: String? = null, // Stores the original MediaStore URI for sync deletion
    val sourceFingerprint: String? = null,
    val sourceModifiedAt: Long? = null,
    val sourceSizeBytes: Long? = null,
    val ocrText: String? = null,
    val ocrProcessorVersion: String? = null,
    val embedding: String? = null,
    val embeddingModelVersion: String? = null,
    val userTitle: String? = null,
    val sourceName: String? = null,
    val videoFilePath: String? = null,
    val allowCloudProcessing: Boolean? = null,
    val trashedAt: Long? = null,
    val isAutoCapture: Boolean = false,
    
    // Bookmark Data
    val bookmarkUrl: String? = null,
    val bookmarkTitle: String? = null,
    val bookmarkDescription: String? = null,
    val bookmarkImageUrl: String? = null,
    val bookmarkFaviconUrl: String? = null,

    // AI-generated data
    val aiTitle: String?,
    val aiSummary: String?,
    val aiTags: List<String>?, // Room will use a TypeConverter for this
    val aiImageAnalysis: String?,
    val aiAudioTranscription: String?,
    val aiActions: List<com.recora.app.data.remote.dto.ActionDto>?,

    // Metadata
    val creationTimestamp: Long,
    val status: String, // e.g., "PENDING", "PROCESSING", "COMPLETED", "FAILED"
    val isHidden: Boolean = false,
    
    // Legacy chat columns kept for schema/backup compatibility (chat feature
    // removed in DB v27). Not written by current business logic; v27 folds
    // old chatExport text into userText so it remains searchable.
    val type: String = "MEMORY",
    val chatExport: String? = null
)
