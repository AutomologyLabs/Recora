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
class SettingsRepositoryPhotoIndexingTest {
    @Test
    fun photoIndexingDefaultsToDisabled() = runBlocking {
        val repository = SettingsRepository(RuntimeEnvironment.getApplication())

        assertFalse(repository.autoIndexPhotosFlow.first())
    }

    @Test
    fun photoIndexingSettingPersists() = runBlocking {
        val repository = SettingsRepository(RuntimeEnvironment.getApplication())

        repository.setAutoIndexPhotos(true)
        assertTrue(repository.autoIndexPhotosFlow.first())

        repository.setAutoIndexPhotos(false)
        assertFalse(repository.autoIndexPhotosFlow.first())
    }
}
