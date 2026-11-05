package com.recora.app.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The prepared search data must find exactly what the direct search found:
 * the cache only changes how often the words are computed, not the result.
 */
class PreparedSearchTest {

    private val items = listOf(
        IndexedContent("1", "Coffee recipe", "how to brew coffee at home", "MEMORY"),
        IndexedContent("2", "Cat photo", "a photo of a cat on the sofa", "MEMORY"),
        IndexedContent("3", null, "shopping list: milk, bread, coffee", "MEMORY"),
        IndexedContent("4", "Meeting", "the meeting starts at noon", "MEMORY")
    )

    @Test
    fun thePreparedSearchFindsTheSameMemories() {
        val direct = LexicalSearchEngine.search("coffee", items)
        val prepared = LexicalSearchEngine.searchPrepared(
            "coffee",
            items.map { LexicalSearchEngine.prepare(it) }
        )

        assertEquals(direct.map { it.id to it.score }, prepared.map { it.id to it.score })
        assertEquals(direct.map { it.matchedFields }, prepared.map { it.matchedFields })
    }

    @Test
    fun aPreparedSearchStillMatchesPartsOfWords() {
        val results = LexicalSearchEngine.searchPrepared(
            "coff",
            items.map { LexicalSearchEngine.prepare(it) }
        )

        assertEquals(listOf("1", "3"), results.map { it.id })
    }

    @Test
    fun thePreparedHybridSearchFindsTheSameMemories() {
        val embedded = listOf(
            EmbeddedContent("2", floatArrayOf(1f, 0f)),
            EmbeddedContent("3", floatArrayOf(0f, 1f))
        )
        val queryVector = floatArrayOf(1f, 0f)

        val direct = HybridSearchEngine.search("coffee", queryVector, items, embedded)
        val prepared = HybridSearchEngine.searchPrepared(
            query = "coffee",
            queryVector = queryVector,
            documents = items.map { LexicalSearchEngine.prepare(it) },
            embedded = embedded
        )

        assertEquals(direct.map { it.id to it.score }, prepared.map { it.id to it.score })
        assertEquals(
            direct.map { it.evidence.map { evidence -> evidence.kind to evidence.detail } },
            prepared.map { it.evidence.map { evidence -> evidence.kind to evidence.detail } }
        )
    }

    @Test
    fun aSearchWithoutAMatchFindsNothing() {
        val results = LexicalSearchEngine.searchPrepared(
            "nothing here",
            items.map { LexicalSearchEngine.prepare(it) }
        )

        assertTrue(results.isEmpty())
    }
}
