package com.recora.app.search

import com.google.gson.Gson
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchIndexCacheTest {
    private val cache = SearchIndexCache(Gson())

    private fun source(
        id: Int,
        title: String,
        body: String,
        embedding: String? = null
    ) = SearchSource(id = id.toString(), title = title, body = body, kind = "MEMORY", embedding = embedding)

    @Test
    fun unchangedSourcesKeepTheirPreparedData() {
        val sources = listOf(source(1, "Cat", "a cat photo"), source(2, "Dog", "a dog photo"))

        val first = cache.update(sources)
        val second = cache.update(sources)

        assertEquals(first.version, second.version)
        assertSame(first.documents[0], second.documents[0])
        assertSame(first.documents[1], second.documents[1])
    }

    @Test
    fun onlyTheChangedMemoryIsPreparedAgain() {
        val first = cache.update(
            listOf(source(1, "Cat", "a cat photo"), source(2, "Dog", "a dog photo"))
        )
        val second = cache.update(
            listOf(source(1, "Cat", "a cat photo"), source(2, "Dog", "a puppy photo"))
        )

        assertTrue(second.version > first.version)
        // The untouched memory keeps its prepared words.
        assertSame(first.documents[0], second.documents[0])
        assertNotSame(first.documents[1], second.documents[1])
    }

    @Test
    fun aDeletedMemoryLeavesTheIndex() {
        val first = cache.update(
            listOf(source(1, "Cat", "a cat photo"), source(2, "Dog", "a dog photo"))
        )
        val second = cache.update(listOf(source(1, "Cat", "a cat photo")))

        assertEquals(listOf("1"), second.documents.map { it.id })
        assertTrue(second.version > first.version)
    }

    @Test
    fun theEmbeddingIsDecodedOnlyOnce() {
        val json = Gson().toJson(floatArrayOf(0.1f, 0.2f, 0.3f))
        cache.update(listOf(source(1, "Cat", "a cat photo", json)))

        val first = cache.embedding("1", json)
        val second = cache.embedding("1", json)

        assertSame(first, second)
        assertArrayEquals(floatArrayOf(0.1f, 0.2f, 0.3f), first!!, 0.0001f)
    }

    @Test
    fun aNewEmbeddingIsDecodedAgain() {
        val json = Gson().toJson(floatArrayOf(0.1f, 0.2f, 0.3f))
        val other = Gson().toJson(floatArrayOf(0.9f, 0.8f, 0.7f))
        cache.update(listOf(source(1, "Cat", "a cat photo", json)))

        val first = cache.embedding("1", json)
        val second = cache.embedding("1", other)

        assertNotSame(first, second)
        assertArrayEquals(floatArrayOf(0.9f, 0.8f, 0.7f), second!!, 0.0001f)
    }

    @Test
    fun aBrokenEmbeddingIsIgnored() {
        val index = cache.update(listOf(source(1, "Cat", "a cat photo", "not a vector")))

        assertEquals(1, index.documents.size)
        assertTrue(index.embedded.isEmpty())
        assertNull(cache.embedding("1", "not a vector"))
    }

    @Test
    fun aNewEmbeddingChangesTheIndexVersion() {
        val json = Gson().toJson(floatArrayOf(0.1f, 0.2f, 0.3f))
        val other = Gson().toJson(floatArrayOf(0.9f, 0.8f, 0.7f))
        val first = cache.update(listOf(source(1, "Cat", "a cat photo", json)))

        // The detail screen decodes the embedding of a memory: the ranking of
        // a query may use the new vector, so the index changed.
        cache.embedding("1", other)
        val second = cache.update(listOf(source(1, "Cat", "a cat photo", other)))

        assertTrue(second.version > first.version)
    }
}
