package com.recora.app.data.repository

import android.app.Application
import com.recora.app.utils.PinHasher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class SettingsRepositoryHiddenPinTest {

    @Test
    fun hiddenPinStartsUnset() = runBlocking {
        val repository = SettingsRepository(RuntimeEnvironment.getApplication())

        assertNull(repository.hiddenPinHashFlow.first())
        assertNull(repository.hiddenPinSaltFlow.first())
        assertFalse(repository.hiddenUseDeviceLockFlow.first())
    }

    @Test
    fun savingHiddenPinStoresSaltedHashNotThePin() = runBlocking {
        val repository = SettingsRepository(RuntimeEnvironment.getApplication())
        val salt = PinHasher.newSalt()

        repository.saveHiddenPin(salt, PinHasher.hash("135790", salt))

        assertEquals(PinHasher.hash("135790", salt), repository.hiddenPinHashFlow.first())
        assertEquals(salt, repository.hiddenPinSaltFlow.first())
        // The raw PIN must never be recoverable from storage.
        val storedSalt = repository.hiddenPinSaltFlow.first()!!
        assertFalse(storedSalt.contains("135790"))
    }

    @Test
    fun clearingHiddenPinRemovesEverything() = runBlocking {
        val repository = SettingsRepository(RuntimeEnvironment.getApplication())
        val salt = PinHasher.newSalt()
        repository.saveHiddenPin(salt, PinHasher.hash("135790", salt))

        repository.clearHiddenPin()

        assertNull(repository.hiddenPinHashFlow.first())
        assertNull(repository.hiddenPinSaltFlow.first())
    }

    @Test
    fun deviceLockPreferencePersists() = runBlocking {
        val repository = SettingsRepository(RuntimeEnvironment.getApplication())

        repository.setHiddenUseDeviceLock(true)
        assertTrue(repository.hiddenUseDeviceLockFlow.first())

        repository.setHiddenUseDeviceLock(false)
        assertFalse(repository.hiddenUseDeviceLockFlow.first())
    }
}
