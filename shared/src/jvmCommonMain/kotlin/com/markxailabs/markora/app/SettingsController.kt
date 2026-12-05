package com.markxailabs.markora.app

import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.plaud.PlaudAuth
import com.markxailabs.markora.plaud.PlaudAuthState
import com.markxailabs.markora.plaud.PlaudOAuth
import com.markxailabs.markora.settings.KeyPresence
import com.markxailabs.markora.settings.KeyTestClient
import com.markxailabs.markora.settings.Provider
import com.markxailabs.markora.settings.ProviderKeys
import com.markxailabs.markora.settings.SaveResult
import com.markxailabs.markora.settings.statusKind
import com.markxailabs.markora.ui.settings.AccountRow
import com.markxailabs.markora.ui.settings.AccountState
import com.markxailabs.markora.ui.settings.KeyStatus
import com.markxailabs.markora.ui.settings.KeyStatusKind
import com.markxailabs.markora.ui.settings.ProviderKeyRow
import com.markxailabs.markora.ui.settings.SettingsActions
import com.markxailabs.markora.ui.settings.SettingsUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Settings' state holder (C-13). This plan: the provider key rows and their acts (save → test, test with its
 * time, replace, remove) over [ProviderKeys] and [KeyTestClient]; the key itself never enters state (D-28).
 * 02-20 adds the Plaud account acts and auth-loss alerting to this class ([plaudOAuth], [library] and
 * [alertNotifier] are wired now so that change touches no constructor).
 */
class SettingsController(
    private val providerKeys: ProviderKeys,
    private val keyTester: KeyTestClient,
    @Suppress("unused") private val plaudOAuth: PlaudOAuth,
    plaudAuth: PlaudAuth,
    @Suppress("unused") private val library: LibraryController,
    @Suppress("unused") private val alertNotifier: AlertNotifier,
    private val scope: CoroutineScope,
    private val clock: Clock,
    isMac: Boolean = false,
) {
    private val keys = MutableStateFlow(Provider.entries.map { ProviderKeyRow(it, null, KeyStatus(KeyStatusKind.NO_KEY)) })

    // "tested 2 min ago" moves on without any other change.
    private val ticks = flow {
        while (true) {
            emit(clock.nowMs())
            delay(60_000)
        }
    }

    val state: StateFlow<SettingsUiState> = combine(keys, plaudAuth.state, ticks) { k, auth, _ ->
        SettingsUiState(plaud = accountRow(auth), keys = k, isMac = isMac, nowMs = clock.nowMs())
    }.stateIn(scope, SharingStarted.Eagerly, SettingsUiState(AccountRow(AccountState.NOT_CONNECTED), keys.value, isMac, clock.nowMs()))

    val actions = SettingsActions(
        onTestKey = ::testKey,
        onSaveKey = ::saveKey,
        onRemoveKey = ::removeKey,
    )

    init {
        scope.launch { Provider.entries.forEach { refresh(it) } }
    }

    /** "Save and test key": stored only when it passes the save rule (the dialog already showed why not), then tested. */
    fun saveKey(p: Provider, raw: String) {
        scope.launch {
            if (providerKeys.save(p, raw) == SaveResult.SAVED) {
                refresh(p)
                runTest(p)
            }
        }
    }

    fun testKey(p: Provider) {
        scope.launch { runTest(p) }
    }

    fun removeKey(p: Provider) {
        scope.launch {
            providerKeys.remove(p)
            refresh(p)
        }
    }

    private suspend fun runTest(p: Provider) {
        val key = providerKeys.read(p) ?: return refresh(p)
        setStatus(p, KeyStatus(KeyStatusKind.TESTING))
        val result = keyTester.test(p, key)
        setStatus(p, KeyStatus(result.statusKind, clock.nowMs(), result))
    }

    /** Presence only (last 4 at most); a locked store reads as locked, never as "no key" (D-26). */
    private suspend fun refresh(p: Provider) {
        val row = when (val presence = providerKeys.last4(p)) {
            is KeyPresence.Present -> ProviderKeyRow(p, presence.last4, KeyStatus(KeyStatusKind.NOT_TESTED))
            KeyPresence.None -> ProviderKeyRow(p, null, KeyStatus(KeyStatusKind.NO_KEY))
            KeyPresence.StorageUnavailable -> ProviderKeyRow(p, null, KeyStatus(KeyStatusKind.STORAGE_LOCKED))
        }
        keys.update { rows -> rows.map { if (it.provider == p) row else it } }
    }

    private fun setStatus(p: Provider, status: KeyStatus) {
        keys.update { rows -> rows.map { if (it.provider == p) it.copy(status = status) else it } }
    }

    private fun accountRow(auth: PlaudAuthState): AccountRow = when (auth) {
        is PlaudAuthState.Connected -> AccountRow(AccountState.CONNECTED)
        PlaudAuthState.Disconnected -> AccountRow(AccountState.NOT_CONNECTED)
        PlaudAuthState.NeedsReconnect -> AccountRow(AccountState.NEEDS_RECONNECT)
    }
}
