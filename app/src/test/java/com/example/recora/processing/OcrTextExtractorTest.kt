package com.example.recora.processing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OcrTextExtractorTest {
    @Test
    fun normalizesWhitespaceAndTrims() {
        assertEquals(
            "RTX 4060 gaming laptop",
            OcrTextExtractor.normalize("  RTX 4060\ngaming\tlaptop  ")
        )
    }

    @Test
    fun blankOutputBecomesNull() {
        assertNull(OcrTextExtractor.normalize("   \n\t "))
    }

    @Test
    fun nullOutputStaysNull() {
        assertNull(OcrTextExtractor.normalize(null))
    }

    @Test
    fun preservesSingleLineContent() {
        assertEquals("booking reference Q7M4PK", OcrTextExtractor.normalize("booking reference Q7M4PK"))
    }
}
