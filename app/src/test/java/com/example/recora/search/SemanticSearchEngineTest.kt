package com.example.recora.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SemanticSearchEngineTest {
    @Test
    fun ranksByCosineSimilarity() {
        val query = floatArrayOf(1f, 0f, 0f)
        val items = listOf(
            EmbeddedContent("aligned", floatArrayOf(0.9f, 0.1f, 0f)),
            EmbeddedContent("orthogonal", floatArrayOf(0f, 1f, 0f)),
            EmbeddedContent("opposite", floatArrayOf(-1f, 0f, 0f))
        )

        val results = SemanticSearchEngine.search(query, items)

        assertEquals(listOf("aligned", "orthogonal", "opposite"), results.map { it.id })
        assertTrue(results.first().similarity > results.last().similarity)
    }

    @Test
    fun emptyQueryReturnsNoResults() {
        val results = SemanticSearchEngine.search(floatArrayOf(), listOf(EmbeddedContent("a", floatArrayOf(1f))))

        assertTrue(results.isEmpty())
    }

    @Test
    fun dimensionMismatchIsSkippedNotCrashed() {
        val query = floatArrayOf(1f, 0f)
        val items = listOf(
            EmbeddedContent("mismatched", floatArrayOf(1f, 0f, 0f)),
            EmbeddedContent("matched", floatArrayOf(1f, 0f))
        )

        val results = SemanticSearchEngine.search(query, items)

        assertEquals(listOf("matched"), results.map { it.id })
    }

    @Test
    fun similarityIsNormalizedToUnitInterval() {
        val query = floatArrayOf(2f, 0f)
        val items = listOf(EmbeddedContent("same", floatArrayOf(5f, 0f)))

        val results = SemanticSearchEngine.search(query, items)

        assertEquals(1.0, results.single().similarity, 1e-6)
    }

    @Test
    fun zeroVectorsAreSkippedNotCrashed() {
        val query = floatArrayOf(0f, 0f)
        val items = listOf(EmbeddedContent("zero-query", floatArrayOf(1f, 1f)))

        val results = SemanticSearchEngine.search(query, items)

        assertTrue(results.isEmpty())
    }
}
