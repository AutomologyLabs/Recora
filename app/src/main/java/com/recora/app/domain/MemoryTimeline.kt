package com.recora.app.domain

import com.recora.app.domain.MemorySummary
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class TimelineZoom { DAYS, MONTHS, YEARS }

/** Next zoom level when the user pinches out (timeline zooms out). */
fun TimelineZoom.zoomedOut(): TimelineZoom = when (this) {
    TimelineZoom.DAYS -> TimelineZoom.MONTHS
    TimelineZoom.MONTHS -> TimelineZoom.YEARS
    TimelineZoom.YEARS -> TimelineZoom.YEARS
}

/** Next zoom level when the user pinches in (timeline zooms in). */
fun TimelineZoom.zoomedIn(): TimelineZoom = when (this) {
    TimelineZoom.DAYS -> TimelineZoom.DAYS
    TimelineZoom.MONTHS -> TimelineZoom.DAYS
    TimelineZoom.YEARS -> TimelineZoom.MONTHS
}

// Section titles produced for the DAYS zoom. The UI maps these markers to
// localized strings; other titles are formatted dates.
const val SECTION_TITLE_TODAY = "Today"
const val SECTION_TITLE_YESTERDAY = "Yesterday"

data class MemorySection<T : MemorySummary>(
    val key: String,
    val title: String,
    val memories: List<T>
)

/**
 * Groups memories into timeline sections for the gallery, zoom-style:
 * day headers (Today / Yesterday / date), month headers, or year headers.
 * Input order is preserved within and across sections.
 */
fun <T : MemorySummary> groupMemoriesByZoom(
    memories: List<T>,
    zoom: TimelineZoom,
    zone: ZoneId,
    nowMillis: Long,
    locale: Locale
): List<MemorySection<T>> {
    if (memories.isEmpty()) return emptyList()

    val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
    val sections = mutableListOf<MemorySection<T>>()
    var currentKey: String? = null
    val current = mutableListOf<T>()

    fun flush() {
        val key = currentKey ?: return
        val title = when (zoom) {
            TimelineZoom.DAYS -> {
                val period = LocalDate.parse(key.removePrefix("d:"))
                when {
                    period == today -> SECTION_TITLE_TODAY
                    period == today.minusDays(1) -> SECTION_TITLE_YESTERDAY
                    else -> period.format(DateTimeFormatter.ofPattern("MMM d, yyyy", locale))
                }
            }
            TimelineZoom.MONTHS ->
                key.removePrefix("m:").let { month ->
                    // key is yyyy-MM
                    val parts = month.split("-")
                    java.time.YearMonth.of(parts[0].toInt(), parts[1].toInt())
                        .format(DateTimeFormatter.ofPattern("MMMM yyyy", locale))
                }
            TimelineZoom.YEARS -> key.removePrefix("y:")
        }
        sections.add(MemorySection(key, title, current.toList()))
        current.clear()
    }

    for (memory in memories) {
        val localDate = Instant.ofEpochMilli(memory.creationTimestamp).atZone(zone).toLocalDate()
        val key = when (zoom) {
            TimelineZoom.DAYS -> "d:$localDate"
            TimelineZoom.MONTHS -> "m:${localDate.year}-${localDate.monthValue.toString().padStart(2, '0')}"
            TimelineZoom.YEARS -> "y:${localDate.year}"
        }
        if (key != currentKey) {
            flush()
            currentKey = key
        }
        current.add(memory)
    }
    flush()
    return sections
}
