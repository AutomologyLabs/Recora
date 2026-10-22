package com.recora.app.ai.ondevice

import com.google.gson.Gson
import com.recora.app.data.remote.dto.AiAnalysisDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnDeviceJsonParserTest {

    private val gson = Gson()

    @Test
    fun extractJson_stripsMarkdownFences() {
        val raw = "Here is the analysis:\n```json\n{\"title\":\"a\"}\n```\nthanks"
        assertEquals("{\"title\":\"a\"}", OnDeviceJsonParser.extractJson(raw))
    }

    @Test
    fun extractJson_returnsNullWhenNoObject() {
        assertNull(OnDeviceJsonParser.extractJson("no json here at all"))
        assertNull(OnDeviceJsonParser.extractJson(""))
    }

    @Test
    fun extractJson_handlesNestedBraces() {
        val raw = """prefix {"a":{"b":"}"},"c":1} suffix"""
        assertEquals("""{"a":{"b":"}"},"c":1}""", OnDeviceJsonParser.extractJson(raw))
    }

    @Test
    fun repairJson_removesTrailingCommas() {
        assertEquals("""{"a":1,"b":2}""", OnDeviceJsonParser.repairJson("""{"a":1,"b":2,}"""))
        assertEquals("""{"a":[1,2]}""", OnDeviceJsonParser.repairJson("""{"a":[1,2,]}"""))
    }

    @Test
    fun parse_acceptsFencedOutput() {
        val response = """
            ```json
            {
              "title": "Team lunch plan",
              "summary": "Notes about a team lunch on Friday.",
              "tags": ["food", "team"],
              "actions": [{"type": "TODO", "description": "book table"}]
            }
            ```
        """.trimIndent()
        val dto = OnDeviceJsonParser.parse(response, gson)
        assertNotNull(dto)
        assertEquals("Team lunch plan", dto!!.title)
        assertEquals(listOf("food", "team"), dto.tags)
        assertEquals(1, dto.actions?.size)
        assertEquals("TODO", dto.actions?.first()?.type)
    }

    @Test
    fun parse_repairsTrailingComma() {
        val response = """{"title":"t","summary":"s","tags":["x"],"actions":[],}"""
        val dto = OnDeviceJsonParser.parse(response, gson)
        assertNotNull(dto)
    }

    @Test
    fun parse_rejectsGarbage() {
        assertNull(OnDeviceJsonParser.parse("the model rambled and never emitted json", gson))
    }

    @Test
    fun parse_rejectsMissingRequiredFields() {
        // title/summary are required by the DTO contract
        assertNull(OnDeviceJsonParser.parse("""{"tags":["a"]}""", gson))
        assertNull(OnDeviceJsonParser.parse("""{"title":"","summary":""}""", gson))
    }

    @Test
    fun sanitize_capsTagCountAndLength() {
        val dto = AiAnalysisDto(
            title = "T",
            summary = "S",
            tags = listOf("one", "one", "two", "three", "four", "five", "six", "seven"),
            imageAnalysis = null,
            audioTranscription = null,
            actions = null,
            suggestedCollections = null
        )
        val sanitized = OnDeviceJsonParser.sanitize(dto)
        assertEquals(6, sanitized.tags.size)
        assertEquals(sanitized.tags.size, sanitized.tags.toSet().size)
    }

    @Test
    fun sanitize_validatesActions() {
        val dto = AiAnalysisDto(
            title = "T",
            summary = "S",
            tags = emptyList(),
            imageAnalysis = null,
            audioTranscription = null,
            actions = listOf(
                com.recora.app.data.remote.dto.ActionDto("EVENT", "dinner friday", "2026-10-16", "19:30"),
                com.recora.app.data.remote.dto.ActionDto("INVALID_TYPE", "should be dropped", null, null),
                com.recora.app.data.remote.dto.ActionDto("TODO", "bad date kept out", "tomorrow", "25:99")
            ),
            suggestedCollections = null
        )
        val sanitized = OnDeviceJsonParser.sanitize(dto)
        // EVENT survives intact; INVALID_TYPE is dropped; TODO survives with
        // malformed date/time removed rather than dropped entirely.
        assertEquals(2, sanitized.actions!!.size)
        val event = sanitized.actions!!.first { it.type == "EVENT" }
        assertEquals("2026-10-16", event.date)
        assertEquals("19:30", event.time)
        val todo = sanitized.actions!!.first { it.type == "TODO" }
        assertEquals(null, todo.date)
        assertEquals(null, todo.time)
        val dropped = OnDeviceJsonParser.sanitize(dto.copy()).actions!!
        assertTrue(dropped.none { it.type == "INVALID_TYPE" })
        assertFalse(dropped.any { it.date == "tomorrow" })
    }

    @Test
    fun sanitize_clampsLongStrings() {
        val long = "x".repeat(5000)
        val sanitized = OnDeviceJsonParser.sanitize(
            AiAnalysisDto(long, long, emptyList(), long, long, null, null)
        )
        assertTrue(sanitized.title.length <= 80)
        assertTrue(sanitized.summary.length <= 500)
        assertTrue(sanitized.imageAnalysis!!.length <= 4000)
    }

    @Test
    fun sanitize_dropsJunkSchemaEchoTags() {
        val dto = AiAnalysisDto(
            title = "T",
            summary = "S",
            tags = listOf("1-2 sentence", "Tags", "Summary", "image", "grocery", "car insurance", "x"),
            imageAnalysis = null,
            audioTranscription = null,
            actions = null,
            suggestedCollections = null
        )
        val sanitized = OnDeviceJsonParser.sanitize(dto)
        assertTrue(sanitized.tags.containsAll(listOf("grocery", "car insurance")))
        assertTrue(sanitized.tags.none { it in listOf("1-2 sentence", "tags", "summary", "image", "x") })
    }

    @Test
    fun stripScriptMixing_removesForeignScriptArtifacts() {
        // A small model once spliced Chinese letters into an English tag.
        val mixed = "day" + '\u7B14' + '\u8BB0'
        val out = OnDeviceJsonParser.stripScriptMixing("weekend " + mixed + " plan")
        assertTrue("foreign letters dropped", out.none { it.code > 0x7F })
        assertTrue(out.contains("weekend"))
        // Mostly non-latin text is left untouched.
        val hindi = "\u092F\u093E\u0926"
        assertEquals(hindi, OnDeviceJsonParser.stripScriptMixing(hindi))
    }

    @Test
    fun groundedTags_keepsSourceWords_dropsInventions() {
        val source = "Grocery list: oat milk, eggs and brown rice. Call the dentist Monday 10am."
        val kept = OnDeviceJsonParser.groundedTags(
            listOf("grocery", "oat milk", "dentist", "monday", "grocerry", "invented thing"),
            source
        )
        assertTrue(kept.containsAll(listOf("grocery", "oat milk", "dentist", "monday")))
        assertTrue("misspelling dropped", !kept.contains("grocerry"))
        assertTrue("hallucination dropped", !kept.contains("invented thing"))
    }

    @Test
    fun groundedTags_toleratesPlurals() {
        val kept = OnDeviceJsonParser.groundedTags(
            listOf("meetings", "invoices", "meetingsz"),
            "Team meeting notes and one invoice for March"
        )
        assertTrue(kept.contains("meetings"))
        assertTrue(kept.contains("invoices"))
        assertTrue("far-fetched endings still drop", !kept.contains("meetingsz"))
    }

    @Test
    fun groundedTags_noSourcesKeepsEverything() {
        val tags = listOf("alpha", "beta")
        assertEquals(tags, OnDeviceJsonParser.groundedTags(tags, null, ""))
    }
}
