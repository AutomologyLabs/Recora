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
        val document: PreparedDocument,
        val vector: FloatArray?
    )

    /** The fingerprint of a stored embedding: cheap, and enough to notice a new one. */
    private data class Fingerprint(val hash: Int, val length: Int)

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
            if (existing == null || !sameContent(existing.source, source)) {
                entries[source.id] = Entry(
                    source = source,
                    document = LexicalSearchEngine.prepare(
                        id = source.id,
                        title = source.title,
                        body = source.body,
                        kind = source.kind
                    ),
                    vector = decode(source.embedding)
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
        if (existing != null && fingerprint(existing.source.embedding) == fingerprint(embeddingJson)) {
            return existing.vector
        }
        val vector = decode(embeddingJson)
        val source = (existing?.source ?: SearchSource(id, null, null, null, embeddingJson))
            .copy(embedding = embeddingJson)
        val document = existing?.document
            ?: LexicalSearchEngine.prepare(id = id, title = null, body = null, kind = null)
        entries[id] = Entry(source = source, document = document, vector = vector)
        return vector
    }

    private fun decode(json: String?): FloatArray? {
        if (json.isNullOrBlank()) return null
        return try {
            gson.fromJson(json, FloatArray::class.java)
        } catch (_: Exception) {
            null
        }
    }

    private fun sameContent(a: SearchSource, b: SearchSource): Boolean =
        a.title == b.title &&
            a.body == b.body &&
            a.kind == b.kind &&
            fingerprint(a.embedding) == fingerprint(b.embedding)

    private fun fingerprint(json: String?): Fingerprint? =
        json?.let { Fingerprint(it.hashCode(), it.length) }
}

/** The prepared search data of the library at one point in time. */
data class SearchIndex(
    val documents: List<PreparedDocument>,
    val embedded: List<EmbeddedContent>,
    val version: Long
)
