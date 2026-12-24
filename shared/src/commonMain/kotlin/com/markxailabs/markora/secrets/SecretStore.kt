package com.markxailabs.markora.secrets

import kotlin.jvm.JvmInline

/**
 * Platform secure storage (C-09, D-26). Secrets never enter Room, LocalPrefs, logs, exceptions or UI state
 * beyond `•••• <last4>`. Actuals: Android Keystore (02-12), macOS Keychain (02-11); tests InMemorySecretStore.
 */
interface SecretStore {
    suspend fun get(key: SecretKey): SecretRead
    suspend fun put(key: SecretKey, value: String)
    suspend fun remove(key: SecretKey)
}

sealed interface SecretRead {
    data class Present(val value: Secret) : SecretRead
    data object Missing : SecretRead
    data object Unavailable : SecretRead
    data object Corrupt : SecretRead
}

/** Wraps a secret so it never prints: `toString()` is masked; only [reveal] returns the value. */
@JvmInline
value class Secret(private val raw: String) {
    fun reveal(): String = raw
    override fun toString(): String = "Secret(****)"
}

/** Names are the storage account / AAD strings: renaming one is a migration. */
enum class SecretKey { DEEPGRAM_KEY, ANTHROPIC_KEY, PLAUD_GRANT, OAUTH_PENDING_PLAUD, DRIVE_GRANT }
