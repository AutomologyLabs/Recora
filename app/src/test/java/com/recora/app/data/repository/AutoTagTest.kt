package com.recora.app.data.repository

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class AutoTagTest {
    private val zone = ZoneId.of("UTC")

    @Test
    fun derivesMonthYearWeekdayAndTimeOfDay() {
        // 2026-09-15 09:30 UTC — a Tuesday morning
        val stamp = Instant.parse("2026-09-15T09:30:00Z").toEpochMilli()

        val tags = deriveTimeTags(stamp, zone)

        assertEquals(listOf("september 2026", "tuesday", "morning"), tags)
    }

    @Test
    fun coversAfternoonEveningAndNight() {
        assertEquals(
            listOf("december 2025", "wednesday", "afternoon"),
            deriveTimeTags(Instant.parse("2025-12-03T13:00:00Z").toEpochMilli(), zone)
        )
        assertEquals(
            listOf("december 2025", "wednesday", "evening"),
            deriveTimeTags(Instant.parse("2025-12-03T20:00:00Z").toEpochMilli(), zone)
        )
        assertEquals(
            listOf("december 2025", "wednesday", "night"),
            deriveTimeTags(Instant.parse("2025-12-03T02:00:00Z").toEpochMilli(), zone)
        )
    }

    @Test
    fun mergeKeepsSeedTagsAndDedupes() {
        val merged = mergeTags(listOf("september 2026", "beach"), listOf("beach", "sunset"))

        assertEquals(listOf("september 2026", "beach", "sunset"), merged)
    }

    @Test
    fun mergeHandlesNullSeeds() {
        assertEquals(listOf("sunset"), mergeTags(null, listOf("sunset")))
        assertEquals(emptyList<String>(), mergeTags(null, null))
        assertEquals(emptyList<String>(), mergeTags(listOf(), listOf()))
    }
}
