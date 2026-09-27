package com.recora.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RelatedTagsRankingTest {
    @Test
    fun ranksBySharedTagCount() {
        val items = listOf(
            TrackedTagsItem(1, listOf("work", "design", "budget")),
            TrackedTagsItem(2, listOf("work", "design")),
            TrackedTagsItem(3, listOf("beach", "dog"))
        )

        val ranked = rankRelatedTags(
            tags = listOf("work", "design"),
            candidates = items,
            excludeId = 99
        )

        assertEquals(listOf(1L, 2L), ranked.map { it.itemId })
    }

    @Test
    fun excludesSelf() {
        val items = listOf(
            TrackedTagsItem(1, listOf("work")),
            TrackedTagsItem(2, listOf("work"))
        )

        val ranked = rankRelatedTags(
            tags = listOf("work"),
            candidates = items,
            excludeId = 1
        )

        assertEquals(listOf(2L), ranked.map { it.itemId })
    }

    @Test
    fun emptyTagsReturnNoResults() {
        val items = listOf(TrackedTagsItem(1, listOf("work")))

        val ranked = rankRelatedTags(
            tags = emptyList(),
            candidates = items,
            excludeId = 99
        )

        assertEquals(0, ranked.size)
    }

}
