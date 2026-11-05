package com.recora.app.domain

/**
 * The memories the highlight card shows: the ones that carry the most common
 * tag of the library.
 *
 * The choice is deterministic - the most common tag wins and the
 * alphabetically first tag breaks a tie - so the card does not jump to
 * another tag every time a memory is processed.
 */
data class HighlightSelection(
    val tag: String,
    val memoryIds: List<Int>
)

/**
 * Picks the highlight of the gallery.
 *
 * The candidates are the memory and its tags.
 */
fun selectHighlight(candidates: List<Pair<Int, List<String>>>): HighlightSelection? {
    val counts = HashMap<String, Int>()
    candidates.forEach { (_, tags) ->
        tags.distinct().forEach { tag ->
            counts[tag] = (counts[tag] ?: 0) + 1
        }
    }
    val tag = counts.entries.minWithOrNull(
        compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }
    )?.key ?: return null
    val memoryIds = candidates
        .filter { (_, tags) -> tags.contains(tag) }
        .map { (memoryId, _) -> memoryId }
        .sorted()
    return HighlightSelection(tag, memoryIds)
}
