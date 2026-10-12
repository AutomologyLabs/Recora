package com.recora.app.ai.ondevice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OnDeviceFallbackTest {

    @Test
    fun enrich_titleFromUserTextFirstSixWords() {
        val dto = OnDeviceFallback.enrich(
            OnDeviceFallback.EnrichmentInputs(userText = "remember to buy oat milk and call the dentist tomorrow morning")
        )
        assertEquals("remember to buy oat milk and", dto.title)
        assertTrue(dto.summary.isNotBlank())
    }

    @Test
    fun enrich_prefersBookmarkTitleOverOcr() {
        val dto = OnDeviceFallback.enrich(
            OnDeviceFallback.EnrichmentInputs(
                userText = null,
                ocrText = "lorem ipsum screen text",
                bookmarkTitle = "Kotlin docs"
            )
        )
        assertEquals("Kotlin docs", dto.title)
    }

    @Test
    fun enrich_audioMemoryKeepsTranscription() {
        val dto = OnDeviceFallback.enrich(
            OnDeviceFallback.EnrichmentInputs(
                transcription = "[00:00] meeting notes",
                isAudio = true
            )
        )
        assertEquals("meeting notes", dto.title)
        assertEquals("[00:00] meeting notes", dto.audioTranscription)
        assertTrue(dto.tags.contains("audio"))
    }

    @Test
    fun enrich_imageMemoryDescribesLabelsAndOcr() {
        val dto = OnDeviceFallback.enrich(
            OnDeviceFallback.EnrichmentInputs(
                ocrText = "Invoice #42 total due",
                imageLabels = listOf("Document (0.91)", "Paper (0.80)"),
                isImage = true
            )
        )
        assertEquals("Invoice #42 total due", dto.title)
        assertTrue(dto.imageAnalysis!!.contains("Invoice #42"))
        assertTrue(dto.imageAnalysis!!.contains("Document"))
        assertTrue(dto.tags.contains("screenshot"))
        assertTrue(dto.tags.contains("document"))
    }

    @Test
    fun enrich_emptyInputsStillProducesValidDto() {
        val dto = OnDeviceFallback.enrich(OnDeviceFallback.EnrichmentInputs())
        assertEquals("Saved memory", dto.title)
        assertEquals("Captured on-device.", dto.summary)
        assertTrue(dto.tags.isEmpty())
    }

    @Test
    fun deriveTags_photoUsesPhotoTagWhenNoOcr() {
        val tags = OnDeviceFallback.deriveTags(
            OnDeviceFallback.EnrichmentInputs(imageLabels = listOf("Beach (0.9)"), isImage = true)
        )
        assertTrue(tags.contains("photo"))
        assertTrue(tags.contains("beach"))
    }
}
