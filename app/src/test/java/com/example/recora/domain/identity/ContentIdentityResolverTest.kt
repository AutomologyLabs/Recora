package com.example.recora.domain.identity

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream

class ContentIdentityResolverTest {
    @Test
    fun sameSourceKeepsItemIdAndReportsUnchangedContent() {
        val fingerprint = fingerprint("image-a")
        val existing = listOf(TrackedContent(12, "content://images/12", fingerprint))

        val resolution = ContentIdentityResolver.resolve(
            "content://images/12",
            fingerprint,
            existing
        )

        assertEquals(ContentIdentityResolution.ExistingReference(12, contentChanged = false), resolution)
    }

    @Test
    fun changedContentAtSameSourceKeepsItemIdAndFlagsRevision() {
        val previous = fingerprint("image-a")
        val changed = fingerprint("image-b")
        val existing = listOf(TrackedContent(12, "content://images/12", previous))

        val resolution = ContentIdentityResolver.resolve(
            "content://images/12",
            changed,
            existing
        )

        assertEquals(ContentIdentityResolution.ExistingReference(12, contentChanged = true), resolution)
    }

    @Test
    fun uniqueFingerprintMatchCanPreserveItemAcrossSourceMove() {
        val fingerprint = fingerprint("image-a")
        val existing = listOf(TrackedContent(12, "content://images/old", fingerprint))

        val resolution = ContentIdentityResolver.resolve(
            "content://images/new",
            fingerprint,
            existing
        )

        assertEquals(
            ContentIdentityResolution.ExistingFingerprint(12, "content://images/old"),
            resolution
        )
    }

    @Test
    fun ambiguousFingerprintMatchesAreNotMerged() {
        val fingerprint = fingerprint("same bytes")
        val existing = listOf(
            TrackedContent(12, "content://images/12", fingerprint),
            TrackedContent(19, "content://images/19", fingerprint)
        )

        val resolution = ContentIdentityResolver.resolve(
            "content://images/new",
            fingerprint,
            existing
        )

        assertEquals(ContentIdentityResolution.AmbiguousFingerprint(listOf(12, 19)), resolution)
    }

    @Test
    fun ambiguousSourceReferencesAreNotPickedArbitrarily() {
        val fingerprint = fingerprint("image")
        val existing = listOf(
            TrackedContent(12, "content://images/shared", fingerprint),
            TrackedContent(19, "content://images/shared", fingerprint)
        )

        val resolution = ContentIdentityResolver.resolve(
            "content://images/shared",
            fingerprint,
            existing
        )

        assertEquals(ContentIdentityResolution.AmbiguousReference(listOf(12, 19)), resolution)
    }

    @Test
    fun unknownSourceAndFingerprintCreateNewItem() {
        val existing = listOf(TrackedContent(12, "content://images/12", fingerprint("image-a")))

        val resolution = ContentIdentityResolver.resolve(
            "content://images/new",
            fingerprint("image-b"),
            existing
        )

        assertEquals(ContentIdentityResolution.NewContent, resolution)
    }

    private fun fingerprint(value: String): ContentFingerprint =
        ContentFingerprint.from(ByteArrayInputStream(value.toByteArray()))
}
