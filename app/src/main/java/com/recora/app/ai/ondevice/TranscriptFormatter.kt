package com.recora.app.ai.ondevice

/**
 * Formats Vosk word-level timings into the same timestamped transcript
 * shape the cloud providers produce, so downstream rendering and search
 * treat local and cloud transcriptions identically.
 */
object TranscriptFormatter {

    data class TimedWord(
        val start: Double,
        val end: Double,
        val word: String
    )

    private const val MAX_SEGMENT_SECONDS = 30.0
    private const val SEGMENT_GAP_SECONDS = 1.2

    /**
     * Groups words into segments broken on silence gaps or a hard duration
     * cap and renders them as `[mm:ss] text` lines. Falls back to the raw
     * text when the engine gave no word timings.
     */
    fun format(words: List<TimedWord>, fallbackText: String): String {
        if (words.isEmpty()) return fallbackText.trim()

        val segments = ArrayList<List<TimedWord>>()
        var current = ArrayList<TimedWord>()
        var segmentStart = words.first().start

        for (w in words) {
            val previous = current.lastOrNull()
            val gapTooBig = previous != null && (w.start - previous.end) > SEGMENT_GAP_SECONDS
            val tooLong = current.isNotEmpty() && (w.end - segmentStart) > MAX_SEGMENT_SECONDS
            if (current.isNotEmpty() && (gapTooBig || tooLong)) {
                segments.add(current)
                current = ArrayList()
                segmentStart = w.start
            }
            current.add(w)
        }
        if (current.isNotEmpty()) segments.add(current)

        return segments.joinToString("\n\n") { segment ->
            val stamp = formatTimestamp(segment.first().start)
            "$stamp ${segment.joinToString(" ") { it.word }}"
        }.trim()
    }

    fun formatTimestamp(seconds: Double): String {
        val total = seconds.toLong().coerceAtLeast(0)
        val minutes = total / 60
        val secs = total % 60
        return "[%02d:%02d]".format(minutes, secs)
    }
}
