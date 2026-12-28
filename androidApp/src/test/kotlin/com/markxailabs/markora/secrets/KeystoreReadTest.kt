package com.markxailabs.markora.secrets

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.security.InvalidKeyException
import java.security.KeyStoreException
import java.security.ProviderException
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import javax.crypto.IllegalBlockSizeException

/**
 * P1-WR-11: only an entry that can never be read again is Corrupt, because the app then asks the user to reconnect. A
 * Keystore that did not answer is Unavailable: the secret is still there. The real Keystore needs a device.
 */
class KeystoreReadTest {
    private val present = SecretRead.Present(Secret("v"))
    private var attempts = 0

    /** Each attempt takes the next answer; a Throwable is thrown. */
    private fun read(vararg answers: Any): SecretRead = runBlocking {
        attempts = 0
        readFromKeystore(retryAfterMs = 1) {
            when (val a = answers[minOf(attempts++, answers.size - 1)]) {
                is Throwable -> throw a
                else -> a as SecretRead
            }
        }
    }

    @Test
    fun aKeystoreThatDoesNotAnswerIsUnavailable() {
        for (e in listOf(
            UnrecoverableKeyException("busy"), // getKey
            KeyStoreException("busy"),
            InvalidKeyException("busy"), // Cipher.init
            IllegalBlockSizeException("busy"), // doFinal wraps the Keystore's own error in this one
            ProviderException("busy"), // unchecked: it used to leave get()
        )) {
            assertEquals(e.javaClass.simpleName, SecretRead.Unavailable, read(e))
            assertEquals("tried once more", 2, attempts)
        }
    }

    @Test
    fun aShortHiccupIsNotSeen() {
        assertEquals(present, read(KeyStoreException("busy"), present))
        assertEquals(present, read(ProviderException("busy"), present))
        assertEquals("the provider would not open", present, read(SecretRead.Unavailable, present))
    }

    @Test
    fun anEntryThatCanNeverBeReadIsCorruptAtOnce() {
        assertEquals(SecretRead.Corrupt, read(AEADBadTagException("tag")))
        assertEquals(1, attempts)
        assertEquals("no key, bad base64, short blob", SecretRead.Corrupt, read(SecretRead.Corrupt))
        assertEquals(1, attempts)
    }

    @Test
    fun aReadableEntryIsReadOnce() {
        assertEquals(present, read(present))
        assertEquals(1, attempts)
    }
}
