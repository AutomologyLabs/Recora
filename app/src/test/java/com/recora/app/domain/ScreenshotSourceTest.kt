package com.recora.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A photo is not a screenshot, even when it holds text. The source of the
 * media decides, not the presence of words in it.
 */
class ScreenshotSourceTest {

    @Test
    fun aScreenshotIsRecognisedByItsName() {
        assertTrue(isScreenshotName("Screenshot_2026-11-01-12-00-00.png"))
        assertTrue(isScreenshotName("screenshot.jpg"))
    }

    @Test
    fun aPhotoIsNotAScreenshot() {
        assertFalse(isScreenshotName("IMG_20261101_120000.jpg"))
        assertFalse(isScreenshotName("receipt.png"))
        assertFalse(isScreenshotName(null))
    }

    @Test
    fun aThumbnailOfAScreenshotIsNotAScreenshot() {
        assertFalse(isScreenshotName("Screenshot_thumbnail.png"))
    }

    @Test
    fun aPhotoKeepsThePhotoLabelInsteadOfTheScreenshotOne() {
        assertEquals(
            listOf("photo", "receipt"),
            correctedTags(listOf("screenshot", "receipt"), isScreenshot = false)
        )
    }

    @Test
    fun aRealScreenshotKeepsItsLabel() {
        assertEquals(
            listOf("screenshot", "receipt"),
            correctedTags(listOf("screenshot", "receipt"), isScreenshot = true)
        )
    }

    @Test
    fun aCorrectedTagDoesNotDuplicateThePhotoLabel() {
        assertEquals(
            listOf("photo"),
            correctedTags(listOf("screenshot", "photo"), isScreenshot = false)
        )
    }

    @Test
    fun theFallbackTitleFollowsTheSource() {
        assertEquals("Photo", correctedImageTitle("Screenshot", isScreenshot = false))
        assertEquals("Screenshot", correctedImageTitle("Screenshot", isScreenshot = true))
        assertEquals("Receipt of 12.50", correctedImageTitle("Receipt of 12.50", isScreenshot = false))
    }

    @Test
    fun aScreenshotTitleOnAPhotoIsRenamed() {
        assertEquals(
            "Photo of a receipt",
            correctedImageTitle("Screenshot of a receipt", isScreenshot = false)
        )
        assertEquals(
            "Screenshot of a receipt",
            correctedImageTitle("Screenshot of a receipt", isScreenshot = true)
        )
    }
}
