package com.recora.app.data.repository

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
class SettingsRepositoryBackgroundPauseTest {
    @Test
    fun backgroundProcessingDefaultsToActive() = runBlocking {
        val repository = SettingsRepository(RuntimeEnvironment.getApplication())

        assertFalse(repository.backgroundProcessingPausedFlow.first())
    }

    @Test
    fun backgroundPausePersists() = runBlocking {
        val repository = SettingsRepository(RuntimeEnvironment.getApplication())

        repository.setBackgroundProcessingPaused(true)
        assertTrue(repository.backgroundProcessingPausedFlow.first())

        repository.setBackgroundProcessingPaused(false)
        assertFalse(repository.backgroundProcessingPausedFlow.first())
    }
}
