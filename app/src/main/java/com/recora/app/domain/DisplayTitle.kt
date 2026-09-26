package com.recora.app.domain

private const val PLACEHOLDER_AI_TITLE = "New Screenshot"

fun displayTitle(
    userTitle: String?,
    aiTitle: String?,
    sourceName: String?,
    fallback: String = "Untitled"
): String {
    val user = userTitle?.takeIf { it.isNotBlank() }
    if (user != null) return user

    val ai = aiTitle?.takeIf { it.isNotBlank() && it != PLACEHOLDER_AI_TITLE }
    if (ai != null) return ai

    val source = sourceName?.takeIf { it.isNotBlank() }
    if (source != null) return source

    return fallback
}
