package com.markxailabs.markora.app

import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.core.Hlc
import com.markxailabs.markora.core.SystemClock
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.db.openVaultDatabase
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
import com.markxailabs.markora.settings.KeyTestClient
import com.markxailabs.markora.settings.ProviderKeys
import com.markxailabs.markora.sync.SyncEngine
import com.markxailabs.markora.vault.DownloadJob
import com.markxailabs.markora.vault.VaultStore
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.sync.Mutex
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
    scope: CoroutineScope,
    val clock: Clock,
) {
    val db: VaultDatabase = openVaultDatabase(platform.dataDir.resolve("vault.db"))
    val vault = VaultStore(platform.dataDir, clock)
    val http = HttpClients(engine)
    val prefs = LocalPrefs(platform.dataDir)
    val plaudAuth = PlaudTokenManager(http, platform.secretStore, clock)
    val plaudOAuth = PlaudOAuth(http, platform.secretStore, platform.authBrowser, plaudAuth, clock)
    val plaudSource: PlaudSource = PlaudMcpClient(http, plaudAuth)
    val syncEngine = SyncEngine(db, plaudSource, clock)
    val jobRunner = JobRunner(
        db,
        mapOf(JobKind.DOWNLOAD_AUDIO to DownloadJob(db, vault, plaudSource, http, clock)),
        clock,
        freeBytes = vault::freeBytes,
    )
    val importer = Importer(vault, db, platform.decodeCheck, clock, scope)
    val providerKeys = ProviderKeys(platform.secretStore)
    val keyTester = KeyTestClient(http)
    private val lastHlc = AtomicReference<String?>(null)

    /** The next HLC stamp for a user edit on this device (C-03): monotonic within the process, ordered by wall time across. */
    fun nextHlc(): String = lastHlc.updateAndGet { Hlc.next(it, clock.nowMs(), prefs.deviceId) }!!

    val library = LibraryController(db, vault, importer, scope, clock, ::wake, syncEngine.lastFailure, prefs, ::nextHlc)
    val settings = SettingsController(
        providerKeys, keyTester, plaudOAuth, plaudAuth, library, platform.alertNotifier, scope, clock,
        isMac = System.getProperty("os.name").orEmpty().startsWith("Mac"),
    )

    private val wakeMutex = Mutex()
    private val pending = AtomicBoolean(false)

    @Volatile private var started = false

    /**
     * One pass (D-30, T-02-08-3): on the first wake the vault startup check and the Phase-1 import adoption run
     * once; then one sync if a Plaud grant exists, then the due jobs. Concurrent wakes coalesce: a wake that
     * arrives while one runs only marks [pending], and the running pass goes round once more, so no reason is
     * lost and sync never runs twice at once. Failures are logged by class name and never escape (a wake comes
     * from a timer, a worker or a tap: there is nobody to throw to).
     */
    suspend fun wake(reason: WakeReason) {
        pending.set(true)
        while (pending.get() && wakeMutex.tryLock()) {
            try {
                while (pending.getAndSet(false)) runOnce(reason)
            } finally {
                wakeMutex.unlock()
            }
        }
    }

    private suspend fun runOnce(reason: WakeReason) {
        try {
            if (!started) {
                val lost = vault.startupCheck(db)
                val adopted = importer.adoptLegacyImports(platform.dataDir.resolve("import"))
                started = true
                AppLog.event("wake.start", "lost" to lost, "legacy" to adopted.outcomes.size)
            }
            if (platform.secretStore.get(SecretKey.PLAUD_GRANT) is SecretRead.Present) {
                library.syncStarted()
                try {
                    syncEngine.syncOnce() // every outcome lands in sync_state, which the library reads
                } finally {
                    library.syncFinished()
                }
            }
            jobRunner.runDue()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.event("wake", "reason" to reason, "error" to e::class.simpleName)
        }
    }

    companion object {
        /** What the hosts call: the production HTTP engine stays inside :shared (C-02, T-02-08-2). */
        fun create(platform: PlatformServices, scope: CoroutineScope, clock: Clock = SystemClock): AppGraph =
            AppGraph(platform, OkHttp.create(), scope, clock)
    }
}
