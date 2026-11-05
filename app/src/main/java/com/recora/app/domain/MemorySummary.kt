package com.recora.app.domain

/**
 * The fields the gallery needs from a memory, no matter whether it comes from
 * the full row or from the lightweight gallery projection.
 */
interface MemorySummary {
    val id: Int
    val creationTimestamp: Long
    val status: String
}
