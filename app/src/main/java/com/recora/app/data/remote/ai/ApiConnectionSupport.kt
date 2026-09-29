package com.recora.app.data.remote.ai

import java.io.IOException
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal fun openAiChatCompletionsUrl(baseUrl: String): HttpUrl {
    val input = baseUrl.trim().removeSuffix("/")
    require(input.isNotBlank()) { "Enter an API base URL." }
    val parsed = input.toHttpUrlOrNull()
        ?: throw IllegalArgumentException("Enter a valid URL, including https://")
    require(parsed.isHttps || parsed.host == "localhost" || parsed.host == "127.0.0.1" || parsed.host == "10.0.2.2") {
        "Use HTTPS for remote API services. HTTP is allowed only for localhost."
    }

    val path = parsed.encodedPath.trimEnd('/')
    val endpointPath = when {
        path.endsWith("/chat/completions") -> path
        path.endsWith("/v1") -> "$path/chat/completions"
        path.isEmpty() || path == "/" -> "/v1/chat/completions"
        else -> "$path/v1/chat/completions"
    }
    return parsed.newBuilder().encodedPath(endpointPath).query(null).fragment(null).build()
}

internal fun apiHttpError(status: Int, body: String?): IOException {
    val detail = body.orEmpty().lowercase()
    val guidance = when {
        status == 401 || status == 403 -> "Provider rejected credentials (HTTP $status). Recheck API key and provider account permissions."
        status == 404 -> "API endpoint or model not found (HTTP 404). Check base URL and exact model ID."
        status == 429 -> "Provider rate limit or quota reached (HTTP 429). Check billing/limits and retry later."
        status == 400 && (detail.contains("model") || detail.contains("deployment")) -> "Provider rejected model (HTTP 400). Check exact model ID and model access."
        status == 400 -> "Provider rejected request (HTTP 400). Check model and endpoint compatibility."
        status in 500..599 -> "AI provider is temporarily unavailable (HTTP $status). Retry later."
        else -> "API connection failed (HTTP $status). Check provider setup."
    }
    return IOException(guidance)
}

internal fun apiConnectionError(error: Throwable): String = when (error) {
    is java.net.UnknownHostException -> "Could not reach API host. Check URL and internet connection."
    is java.net.SocketTimeoutException -> "API connection timed out. Check URL and provider availability."
    is javax.net.ssl.SSLException -> "Secure connection failed. Check API URL and certificate configuration."
    else -> error.message?.takeIf { it.isNotBlank() } ?: "Could not connect. Check URL, model, and API key."
}
