package com.recora.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The viewer context is the browsing contract of the full-screen viewer: a
 * kind of list, an identifier and the selected memory. It must survive a
 * round trip through a navigation argument without ever carrying a list of
 * ids.
 */
class ViewerContextTest {

    @Test
    fun galleryContextSurvivesARoundTrip() {
        val context = ViewerContext.gallery(memoryId = 42, attachmentIndex = 2)

        val decoded = ViewerContext.decode(ViewerContext.encode(context))

        assertEquals(context, decoded)
        assertEquals(ViewerContextType.GALLERY, decoded?.type)
    }

    @Test
    fun searchContextKeepsQueryAndFilter() {
        val context = ViewerContext.search(
            memoryId = 7,
            query = "invoice 2026 & tax",
            filter = "Images"
        )

        val decoded = ViewerContext.decode(ViewerContext.encode(context))

        assertEquals(ViewerContextType.SEARCH, decoded?.type)
        assertEquals("invoice 2026 & tax", decoded?.query)
        assertEquals("Images", decoded?.filter)
        assertEquals(7, decoded?.memoryId)
    }

    @Test
    fun collectionContextKeepsTheCollectionIdentity() {
        val context = ViewerContext.collection(memoryId = 3, collectionId = 12)

        val decoded = ViewerContext.decode(ViewerContext.encode(context))

        assertEquals(ViewerContextType.COLLECTION, decoded?.type)
        assertEquals("12", decoded?.contextId)
        assertEquals(3, decoded?.memoryId)
    }

    @Test
    fun singleContextIsTheFallback() {
        val decoded = ViewerContext.decode(ViewerContext.encode(ViewerContext.single(9)))

        assertEquals(ViewerContextType.SINGLE, decoded?.type)
        assertEquals(9, decoded?.memoryId)
    }

    @Test
    fun brokenDescriptorFallsBackInsteadOfCrashing() {
        assertNull(ViewerContext.decode(null))
        assertNull(ViewerContext.decode(""))
        assertNull(ViewerContext.decode("not-a-context"))
        assertNull(ViewerContext.decode(raw("only-three-fields")))
        // Unknown version: an old saved argument is ignored, not guessed.
        assertNull(ViewerContext.decode(raw("v99|GALLERY|gallery|||1|0")))
        // Unknown type.
        assertNull(ViewerContext.decode(raw("v1|UNKNOWN|gallery|||1|0")))
        // Broken memory id.
        assertNull(ViewerContext.decode(raw("v1|GALLERY|gallery|||abc|0")))
    }

    @Test
    fun aQueryWithSpecialCharactersSurvivesTheRoute() {
        // The navigation route decodes its query argument once, so the
        // descriptor must not be decoded a second time.
        val context = ViewerContext.search(
            memoryId = 5,
            query = "C++ & 100% \"quoted\" | pipe",
            filter = "Images"
        )

        val decoded = ViewerContext.decode(ViewerContext.encode(context))

        assertEquals("C++ & 100% \"quoted\" | pipe", decoded?.query)
        assertEquals("Images", decoded?.filter)
    }

    @Test
    fun encodedContextCarriesNoListOfIds() {
        val ids = (1..5000).joinToString(",")
        val context = ViewerContext.gallery(memoryId = 17)

        val encoded = ViewerContext.encode(context)

        assertFalse("the argument must not carry a list of ids", encoded.contains(ids))
        assertTrue("the argument must stay small", encoded.length < 200)
    }

    /** The route argument of a descriptor with the given raw fields. */
    private fun raw(descriptor: String): String =
        java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString(descriptor.toByteArray(Charsets.UTF_8))
}
