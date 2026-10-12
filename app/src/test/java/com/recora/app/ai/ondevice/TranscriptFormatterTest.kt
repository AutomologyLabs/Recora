package com.recora.app.ai.ondevice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscriptFormatterTest {

    private fun words(vararg pairs: Triple<Double, Double, String>) =
        pairs.map { TranscriptFormatter.TimedWord(it.first, it.second, it.third) }

    @Test
    fun format_timestampsFirstSegmentFromZero() {
        val result = TranscriptFormatter.format(
            words(Triple(0.0, 0.4, "hello"), Triple(0.5, 0.9, "world")),
            fallbackText = "hello world"
        )
        assertEquals("[00:00] hello world", result)
    }

    @Test
    fun format_splitsOnSilenceGap() {
        val result = TranscriptFormatter.format(
            words(
                Triple(0.0, 0.4, "first"),
                Triple(0.5, 0.8, "part"),
                Triple(9.0, 9.5, "second"),
                Triple(9.6, 10.0, "part")
            ),
            fallbackText = ""
        )
        assertEquals("[00:00] first part\n\n[00:09] second part", result)
    }

    @Test
    fun format_capsSegmentDuration() {
        // 40 words spanning 60+ seconds -> forced break at the 30s cap
        val many = (0 until 40).map {
            TranscriptFormatter.TimedWord(it * 1.6, it * 1.6 + 0.5, "w$it")
        }
        val result = TranscriptFormatter.format(many, "")
        assertTrue(result.contains("\n\n"))
        val lines = result.split("\n\n")
        assertTrue(lines.first().startsWith("[00:00]"))
        assertTrue(lines[1].startsWith("[00:1") || lines[1].startsWith("[00:2") || lines[1].startsWith("[00:3"))
    }

    @Test
    fun format_fallsBackToRawTextWithoutTimings() {
        assertEquals("plain text only", TranscriptFormatter.format(emptyList(), "plain text only"))
    }

    @Test
    fun formatTimestamp_padsMinutesAndSeconds() {
        assertEquals("[00:00]", TranscriptFormatter.formatTimestamp(0.0))
        assertEquals("[00:59]", TranscriptFormatter.formatTimestamp(59.9))
        assertEquals("[01:05]", TranscriptFormatter.formatTimestamp(65.0))
        assertEquals("[12:34]", TranscriptFormatter.formatTimestamp(754.0))
    }
}
