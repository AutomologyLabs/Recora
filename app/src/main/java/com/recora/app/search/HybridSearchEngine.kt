package com.recora.app.search

data class SearchEvidenceRecord(
    val kind: String,
    val detail: String? = null
)

data class HybridResult(
    val id: String,
    val score: Double,
    val evidence: List<SearchEvidenceRecord>
)

object HybridSearchEngine {
    fun search(
        query: String?,
        queryVector: FloatArray?,
        items: List<IndexedContent>,
        embedded: List<EmbeddedContent>,
        lexicalWeight: Double = 0.6,
        semanticWeight: Double = 0.4
    ): List<HybridResult> = searchPrepared(
        query = query,
        queryVector = queryVector,
        documents = items.map { LexicalSearchEngine.prepare(it) },
        embedded = embedded,
        lexicalWeight = lexicalWeight,
        semanticWeight = semanticWeight
    )

    /**
     * Searches the prepared documents of the library.
     *
     * The documents carry their lower-cased text, so the evidence of a hit is
     * read from them instead of from a second copy of the library.
     */
    fun searchPrepared(
        query: String?,
        queryVector: FloatArray?,
        documents: List<PreparedDocument>,
        embedded: List<EmbeddedContent>,
        lexicalWeight: Double = 0.6,
        semanticWeight: Double = 0.4
    ): List<HybridResult> {
        val tokens = query?.let { LexicalSearchEngine.searchPrepared(it, documents) } ?: emptyList()
        val semantic = queryVector?.let { SemanticSearchEngine.search(it, embedded) } ?: emptyList()

        if (tokens.isEmpty() && semantic.isEmpty()) return emptyList()

        val maxLexical = tokens.firstOrNull()?.score ?: 0.0
        val lexicalScores = tokens.associate { result ->
            val normalized = if (maxLexical > 0.0) result.score / maxLexical else 0.0
            result.id to normalized
        }
        val lexicalEvidence = tokens.associate { result -> result.id to result.matchedFields }
        val semanticScores = semantic.associate { result ->
            result.id to result.similarity.coerceIn(0.0, 1.0)
        }
        val documentsById = documents.associateBy { it.id }

        val candidateIds = (lexicalScores.keys + semanticScores.keys).toSet()

        return candidateIds.map { id ->
            val lexicalScore = (lexicalScores[id] ?: 0.0) * lexicalWeight
            val semanticScore = (semanticScores[id] ?: 0.0) * semanticWeight
            val evidence = buildList {
                lexicalEvidence[id]?.forEach { field ->
                    add(SearchEvidenceRecord(kind = field, detail = lexicalMatchDetail(query, field, documentsById, id)))
                }
                if (semanticScores.containsKey(id)) {
                    add(SearchEvidenceRecord(kind = "semantic", detail = null))
                }
            }
            HybridResult(id, lexicalScore + semanticScore, evidence)
        }.sortedByDescending { it.score }
    }

    private fun lexicalMatchDetail(
        query: String?,
        field: String,
        documentsById: Map<String, PreparedDocument>,
        id: String
    ): String? {
        if (query == null) return null
        val document = documentsById[id] ?: return null
        val text = when (field) {
            "title" -> document.titleLower
            "text" -> document.bodyLower
            "type" -> document.kindLower
            else -> null
        } ?: return null
        return query.lowercase()
            .split(Regex("[^a-z0-9]+"))
            .firstOrNull { it.isNotEmpty() && text.contains(it) }
    }
}
