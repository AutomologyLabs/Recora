package com.recora.app.domain

data class TrackedTagsItem(
    val itemId: Long,
    val tags: List<String>
)

data class RelatedTagResult(
    val itemId: Long,
    val sharedTags: List<String>
)

fun rankRelatedTags(
    tags: List<String>,
    candidates: List<TrackedTagsItem>,
    excludeId: Long
): List<RelatedTagResult> {
    if (tags.isEmpty()) return emptyList()

    return candidates
        .filter { it.itemId != excludeId }
        .mapNotNull { candidate ->
            val shared = candidate.tags.filter { tag ->
                tags.any { it.equals(tag, ignoreCase = true) }
            }
            if (shared.isEmpty()) null else RelatedTagResult(candidate.itemId, shared)
        }
        .sortedByDescending { it.sharedTags.size }
}
