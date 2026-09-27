package com.recora.app.utils

private const val MAX_SHARED_TEXT_CHARS = 100_000
private const val MAX_URL_CHARS = 2_048

object InputGuard {
    fun sanitizeSharedText(text: String?): String? =
        text?.takeIf { it.isNotBlank() }?.take(MAX_SHARED_TEXT_CHARS)

    fun sanitizeUrl(url: String?): String? =
        url?.takeIf { it.isNotBlank() && it.length <= MAX_URL_CHARS && it.startsWith("http") }
}
