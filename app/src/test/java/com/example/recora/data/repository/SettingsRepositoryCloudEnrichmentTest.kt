package com.example.recora.data.repository

import android.app.Application
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class SettingsRepositoryCloudEnrichmentTest {
    @Test
    fun cloudEnrichmentDefaultsToDisabled() = runBlocking {
        val repository = SettingsRepository(RuntimeEnvironment.getApplication())

        assertFalse(repository.cloudEnrichmentEnabledFlow.first())
    }

    @Test
    fun cloudEnrichmentConsentPersists() = runBlocking {
        val repository = SettingsRepository(RuntimeEnvironment.getApplication())

        repository.setCloudEnrichmentEnabled(true)
        assertTrue(repository.cloudEnrichmentEnabledFlow.first())

        repository.setCloudEnrichmentEnabled(false)
        assertFalse(repository.cloudEnrichmentEnabledFlow.first())
    }
}
