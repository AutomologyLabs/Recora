package com.recora.app.domain

import android.app.Application
import com.recora.app.data.repository.SettingsRepository
import com.recora.app.utils.PinHasher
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

    @Test
    fun legacyPinHashMigratesToPbkdf2AfterSuccessfulVerify() = runBlocking {
        val (repository, gate) = fresh()
        val salt = com.recora.app.utils.PinHasher.newSalt()
        // The pre-0.7.2 storage format: a single SHA-256 round.
        val legacy = java.security.MessageDigest.getInstance("SHA-256")
            .digest((salt + "135790").toByteArray(Charsets.UTF_8))
            .joinToString("") { b -> "%02x".format(b) }
        repository.saveHiddenPin(salt, legacy)

        gate.refresh()
        assertTrue(com.recora.app.utils.PinHasher.needsUpgrade(legacy))
        assertTrue("legacy PIN must verify", gate.verify("135790"))
        assertTrue(gate.unlocked.value)

        // The next refresh persists the PBKDF2 re-hash of the verified PIN.
        gate.refresh()
        val stored = repository.hiddenPinHashFlow.first()
        assertTrue(stored!!.startsWith(com.recora.app.utils.PinHasher.PBKDF2_PREFIX))
        assertTrue("migrated PIN must still verify", gate.verify("135790"))
    }
}
