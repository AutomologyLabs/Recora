package com.recora.app.search

data class IndexedContent(
    val id: String,
    val title: String? = null,
    val body: String? = null,
    val kind: String? = null,
    val date: String? = null
)

data class LexicalResult(
    val id: String,
    val score: Double,
    val matchedFields: List<String>
)

object LexicalSearchEngine {
    private val TOKEN_SPLIT = Regex("[^a-z0-9]+")
    private val STOP_WORDS = setOf(
        "a", "an", "and", "at", "did", "do", "find", "for", "from",
        "i", "in", "is", "me", "my", "not", "of", "on", "or",
        "show", "that", "the", "this", "to", "was", "what", "where", "which"
    )

    fun search(query: String, items: List<IndexedContent>): List<LexicalResult> =
        searchPrepared(
            query,
            items.map { prepare(it.id, it.title, it.body, it.kind) }
        )

    /**
     * Searches the prepared documents of the library.
     *
     * The words of a document are computed once by [prepare] and reused by
     * every query, so a new search does not split the whole library again.
     */
    fun searchPrepared(query: String, documents: List<PreparedDocument>): List<LexicalResult> {
        val tokens = tokenize(query)
        if (tokens.isEmpty()) return emptyList()

        return documents.mapNotNull { document ->
            var score = 0.0
            val fields = mutableSetOf<String>()

            tokens.forEach { token ->
                when {
                    token in document.titleWords -> {
                        score += 3.0
                        fields += "title"
                    }
                    document.titleWords.any { it.startsWith(token) } -> {
                        score += 2.0
                        fields += "title"
                    }
                }
                when {
                    token in document.bodyWords -> {
                        score += 1.5
                        fields += "text"
                    }
                    document.bodyLower?.contains(token) == true -> {
                        score += 1.0
                        fields += "text"
                    }
                }
                if (document.kindWords.any { it == token || it.startsWith(token) }) {
                    score += 1.0
                    fields += "type"
                }
            }

            if (score > 0.0) {
                LexicalResult(document.id, score / (tokens.size * 3.0), fields.toList())
            } else {
                null
            }
        }.sortedByDescending { it.score }
    }

    /** The words of one memory, computed once and reused by every query. */
    fun prepare(id: String, title: String?, body: String?, kind: String?): PreparedDocument =
        PreparedDocument(
            id = id,
            titleLower = title?.lowercase(),
            bodyLower = body?.lowercase(),
            kindLower = kind?.lowercase(),
            titleWords = tokenize(title).toSet(),
            bodyWords = tokenize(body).toSet(),
            kindWords = tokenize(kind).toSet()
        )

    fun prepare(item: IndexedContent): PreparedDocument =
        prepare(item.id, item.title, item.body, item.kind)

    private fun tokenize(value: String?): List<String> =
        value?.lowercase()
            ?.split(TOKEN_SPLIT)
            ?.filter { it.isNotEmpty() && it !in STOP_WORDS }
            ?: emptyList()
}
