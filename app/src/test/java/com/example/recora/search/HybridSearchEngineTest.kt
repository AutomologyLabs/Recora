package com.example.recora.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HybridSearchEngineTest {
    private val items = listOf(
        IndexedContent("laptop", title = "Laptop comparison", body = "RTX 4060 price", kind = "SCREENSHOT"),
        IndexedContent("dog", title = "Dog at beach", body = "golden retriever", kind = "PHOTO"),
        IndexedContent("insurance", title = "Insurance policy", body = "renewal premium", kind = "DOCUMENT")
    )

    @Test
    fun emptyQueryReturnsNoResults() {
        val results = HybridSearchEngine.search("", floatArrayOf(1f, 0f), items, emptyList())

        assertTrue(results.isEmpty())
    }

    @Test
    fun fallsBackToLexicalWhenNoSemanticCandidates() {
        val results = HybridSearchEngine.search("laptop price", null, items, emptyList())

        assertEquals(listOf("laptop"), results.map { it.id })
        assertTrue(results.single().evidence.any { it.kind == "title" || it.kind == "text" })
        assertTrue(results.single().evidence.none { it.kind == "semantic" })
    }

    @Test
    fun fallsBackToSemanticWhenNoLexicalCandidates() {
        val queryVector = floatArrayOf(1f, 0f, 0f)
        val embedded = listOf(
            EmbeddedContent("insurance", floatArrayOf(0.95f, 0.05f, 0f)),
            EmbeddedContent("dog", floatArrayOf(0f, 1f, 0f))
        )

        val results = HybridSearchEngine.search("completely different wording", queryVector, items, embedded)

        assertEquals(listOf("insurance", "dog"), results.map { it.id })
        assertTrue(results.first().evidence.any { it.kind == "semantic" })
    }

    @Test
    fun mergesLexicalAndSemanticScores() {
        val queryVector = floatArrayOf(1f, 0f, 0f)
        val embedded = listOf(
            EmbeddedContent("laptop", floatArrayOf(0.9f, 0.1f, 0f)),
            EmbeddedContent("dog", floatArrayOf(0.8f, 0.2f, 0f))
        )

        val results = HybridSearchEngine.search("laptop", queryVector, items, embedded)

        assertEquals("laptop", results.first().id)
        assertTrue(results.first().evidence.any { it.kind == "semantic" })
        assertTrue(results.first().evidence.any { it.kind == "title" })
        val laptop = results.single { it.id == "laptop" }
        val dog = results.single { it.id == "dog" }
        assertTrue(laptop.score > dog.score)
    }

    @Test
    fun heavierSemanticWeightCanReorderWhenLexicalIsWeak() {
        val queryVector = floatArrayOf(1f, 0f, 0f)
        val embedded = listOf(
            EmbeddedContent("dog", floatArrayOf(0.99f, 0.01f, 0f)),
            EmbeddedContent("laptop", floatArrayOf(0.4f, 0.6f, 0f))
        )

        val lexicalFirst = HybridSearchEngine.search(
            "laptop price", queryVector, items, embedded,
            lexicalWeight = 0.9, semanticWeight = 0.1
        )
        val semanticFirst = HybridSearchEngine.search(
            "laptop price", queryVector, items, embedded,
            lexicalWeight = 0.1, semanticWeight = 0.9
        )

        assertEquals("laptop", lexicalFirst.first().id)
        assertEquals("dog", semanticFirst.first().id)
    }

    @Test
    fun evidenceCarriesMatchedDetail() {
        val results = HybridSearchEngine.search("RTX 4060", null, items, emptyList())

        val evidence = results.first().evidence
        assertTrue(evidence.any { it.detail != null })
    }
}
