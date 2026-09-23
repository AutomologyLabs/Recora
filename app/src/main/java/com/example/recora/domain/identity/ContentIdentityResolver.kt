package com.example.recora.domain.identity

data class TrackedContent(
    val itemId: Int,
    val sourceReference: String?,
    val fingerprint: ContentFingerprint?
)

sealed interface ContentIdentityResolution {
    data class ExistingReference(
        val itemId: Int,
        val contentChanged: Boolean
    ) : ContentIdentityResolution

    data class ExistingFingerprint(
        val itemId: Int,
        val previousSourceReference: String?
    ) : ContentIdentityResolution

    data class AmbiguousFingerprint(val itemIds: List<Int>) : ContentIdentityResolution

    data class AmbiguousReference(val itemIds: List<Int>) : ContentIdentityResolution

    data object NewContent : ContentIdentityResolution
}

object ContentIdentityResolver {
    fun resolve(
        sourceReference: String,
        fingerprint: ContentFingerprint,
        trackedContent: List<TrackedContent>
    ): ContentIdentityResolution {
        val sourceMatches = trackedContent
            .filter { it.sourceReference == sourceReference }
            .distinctBy { it.itemId }

        if (sourceMatches.size == 1) {
            val existing = sourceMatches.single()
            return ContentIdentityResolution.ExistingReference(
                itemId = existing.itemId,
                contentChanged = existing.fingerprint != fingerprint
            )
        }
        if (sourceMatches.size > 1) {
            return ContentIdentityResolution.AmbiguousReference(sourceMatches.map { it.itemId }.sorted())
        }

        val fingerprintMatches = trackedContent
            .filter { it.fingerprint == fingerprint }
            .distinctBy { it.itemId }

        return when (fingerprintMatches.size) {
            0 -> ContentIdentityResolution.NewContent
            1 -> fingerprintMatches.single().let {
                ContentIdentityResolution.ExistingFingerprint(it.itemId, it.sourceReference)
            }
            else -> ContentIdentityResolution.AmbiguousFingerprint(fingerprintMatches.map { it.itemId }.sorted())
        }
    }
}
