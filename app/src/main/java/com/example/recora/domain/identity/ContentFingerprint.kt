package com.example.recora.domain.identity

import java.io.InputStream
import java.security.MessageDigest

@JvmInline
value class ContentFingerprint private constructor(val sha256: String) {
    companion object {
        private const val BUFFER_SIZE = 16 * 1024
        private const val HEX = "0123456789abcdef"
        private const val SHA_256_HEX_LENGTH = 64

        fun fromHex(value: String): ContentFingerprint {
            require(value.length == SHA_256_HEX_LENGTH && value.all { it in HEX }) {
                "Fingerprint must be a 64-character lowercase SHA-256 value"
            }
            return ContentFingerprint(value)
        }

        fun from(input: InputStream): ContentFingerprint {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(BUFFER_SIZE)

            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (count > 0) digest.update(buffer, 0, count)
            }

            return fromDigest(digest.digest())
        }

        internal fun fromDigest(bytes: ByteArray): ContentFingerprint {
            require(bytes.size == 32) { "SHA-256 digest must contain 32 bytes" }
            val hex = CharArray(bytes.size * 2)
            bytes.forEachIndexed { index, value ->
                val unsigned = value.toInt() and 0xff
                hex[index * 2] = HEX[unsigned ushr 4]
                hex[index * 2 + 1] = HEX[unsigned and 0x0f]
            }
            return ContentFingerprint(String(hex))
        }
    }
}
