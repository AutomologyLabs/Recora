package com.recora.app.ai.ondevice

import com.recora.app.data.remote.dto.AiAnalysisDto

/**
 * Deterministic offline enrichment. When the local LLM is unavailable or
 * produces unusable output, the memory still gets a useful, valid analysis
 * assembled from signals that are always computable on-device (OCR, vision
 * labels, Vosk transcript). Guarantees the on-device pipeline never hard-fails.
 */
object OnDeviceFallback {

    data class EnrichmentInputs(
        val userText: String? = null,
        val ocrText: String? = null,
        val transcription: String? = null,
        val imageLabels: List<String> = emptyList(),
        val bookmarkTitle: String? = null,
        val bookmarkDescription: String? = null,
        val isImage: Boolean = false,
        val isAudio: Boolean = false
    )

    fun enrich(inputs: EnrichmentInputs): AiAnalysisDto {
        val title = deriveTitle(inputs)
        val summary = deriveSummary(inputs)
        val tags = deriveTags(inputs)

        val imageAnalysis = if (inputs.isImage) {
            buildString {
                if (inputs.imageLabels.isNotEmpty()) {
                    appendLine("Visual elements: ${inputs.imageLabels.joinToString(", ")}")
                }
                if (!inputs.ocrText.isNullOrBlank()) {
                    appendLine("Detected text:")
                    appendLine(inputs.ocrText.take(600))
                }
            }.trim().ifBlank { "Image captured on-device." }
        } else null

        return AiAnalysisDto(
            title = title,
            summary = summary,
            tags = tags,
            imageAnalysis = imageAnalysis,
            audioTranscription = inputs.transcription?.takeIf { it.isNotBlank() },
            actions = emptyList(),
            suggestedCollections = emptyList()
        )
    }

    fun deriveTitle(inputs: EnrichmentInputs): String {
        val rawBase = firstText(
            inputs.bookmarkTitle,
            inputs.userText,
            inputs.ocrText,
            inputs.transcription
        ) ?: run {
            val kind = when {
                inputs.isAudio -> "Voice note"
                inputs.isImage -> if (inputs.imageLabels.isNotEmpty()) "Photo: ${inputs.imageLabels.first().substringBefore(" (")}" else "Screenshot"
                else -> "Saved memory"
            }
            return kind.take(60)
        }
        // Transcript titles must not start with the "[mm:ss]" stamp.
        val base = rawBase.replace(Regex("""^\[\d{2}:\d{2}\]\s*"""), "")
        return base.trim().split(Regex("\\s+")).take(6).joinToString(" ").take(60).ifBlank { "Saved memory" }
    }

    fun deriveSummary(inputs: EnrichmentInputs): String {
        val parts = ArrayList<String>()
        if (!inputs.userText.isNullOrBlank()) parts.add(inputs.userText.trim())
        if (!inputs.bookmarkDescription.isNullOrBlank()) parts.add(inputs.bookmarkDescription.trim())
        if (!inputs.transcription.isNullOrBlank()) parts.add("Voice transcript: ${inputs.transcription.trim()}")
        if (!inputs.ocrText.isNullOrBlank()) parts.add("Text in image: ${inputs.ocrText.trim()}")
        if (parts.isEmpty() && inputs.imageLabels.isNotEmpty()) {
            parts.add("Photo showing ${inputs.imageLabels.joinToString(", ") { it.substringBefore(" (").lowercase() }}")
        }
        return parts.joinToString(" ").take(500).ifBlank { "Captured on-device." }
    }

    fun deriveTags(inputs: EnrichmentInputs): List<String> {
        val tags = LinkedHashSet<String>()
        if (inputs.isAudio) tags.add("audio")
        if (inputs.isImage) tags.add(if (inputs.ocrText.isNullOrBlank()) "photo" else "screenshot")
        if (!inputs.bookmarkTitle.isNullOrBlank() || !inputs.userText.isNullOrBlank()) tags.add("note")
        inputs.imageLabels.take(4).forEach { label ->
            tags.add(label.substringBefore(" (").lowercase().replace(Regex("\\s+"), "-"))
        }
        return tags.take(6).toList()
    }

    private fun firstText(vararg candidates: String?): String? =
        candidates.firstOrNull { !it.isNullOrBlank() }
}
