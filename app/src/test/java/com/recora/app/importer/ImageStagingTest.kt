package com.recora.app.importer

import android.net.Uri
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Staging copies the picked images into app-private storage. A single
 * failing image must not lose the rest of the selection.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ImageStagingTest {

    @Test
    fun everyImageIsStagedInSelectionOrder() = runBlocking {
        val staged = ImageStaging.run(
            uris = listOf(Uri.parse("content://media/1"), Uri.parse("content://media/2")),
            copy = { uri -> "file:///staged/${uri.lastPathSegment}.jpg" }
        )

        assertEquals(listOf("file:///staged/1.jpg", "file:///staged/2.jpg"), staged.uris)
        assertEquals(0, staged.failedCount)
    }

    @Test
    fun oneFailingImageDoesNotLoseTheOthers() = runBlocking {
        val staged = ImageStaging.run(
            uris = listOf(Uri.parse("content://media/1"), Uri.parse("content://media/2")),
            copy = { uri -> if (uri.lastPathSegment == "1") null else "file:///staged/2.jpg" }
        )

        assertEquals(listOf("file:///staged/2.jpg"), staged.uris)
        assertEquals(1, staged.failedCount)
    }

    @Test
    fun theSameImageIsStagedOnlyOnce() = runBlocking {
        val copies = mutableListOf<String>()

        val staged = ImageStaging.run(
            uris = listOf(Uri.parse("content://media/1"), Uri.parse("content://media/1")),
            copy = { uri ->
                copies += uri.toString()
                "file:///staged/1.jpg"
            }
        )

        assertEquals(listOf("content://media/1"), copies)
        assertEquals(1, staged.uris.size)
    }

    @Test
    fun progressIsReportedForEveryImage() = runBlocking {
        val progress = mutableListOf<Pair<Int, Int>>()

        ImageStaging.run(
            uris = listOf(Uri.parse("content://media/1"), Uri.parse("content://media/2")),
            onProgress = { processed, total -> progress += processed to total },
            copy = { uri -> "file:///staged/${uri.lastPathSegment}.jpg" }
        )

        assertEquals(listOf(1 to 2, 2 to 2), progress)
    }

    @Test
    fun anEmptySelectionStagesNothing() = runBlocking {
        val staged = ImageStaging.run(uris = emptyList(), copy = { "file:///staged/1.jpg" })

        assertTrue(staged.uris.isEmpty())
        assertEquals(0, staged.failedCount)
    }
}
