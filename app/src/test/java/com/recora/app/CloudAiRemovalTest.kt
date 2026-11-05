package com.recora.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Recora is local-only: no cloud AI may come back.
 *
 * The guard scans the shipped sources and the version catalog for the
 * providers that were removed (Gemini/Google GenAI, Groq, Grok) and for the
 * API-key plumbing that belonged to them.
 */
class CloudAiRemovalTest {

    private val forbidden = listOf(
        "gemini",
        "genai",
        "groq",
        "grok",
        "openai",
        "com.groq",
        "api_key_secure",
        "groq_api_key",
        "custom_api_key",
        "allowCloudProcessing"
    )

    @Test
    fun shippedSourcesContainNoCloudAiIntegration() {
        val mainSources = File("src/main")
        assertTrue("app sources not found at ${mainSources.absolutePath}", mainSources.isDirectory)

        val offenders = mutableListOf<String>()
        mainSources.walkTopDown()
            .filter { it.isFile && it.extension in setOf("kt", "xml", "pro", "txt") }
            .forEach { file ->
                val text = file.readText().lowercase()
                forbidden.forEach { token ->
                    if (token in text) offenders += "${file.path}: $token"
                }
            }

        assertTrue("Cloud AI leftovers found:\n${offenders.joinToString("\n")}", offenders.isEmpty())
    }

    @Test
    fun versionCatalogHasNoCloudAiDependencies() {
        val catalog = File("../gradle/libs.versions.toml")
        assertTrue("version catalog not found at ${catalog.absolutePath}", catalog.isFile)

        val text = catalog.readText().lowercase()
        listOf("google-genai", "groq", "genai", "openai").forEach { token ->
            assertTrue("Version catalog still declares '$token'", !text.contains(token))
        }
    }

    @Test
    fun settingsRepositoryKeepsNoCloudApiKeyStorage() {
        val repository = Class.forName("com.recora.app.data.repository.SettingsRepository")
        val members = repository.declaredMethods.map { it.name } + repository.declaredFields.map { it.name }
        listOf("saveApiKey", "clearApiKey", "saveGroqApiKey", "clearGroqApiKey", "saveCustomApiKey", "clearCustomApiKey")
            .forEach { name ->
                assertTrue("SettingsRepository still exposes '$name'", name !in members)
            }
    }
}
