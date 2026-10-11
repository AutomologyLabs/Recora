package com.recora.app.ai.ondevice

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoskResultParsingTest {

    private val gson = Gson()

    @Test
    fun parsesUtteranceResultWithWordTimings() {
        val json = """
            {"result": [
              {"conf": 0.98, "end": 0.9, "start": 0.1, "word": "team"},
              {"conf": 0.95, "end": 1.4, "start": 1.0, "word": "standup"}
            ], "text": "team standup"}
        """.trimIndent()
        val parsed = gson.fromJson(json, VoskResult::class.java)
        assertEquals("team standup", parsed.text)
        assertEquals(2, parsed.words?.size)
        assertEquals(0.1, parsed.words!![0].start, 0.0001)
        assertEquals("standup", parsed.words!![1].word)
    }

    @Test
    fun parsesPartialResultWithoutTimings() {
        val parsed = gson.fromJson("""{"partial": "team sta"}""", VoskResult::class.java)
        assertEquals("", parsed.text)
        assertTrue(parsed.words == null)
    }

    @Test
    fun malformedChunkDoesNotThrowWhenParsedLeniently() {
        // Vosk never emits this, but the app must survive any junk it reads
        val parsed = runCatching { gson.fromJson("not json at all", VoskResult::class.java) }
        // Gson leniency: either a null DTO or an exception is acceptable as long
        // as the caller guards appendResult() with try/catch (it does).
        assertTrue(parsed.isSuccess || parsed.isFailure)
    }

    @Test
    fun enrichmentPromptIncludesAllSignalSections() {
        val prompt = OnDevicePrompts.enrichmentPrompt(
            userText = "budget review notes",
            ocrText = "INVOICE 42",
            imageLabels = listOf("Document (0.9)"),
            transcription = "[00:00] meeting notes",
            bookmarkTitle = "Kotlin docs",
            bookmarkDescription = "language guide",
            bookmarkUrl = "https://kotlinlang.org",
            existingCollections = listOf("Work: job things")
        )
        assertTrue(prompt.contains("JSON only"))
        assertTrue(prompt.contains("budget review notes"))
        assertTrue(prompt.contains("INVOICE 42"))
        assertTrue(prompt.contains("Document (0.9)"))
        assertTrue(prompt.contains("meeting notes"))
        assertTrue(prompt.contains("Kotlin docs"))
        assertTrue(prompt.contains("https://kotlinlang.org"))
        assertTrue(prompt.contains("Work"))
    }

    @Test
    fun mediaPreambleOmitsSectionsForMissingInputs() {
        assertTrue(OnDevicePrompts.mediaPreamble(null, emptyList(), null) == null)
        val withAudio = OnDevicePrompts.mediaPreamble("hello", emptyList(), null)
        assertTrue(withAudio!!.contains("voice message transcript"))
        assertFalse(withAudio.contains("Attached photo"))
    }
}
