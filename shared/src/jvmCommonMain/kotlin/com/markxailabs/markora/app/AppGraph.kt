package com.markxailabs.markora.app

import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.core.Hlc
import com.markxailabs.markora.core.SystemClock
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.db.openVaultDatabase
import com.markxailabs.markora.drive.DriveAuthState
import com.markxailabs.markora.drive.DriveClient
import com.markxailabs.markora.drive.DriveInbox
import com.markxailabs.markora.importer.Importer
import com.markxailabs.markora.jobs.JobKind
import com.markxailabs.markora.jobs.JobRunner
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.plaud.PlaudMcpClient
import com.markxailabs.markora.plaud.PlaudOAuth
import com.markxailabs.markora.plaud.PlaudSource
import com.markxailabs.markora.plaud.PlaudTokenManager
import com.markxailabs.markora.secrets.SecretKey
import com.markxailabs.markora.secrets.SecretRead
import com.markxailabs.markora.secrets.SecretStore
import com.markxailabs.markora.settings.KeyTestClient
import com.markxailabs.markora.settings.ProviderKeys
import com.markxailabs.markora.sync.SyncEngine
import com.markxailabs.markora.transcribe.Assembler
import com.markxailabs.markora.transcribe.DeepgramClient
import com.markxailabs.markora.transcribe.Ledger
import com.markxailabs.markora.transcribe.PartGate
import com.markxailabs.markora.transcribe.TranscribeJob
import com.markxailabs.markora.transcribe.TranscribeRequests
import com.markxailabs.markora.vault.DownloadJob
import com.markxailabs.markora.vault.VaultStore
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** Why the app woke up (D-30): every source ends in the same [AppGraph.wake]. */
enum class WakeReason { APP_OPEN, SYNC_NOW, TIMER, WORKER, IMPORT }

/**
 * The whole app, wired by hand (D-29, C-02): no DI framework. Hosts call only [create] (so neither depends on an
 * engine artifact); tests pass a MockEngine to the constructor. Everything is built once per process.
 */
