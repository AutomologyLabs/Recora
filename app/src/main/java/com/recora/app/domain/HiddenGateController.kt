package com.recora.app.domain

import com.recora.app.data.repository.SettingsRepository
import com.recora.app.utils.PinHasher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Shared state holder for the Hidden-view gate. Lives outside any single
 * screen so that every surface able to display a hidden memory enforces the
 * same PIN or device-lock check: the gallery, the recora://detail deep link,
 * and the post-capture edit flow.
 *
 * Singleton: one unlocked state per app, so unlocking on one surface opens
 * the others until something locks again.
 */
@Singleton
class HiddenGateController @Inject constructor(
    private val settingsRepository: SettingsRepository
) {

    private val _unlocked = MutableStateFlow(false)
    val unlocked: StateFlow<Boolean> = _unlocked.asStateFlow()

    private val _hasPin = MutableStateFlow(false)
    val hasPin: StateFlow<Boolean> = _hasPin.asStateFlow()

    private val _useDeviceLock = MutableStateFlow(false)
    val useDeviceLock: StateFlow<Boolean> = _useDeviceLock.asStateFlow()

    private var salt: String? = null
    private var hash: String? = null

    /** A PBKDF2 re-hash waiting to replace a verified legacy-format hash. */
    private var pendingHashUpgrade: String? = null

    /**
     * Re-reads the PIN state from storage. Called whenever a gate is about to
     * show so a freshly created or cleared PIN is reflected without waiting
     * for a new ViewModel instance. Also applies a pending legacy-hash
     * upgrade from a successful verify.
     */
    suspend fun refresh() {
        pendingHashUpgrade?.let { upgraded ->
            val activeSalt = settingsRepository.hiddenPinSaltFlow.first() ?: return@let
            settingsRepository.saveHiddenPin(activeSalt, upgraded)
            hash = upgraded
            pendingHashUpgrade = null
        }
        salt = settingsRepository.hiddenPinSaltFlow.first()
        hash = settingsRepository.hiddenPinHashFlow.first()
        _hasPin.value = !hash.isNullOrBlank()
        _useDeviceLock.value = settingsRepository.hiddenUseDeviceLockFlow.first()
    }

    /** Checks an entered PIN and unlocks the view on match. */
    fun verify(pin: String): Boolean {
        val activeSalt = salt ?: return false
        val activeHash = hash ?: return false
        val ok = PinHasher.verify(activeHash, pin, activeSalt)
        if (ok) {
            _unlocked.value = true
            // Migrate a legacy single-round hash to PBKDF2 after a successful
            // verify; the new hash is persisted on the next refresh.
            if (PinHasher.needsUpgrade(activeHash)) {
                pendingHashUpgrade = PinHasher.hash(pin, activeSalt)
            }
        }
        return ok
    }

    /** The device lock confirmed the user; unlock without the PIN. */
    fun unlockWithDeviceLock() {
        _unlocked.value = true
    }

    fun lock() {
        _unlocked.value = false
    }

    /** Records a newly saved PIN and unlocks, as PIN setup completes the gate. */
    fun pinSaved(newSalt: String, newHash: String) {
        salt = newSalt
        hash = newHash
        _hasPin.value = true
        _unlocked.value = true
    }

    /** Clears the stored PIN state, as the forgot-PIN reset does. */
    fun pinCleared() {
        salt = null
        hash = null
        _hasPin.value = false
        _unlocked.value = false
    }
}
