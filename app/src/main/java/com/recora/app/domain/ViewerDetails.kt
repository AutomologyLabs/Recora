package com.recora.app.domain

import com.recora.app.data.local.entity.MemoryEntity
import com.recora.app.data.remote.dto.ActionDto

/**
 * Metadata and actions of the memory the full-screen viewer is showing.
 *
 * The panel inside the viewer shows exactly this, so the visible image and
 * the visible details never disagree.
 */
data class ViewerDetails(
    val memoryId: Int,
    val title: String,
    val timestamp: Long,
    val sourceName: String?,
    /** Original capture date, only when the source metadata is reliable. */
    val originalDate: Long?,
    val ocrText: String?,
    val tags: List<String>,
    /** Processing status ("PENDING", "PROCESSING", "COMPLETED", "FAILED"). */
    val status: String?,
    val summary: String?,
    /** Suggested actions of the memory; the viewer turns them into tasks. */
    val actions: List<ActionDto>
)

/** Builds the viewer metadata of a memory. */
fun MemoryEntity.toViewerDetails(fallbackTitle: String): ViewerDetails = ViewerDetails(
    memoryId = id,
    title = displayTitle(
        userTitle = userTitle,
        aiTitle = aiTitle,
        sourceName = sourceName,
        fallback = fallbackTitle
    ),
    timestamp = creationTimestamp,
    sourceName = sourceName,
    originalDate = sourceModifiedAt?.takeIf { it > 0L },
    ocrText = ocrText?.takeIf { it.isNotBlank() },
    tags = aiTags.orEmpty(),
    status = status,
    summary = aiSummary?.takeIf { it.isNotBlank() },
    actions = aiActions.orEmpty()
)
