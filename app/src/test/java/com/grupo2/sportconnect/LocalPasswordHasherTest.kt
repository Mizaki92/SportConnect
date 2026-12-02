package com.grupo2.sportconnect

import com.grupo2.sportconnect.data.security.LocalPasswordHasher
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalPasswordHasherTest {
    @Test
    fun passwordDigestUsesUniqueSaltAndVerifiesOnlyMatchingPassword() {
        val firstDigest = LocalPasswordHasher.hash("Sport123")
        val secondDigest = LocalPasswordHasher.hash("Sport123")

        assertNotEquals(firstDigest.salt, secondDigest.salt)
        assertTrue(LocalPasswordHasher.verify("Sport123", firstDigest))
        assertFalse(LocalPasswordHasher.verify("incorrect", firstDigest))
    }
}
