package com.recora.app.ai.ondevice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OnDeviceModelRegistryTest {

    @Test
    fun registry_urlsAreHttps() {
        OnDeviceModelRegistry.all.forEach { model ->
            assertTrue("model ${model.id} must use HTTPS", model.url.startsWith("https://"))
        }
    }

    @Test
    fun registry_hashesAndSizesAreWellFormed() {
        OnDeviceModelRegistry.all.forEach { model ->
            assertEquals(64, model.sha256.length)
            assertTrue(model.sha256.matches(Regex("[0-9a-f]{64}")))
            assertTrue("model ${model.id} size must be positive", model.sizeBytes > 0)
            assertTrue(model.fileName.isNotBlank())
            assertTrue(model.displayName.isNotBlank())
        }
    }

    @Test
    fun registry_coversLlmAndStt() {
        assertTrue(OnDeviceModelRegistry.llmModels.isNotEmpty())
        assertTrue(OnDeviceModelRegistry.sttModels.isNotEmpty())
        assertEquals(2, OnDeviceModelRegistry.llmModels.size)
        assertEquals(1, OnDeviceModelRegistry.sttModels.size)
    }

    @Test
    fun registry_archivesDeclareExtractionInfo() {
        OnDeviceModelRegistry.all.filter { it.isArchive }.forEach { model ->
            assertTrue("archived model ${model.id} needs extractedDirName", !model.extractedDirName.isNullOrBlank())
        }
        OnDeviceModelRegistry.all.filter { !it.isArchive }.forEach { model ->
            assertEquals(null, model.extractedDirName)
        }
    }

    @Test
    fun byId_resolvesKnownModels() {
        assertEquals("qwen25-0b5-q8", OnDeviceModelRegistry.byId("qwen25-0b5-q8")?.id)
        assertEquals("qwen25-1b5-q8", OnDeviceModelRegistry.byId("qwen25-1b5-q8")?.id)
        assertEquals("vosk-small-en-us", OnDeviceModelRegistry.byId("vosk-small-en-us")?.id)
        assertEquals(null, OnDeviceModelRegistry.byId("nope"))
    }

    @Test
    fun llmModels_orderedSmallestFirstForDisplay() {
        val sizes = OnDeviceModelRegistry.llmModels.map { it.sizeBytes }
        assertEquals(sizes.sorted(), sizes)
    }
}
