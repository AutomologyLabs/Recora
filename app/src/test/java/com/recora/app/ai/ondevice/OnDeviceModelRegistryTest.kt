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
    fun bundledLlmIsTheSameArtifactAsTheVerifiedDownloadTier() {
        val bundled = OnDeviceModelRegistry.QWEN2_5_0_5B
        assertTrue("the default LLM must ship inside the APK", bundled.bundled)
        assertEquals(546_660_344L, bundled.sizeBytes)
        // Pinned against a full verified download; MediaPipe requires the
        // SentencePiece tokenizer that older .litertlm builds lack.
        assertEquals("e608953f169aeb1bd7b9155fec2559825e08453fc209b84eda3a781ed0452fd2", bundled.sha256)
    }

    @Test
    fun registry_bundledModelsDeclareAssetPaths() {
        val bundled = OnDeviceModelRegistry.all.filter { it.bundled }
        assertTrue("at least one bundled LLM must exist", bundled.any { it.kind == OnDeviceModelRegistry.Kind.LLM })
        assertTrue("bundled STT must exist for out-of-box transcription", bundled.any { it.kind == OnDeviceModelRegistry.Kind.STT })
        bundled.forEach { model ->
            assertTrue("bundled model ${model.id} needs assetPath", !model.assetPath.isNullOrBlank())
            assertTrue(model.assetPath!!.startsWith("models/"))
        }
        // The rest must not claim to be bundled
        OnDeviceModelRegistry.all.filter { !it.bundled }.forEach {
            assertEquals(null, it.assetPath)
        }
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
}
