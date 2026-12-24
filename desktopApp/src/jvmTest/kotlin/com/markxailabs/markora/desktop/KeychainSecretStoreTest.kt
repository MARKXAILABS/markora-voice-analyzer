package com.markxailabs.markora.desktop

import com.markxailabs.markora.core.Ids
import com.markxailabs.markora.secrets.Secret
import com.markxailabs.markora.secrets.SecretKey
import com.markxailabs.markora.secrets.SecretRead
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs

/**
 * C-09 Mac against the real login Keychain (D-26, T-05). macOS only: off macOS every case skips, and under
 * REQUIRE_MACOS_AUDIO=1 it fails instead (T-19). Items live under a fresh test-only service per test class
 * instance, never the app's real services, and the after-hook removes every one of them.
 */
class KeychainSecretStoreTest {
    private val service = "com.markxailabs.markora.test.${Ids.newV7()}"
    private var store: KeychainSecretStore? = null

    private fun store() = store!!

    @BeforeTest
    fun setUp() {
        requireMacOs()
        store = KeychainSecretStore(service)
    }

    @AfterTest
    fun tearDown() = runBlocking<Unit> {
        val s = store ?: return@runBlocking
        for (k in SecretKey.entries) s.remove(k)
        for (k in SecretKey.entries) assertEquals(SecretRead.Missing, s.get(k), "test item left behind")
    }

    private fun read(k: SecretKey): String = runBlocking { assertIs<SecretRead.Present>(store().get(k)).value.reveal() }

    @Test
    fun roundTrip() = runBlocking<Unit> {
        val value = "rt-value ünïcødé {\"json\":1}" // pragma: allowlist secret (test value, not a credential)
        store().put(SecretKey.DEEPGRAM_KEY, value)
        assertEquals(value, read(SecretKey.DEEPGRAM_KEY))
        assertEquals(SecretRead.Missing, store().get(SecretKey.ANTHROPIC_KEY)) // accounts are separate
    }

    @Test
    fun missingReadsMissing() = runBlocking<Unit> {
        assertEquals(SecretRead.Missing, store().get(SecretKey.PLAUD_GRANT))
        store().remove(SecretKey.PLAUD_GRANT) // removing an absent item is not an error
        assertEquals(SecretRead.Missing, store().get(SecretKey.PLAUD_GRANT))
    }

    @Test
    fun updateOverwrites() = runBlocking<Unit> {
        store().put(SecretKey.OAUTH_PENDING_PLAUD, "first")
        store().put(SecretKey.OAUTH_PENDING_PLAUD, "second-longer-value") // errSecDuplicateItem → SecItemUpdate
        assertEquals("second-longer-value", read(SecretKey.OAUTH_PENDING_PLAUD))
        store().remove(SecretKey.OAUTH_PENDING_PLAUD)
        assertEquals(SecretRead.Missing, store().get(SecretKey.OAUTH_PENDING_PLAUD))
    }

    @Test
    fun toStringRedacted() = runBlocking<Unit> {
        assertEquals("Secret(****)", Secret("visible-raw").toString())
        store().put(SecretKey.ANTHROPIC_KEY, "visible-raw")
        val r = store().get(SecretKey.ANTHROPIC_KEY)
        assertFalse("visible-raw" in r.toString(), "a read prints its value")
    }
}
