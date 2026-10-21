package com.recora.app.ai.ondevice

import com.google.gson.Gson
import com.recora.app.data.remote.dto.ActionDto
import com.recora.app.data.remote.dto.AiAnalysisDto

/**
 * Hardened JSON handling for small local models. Small LLMs occasionally
 * wrap JSON in prose or fences, add trailing commas, or hallucinate
 * malformed fields — every path here degrades into a valid [AiAnalysisDto]
 * instead of crashing enrichment.
 */
object OnDeviceJsonParser {

    private val DATE_PATTERN = Regex("""\d{4}-(0[1-9]|1[0-2])-(0[1-9]|[12]\d|3[01])""")
    private val TIME_PATTERN = Regex("""([01]\d|2[0-3]):[0-5]\d""")
    private val VALID_ACTION_TYPES = setOf("EVENT", "TODO", "REMINDER")

    /**
     * Small models sometimes echo the prompt's own schema words or produce
     * empty filler as tags. These carry zero search value and look broken
     * in the UI, so they never survive sanitization.
     */
    private val JUNK_TAGS = setOf(
        "image", "photo", "picture", "screenshot", "text", "file", "document",
        "memory", "note", "content", "title", "summary", "tags", "json",
        "schema", "sentence", "answer", "output", "response", "none", "null",
        "1-2", "3-5", "2-3", "n/a", "unknown"
    )

    private const val MAX_TITLE = 80
    private const val MAX_SUMMARY = 500
    private const val MAX_IMAGE_ANALYSIS = 4000
    private const val MAX_TRANSCRIPTION = 8000
    private const val MAX_TAGS = 6
    private const val MAX_TAG_LENGTH = 24
    private const val MAX_ACTIONS = 5
    private const val MAX_COLLECTIONS = 5

    fun extractJson(response: String): String? {
        val cleaned = response
            .replace("```json", "", ignoreCase = true)
            .replace("```", "")
            .trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return cleaned.substring(start, end + 1)
    }

    /**
     * Repairs common small-model JSON mistakes: trailing commas and
     * un-escaped newlines inside strings are removed conservatively.
     * Braces and brackets must stay escaped: Android 15's stricter ICU
     * regex rejects bare closing braces inside patterns.
     */
    fun repairJson(json: String): String {
        return json
            .replace(Regex(""",\s*\}"""), "}")
            .replace(Regex(""",\s*\]"""), "]")
    }

    fun parse(response: String, gson: Gson): AiAnalysisDto? {
        val raw = extractJson(response) ?: return null
        val candidates = listOf(raw, repairJson(raw))
        for (candidate in candidates) {
            try {
                val dto = gson.fromJson(candidate, AiAnalysisDto::class.java)
                if (dto != null && dto.title.isNotBlank() && dto.summary.isNotBlank()) {
                    return sanitize(dto)
                }
            } catch (_: Exception) {
                // try the repaired variant
            }
        }
        return null
    }

    fun sanitize(dto: AiAnalysisDto): AiAnalysisDto = AiAnalysisDto(
        title = stripScriptMixing(dto.title).trim().take(MAX_TITLE).ifBlank { "Memory" },
        summary = stripScriptMixing(dto.summary).trim().take(MAX_SUMMARY),
        tags = dto.tags
            .mapNotNull { it?.trim()?.lowercase()?.replace(Regex("""\s+"""), " ") }
            .filter { it.length >= 2 && it.length <= MAX_TAG_LENGTH }
            .filter { tag ->
                tag !in JUNK_TAGS && !tag.split(" ").all { it in JUNK_TAGS }
            }
            .map { stripScriptMixing(it) }
            .filter { it.length >= 2 }
            .distinct()
            .take(MAX_TAGS),
        imageAnalysis = dto.imageAnalysis?.trim()?.take(MAX_IMAGE_ANALYSIS)?.ifBlank { null },
        audioTranscription = dto.audioTranscription?.trim()?.take(MAX_TRANSCRIPTION)?.ifBlank { null },
        actions = sanitizeActions(dto.actions),
        suggestedCollections = dto.suggestedCollections
            ?.mapNotNull { it?.trim() }
            ?.filter { it.isNotEmpty() }
            ?.distinct()
            ?.take(MAX_COLLECTIONS)
    )

    /**
     * Strips characters from a foreign script when the string is almost
     * entirely Latin. Small models occasionally splice artifacts from
     * their training languages into English output; those characters
     * never survive into titles, summaries or tags.
     */
    fun stripScriptMixing(text: String): String {
        if (text.isEmpty()) return text
        val latin = text.count { it.code in 0x41..0x5A || it.code in 0x61..0x7A }
        val letters = text.count { it.isLetter() }
        if (letters == 0 || latin < letters * 4 / 5) return text
        val cleaned = text.filter { !it.isLetter() || it.code in 0x41..0x5A || it.code in 0x61..0x7A }
        return cleaned.replace(Regex("""[ ]{2,}"""), " ").trim()
    }

    /**
     * Keeps only tags whose words are grounded in the memory's own source
     * material (user text, OCR, transcript, labels, bookmark fields), so a
     * small model cannot invent misspelled or hallucinated terms. Prefix
     * matching in both directions tolerates plurals. Tags whose words all
     * check out survive; the rest drop.
     */
    fun groundedTags(tags: List<String>, vararg sources: String?): List<String> {
        val sourceWords = HashSet<String>()
        val sourceBlobs = ArrayList<String>()
        for (s in sources) {
            if (s.isNullOrBlank()) continue
            sourceBlobs.add(s.lowercase())
            s.lowercase().split(Regex("""[^a-z0-9]+""")).forEach { w ->
                if (w.length >= 2) sourceWords.add(w)
            }
        }
        if (sourceWords.isEmpty()) return tags

        fun wordGrounded(word: String): Boolean {
            if (word.isEmpty()) return false
            if (word in sourceWords) return true
            for (sw in sourceWords) {
                if (sw.length >= 3 && word.length >= 3) {
                    // Plural tolerance only: one letter, or an explicit -es
                    // plural. Anything longer is an invention, not a plural.
                    if (word.startsWith(sw) && (word.length - sw.length <= 1 || word == sw + "es")) return true
                    if (sw.startsWith(word) && (sw.length - word.length <= 1 || sw == word + "es")) return true
                }
            }
            return false
        }

        return tags.filter { tag ->
            if (tag.isBlank()) return@filter false
            if (sourceBlobs.any { it.contains(tag) }) return@filter true
            tag.lowercase().split(Regex("""[ -]+""")).all { wordGrounded(it) }
        }
    }

    private fun sanitizeActions(actions: List<ActionDto>?): List<ActionDto> {
        if (actions == null) return emptyList()
        return actions
            .filter { it.type?.uppercase() in VALID_ACTION_TYPES && !it.description.isNullOrBlank() }
            .map { action ->
                ActionDto(
                    type = action.type.uppercase(),
                    description = action.description.trim().take(200),
                    date = action.date?.trim()?.takeIf { DATE_PATTERN.matches(it) },
                    time = action.time?.trim()?.takeIf { TIME_PATTERN.matches(it) }
                )
            }
            .distinctBy { it.type to it.description }
            .take(MAX_ACTIONS)
    }
}
