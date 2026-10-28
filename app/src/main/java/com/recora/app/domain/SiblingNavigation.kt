package com.recora.app.domain

/**
 * Gallery order handed to the detail screen, so the immersive viewer can step
 * through the same list the user is looking at. Kept as a plain list of ids
 * because it travels through the navigation route and therefore has to
 * survive process death.
 */
fun parseSiblingIds(encoded: String?): List<Int> =
    encoded?.split(",")?.mapNotNull { it.trim().toIntOrNull() } ?: emptyList()

fun encodeSiblingIds(ids: List<Int>): String = ids.joinToString(",")

/**
 * The memories directly before and after [currentId] in [siblingIds].
 * Both are null when the current memory is not part of the list or the list
 * has no neighbour on that side.
 */
fun siblingIdsAround(siblingIds: List<Int>, currentId: Int): Pair<Int?, Int?> {
    val index = siblingIds.indexOf(currentId)
    if (index < 0) return null to null
    return siblingIds.getOrNull(index - 1) to siblingIds.getOrNull(index + 1)
}
