package com.markxailabs.markora.app

import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.db.DriveInboxCounts
import com.markxailabs.markora.drive.DriveAuth
import com.markxailabs.markora.drive.DriveAuthError
import com.markxailabs.markora.drive.DriveAuthState
import com.markxailabs.markora.drive.DriveInbox
import com.markxailabs.markora.plaud.PlaudAuthState
import com.markxailabs.markora.plaud.PlaudConnectResult
import com.markxailabs.markora.plaud.PlaudOAuth
import com.markxailabs.markora.plaud.PlaudTokenManager
import com.markxailabs.markora.settings.KeyPresence
import com.markxailabs.markora.settings.KeyTestClient
import com.markxailabs.markora.settings.Provider
import com.markxailabs.markora.settings.ProviderKeys
import com.markxailabs.markora.settings.SaveResult
import com.markxailabs.markora.settings.statusKind
import com.markxailabs.markora.ui.settings.AccountRow
import com.markxailabs.markora.ui.settings.AccountState
import com.markxailabs.markora.ui.settings.DriveRowState
import com.markxailabs.markora.ui.settings.KeyStatus
import com.markxailabs.markora.ui.settings.KeyStatusKind
import com.markxailabs.markora.ui.settings.ProviderKeyRow
import com.markxailabs.markora.ui.settings.SettingsActions
import com.markxailabs.markora.ui.settings.SettingsUiState
import com.markxailabs.markora.ui.settings.SyncDetails
import com.markxailabs.markora.ui.settings.WatchedFolderRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.nio.file.Path

/**
 * Settings' state holder (C-13): the provider key rows and their acts (save → test, test with its time,
 * replace, remove) over [ProviderKeys] and [KeyTestClient]; the key itself never enters state (D-28). The Plaud
 * account acts (connect, reconnect, disconnect) and auth-loss alerting (T-17): while Plaud reads NeedsReconnect
 * a lasting NEEDS_RECONNECT alert sits in [LibraryController.alerts] and on the platform's notifier; leaving
 * NeedsReconnect (a reconnect, or a disconnect) clears both. Disconnect touches no DAO and no vault method (D-02).
 * The Google Drive row (02-15, D-19): connect / reconnect / disconnect over the platform's [DriveAuth]; its
 * NeedsReconnect alert (DRIVE_ACCESS_REMOVED) is derived in [LibraryController.alerts] from the same state.
 */
