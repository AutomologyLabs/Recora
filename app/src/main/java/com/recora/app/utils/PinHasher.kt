package com.recora.app.utils

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Hashing for the Hidden-view PIN. The PIN itself is never stored: only a
 * per-install random salt and a salted key-derivation hash, both kept in
 * EncryptedSharedPreferences.
 *
 * Current format: PBKDF2-HMAC-SHA1, 600k iterations, marked with a
 * "pbkdf2$" prefix. Six digit PINs are a convenience gate, not a high
 * entropy secret, so the work factor exists to make offline brute force of
 * the 10^6 space cost real compute time instead of milliseconds.
 *
 * Legacy format (single SHA-256 round, no prefix) is still verified so
 * existing installs keep working; on the first successful legacy verify the
 * caller can migrate by re-saving the PIN with the new hash.
 */
object PinHasher {

    const val PIN_LENGTH = 6
    const val PBKDF2_PREFIX = "pbkdf2$"
    private const val ITERATIONS = 600_000
    private const val KEY_BITS = 256

    fun newSalt(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    /** Derives the current-format hash for a PIN and salt. */
    fun hash(pin: String, salt: String): String =
        PBKDF2_PREFIX + pbkdf2Hex(pin, salt)

    /**
     * Checks a PIN against a stored hash, accepting both the current PBKDF2
     * format and the legacy single-round format.
     */
    fun verify(stored: String, pin: String, salt: String): Boolean = when {
        stored.startsWith(PBKDF2_PREFIX) ->
            stored.removePrefix(PBKDF2_PREFIX) == pbkdf2Hex(pin, salt)
        else -> legacySha256(pin, salt) == stored
    }

    /** True when the stored hash predates the PBKDF2 format. */
    fun needsUpgrade(stored: String): Boolean = !stored.startsWith(PBKDF2_PREFIX)

    fun isValidPin(pin: String): Boolean =
        pin.length == PIN_LENGTH && pin.all { it.isDigit() }

    private fun pbkdf2Hex(pin: String, salt: String): String {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1")
        val spec = PBEKeySpec(
            pin.toCharArray(),
            salt.toByteArray(Charsets.UTF_8),
            ITERATIONS,
            KEY_BITS
        )
        return factory.generateSecret(spec).encoded.joinToString("") { "%02x".format(it) }
    }

    private fun legacySha256(pin: String, salt: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val input = (salt + pin).toByteArray(Charsets.UTF_8)
        return digest.digest(input).joinToString("") { "%02x".format(it) }
    }
}
