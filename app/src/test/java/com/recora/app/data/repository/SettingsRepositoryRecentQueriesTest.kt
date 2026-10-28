package com.recora.app.data.repository

import android.app.Application
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class SettingsRepositoryRecentQueriesTest {

    // The DataStore survives between test methods, so every test starts clean.
    private suspend fun cleanRepository() = SettingsRepository(RuntimeEnvironment.getApplication())
        .also { it.clearRecentSearchQueries() }

    @Test
    fun startsEmpty() = runBlocking {
        val repository = cleanRepository()

        assertEquals(emptyList<String>(), repository.recentSearchQueriesFlow.first())
    }

    @Test
    fun keepsNewestFirstAndDropsDuplicates() = runBlocking {
        val repository = cleanRepository()

        repository.addRecentSearchQuery("receipt")
        repository.addRecentSearchQuery("meeting")
        repository.addRecentSearchQuery("Receipt")

        assertEquals(listOf("Receipt", "meeting"), repository.recentSearchQueriesFlow.first())
    }

    @Test
    fun keepsAtMostFiveQueries() = runBlocking {
        val repository = cleanRepository()

        repeat(7) { index -> repository.addRecentSearchQuery("query $index") }

        val stored = repository.recentSearchQueriesFlow.first()
        assertEquals(5, stored.size)
        assertEquals("query 6", stored.first())
        assertTrue(stored.none { it == "query 0" })
    }

    @Test
    fun ignoresBlankQueriesAndKeepsNewlinesOut() = runBlocking {
        val repository = cleanRepository()

        repository.addRecentSearchQuery("   ")
        repository.addRecentSearchQuery("two\nlines")

        assertEquals(listOf("two lines"), repository.recentSearchQueriesFlow.first())
    }

    @Test
    fun userCanClearStoredQueries() = runBlocking {
        val repository = cleanRepository()

        repository.addRecentSearchQuery("receipt")
        repository.clearRecentSearchQueries()

        assertEquals(emptyList<String>(), repository.recentSearchQueriesFlow.first())
    }
}
