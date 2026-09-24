package com.example.recora.data.repository

import android.app.Application
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class SettingsRepositoryEmbeddingModelTest {
    @Test
    fun embeddingModelPathDefaultsToNull() = runBlocking {
        val repository = SettingsRepository(RuntimeEnvironment.getApplication())

        assertNull(repository.embeddingModelPathFlow.first())
    }

    @Test
    fun embeddingModelPathPersists() = runBlocking {
        val repository = SettingsRepository(RuntimeEnvironment.getApplication())

        repository.setEmbeddingModelPath("/data/models/embedder.tflite")
        assertEquals("/data/models/embedder.tflite", repository.embeddingModelPathFlow.first())

        repository.setEmbeddingModelPath(null)
        assertNull(repository.embeddingModelPathFlow.first())
    }
}
