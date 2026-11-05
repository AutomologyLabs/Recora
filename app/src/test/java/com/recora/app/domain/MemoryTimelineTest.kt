package com.recora.app.domain

import com.recora.app.data.local.entity.MemoryEntity
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

class MemoryTimelineTest {
    private val zone = ZoneId.of("UTC")
    private val now = Instant.parse("2026-10-03T12:00:00Z").toEpochMilli()

    private fun memory(id: Int, iso: String) = MemoryEntity(
        id = id,
        userText = null,
        imageUri = null,
        audioFilePath = null,
        aiTitle = null,
        aiSummary = null,
        aiTags = null,
        aiImageAnalysis = null,
        aiAudioTranscription = null,
        aiActions = null,
        creationTimestamp = Instant.parse(iso).toEpochMilli(),
        status = "PENDING"
    )

    @Test
    fun dayZoomGroupsIntoTodayYesterdayAndDates() {
        val memories = listOf(
            memory(1, "2026-10-03T09:00:00Z"),
            memory(2, "2026-10-03T08:00:00Z"),
            memory(3, "2026-10-02T23:00:00Z"),
            memory(4, "2026-10-01T10:00:00Z")
        )

        val sections = groupMemoriesByZoom(memories, TimelineZoom.DAYS, zone, now, Locale.ENGLISH)

        assertEquals(listOf("Today", "Yesterday", "Oct 1, 2026"), sections.map { it.title })
        assertEquals(2, sections[0].memories.size)
        assertEquals(1, sections[1].memories.size)
        assertEquals(1, sections[2].memories.size)
    }

    @Test
    fun monthZoomGroupsByMonthName() {
        val memories = listOf(
            memory(1, "2026-10-03T09:00:00Z"),
            memory(2, "2026-10-01T09:00:00Z"),
            memory(3, "2026-09-15T09:00:00Z"),
            memory(4, "2025-12-31T09:00:00Z")
        )

        val sections = groupMemoriesByZoom(memories, TimelineZoom.MONTHS, zone, now, Locale.ENGLISH)

        assertEquals(listOf("October 2026", "September 2026", "December 2025"), sections.map { it.title })
    }

    @Test
    fun yearZoomGroupsByYear() {
        val memories = listOf(
            memory(1, "2026-10-03T09:00:00Z"),
            memory(2, "2025-01-01T09:00:00Z"),
            memory(3, "2024-05-05T09:00:00Z")
        )

        val sections = groupMemoriesByZoom(memories, TimelineZoom.YEARS, zone, now, Locale.ENGLISH)

        assertEquals(listOf("2026", "2025", "2024"), sections.map { it.title })
    }

    @Test
    fun emptyMemoriesProduceNoSections() {
        assertEquals(
            emptyList<MemorySection<MemoryEntity>>(),
            groupMemoriesByZoom(emptyList(), TimelineZoom.DAYS, zone, now, Locale.ENGLISH)
        )
    }

    @Test
    fun sectionKeysAreStablePerZoom() {
        val sections = groupMemoriesByZoom(
            listOf(memory(1, "2026-10-03T09:00:00Z")),
            TimelineZoom.DAYS, zone, now, Locale.ENGLISH
        )
        assertEquals("d:2026-10-03", sections[0].key)
        assertEquals(
            "m:2026-10",
            groupMemoriesByZoom(listOf(memory(1, "2026-10-03T09:00:00Z")), TimelineZoom.MONTHS, zone, now, Locale.ENGLISH)[0].key
        )
        assertEquals(
            "y:2026",
            groupMemoriesByZoom(listOf(memory(1, "2026-10-03T09:00:00Z")), TimelineZoom.YEARS, zone, now, Locale.ENGLISH)[0].key
        )
    }
}
