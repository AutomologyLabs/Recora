package com.recora.app.service

import android.provider.MediaStore
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The backfill scan must be bounded by the capture baseline so granting
 * gallery permission never imports the user's entire photo history.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CaptureBackfillSelectionTest {
    @Test
    fun positiveBaselineAddsDateAddedClauseWithArgument() {
        val (selection, args) = captureBackfillSelection(1_700_000_000L)

        assertEquals(true, selection?.contains("${MediaStore.Images.Media.DATE_ADDED} >= ?"))
        assertArrayEquals(arrayOf("1700000000"), args)
    }

    @Test
    fun zeroBaselineReturnsOnlyPendingTrashedClauses() {
        val (selection, args) = captureBackfillSelection(0L)

        assertEquals(false, selection?.contains(MediaStore.Images.Media.DATE_ADDED) ?: false)
        assertArrayEquals(emptyArray<String>(), args)
    }
}
