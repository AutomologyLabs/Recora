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
