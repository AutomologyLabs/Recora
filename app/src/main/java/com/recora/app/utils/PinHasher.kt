package com.recora.app.utils

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Hashing for the Hidden-view PIN. The PIN itself is never stored: only a
 * per-install random salt and the hex SHA-256 of salt plus PIN, both kept in
 * EncryptedSharedPreferences. Six digit PINs are a convenience gate, not a
 * high entropy secret, so the salt and encrypted-at-rest storage matter.
 */
object PinHasher {

    const val PIN_LENGTH = 6

    fun newSalt(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun hash(pin: String, salt: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val input = (salt + pin).toByteArray(Charsets.UTF_8)
        return digest.digest(input).joinToString("") { "%02x".format(it) }
    }

    fun isValidPin(pin: String): Boolean =
        pin.length == PIN_LENGTH && pin.all { it.isDigit() }
}
