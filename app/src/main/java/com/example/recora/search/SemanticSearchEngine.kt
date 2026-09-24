package com.example.recora.search

data class EmbeddedContent(
    val id: String,
    val vector: FloatArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as EmbeddedContent
        return id == other.id && vector.contentEquals(other.vector)
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + vector.contentHashCode()
        return result
    }
}

data class SemanticResult(
    val id: String,
    val similarity: Double
)

object SemanticSearchEngine {
    fun search(query: FloatArray, items: List<EmbeddedContent>): List<SemanticResult> {
        if (query.isEmpty()) return emptyList()

        return items.mapNotNull { item ->
            val vector = item.vector
            if (vector.size != query.size) return@mapNotNull null

            var dot = 0.0
            var queryNorm = 0.0
            var itemNorm = 0.0
            for (index in query.indices) {
                dot += query[index] * vector[index]
                queryNorm += query[index] * query[index]
                itemNorm += vector[index] * vector[index]
            }
            if (queryNorm == 0.0 || itemNorm == 0.0) return@mapNotNull null

            val similarity = dot / (kotlin.math.sqrt(queryNorm) * kotlin.math.sqrt(itemNorm))
            SemanticResult(item.id, similarity)
        }.sortedByDescending { it.similarity }
    }
}
