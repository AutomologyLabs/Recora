package com.recora.app.domain

import android.app.Application
import com.recora.app.data.repository.SettingsRepository
import com.recora.app.utils.PinHasher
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
class HiddenGateControllerTest {

    private fun fresh(): Pair<SettingsRepository, HiddenGateController> {
        val repository = SettingsRepository(RuntimeEnvironment.getApplication())
        return repository to HiddenGateController(repository)
    }

    @Test
    fun gateStartsLockedAndWithoutPin() = runBlocking {
        val (_, gate) = fresh()
        gate.refresh()
        assertFalse(gate.hasPin.value)
        assertFalse(gate.unlocked.value)
        assertFalse(gate.useDeviceLock.value)
    }

    @Test
    fun verifyUnlocksOnlyOnMatchingPin() = runBlocking {
        val (repository, gate) = fresh()
        val salt = PinHasher.newSalt()
        repository.saveHiddenPin(salt, PinHasher.hash("135790", salt))

        gate.refresh()
        assertTrue(gate.hasPin.value)
        assertFalse(gate.unlocked.value)

        assertFalse("wrong PIN must not unlock", gate.verify("999999"))
        assertFalse(gate.unlocked.value)

        assertTrue(gate.verify("135790"))
        assertTrue(gate.unlocked.value)

        // Re-locking and verifying again keeps working
        gate.lock()
        assertFalse(gate.unlocked.value)
        assertTrue(gate.verify("135790"))
    }

    @Test
    fun deviceLockUnlockWorksWithoutPin() = runBlocking {
        val (_, gate) = fresh()
        gate.refresh()
        gate.unlockWithDeviceLock()
        assertTrue(gate.unlocked.value)
    }

    @Test
    fun pinSaveAndClearDriveState() = runBlocking {
        val (_, gate) = fresh()
        gate.refresh()

        val salt = PinHasher.newSalt()
        val hash = PinHasher.hash("135790", salt)
        gate.pinSaved(salt, hash)
        assertTrue(gate.hasPin.value)
        assertTrue(gate.unlocked.value)
        assertTrue("in-memory PIN must verify after pinSaved", gate.verify("135790"))

        gate.pinCleared()
        assertFalse(gate.hasPin.value)
        assertFalse(gate.unlocked.value)
        assertFalse(gate.verify("135790"))
    }
}
