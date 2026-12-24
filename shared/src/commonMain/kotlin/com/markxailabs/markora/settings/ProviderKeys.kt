package com.markxailabs.markora.settings

import com.markxailabs.markora.secrets.Secret
import com.markxailabs.markora.secrets.SecretKey
import com.markxailabs.markora.secrets.SecretRead
import com.markxailabs.markora.secrets.SecretStore

/** The provider registry (D-27): data, one row per provider. Voyage joins in Phase 6. */
enum class Provider(val secretKey: SecretKey, val label: String) {
    DEEPGRAM(SecretKey.DEEPGRAM_KEY, "Deepgram"),
    ANTHROPIC(SecretKey.ANTHROPIC_KEY, "Anthropic"),
}

/**
 * A finished key test (D-27), classified from the status line only. 429 and 5xx stay distinct from a network
 * failure so Settings can show the matching UI-SPEC line ("Test: 429" / "Test: 5xx"); all three still read
 * "Can't reach {Provider}" as the status word (the only word the contract has for them).
 */
enum class KeyTestResult { WORKS, LIMITED, REJECTED, UNREACHABLE, RATE_LIMITED, PROVIDER_ERROR }

enum class SaveResult {
    SAVED,

    /** Nothing but whitespace was pasted ("Paste a key first."). */
    EMPTY,

    /** Anything but printable ASCII, or longer than [ProviderKeys.MAX_KEY_LENGTH]: never stored, never sent (D-27). */
    MALFORMED,
}

/** What Settings may know about a stored key: never more than its last 4 characters (D-28, C-09). */
sealed interface KeyPresence {
    data object None : KeyPresence

    /** [last4] is empty when the key is too short for its last 4 to stay a small part of it. */
    data class Present(val last4: String) : KeyPresence

    /** The store is locked or unreachable (Mac keychain locked): never reported as "no key" (D-26). */
    data object StorageUnavailable : KeyPresence
}

/** Provider API keys live only in the [SecretStore] entries named by [Provider.secretKey] (D-26, C-09). */
class ProviderKeys(private val store: SecretStore) {
    suspend fun save(p: Provider, raw: String): SaveResult {
        val key = raw.trim()
        val verdict = check(key)
        if (verdict == SaveResult.SAVED) store.put(p.secretKey, key)
        return verdict
    }

    suspend fun last4(p: Provider): KeyPresence = when (val r = store.get(p.secretKey)) {
        is SecretRead.Present -> KeyPresence.Present(last4Of(r.value.reveal()))
        SecretRead.Missing -> KeyPresence.None
        SecretRead.Unavailable -> KeyPresence.StorageUnavailable
        // ponytail: an undecryptable entry is a lost key; the user adds it again, nothing else reads it.
        SecretRead.Corrupt -> KeyPresence.None
    }

    suspend fun remove(p: Provider) = store.remove(p.secretKey)

    /** For the key test only; null when there is no readable key. */
    internal suspend fun read(p: Provider): Secret? = (store.get(p.secretKey) as? SecretRead.Present)?.value

    companion object {
        const val MAX_KEY_LENGTH = 512
        private const val MIN_LENGTH_FOR_LAST4 = 12

        /**
         * The save rule, shared with the key entry dialog so its inline error matches what [save] refuses. A key is
         * sent as an HTTP header, so whitespace, control and non-ASCII characters (a pasted U+200B) are refused.
         */
        fun check(raw: String): SaveResult {
            val key = raw.trim()
            return when {
                key.isEmpty() -> SaveResult.EMPTY
                key.length > MAX_KEY_LENGTH || key.any { it !in '!'..'~' } -> SaveResult.MALFORMED
                else -> SaveResult.SAVED
            }
        }

        internal fun last4Of(key: String): String = if (key.length >= MIN_LENGTH_FOR_LAST4) key.takeLast(4) else ""
    }
}