class SettingsController(
    private val providerKeys: ProviderKeys,
    private val keyTester: KeyTestClient,
    private val plaudOAuth: PlaudOAuth,
    private val plaudAuth: PlaudTokenManager, // the production PlaudAuth: disconnect lives on it (C-06)
    private val library: LibraryController,
    private val alertNotifier: AlertNotifier,
    private val scope: CoroutineScope,
    private val clock: Clock,
    isMac: Boolean = false,
    /** The platform's Drive grant (D-19); null = this platform has no Drive yet → "Drive not configured". */
    private val driveAuth: DriveAuth? = null,
    /** DRIVE-BUILD: FALLBACK (02-17): "Import from Drive" and the watched folder both land in this ledger. */
    private val driveInbox: DriveInbox? = null,
    private val prefs: LocalPrefs? = null,
    /** The host's directory dialog (Mac); null = no watched folder on this host. */
    private val folderChooser: (() -> Path?)? = null,
    private val wake: suspend (WakeReason) -> Unit = {},
    /** AppGraph's SecretStore health: true while the last read answered Unavailable. */
    private val secretsUnavailable: StateFlow<Boolean> = MutableStateFlow(false),
    /** `TranscribeRequests.keyChanged`: the stored Deepgram key works, or is new and was not refused, so what was held for it goes on (D-06). */
    private val deepgramKeyWorks: suspend () -> Unit = {},
    /** The rule of D-05 looks at key and switch now: the two moments it keeps are the times of these acts. It must not throw. */
    private val judge: suspend () -> Unit = {},
) {
    private val keys = MutableStateFlow(Provider.entries.map { ProviderKeyRow(it, null, KeyStatus(KeyStatusKind.NO_KEY)) })

    /**
     * The stored key and what its row says change together, or a test that ends would speak about a key that is there no more
     * (ED-WR-04). Nothing in it waits for the network, so "Remove key" never waits for a test.
     */
    // ponytail: one for all providers; one each if a keychain that asks about the one should ever hold up the other.
    private val keyLock = Mutex()

    // "tested 2 min ago" moves on without any other change.
    private val ticks = flow {
        while (true) {
            emit(clock.nowMs())
            delay(60_000)
        }
    }

    /** Sync details (C-13, D-06): Plaud's total from the last complete list, the rest DB counts; null before any sync. */
    val syncDetails: StateFlow<SyncDetails?> = combine(library.syncState, library.plaudCounts) { st, counts ->
        counts?.let {
            SyncDetails(st?.lastRemoteCount, it.inLibrary, it.safe, it.noLongerListed, it.duplicatesHidden, st?.lastOutcome, st?.lastCompletedAtMs)
        }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    private val driveRow = driveAuth?.state?.map(::driveRowState) ?: flowOf(DriveRowState.NOT_CONFIGURED)

    // Only the folder's last segment ever reaches state (a home-directory path is never shown or logged).
    private val watched = MutableStateFlow(folderChooser?.let { WatchedFolderRow(prefs?.watchedFolder?.fileName?.toString()) })

    private val transcribesNew = MutableStateFlow(prefs?.transcribesNew(isMac) ?: false)

    /** The switch, and whether the next start would find it the other way round, because its change could not be stored. */
    private val switch = combine(transcribesNew, prefs?.refused ?: flowOf(0)) { on, refused ->
        on to (refused > 0 && prefs?.nextStartTranscribesNew(isMac) == !on)
    }

    val state: StateFlow<SettingsUiState> = combine(
        combine(keys, plaudAuth.state, library.plaudRegion, ticks, syncDetails) { k, auth, region, _, sync ->
            SettingsUiState(plaud = accountRow(auth, region), keys = k, isMac = isMac, nowMs = clock.nowMs(), syncDetails = sync)
        },
        driveRow,
        watched,
        // Null first: with a database that does not open, the keys and the switch still have to show.
        (if (driveInbox == null) emptyFlow<DriveInboxCounts?>() else library.surviving(driveInbox.counts)).onStart { emit(null) },
        switch,
    ) { s, drive, folder, files, (new, unsaved) ->
        s.copy(
            drive = drive, watchedFolder = folder, driveRefused = files?.rejected ?: 0, driveWaiting = files?.needsAttention ?: 0,
            transcribesNew = new, transcribesNewUnsaved = unsaved,
        )
    }.stateIn(
        scope,
        SharingStarted.Eagerly,
        SettingsUiState(
            AccountRow(AccountState.NOT_CONNECTED), keys.value, isMac, clock.nowMs(),
            drive = driveRowState(driveAuth?.state?.value), watchedFolder = watched.value, transcribesNew = transcribesNew.value,
        ),
    )

    val actions = SettingsActions(
        onConnectPlaud = ::connectPlaud,
        onReconnectPlaud = ::reconnectPlaud,
        onDisconnectPlaud = ::disconnectPlaud,
        onTestKey = ::testKey,
        onSaveKey = ::saveKey,
        onRemoveKey = ::removeKey,
        onConnectDrive = ::connectDrive,
        onReconnectDrive = ::reconnectDrive,
        onDisconnectDrive = ::disconnectDrive,
        onImportFromDrive = ::importFromDrive,
        onChooseWatchedFolder = ::chooseWatchedFolder,
        onTranscribeNew = ::setTranscribeNew,
    )

    // ponytail: single-flight by one Job; a second tap while the browser is open does nothing.
    @Volatile private var connecting: Job? = null
    @Volatile private var connectingDrive: Job? = null
    @Volatile private var importingDrive: Job? = null

    /** The first look at the store. A key act waits for it: what it read before the act must not be written over the act's outcome. */
    private val firstRead = scope.launch { Provider.entries.forEach { refresh(it) } }

    init {
        // A locked row offers no act, so it must leave that state by itself once the store answers again. It watches from here on:
        // the value of the start, taken after a refused act, would pass for such an answer.
        scope.launch(start = CoroutineStart.UNDISPATCHED) { secretsUnavailable.collect { locked -> if (!locked) Provider.entries.forEach { recheckLocked(it) } } }
        scope.launch { driveAuth?.restore() }
        // What the disk refused, as the user's no to sending, is tried again until it is there. Each refusal is a new number.
        scope.launch {
            prefs?.refused?.collectLatest {
                if (it > 0) {
                    delay(STORE_AGAIN_MS)
                    prefs.storeAgain()
                }
            }
        }
        scope.launch {
            var lost = false
            plaudAuth.state.collect { auth ->
                val now = auth == PlaudAuthState.NeedsReconnect
                if (now && !lost) {
                    library.raiseAlert(AppAlert(AlertKind.NEEDS_RECONNECT, null))
                    alertNotifier.notify(AppAlert(AlertKind.NEEDS_RECONNECT, null))
                } else if (!now && lost) {
                    library.clearAlert(AlertKind.NEEDS_RECONNECT)
                    alertNotifier.clear(AlertKind.NEEDS_RECONNECT)
                }
                lost = now
            }
        }
    }

    /**
     * "Connect Plaud": the browser sign-in (D-01). The outcome shows through [PlaudTokenManager.state]. A new grant
     * starts a sync, and frees the downloads that were waiting for it, as "Sync now" would (P3-WR-03).
     */
    fun connectPlaud() {
        if (connecting?.isActive == true) return
        connecting = scope.launch {
            val outcome = try {
                when (val r = plaudOAuth.connect()) {
                    PlaudConnectResult.Connected -> "CONNECTED"
                    is PlaudConnectResult.Rejected -> r.reason.name
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                "FAILED " + e::class.simpleName
            }
            AppLog.event("settings.plaud", "connect" to outcome)
            // Its own coroutine: [connecting] would otherwise stay active, and ignore a tap, until the downloads end.
            if (outcome == "CONNECTED") scope.launch { wake(WakeReason.SYNC_NOW) }
        }
    }

    /** "Reconnect Plaud": the same sign-in; a fresh grant replaces the lost one and clears the alert. */
    fun reconnectPlaud() = connectPlaud()

    /**
     * The confirmed button of "Disconnect Plaud?" (never the first tap): revoke + forget the grant. Every
     * recording, audio_blob row and vault file stays (D-02, D-28).
     */
    fun disconnectPlaud() {
        scope.launch {
            try {
                plaudAuth.disconnect()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.event("settings.plaud", "disconnect" to "FAILED", "error" to e::class.simpleName)
            }
        }
    }

    /** "Connect Google Drive": the browser sign-in (D-19). The outcome shows through [DriveAuth.state]. */
    fun connectDrive() {
        val auth = driveAuth ?: return
        if (connectingDrive?.isActive == true) return
        connectingDrive = scope.launch {
            val outcome = try {
                auth.connect()
                "CONNECTED"
            } catch (e: CancellationException) {
                throw e
            } catch (e: DriveAuthError) {
                e.reason
            } catch (e: Exception) {
                "FAILED " + e::class.simpleName
            }
            AppLog.event("settings.drive", "connect" to outcome)
            if (outcome == "CONNECTED") scope.launch { wake(WakeReason.IMPORT) } // picked files that waited for Drive
        }
    }

    /** "Reconnect Google Drive" (row or DRIVE_ACCESS_REMOVED banner): a fresh grant replaces the lost one. */
    fun reconnectDrive() = connectDrive()

    /** The confirmed button of "Disconnect Google Drive?": revoke + forget the grant. Nothing in Drive changes. */
    fun disconnectDrive() {
        val auth = driveAuth ?: return
        scope.launch {
            try {
                auth.disconnect()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.event("settings.drive", "disconnect" to "FAILED", "error" to e::class.simpleName)
            }
        }
    }

    /**
     * "Import from Drive" (DRIVE-BUILD: FALLBACK, D-18): the Picker, then the picked files through the Drive ledger
     * into the vault. Single-flight: a second tap while the Picker is open does nothing. Counts only in the log.
     */
    fun importFromDrive() {
        val auth = driveAuth ?: return
        val inbox = driveInbox ?: return
        if (importingDrive?.isActive == true) return
        importingDrive = scope.launch {
            val outcome = try {
                inbox.importPicked(auth).let { "OK imported=${it.imported} rejected=${it.rejected} attention=${it.needsAttention}" }
            } catch (e: CancellationException) {
                throw e
            } catch (e: DriveAuthError) {
                e.reason
            } catch (e: Exception) {
                "FAILED " + e::class.simpleName
            }
            AppLog.event("settings.drive", "import" to outcome)
        }
    }

    /**
     * "Choose watched folder…" (Mac, DRIVE-BUILD: FALLBACK): the host's directory dialog runs on the calling (UI)
     * thread; a chosen folder is kept in LocalPrefs and scanned at once by a wake, then on every wake (C-14).
     */
    fun chooseWatchedFolder() {
        val choose = folderChooser ?: return
        val dir = choose() ?: return
        prefs?.watchedFolder = dir
        watchedFolderScanned(readable = true)
        AppLog.event("settings.drive", "watchedFolder" to "SET")
        scope.launch { wake(WakeReason.IMPORT) }
    }

    /**
     * What the wake's scan found (P3-WR-16): while the chosen folder is missing or unreadable the row does not name it as
     * watched, so only "Choose watched folder…" shows. The choice is kept, and the folder is named again once it is back.
     */
    internal fun watchedFolderScanned(readable: Boolean) {
        if (folderChooser != null) watched.value = WatchedFolderRow(prefs?.watchedFolder?.takeIf { readable }?.fileName?.toString())
    }

    /** "Save and test key": stored only when it passes the save rule (the dialog already showed why not), then tested. */
    fun saveKey(p: Provider, raw: String) {
        keyAct(p) {
            keyLock.withLock {
                if (providerKeys.save(p, raw) != SaveResult.SAVED) return@keyAct
                if (p == Provider.DEEPGRAM) judge()
                refresh(p)
            }
            runTest(p, saved = true)
        }
    }

    fun testKey(p: Provider) {
        keyAct(p) { runTest(p) }
    }

    fun removeKey(p: Provider) {
        keyAct(p) {
            keyLock.withLock {
                providerKeys.remove(p)
                if (p == Provider.DEEPGRAM) judge()
                refresh(p)
            }
        }
    }

    /** "Transcribe new recordings on this device" (D-04). It says what begins by itself: what is on its way goes on, and every transcript stays. */
    fun setTranscribeNew(on: Boolean) {
        prefs?.transcribeNew = on
        transcribesNew.value = on
        scope.launch { judge() }
    }

    /**
     * Runs one key act. A store that refuses it (a locked Keychain, a Keystore that cannot be written) shows on the row,
     * with the key stored before still named (P3-WR-09). A store may refuse a write and still answer reads, so the row
     * is read once more after [REFUSED_SHOWN_MS], which gives its buttons back.
     */
    private fun keyAct(p: Provider, act: suspend () -> Unit) {
        scope.launch {
            firstRead.join()
            try {
                act()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.event("settings.key", "provider" to p, "error" to e::class.simpleName)
                setStatus(p, KeyStatus(KeyStatusKind.STORAGE_LOCKED))
                delay(REFUSED_SHOWN_MS)
                recheckLocked(p)
            }
        }
    }

    private suspend fun recheckLocked(p: Provider) = keyLock.withLock {
        if (keys.value.any { it.provider == p && it.status.kind == KeyStatusKind.STORAGE_LOCKED }) refresh(p)
    }

    /**
     * What is held for a key goes on after a test that says it works, and after every key that is [saved] now unless its test says
     * that it is refused (D-06). A wrong one that could not be tested costs a free 401, which holds the run again.
     */
    private suspend fun runTest(p: Provider, saved: Boolean = false) {
        val key = keyLock.withLock {
            val stored = providerKeys.read(p) ?: return refresh(p)
            setStatus(p, KeyStatus(KeyStatusKind.TESTING))
            stored
        }
        val result = keyTester.test(p, key)
        keyLock.withLock {
            val stored = providerKeys.read(p) ?: return refresh(p) // removed, or the store is locked now
            if (stored.reveal() != key.reveal()) return // replaced: the new one has a test of its own
            val works = result.statusKind in setOf(KeyStatusKind.WORKS, KeyStatusKind.LIMITED)
            if (p == Provider.DEEPGRAM && (works || saved && result.statusKind != KeyStatusKind.REJECTED)) deepgramKeyWorks()
            setStatus(p, KeyStatus(result.statusKind, clock.nowMs(), result))
        }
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

    internal companion object {
        const val REFUSED_SHOWN_MS = 30_000L
        const val STORE_AGAIN_MS = 30_000L

        /** No DriveAuth (or no client id in this build) reads "Drive not configured"; a locked store, "Keychain locked". */
        fun driveRowState(s: DriveAuthState?): DriveRowState = when (s) {
            null, DriveAuthState.NotConfigured -> DriveRowState.NOT_CONFIGURED
            DriveAuthState.Disconnected -> DriveRowState.NOT_CONNECTED
            DriveAuthState.Connected -> DriveRowState.CONNECTED
            DriveAuthState.NeedsReconnect -> DriveRowState.NEEDS_RECONNECT
            DriveAuthState.Unavailable -> DriveRowState.STORAGE_LOCKED
        }
    }

    // ponytail: no masked e-mail — get_current_user carries id + region only (C-06); the row shows the region.
    private fun accountRow(auth: PlaudAuthState, region: String?): AccountRow = when (auth) {
        is PlaudAuthState.Connected -> AccountRow(AccountState.CONNECTED, region = region)
        PlaudAuthState.Disconnected -> AccountRow(AccountState.NOT_CONNECTED)
        PlaudAuthState.NeedsReconnect -> AccountRow(AccountState.NEEDS_RECONNECT, region = region)
    }
}
