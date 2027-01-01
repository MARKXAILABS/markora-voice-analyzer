package com.markxailabs.markora.app

import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.core.HlcStamps
import com.markxailabs.markora.core.SystemClock
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.db.openVaultDatabase
import com.markxailabs.markora.drive.DriveAuthState
import com.markxailabs.markora.drive.DriveClient
import com.markxailabs.markora.drive.DriveInbox
import com.markxailabs.markora.importer.Importer
import com.markxailabs.markora.jobs.JobHandler
import com.markxailabs.markora.jobs.JobKind
import com.markxailabs.markora.jobs.JobOutcome
import com.markxailabs.markora.jobs.JobRunner
import com.markxailabs.markora.jobs.JobState
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.plaud.PlaudMcpClient
import com.markxailabs.markora.plaud.PlaudOAuth
import com.markxailabs.markora.plaud.PlaudSource
import com.markxailabs.markora.plaud.PlaudTokenManager
import com.markxailabs.markora.secrets.SecretKey
import com.markxailabs.markora.secrets.SecretRead
import com.markxailabs.markora.secrets.SecretStore
import com.markxailabs.markora.settings.KeyTestClient
import com.markxailabs.markora.settings.Provider
import com.markxailabs.markora.settings.ProviderKeys
import com.markxailabs.markora.sync.SyncEngine
import com.markxailabs.markora.transcribe.Assembler
import com.markxailabs.markora.transcribe.AutoTranscribe
import com.markxailabs.markora.transcribe.DeepgramClient
import com.markxailabs.markora.transcribe.Ledger
import com.markxailabs.markora.transcribe.PartGate
import com.markxailabs.markora.transcribe.TranscribeJob
import com.markxailabs.markora.transcribe.TranscribeRequests
import com.markxailabs.markora.ui.settings.KeyStatusKind
import com.markxailabs.markora.vault.DownloadJob
import com.markxailabs.markora.vault.VaultStore
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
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
    private val download = DownloadJob(db, vault, plaudSource, http, clock)
    val jobRunner = JobRunner(
        db,
        mapOf(JobKind.DOWNLOAD_AUDIO to JobHandler { job -> download.run(job).also { if (it is JobOutcome.Done) judge("DOWNLOAD") } }),
        clock,
        freeBytes = vault::freeBytes,
    )
    val importer = Importer(vault, db, platform.decodeCheck, clock, scope, onImported = { judge("IMPORT") })
    val providerKeys = ProviderKeys(secrets)
    val keyTester = KeyTestClient(http)

    /** GET-only Drive v3 over the platform's grant (C-14); null when the platform has no Drive. */
    val driveClient: DriveClient? = platform.driveAuth?.let { DriveClient(http, it) }

    /** The ledger-driven Drive import (C-14, 02-17), shared by every DRIVE-BUILD variant; null without Drive. */
    val driveInbox: DriveInbox? = driveClient?.let { DriveInbox(it, importer, db.driveInboxDao(), clock) }
    private val stamps = HlcStamps(clock, prefs.deviceId, db.transcriptDao()::greatestHlc)

    /** The next HLC stamp for an edit on this device (C-03). Everything that stamps comes here and waits for the seed (#c-07-lane). */
    suspend fun nextHlc(): String = stamps.next()

    private val ledger = Ledger(db, clock, prefs.deviceId)
    private val deepgram = DeepgramClient(http, providerKeys)

    /**
     * When the host ends this process, by [clock]: what the last [wakeAndWait] was told, until a [wake] from the app's screens.
     * Neither app tells it one: the Mac has no end, and Android's rule is [com.markxailabs.markora.transcribe.AndroidGate].
     */
    @Volatile private var hostDeadlineMs: Long? = null

    /**
     * The deadline first, because the host's gate may write down money for a part that then would not start. It stays in force
     * after [wakeAndWait] has returned, or the lane's timer would start a part in a process that Android is about to stop. A
     * minute after it has passed it is over: a process that still runs then is one that nobody ended.
     */
    private val laneGate = PartGate { uploadMs ->
        val now = clock.nowMs()
        PartGate.enoughTime(hostDeadlineMs?.takeIf { now < it + DEADLINE_OVER_MS }, now) && partGate.mayStart(uploadMs)
    }

    /** The transcription lane's own runner (D-01): it claims no download, and [jobRunner] claims no transcript. */
    val transcribeRunner = JobRunner(
        db,
        mapOf(
            JobKind.TRANSCRIBE to TranscribeJob(
                db, vault, deepgram, ledger, Assembler(db, ledger, clock, ::nextHlc), clock, laneGate,
            ),
        ),
        clock,
    )

    /** Asking for a transcript and what ends a hold (#c-08-requests). Each act starts the lane and does not wait for it. */
    val transcripts = TranscribeRequests(
        db, clock, prefs.deviceId, wake = { scope.launch { wakeTranscribe() } }, httpVersion = { deepgram.httpVersion },
        ledger = ledger, nextHlc = ::nextHlc,
    )

    /** What goes to Deepgram without a tap (D-04, D-05), and the list of what waits for one. */
    val autoTranscribe = AutoTranscribe(
        db, clock, prefs.deviceId, prefs, platform.isMac, { providerKeys.last4(Provider.DEEPGRAM) }, transcripts::request,
    )

    /** How many passes of the rule have ended: each may have held a recording back, which no row of the database says. */
    private val judged = MutableStateFlow(0)

    /** One pass of the rule. It fails alone: a download, an import or a key that is saved ends as it would without it. */
    private suspend fun judge(reason: String): Boolean =
        (step(reason, "autoTranscribe") { autoTranscribe.pass(); true } ?: false).also { judged.update { it + 1 } }

    /** The transcript of the open recording. [library] is built after it, so the way back to the player is a lambda. */
    val transcript: TranscriptController = TranscriptController(
        db, scope, transcripts, clock, flow { emitAll(cardSetup()) },
        playFrom = { id, player, atMs -> library.goTo(id, player, atMs, play = true) },
        kept = prefs,
    ) { id, player, atMs -> library.goTo(id, player, atMs) }

    /** Asked for when a recording is open: [settings] is built last. A locked store is not a missing key (D-26). */
    private fun cardSetup() = settings.state.map { s ->
        CardSetup(
            hasKey = s.keys.none { it.provider == Provider.DEEPGRAM && it.status.kind == KeyStatusKind.NO_KEY },
            transcribesNew = s.transcribesNew,
            isMac = platform.isMac,
        )
    }.distinctUntilChanged()

    val library: LibraryController = LibraryController(
        db, vault, importer, scope, clock, ::wake, syncEngine.lastFailure, prefs, ::nextHlc,
        isMac = platform.isMac,
        secretsUnavailable = secretsUnavailable,
        driveState = platform.driveAuth?.state,
        transcript = transcript,
        autoTranscribe = autoTranscribe,
        tryHeldAgain = transcripts::tryNow,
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
        deepgramKeyWorks = { step("SETTINGS", "keyChanged") { transcripts.keyChanged() } },
        judge = { judge("SETTINGS") },
    )

    init {
        // For the library's banners about the key and the old recordings. Every save, removal and switch ends in a pass; before the
        // first one nothing is known. A store that is unlocked later answers then (D-26).
        scope.launch {
            combine(settings.state.map { it.transcribesNew }.distinctUntilChanged(), secretsUnavailable, judged) { on, _, passes -> on.takeIf { passes > 0 } }
                .filterNotNull()
                .collect { on -> step("BANNERS", "key") { library.judged(providerKeys.last4(Provider.DEEPGRAM), on) } }
        }
    }

    /**
     * One lane (D-01, #c-07-lane): the jobs of its own [runner], one pass at a time, and a timer for them. The two lanes share
     * the table and nothing else, so neither waits for the other or fails with it.
     */
    private inner class Lane(private val runner: JobRunner, private val wakeForTimer: suspend () -> Unit) {
        private val mutex = Mutex()
        private val pending = AtomicBoolean(false)
        private val nextWake = AtomicReference<Job?>(null)

        /** Concurrent calls coalesce: one that finds a pass running only marks [pending], and that pass goes round once more. */
        suspend fun run(pass: suspend () -> Unit) {
            pending.set(true)
            while (pending.get() && mutex.tryLock()) {
                try {
                    while (pending.getAndSet(false)) pass()
                } finally {
                    mutex.unlock()
                }
            }
        }

        /** [run], but it returns only when no pass is running and none is pending. */
        suspend fun runAndWait(pass: suspend () -> Unit) {
            pending.set(true)
            do mutex.withLock { while (pending.getAndSet(false)) pass() } while (pending.get())
        }

        /** The due jobs, after [first]. The timer is set also when this ends on an error, which leaves its own jobs leased. */
        suspend fun runJobs(first: suspend () -> Unit = {}) {
            try {
                first()
                runner.runDue()
            } finally {
                armNextWake()
            }
        }

        /**
         * Nothing else wakes the app when a retry's backoff runs out, or the lease of a job whose runner was killed
         * (C-05), so the job sat until the next tap or background sync. One timer wakes it for the earliest of
         * them; every pass sets it afresh, so an earlier time always replaces a later one.
         */
        private suspend fun armNextWake() {
            val at = db.jobDao().nextWakeAt(runner.kinds)
            val next = at?.let { wakeDelayMs(it, clock.nowMs()) }?.let { delayMs ->
                scope.launch(start = CoroutineStart.LAZY) {
                    delay(delayMs)
                    nextWake.compareAndSet(coroutineContext[Job], null) // the pass it starts must not cancel this wake
                    wakeForTimer()
                }
            }
            nextWake.getAndSet(next)?.cancel()
            next?.start()
        }
    }

    private val downloadLane = Lane(jobRunner) { wake(WakeReason.TIMER) }
    private val transcribeLane = Lane(transcribeRunner) { wakeTranscribe() }

    @Volatile private var started = false

    /** Like [started], of the rule's pass at the start; apart from it, because a failed startup step is no reason to go without. */
    @Volatile private var judgedAtStart = false

    /**
     * One pass (D-30, T-02-08-3): on the first wake the vault startup check, the clearing of a killed app's import
     * copies and the Phase-1 import adoption run once; then one sync if Plaud was ever connected, then the due jobs.
     * Concurrent wakes coalesce ([Lane.run]), so no reason is lost and sync never runs twice at once. Each step fails
     * alone (P3-WR-07): it is logged by class name, the later steps still run, and nothing escapes (a wake comes from a
     * timer, a worker or a tap: there is nobody to throw to). A startup step that failed is tried again on the next wake.
     *
     * The pass runs in the app's scope and the caller only waits for it: Android cancels the worker's wake after
     * 9 minutes, and a pass cancelled with it would strand its download under a live lease and lose a pending wake.
     *
     * Every wake starts the transcription lane too and does not wait for it (D-01).
     */
    suspend fun wake(reason: WakeReason) {
        if (reason != WakeReason.TIMER) hostDeadlineMs = null // somebody is at the app: its process is not about to end
        scope.async {
            // Here, not in the pass: a wake that joins a running pass has no pass of its own to carry its reason.
            if (reason == WakeReason.SYNC_NOW) step(reason, "runNow") { db.jobDao().runNow(jobRunner.kinds, clock.nowMs()) }
            // For an opening only, because each one asks Deepgram again about a run without credit (#c-08-requests).
            if (reason == WakeReason.APP_OPEN) step(reason, "appOpened") { transcripts.appOpened() }
            scope.launch { wakeTranscribe() }
            downloadLane.run { runOnce(reason) }
        }.await()
    }

    /**
     * [wake], but the caller waits until neither lane has a pass running or pending: Android's worker must hold its
     * run time while a pass it joined is still at work (P1-WR-01). Cancelling the caller leaves both passes running.
     *
     * [deadlineMs]: when the host ends the process, by [clock]; null when it does not. With less than
     * [PartGate.MIN_LEFT_MS] left the transcription lane starts no new part. Android's worker names its end to its own gate
     * instead, which also knows whether the app is on the screen at that moment (D-01).
     */
    suspend fun wakeAndWait(reason: WakeReason, deadlineMs: Long? = null) {
        hostDeadlineMs = deadlineMs
        heldAreDue.set(true)
        awaitAll(
            scope.async { transcribeLane.runAndWait(::transcribeOnce) },
            scope.async { downloadLane.runAndWait { runOnce(reason) } },
        )
    }

    /**
     * The app is on the screen again, also when it was never closed: a part that the host's gate held back starts now. No
     * [WakeReason.APP_OPEN], because its look at a run without credit belongs to an opening (#c-08-requests).
     */
    suspend fun backOnScreen() {
        heldAreDue.set(true)
        wakeTranscribe()
    }

    /** Whether a transcript is not finished and not stopped, so a part may be under way. A database that cannot say so counts as yes. */
    suspend fun transcriptOutstanding(): Boolean =
        step("TRANSCRIBE", "outstanding") { db.jobDao().nextWakeAt(transcribeRunner.kinds) != null } ?: true

    /** The host's gate may say yes now, so the next pass of [transcribeLane] asks it about every part that it held back. */
    private val heldAreDue = AtomicBoolean(false)

    /** Without it a worker would find nothing due and return within the 30 s that such a part waits, every time. */
    private suspend fun hurryHeld() {
        val now = clock.nowMs()
        db.jobDao().due(transcribeRunner.kinds, Long.MAX_VALUE, Int.MAX_VALUE)
            .filter { it.state == JobState.WAITING_REMOTE.name }
            .forEach { db.jobDao().hurryTranscript(it.dedupeKey, now) }
    }

    /** Written and read inside a pass of [transcribeLane] only. */
    private var transcribeStarted = false

    /**
     * The transcription lane alone (D-01, #c-07-lane): no Plaud sync, no Drive step, no account check. As with [wake], a call
     * that finds a pass running makes that pass go round once more. Its own timer calls this and nothing else.
     *
     * One limit: [JobRunner.runDue] finishes its batch before it looks for new work, so a recording asked for while a long run
     * is going waits until that pass ends. Nothing is lost or paid twice by it, and its card says "It starts when the
     * recordings before it are done."
     */
    suspend fun wakeTranscribe() {
        scope.async { transcribeLane.run(::transcribeOnce) }.await()
    }

    /**
     * The first pass begins with the startup sweep. When that fails, nothing runs and the next wake tries it again; once a pass
     * has started it never runs again, or it would call a live request lost.
     */
    private suspend fun transcribeOnce() {
        step("TRANSCRIBE", "transcripts") {
            transcribeLane.runJobs {
                if (!transcribeStarted) ledger.sweepAtStartup()
                transcribeStarted = true
                if (heldAreDue.getAndSet(false)) hurryHeld()
            }
        }
    }

    private suspend fun runOnce(reason: WakeReason) {
        if (!started) {
            val lost = step(reason, "startupCheck") { vault.startupCheck(db) }
            val swept = step(reason, "staging") { importer.discardAbandonedCopies() } // before anything needs the space
            val adopted = step(reason, "legacy") { importer.adoptLegacyImports(platform.dataDir.resolve("import")).outcomes.size }
            started = lost != null && swept != null && adopted != null
            if (started) AppLog.event("wake.start", "lost" to lost, "legacy" to adopted)
        }
        // Before the first sync, so that what this sync finds is later than the two moments (D-05).
        if (!judgedAtStart) judgedAtStart = judge("START")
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
            step(reason, "downloads") { downloadLane.runJobs() }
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
        /** Android ends a worker a minute after its deadline of 9 minutes. */
        private const val DEADLINE_OVER_MS = 60_000L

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
