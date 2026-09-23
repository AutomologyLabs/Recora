package com.example.recora.search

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

    fun search(query: String, items: List<IndexedContent>): List<LexicalResult> {
        val tokens = tokenize(query)
        if (tokens.isEmpty()) return emptyList()

        return items.mapNotNull { item ->
            var score = 0.0
            val fields = mutableSetOf<String>()
            val titleWords = tokenize(item.title)
            val bodyWords = tokenize(item.body)
            val bodyText = item.body?.lowercase()
            val kindWords = tokenize(item.kind)

            tokens.forEach { token ->
                when {
                    token in titleWords -> {
                        score += 3.0
                        fields += "title"
                    }
                    titleWords.any { it.startsWith(token) } -> {
                        score += 2.0
                        fields += "title"
                    }
                }
                when {
                    token in bodyWords -> {
                        score += 1.5
                        fields += "text"
                    }
                    bodyText?.contains(token) == true -> {
                        score += 1.0
                        fields += "text"
                    }
                }
                if (kindWords.any { it == token || it.startsWith(token) }) {
                    score += 1.0
                    fields += "type"
                }
            }

            if (score > 0.0) {
                LexicalResult(item.id, score / (tokens.size * 3.0), fields.toList())
            } else {
                null
            }
        }.sortedByDescending { it.score }
    }

    private fun tokenize(value: String?): List<String> =
        value?.lowercase()
            ?.split(TOKEN_SPLIT)
            ?.filter { it.isNotEmpty() && it !in STOP_WORDS }
            ?: emptyList()
}