class AppGraph(
    val platform: PlatformServices,
    engine: HttpClientEngine,
    private val scope: CoroutineScope,
    val clock: Clock,
    partGate: PartGate = PartGate.OPEN,
) {
    val db: VaultDatabase = openVaultDatabase(platform.dataDir.resolve("vault.db"))
    val vault = VaultStore(platform.dataDir, clock)
    val http = HttpClients(engine)
    val prefs = LocalPrefs(platform.dataDir)

    /** Every graph-owned secret read goes through this, so a locked keychain is seen wherever it happens (D-26). */
    private val secrets = HealthTrackingSecretStore(platform.secretStore)

    /** True while the last SecretStore read answered Unavailable (KEYCHAIN_LOCKED on the Mac). */
    val secretsUnavailable: StateFlow<Boolean> = secrets.unavailable

    val plaudAuth = PlaudTokenManager(http, secrets, clock)
    val plaudOAuth = PlaudOAuth(http, secrets, platform.authBrowser, plaudAuth, clock)
    val plaudSource: PlaudSource = PlaudMcpClient(http, plaudAuth)
    val syncEngine = SyncEngine(db, plaudSource, clock)
    val jobRunner = JobRunner(
        db,
        mapOf(JobKind.DOWNLOAD_AUDIO to DownloadJob(db, vault, plaudSource, http, clock)),
        clock,
        freeBytes = vault::freeBytes,
    )
    val importer = Importer(vault, db, platform.decodeCheck, clock, scope)
    val providerKeys = ProviderKeys(secrets)
    val keyTester = KeyTestClient(http)

    /** GET-only Drive v3 over the platform's grant (C-14); null when the platform has no Drive. */
    val driveClient: DriveClient? = platform.driveAuth?.let { DriveClient(http, it) }

    /** The ledger-driven Drive import (C-14, 02-17), shared by every DRIVE-BUILD variant; null without Drive. */
    val driveInbox: DriveInbox? = driveClient?.let { DriveInbox(it, importer, db.driveInboxDao(), clock) }
    private val lastHlc = AtomicReference<String?>(null)

    /** The next HLC stamp for a user edit on this device (C-03): monotonic within the process, ordered by wall time across. */
    fun nextHlc(): String = lastHlc.updateAndGet { Hlc.next(it, clock.nowMs(), prefs.deviceId) }!!

    private val ledger = Ledger(db, clock, prefs.deviceId)
    private val deepgram = DeepgramClient(http, providerKeys)

    /** The transcription lane's own runner (D-01): it claims no download, and [jobRunner] claims no transcript. */
    val transcribeRunner = JobRunner(
        db,
        mapOf(
            JobKind.TRANSCRIBE to TranscribeJob(
                db, vault, deepgram, ledger, Assembler(db, ledger, clock, ::nextHlc), clock, partGate,
            ),
        ),
        clock,
    )

    /** Asking for a transcript and what ends a hold (#c-08-requests): the only things that start the lane so far. */
    val transcripts = TranscribeRequests(
        db, clock, prefs.deviceId, wake = { scope.launch { wakeTranscribe() } }, httpVersion = { deepgram.httpVersion },
        ledger = ledger,
    )

    /** The transcript of the open recording. [library] is built after it, so the way back to the player is a lambda. */
    val transcript: TranscriptController = TranscriptController(db, scope, transcripts) { id, player, atMs -> library.goTo(id, player, atMs) }

    val library: LibraryController = LibraryController(
        db, vault, importer, scope, clock, ::wake, syncEngine.lastFailure, prefs, ::nextHlc,
        isMac = platform.isMac,
        secretsUnavailable = secretsUnavailable,
        driveState = platform.driveAuth?.state,
        transcript = transcript,
    )
    val settings = SettingsController(
        providerKeys, keyTester, plaudOAuth, plaudAuth, library, platform.alertNotifier, scope, clock,
        isMac = platform.isMac,
        driveAuth = platform.driveAuth,
        driveInbox = driveInbox,
        prefs = prefs,
        folderChooser = platform.folderChooser,
        wake = ::wake,
        secretsUnavailable = secretsUnavailable,
    )

    private val wakeMutex = Mutex()
    private val pending = AtomicBoolean(false)

    @Volatile private var started = false

    /**
     * One pass (D-30, T-02-08-3): on the first wake the vault startup check, the clearing of a killed app's import
     * copies and the Phase-1 import adoption run once; then one sync if Plaud was ever connected, then the due jobs. Concurrent wakes coalesce: a wake that
     * arrives while one runs only marks [pending], and the running pass goes round once more, so no reason is
     * lost and sync never runs twice at once. Each step fails alone (P3-WR-07): it is logged by class name, the
     * later steps still run, and nothing escapes (a wake comes from a timer, a worker or a tap: there is nobody
     * to throw to). A startup step that failed is tried again on the next wake.
     *
     * The pass runs in the app's scope and the caller only waits for it: Android cancels the worker's wake after
     * 9 minutes, and a pass cancelled with it would strand its download under a live lease and lose [pending].
     */
    suspend fun wake(reason: WakeReason) {
        scope.async {
            // Here, not in the pass: a wake that joins a running pass has no pass of its own to carry its reason.
            if (reason == WakeReason.SYNC_NOW) step(reason, "runNow") { db.jobDao().runNow(jobRunner.kinds, clock.nowMs()) }
            // For an opening only, because each one asks Deepgram again about a run without credit (#c-08-requests).
            if (reason == WakeReason.APP_OPEN) step(reason, "appOpened") { transcripts.appOpened() }
            pending.set(true)
            while (pending.get() && wakeMutex.tryLock()) {
                try {
                    while (pending.getAndSet(false)) runOnce(reason)
                } finally {
                    wakeMutex.unlock()
                }
            }
        }.await()
    }

    /**
     * [wake], but the caller waits until no pass is running and none is pending: Android's worker must hold its
     * run time while a pass it joined is still downloading (P1-WR-01). Cancelling the caller leaves the pass running.
     */
    suspend fun wakeAndWait(reason: WakeReason) {
        scope.async {
            pending.set(true)
            do wakeMutex.withLock { while (pending.getAndSet(false)) runOnce(reason) } while (pending.get())
        }.await()
    }

    private val transcribeMutex = Mutex()
    private val transcribePending = AtomicBoolean(false)

    /** Written and read under [transcribeMutex] only. */
    private var transcribeStarted = false

    /**
     * The transcription lane alone (D-01, #c-07-lane): no Plaud sync, no Drive step, no account check, and its own mutex, so
     * neither lane waits for the other. As with [wake], a call that finds a pass running makes that pass go round once more.
     *
     * Its first pass begins with the startup sweep. When that fails, nothing runs and the next wake tries it again; once a pass
     * has started it never runs again, or it would call a live request lost.
     *
     * Not here yet: its timer, its part in [wakeAndWait] and in a [wake] that is no opening of the app, and the seed of
     * [nextHlc] (03-07).
     */
    suspend fun wakeTranscribe() {
        scope.async {
            transcribePending.set(true)
            while (transcribePending.get() && transcribeMutex.tryLock()) {
                try {
                    while (transcribePending.getAndSet(false)) step("TRANSCRIBE", "transcripts") {
                        if (!transcribeStarted) ledger.sweepAtStartup()
                        transcribeStarted = true
                        transcribeRunner.runDue()
                    }
                } finally {
                    transcribeMutex.unlock()
                }
            }
        }.await()
    }

    private val nextWake = AtomicReference<Job?>(null)

    /**
     * Nothing else wakes the app when a retry's backoff runs out, or the lease of a job whose runner was killed
     * (C-05), so the download sat until the next tap or background sync. One timer wakes it for the earliest of
     * them; every pass sets it afresh, so an earlier time always replaces a later one.
     */
    private suspend fun armNextWake() {
        val at = db.jobDao().nextWakeAt(jobRunner.kinds)
        val next = at?.let {
            scope.launch(start = CoroutineStart.LAZY) {
                delay(wakeDelayMs(at, clock.nowMs()))
                nextWake.compareAndSet(coroutineContext[Job], null) // the pass it starts must not cancel this wake
                wake(WakeReason.TIMER)
            }
        }
        nextWake.getAndSet(next)?.cancel()
        next?.start()
    }

    private suspend fun runOnce(reason: WakeReason) {
        if (!started) {
            val lost = step(reason, "startupCheck") { vault.startupCheck(db) }
            val swept = step(reason, "staging") { importer.discardAbandonedCopies() } // before anything needs the space
            val adopted = step(reason, "legacy") { importer.adoptLegacyImports(platform.dataDir.resolve("import")).outcomes.size }
            started = lost != null && swept != null && adopted != null
            if (started) AppLog.event("wake.start", "lost" to lost, "legacy" to adopted)
        }
        step(reason, "sync") {
            // Missing = never connected; Unavailable = a locked keychain, which has its own alert. A Corrupt grant is a
            // lost sign-in: the sync asks the token manager for it, which raises NeedsReconnect (T-17).
            val grant = secrets.get(SecretKey.PLAUD_GRANT)
            if (grant is SecretRead.Present || grant is SecretRead.Corrupt) {
                library.syncStarted()
                try {
                    syncEngine.syncOnce() // every outcome lands in sync_state, which the library reads
                } finally {
                    library.syncFinished()
                }
            }
        }
        // The queued downloads belong to the bound account: another one is never asked for their files.
        if (syncEngine.lastFailure.value?.errorKind != SyncEngine.DIFFERENT_ACCOUNT) {
            step(reason, "downloads") {
                try {
                    jobRunner.runDue()
                } finally {
                    armNextWake() // also when the run ends on an error, which leaves its own jobs leased
                }
            }
        }
        driveInbox?.let { runDriveInbox(reason, it) }
    }

    /** Runs one step of a pass; null when it failed (logged by class name only). [reason] is a [WakeReason] or a lane's name. */
    private suspend fun <T : Any> step(reason: Any, name: String, block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AppLog.event("wake", "reason" to reason, "step" to name, "error" to e::class.simpleName)
        null
    }

    /**
     * DRIVE-BUILD: FALLBACK (C-14) on every wake, after sync and the downloads: the watched Drive-for-desktop folder
     * (when one is chosen) is scanned, and picked Drive files left unsettled are retried while Drive is connected.
     * Per-file failures become NEEDS_ATTENTION rows inside the inbox; anything else is logged and never fails the wake.
     */
    private suspend fun runDriveInbox(reason: WakeReason, inbox: DriveInbox) {
        prefs.watchedFolder?.let { dir ->
            step(reason, "watchedFolder") {
                try {
                    inbox.scanLocalFolder(dir).also { settings.watchedFolderScanned(readable = true) }
                } catch (e: IOException) {
                    settings.watchedFolderScanned(readable = false)
                    throw e
                }
            }
        }
        val auth = platform.driveAuth ?: return
        step(reason, "drive") {
            if (auth.state.value == DriveAuthState.Unavailable) auth.restore() // the Keychain may be unlocked by now (P3-WR-17)
            if (auth.state.value == DriveAuthState.Connected) inbox.retryPending()
        }
    }

    companion object {
        /** What the hosts call: the production HTTP engine stays inside :shared (C-02, T-02-08-2). [partGate]: #c-07-lane. */
        fun create(
            platform: PlatformServices,
            scope: CoroutineScope,
            clock: Clock = SystemClock,
            partGate: PartGate = PartGate.OPEN,
        ): AppGraph = AppGraph(platform, OkHttp.create(), scope, clock, partGate)

        /**
         * A second past [atMs]. A job already due (its backoff ran out during the pass that had tried it) waits one
         * base backoff, so a database that keeps refusing writes cannot make the app sync in a tight loop.
         */
        internal fun wakeDelayMs(atMs: Long, nowMs: Long): Long =
            if (atMs > nowMs) atMs - nowMs + 1_000 else JobRunner.BASE_BACKOFF_MS
    }
}

/**
 * A pass-through [SecretStore] that remembers whether the last read could reach the store (D-26): Unavailable sets
 * [unavailable]; Present, Missing or Corrupt (the store answered) clears it. Writes and removes pass through untouched.
 */
class HealthTrackingSecretStore(private val inner: SecretStore) : SecretStore {
    private val _unavailable = MutableStateFlow(false)
    val unavailable: StateFlow<Boolean> = _unavailable.asStateFlow()

    override suspend fun get(key: SecretKey): SecretRead = inner.get(key).also { _unavailable.value = it is SecretRead.Unavailable }

    override suspend fun put(key: SecretKey, value: String) = inner.put(key, value)

    override suspend fun remove(key: SecretKey) = inner.remove(key)
}
