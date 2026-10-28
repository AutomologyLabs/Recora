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
        assertEquals(2, OnDeviceModelRegistry.sttModels.size)
    }

    @Test
    fun defaultLlmIsPinnedToTheVerifiedQwen3Artifact() {
        val default = OnDeviceModelRegistry.QWEN3_0_6B
        // LiteRT-LM format, pinned against a full verified download; the
        // older MediaPipe-era task files crashed that retired runtime.
        assertEquals(344_671_744L, default.sizeBytes)
        assertEquals("03e7da1eb1108b50dffaa9bb52cc7bcbad2eb0c66ca990267f480c1e545d2856", default.sha256)
    }

    @Test
    fun everyModelDeclaresItsRamRequirement() {
        OnDeviceModelRegistry.all.forEach { model ->
            assertTrue("model ${model.id} needs a RAM requirement", model.minimumRamBytes > 0)
        }
        // The bigger model must ask for more RAM than the smaller one.
        assertTrue(
            OnDeviceModelRegistry.QWEN3_1_7B.minimumRamBytes >
                OnDeviceModelRegistry.QWEN3_0_6B.minimumRamBytes
        )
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
        assertEquals("qwen3-0b6", OnDeviceModelRegistry.byId("qwen3-0b6")?.id)
        assertEquals("qwen3-1b7", OnDeviceModelRegistry.byId("qwen3-1b7")?.id)
        assertEquals("vosk-small-en-us", OnDeviceModelRegistry.byId("vosk-small-en-us")?.id)
        assertEquals(null, OnDeviceModelRegistry.byId("nope"))
    }
}
