package com.recora.app.search

import com.google.gson.Gson
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The prepared search data of the library.
 *
 * Splitting a memory into words and decoding its stored embedding are the
 * expensive parts of a search, and both only change when the searchable
 * content of that memory changes. The cache keeps the prepared data and
 * rebuilds it for the affected memory only, so a new query reuses the work of
 * the previous one.
 */
@Singleton
class SearchIndexCache @Inject constructor(
    private val gson: Gson
) {

    private data class Entry(
        val source: SearchSource,
        /** Null until the text of the memory was prepared. */
        val document: PreparedDocument?,
        val vector: FloatArray?
    )

    private val entries = HashMap<String, Entry>()
    private var version = 0L

    /**
     * Prepares the given memories and returns the search data of the library.
     *
     * The version changes only when the searchable content of a memory
     * changed, so a caller can skip work the new data does not affect.
     */
    @Synchronized
    fun update(sources: List<SearchSource>): SearchIndex {
        var changed = false
        val live = HashSet<String>()
        for (source in sources) {
            live.add(source.id)
            val existing = entries[source.id]
            if (existing == null) {
                entries[source.id] = prepare(source)
                changed = true
                continue
            }
            // The text and the embedding are compared on their own: the
            // detail screen may have decoded the embedding of a memory whose
            // text was never prepared.
            val textChanged = existing.document == null || !sameText(existing.source, source)
            val embeddingChanged = existing.source.embedding != source.embedding
            if (textChanged || embeddingChanged) {
                entries[source.id] = prepare(
                    source,
                    document = if (textChanged) null else existing.document,
                    vector = if (embeddingChanged) null else existing.vector
                )
                changed = true
            }
        }
        val gone = entries.keys.filter { it !in live }
        gone.forEach { entries.remove(it) }
        if (gone.isNotEmpty()) changed = true
        if (changed) version++

        return SearchIndex(
            documents = sources.mapNotNull { entries[it.id]?.document },
            embedded = sources.mapNotNull { source ->
                entries[source.id]?.vector?.let { EmbeddedContent(source.id, it) }
            },
            version = version
        )
    }

    /**
     * The decoded embedding of one memory. The vector is reused as long as
     * the stored embedding does not change.
     */
    @Synchronized
    fun embedding(id: String, embeddingJson: String?): FloatArray? {
        val existing = entries[id]
        if (existing != null && existing.source.embedding == embeddingJson) {
            return existing.vector
        }
        val vector = decode(embeddingJson)
        val source = (existing?.source ?: SearchSource(id, null, null, null, embeddingJson))
            .copy(embedding = embeddingJson)
        entries[id] = Entry(source = source, document = existing?.document, vector = vector)
        // The ranking of a query may use this vector, so the index changed.
        version++
        return vector
    }

    /** A memory with its prepared words and its decoded embedding. */
    private fun prepare(
        source: SearchSource,
        document: PreparedDocument? = null,
        vector: FloatArray? = null
    ): Entry = Entry(
        source = source,
        document = document ?: LexicalSearchEngine.prepare(
            id = source.id,
            title = source.title,
            body = source.body,
            kind = source.kind
        ),
        vector = vector ?: decode(source.embedding)
    )

    private fun decode(json: String?): FloatArray? {
        if (json.isNullOrBlank()) return null
        return try {
            gson.fromJson(json, FloatArray::class.java)
        } catch (_: Exception) {
            null
        }
    }

    private fun sameText(a: SearchSource, b: SearchSource): Boolean =
        a.title == b.title &&
            a.body == b.body &&
            a.kind == b.kind
}

/** The prepared search data of the library at one point in time. */
data class SearchIndex(
    val documents: List<PreparedDocument>,
    val embedded: List<EmbeddedContent>,
    val version: Long
)
