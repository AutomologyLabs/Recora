package com.recora.app.data.repository

import android.app.Application
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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
    fun photoAndScreenshotIndexingDefaultToEnabled() = runBlocking {
        val repository = SettingsRepository(RuntimeEnvironment.getApplication())

        assertTrue(repository.autoIndexPhotosFlow.first())
        assertTrue(repository.autoIndexScreenshotsFlow.first())
    }

    @Test
    fun captureBaselineDefaultsToZeroAndPersists() = runBlocking {
        val repository = SettingsRepository(RuntimeEnvironment.getApplication())

        assertEquals(0L, repository.captureBaselineSecondsFlow.first())

        repository.setCaptureBaselineSeconds(1_234_567L)
        assertEquals(1_234_567L, repository.captureBaselineSecondsFlow.first())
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
