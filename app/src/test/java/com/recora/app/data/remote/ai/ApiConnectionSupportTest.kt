package com.recora.app.data.remote.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ApiConnectionSupportTest {
    @Test fun normalizesHostAndVersionedBaseUrls() {
        assertEquals("https://api.example.com/v1/chat/completions", openAiChatCompletionsUrl("https://api.example.com").toString())
        assertEquals("https://api.example.com/v1/chat/completions", openAiChatCompletionsUrl("https://api.example.com/v1/").toString())
        assertEquals("https://api.example.com/v1/chat/completions", openAiChatCompletionsUrl("https://api.example.com/v1/chat/completions").toString())
        assertEquals("https://gateway.example/api/v1/chat/completions", openAiChatCompletionsUrl("https://gateway.example/api").toString())
    }

    @Test fun allowsUnauthenticatedLocalEndpointsButRejectsRemoteHttp() {
        assertFalse(openAiChatCompletionsUrl("http://localhost:11434").isHttps)
        assertThrows(IllegalArgumentException::class.java) { openAiChatCompletionsUrl("http://api.example.com") }
    }

    @Test fun classifiesCredentialModelQuotaAndServerErrorsSeparately() {
        assertTrue(apiHttpError(401, null).message!!.contains("credentials"))
        assertTrue(apiHttpError(404, null).message!!.contains("model ID"))
        assertTrue(apiHttpError(429, null).message!!.contains("quota"))
        assertTrue(apiHttpError(503, null).message!!.contains("temporarily unavailable"))
        assertFalse(apiHttpError(401, null).message!!.contains("wrong key"))
    }
}
