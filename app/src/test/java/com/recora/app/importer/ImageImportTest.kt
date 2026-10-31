package com.recora.app.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The import rules decide when the user is asked how images are organized.
 */
class ImageImportTest {

    @Test
    fun aSingleImageNeedsNoChoice() {
        assertFalse(needsImportChoice(0))
        assertFalse(needsImportChoice(1))
        assertTrue(needsImportChoice(2))
        assertTrue(needsImportChoice(8))
    }

    @Test
    fun editingNeverOffersSeparateMemories() {
        assertEquals(listOf(ImportChoice.GROUP), availableImportChoices(isEditing = true))
        assertEquals(
            listOf(ImportChoice.GROUP, ImportChoice.SEPARATE),
            availableImportChoices(isEditing = false)
        )
    }
}
