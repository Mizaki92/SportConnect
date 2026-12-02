package com.grupo2.sportconnect.data.security

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

internal data class PasswordDigest(
    val hash: String,
    val salt: String
)

internal object LocalPasswordHasher {
    private const val ITERATIONS = 120_000
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_LENGTH_BYTES = 16
    private val secureRandom = SecureRandom()

    fun hash(password: String): PasswordDigest {
        val salt = ByteArray(SALT_LENGTH_BYTES).also(secureRandom::nextBytes)
        return PasswordDigest(
            hash = derive(password, salt),
            salt = Base64.getEncoder().encodeToString(salt)
        )
    }

    fun verify(password: String, digest: PasswordDigest): Boolean {
        val salt = Base64.getDecoder().decode(digest.salt)
        val expected = Base64.getDecoder().decode(digest.hash)
        val actual = Base64.getDecoder().decode(derive(password, salt))
        return MessageDigest.isEqual(expected, actual)
    }

    private fun derive(password: String, salt: ByteArray): String {
        val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_LENGTH_BITS)
        return try {
            val derived = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec)
                .encoded
            Base64.getEncoder().encodeToString(derived)
        } finally {
            spec.clearPassword()
        }
    }
}
