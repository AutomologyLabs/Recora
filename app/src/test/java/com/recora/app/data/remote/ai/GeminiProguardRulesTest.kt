package com.recora.app.data.remote.ai

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * google-genai ships no consumer ProGuard rules and serializes its request
 * objects (including raw java.lang.reflect.Method tool handles) through
 * Jackson. Without keep rules, R8 class-merging breaks Jackson's reflective
 * serializer constructors and every chat request fails in minified builds.
 * This test pins the keep rules so the fix cannot silently regress.
 */
class GeminiProguardRulesTest {

    @Test
    fun proguardConfigKeepsGenaiAndJackson() {
        val rules = findRulesFile().readText()

        assertTrue(
            "proguard-rules.pro must keep com.google.genai.** (chat breaks in release otherwise)",
            Regex("-keep class com\\.google\\.genai\\.\\*\\* \\{ \\*; \\}").containsMatchIn(rules)
        )
        assertTrue(
            "proguard-rules.pro must keep com.fasterxml.jackson.** (chat breaks in release otherwise)",
            Regex("-keep class com\\.fasterxml\\.jackson\\.\\*\\* \\{ \\*; \\}").containsMatchIn(rules)
        )
    }

    private fun findRulesFile(): File {
        var dir = File(System.getProperty("user.dir"))
        repeat(4) {
            val candidate = File(dir, "app/proguard-rules.pro")
            if (candidate.exists()) return candidate
            val local = File(dir, "proguard-rules.pro")
            if (local.exists()) return local
            dir = dir.parentFile ?: return@repeat
        }
        throw IllegalStateException("proguard-rules.pro not found from ${System.getProperty("user.dir")}")
    }
}
