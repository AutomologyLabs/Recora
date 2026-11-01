package com.recora.app.importer

import android.app.Application
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The pending import lives in a file, so it survives the death of the
 * process that staged it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class PendingImportStoreTest {

    private fun store() = PendingImportStore(RuntimeEnvironment.getApplication())

    @Test
    fun keepsTheStagedImagesInSelectionOrder() = runBlocking {
        val store = store()

        store.put(listOf("file:///a.jpg", "file:///b.jpg", "file:///c.jpg"))

        assertEquals(listOf("file:///a.jpg", "file:///b.jpg", "file:///c.jpg"), store.get())
    }

    @Test
    fun aNewStoreInstanceStillFindsThePendingImport() = runBlocking {
        store().put(listOf("file:///a.jpg"))

        // A new instance stands for a new process.
        assertEquals(listOf("file:///a.jpg"), store().get())
    }

    @Test
    fun aNewImportReplacesTheOldOne() = runBlocking {
        val store = store()
        store.put(listOf("file:///old.jpg"))

        store.put(listOf("file:///new.jpg"))

        assertEquals(listOf("file:///new.jpg"), store.get())
    }

    @Test
    fun clearingDropsThePendingImport() = runBlocking {
        val store = store()
        store.put(listOf("file:///a.jpg"))

        store.clear()

        assertTrue(store.get().isEmpty())
    }

    @Test
    fun storingNothingLeavesNoPendingImport() = runBlocking {
        val store = store()

        store.put(emptyList())

        assertTrue(store.get().isEmpty())
    }
}
