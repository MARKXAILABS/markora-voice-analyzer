package com.markxailabs.markora.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.room3.useWriterConnection
import com.markxailabs.markora.core.AppLog
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.markxailabs.markora.core.Ids
import com.markxailabs.markora.db.DriveInboxState
import com.markxailabs.markora.drive.DriveAuthState
import com.markxailabs.markora.drive.LoopbackDriveAuth
import com.markxailabs.markora.fakes.FakeAuthBrowser
import com.markxailabs.markora.fakes.InMemorySecretStore
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.ui.settings.SettingsScreen
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import java.nio.file.attribute.FileTime
import kotlin.io.path.createTempDirectory
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.fakes.FakeNet
import com.markxailabs.markora.fakes.FakePlaud
import com.markxailabs.markora.fakes.FakePlayer
import com.markxailabs.markora.fakes.FakeS3
import com.markxailabs.markora.fakes.JvmTestPlatform
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.fakes.adaptiveInfo
import com.markxailabs.markora.importer.ImportSource
import com.markxailabs.markora.importer.RefuseReason
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.plaud.PlaudAuthState
import com.markxailabs.markora.plaud.PlaudConstants
import com.markxailabs.markora.secrets.SecretKey
import com.markxailabs.markora.secrets.SecretRead
import com.markxailabs.markora.secrets.SecretStore
import com.markxailabs.markora.ui.AppTheme
import com.markxailabs.markora.ui.detail.STATUS_CARD_TAG
import com.markxailabs.markora.ui.shell.AdaptiveShell
import com.markxailabs.markora.vault.VaultState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.file.Files
import java.nio.file.Paths
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * SYNC-01/UI-02 tracer (D-29, D-25): the whole app on the JVM test platform behind one hand-built AppGraph —
 * wake → sync → download → the row reads Safe → detail → Play hands the hash-named vault file to the player.
 */
@OptIn(ExperimentalTestApi::class)
class AppGraphE2ETest {
    private val bytes = Files.readAllBytes(Paths.get(System.getProperty("markora.fixtures")).resolve("opus.ogg"))
    private val sha = MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()

    private class World(
        val platform: JvmTestPlatform,
        val graph: AppGraph,
        val scope: CoroutineScope,
        val net: FakeNet,
        val clock: TestClock,
    )

    private fun world(grant: Boolean = true, extra: FakePlaud.() -> Unit = {}): World {
        val clock = TestClock()
        val s3 = FakeS3().apply { put("/audio/f1.ogg", bytes) }
        val plaud = FakePlaud(bearer = TOKEN, s3Host = s3.host)
        plaud.recordings += FakePlaud.Rec("f1", TITLE, 1_763_990_000_000L, 5_006L)
        plaud.extra()
        val net = FakeNet(plaud, s3)
        val platform = JvmTestPlatform(net, TOKEN, clock.now, grant)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        return World(platform, AppGraph(platform, net.engine, scope, clock), scope, net, clock)
    }

    private fun eventually(what: String, check: () -> Boolean) = runBlocking {
        withTimeoutOrNull(5_000) { while (!check()) delay(10) } ?: throw AssertionError("timed out waiting for: $what")
    }

    private fun World.close() {
        scope.cancel()
        kotlinx.coroutines.runBlocking { scope.coroutineContext[kotlinx.coroutines.Job]?.join() } // a live query must not meet a closed database
        graph.db.close()
    }

    @Test
    fun wakeToPlay() = runComposeUiTest {
        val w = world()
        try {
            runBlocking { w.graph.wake(WakeReason.APP_OPEN) }
            setContent {
                AppTheme(darkTheme = false) {
                    Box(Modifier.requiredSize(1000.dp, 800.dp)) {
                        AdaptiveShell(w.graph.library, w.graph.settings, w.graph.platform::newPlayer, windowAdaptiveInfo = adaptiveInfo(1000, 800))
                    }
                }
            }
            val row = hasClickAction() and hasContentDescription(TITLE, substring = true)
            waitUntil(timeoutMillis = 5_000) { onAllNodes(row).fetchSemanticsNodes().isNotEmpty() }
            assertEquals(VaultState.SAFE, w.graph.library.rows.value.single().vaultState)
            onNode(row).assert(hasContentDescription(", Safe", substring = true))
            onNode(row).assert(hasText(TITLE))
            onNodeWithContentDescription("Safe").assertExists() // the badge's own glyph + word node

            onNode(row).performClick()
            onNodeWithContentDescription("Play").assertExists()
            onNodeWithTag(STATUS_CARD_TAG).assertDoesNotExist()
            onNodeWithContentDescription("Play").performClick()

            val player = w.platform.players.single()
            waitUntil(timeoutMillis = 5_000) { player.loads.isNotEmpty() }
            assertEquals(listOf(w.platform.dataDir.resolve("vault/audio/$sha.ogg").toString()), player.loads)
            waitUntil(timeoutMillis = 5_000) { "play" in player.calls }
            // D-10: the hint is the verified file's duration, not Plaud's listed one.
            val verifiedMs = runBlocking { w.graph.db.audioBlobDao().get(sha)?.durationMs }
            // The shell tells every new player the saved "Skip silence" first, "off" too (03-33); this check is about what
            // `load` is given.
            assertEquals(listOf("load($verifiedMs)", "play"), player.calls.filterNot { it.startsWith("setSkipSilence") }.take(2))
        } finally {
            w.close()
        }
    }

    /** Wakes coalesce (T-02-08-3): two at once never run sync twice in parallel, and every wake is served. */
    @Test
    fun concurrentWakesCoalesce() {
        val w = world()
        try {
            runBlocking {
                val a = w.scope.async { w.graph.wake(WakeReason.APP_OPEN) }
                val b = w.scope.async { w.graph.wake(WakeReason.SYNC_NOW) }
                a.await()
                b.await()
            }
            // `rows` follows Room's invalidation asynchronously; wait for the settled snapshot, then assert it exactly.
            eventually("row Safe") { w.graph.library.rows.value.any { it.vaultState == VaultState.SAFE } }
            assertEquals(1, w.graph.library.rows.value.size)
            assertEquals(VaultState.SAFE, w.graph.library.rows.value.single().vaultState)
            val initializes = w.net.log.count { it.body.contains("\"initialize\"") }
            assertTrue(initializes in 1..2, "sync ran $initializes times for 2 wakes")
        } finally {
            w.close()
        }
    }

    /** A runner killed mid-download holds the lease; once it runs out the job resumes with no further wake. */
    @Test
    fun killedRunnersJobResumesWhenItsLeaseExpires() {
        val w = world()
        try {
            runBlocking {
                w.graph.syncEngine.syncOnce() // queues the download without running it
                val job = w.graph.db.jobDao().due(w.graph.jobRunner.kinds, w.clock.now).single()
                assertEquals(1, w.graph.db.jobDao().claim(job.id, "killed-runner", w.clock.now, w.clock.now + 200))
                w.graph.wake(WakeReason.APP_OPEN)
                assertEquals("RUNNING", w.graph.db.jobDao().get(job.id)!!.state.toString(), "the live lease is respected")
                w.clock.now += 1_000
            }
            eventually("row Safe with no further wake") { w.graph.library.rows.value.any { it.vaultState == VaultState.SAFE } }
        } finally {
            w.close()
        }
    }

    /**
     * P3-WR-01: Android stops the worker's wake after 9 minutes, here in the middle of a download, after the opened
     * app's own wake has only marked itself pending. The download finishes and the pending wake is served, with no
     * further wake.
     */
    @Test
    fun cancelledWakeStillFinishesTheDownloadAndServesThePendingWake() {
        val w = world()
        val gate = CompletableDeferred<Unit>()
        w.net.s3.hold = gate
        fun syncs() = w.net.log.count { it.body.contains("\"list_files\"") }
        try {
            runBlocking(Dispatchers.Default) {
                val worker = launch { w.graph.wake(WakeReason.WORKER) }
                eventually("download in flight") { w.net.log.any { it.host == w.net.s3.host } }
                w.graph.wake(WakeReason.APP_OPEN)
                assertEquals(1, syncs(), "control: the second wake is still pending")
                withTimeout(5_000) { worker.cancelAndJoin() } // the worker itself must stop when it is told to
            }
            gate.complete(Unit)
            eventually("row Safe with no further wake") { w.graph.library.rows.value.any { it.vaultState == VaultState.SAFE } }
            eventually("the pending wake served") { syncs() == 2 }
            assertEquals(1, w.net.log.count { it.host == w.net.s3.host }, "the download was not started twice")
        } finally {
            w.close()
        }
    }

    /** P1-WR-01: the background worker must hold its run time until the pass it joined has finished. */
    @Test
    fun workerWaitsForAPassAlreadyRunning() {
        val w = world()
        val gate = CompletableDeferred<Unit>()
        w.net.s3.hold = gate
        try {
            runBlocking(Dispatchers.Default) {
                val first = launch { w.graph.wake(WakeReason.APP_OPEN) }
                eventually("download in flight") { w.net.log.any { it.host == w.net.s3.host } }
                val worker = launch { w.graph.wakeAndWait(WakeReason.WORKER) }
                delay(300)
                assertTrue(worker.isActive, "the worker returned while the pass it joined was still downloading")
                gate.complete(Unit)
                withTimeout(10_000) { worker.join(); first.join() }
            }
            assertTrue(w.graph.library.rows.value.any { it.vaultState == VaultState.SAFE })
        } finally {
            w.close()
        }
    }

    /** P3-WR-18: a killed app's half-copied import is cleared on the first wake; a download's partial (it resumes) is not. */
    @Test
    fun firstWakeClearsAbandonedImportPartials() {
        val w = world(grant = false)
        val staging = Files.createDirectories(w.platform.dataDir.resolve("vault/staging"))
        val abandoned = staging.resolve("${Ids.newV7()}.part").also { Files.write(it, bytes) }
        val download = staging.resolve("${Ids.fromNaturalKey("plaud:u1/f1")}.part").also { Files.write(it, bytes) }
        try {
            runBlocking { w.graph.wake(WakeReason.APP_OPEN) }
            assertTrue(Files.notExists(abandoned), "the abandoned import copy still takes up space")
            assertTrue(Files.readAllBytes(download).contentEquals(bytes), "a download's partial was touched")
        } finally {
            w.close()
        }
    }

    /** P3-WR-01: a database error that ends a run must not leave a killed runner's job without its retry. */
    @Test
    fun leaseRetryIsArmedWhenTheRunFails() {
        val w = world { recordings += FakePlaud.Rec("f2", "Fixture recording two", 1_763_990_100_000L, 4_000L) } // no S3 object: 404
        val f1 = Ids.fromNaturalKey("plaud:u1/f1")
        val f2 = Ids.fromNaturalKey("plaud:u1/f2")
        try {
            runBlocking {
                w.graph.syncEngine.syncOnce()
                val dao = w.graph.db.jobDao()
                assertEquals(1, dao.claim(dao.byDedupe("DOWNLOAD_AUDIO", f1)!!.id, "killed-runner", w.clock.now, w.clock.now + 200))
                w.graph.db.useWriterConnection { c ->
                    c.usePrepared(
                        """CREATE TRIGGER finish_fails BEFORE UPDATE OF state ON job
                           WHEN OLD.dedupeKey = '$f2' AND OLD.state = 'RUNNING' BEGIN SELECT RAISE(ABORT, 'disk error'); END""",
                    ) { it.step() }
                }
                w.graph.wake(WakeReason.APP_OPEN)
                assertEquals("RUNNING", dao.byDedupe("DOWNLOAD_AUDIO", f2)!!.state, "control: the run ended on the database error")
                w.clock.now += 1_000
            }
            eventually("f1 safe with no further wake") { runBlocking { f1 in w.graph.db.recordingDao().safeRecordingIds() } }
        } finally {
            w.close()
        }
    }

    private suspend fun World.sql(statement: String) {
        graph.db.useWriterConnection { c -> c.usePrepared(statement) { it.step() } }
    }

    /** P3-WR-07 (the shape of WINDOWS #48): a startup check that fails on every wake never stops sync or downloads. */
    @Test
    fun failingStartupStepNeverBlocksSyncOrDownloads() {
        val w = world()
        try {
            runBlocking {
                // An extension this build does not know makes the check throw on this row, on every wake.
                w.sql(
                    """INSERT INTO audio_blob (sha256, md5, sizeBytes, ext, mime, decodeStatus, verifiedAtMs, verifyMethod)
                       VALUES ('${"a".repeat(64)}', '${"0".repeat(32)}', 1, 'zzz', 'audio/zzz', 'UNCHECKED', 1, 'SHA')""",
                )
                w.graph.wake(WakeReason.APP_OPEN)
                assertEquals(listOf(Ids.fromNaturalKey("plaud:u1/f1")), w.graph.db.recordingDao().safeRecordingIds())
            }
        } finally {
            w.close()
        }
    }

    /**
     * P3-WR-07: a database that refuses writes ends the sync as STORAGE. The due downloads still run, and the user
     * sees the stopped sync even when `sync_state` itself cannot be written and still shows the last good result.
     */
    @Test
    fun syncDatabaseErrorIsVisibleAndDownloadsStillRun() {
        val w = world()
        val account = Ids.fromNaturalKey("plaud-account:u1")
        val f1 = Ids.fromNaturalKey("plaud:u1/f1")
        fun incomplete() = AppAlert(AlertKind.INCOMPLETE, 1) in w.graph.library.alerts.value
        suspend fun state() = w.graph.db.syncStateDao().get(account)!!
        try {
            runBlocking {
                w.graph.syncEngine.syncOnce() // queues f1 without running it
                for (op in listOf("INSERT", "UPDATE")) {
                    w.sql("CREATE TRIGGER state_$op BEFORE $op ON sync_state BEGIN SELECT RAISE(ABORT, 'database or disk is full'); END")
                }
                w.graph.wake(WakeReason.APP_OPEN)
                assertEquals("OK", state().lastOutcome, "control: the last good result is still stored")
                assertEquals(listOf(f1), w.graph.db.recordingDao().safeRecordingIds(), "the due download ran")
            }
            eventually("the stopped sync shows") { incomplete() }

            runBlocking {
                for (op in listOf("INSERT", "UPDATE")) w.sql("DROP TRIGGER state_$op")
                w.graph.wake(WakeReason.TIMER)
            }
            eventually("a good sync clears it") { !incomplete() }

            runBlocking {
                w.sql("CREATE TRIGGER rec_fails BEFORE UPDATE ON recording BEGIN SELECT RAISE(ABORT, 'database or disk is full'); END")
                w.graph.wake(WakeReason.TIMER)
                assertEquals("INCOMPLETE" to "STORAGE", state().let { it.lastOutcome to it.lastErrorKind }, "stored when it can be")
            }
            eventually("the stopped sync shows again") { incomplete() }
        } finally {
            w.close()
        }
    }

    /** P3-WR-13: account A's queued downloads are never asked of account B; they run once A is back. */
    @Test
    fun differentAccountRunsNoDownloads() {
        val w = world()
        val f1 = Ids.fromNaturalKey("plaud:u1/f1")
        fun getFiles() = w.net.log.count { it.body.contains("\"get_file\"") }
        try {
            runBlocking {
                w.graph.syncEngine.syncOnce() // queues f1 for u1 without running it
                w.sql("UPDATE source_account SET externalUserId = 'someone-else'") // the sign-in now answers another id
                w.graph.wake(WakeReason.APP_OPEN)
                assertEquals("DIFFERENT_ACCOUNT", w.graph.syncEngine.lastFailure.value?.errorKind, "control")
                assertEquals(0, getFiles(), "the other account was asked for a file")
                val job = w.graph.db.jobDao().byDedupe("DOWNLOAD_AUDIO", f1)!!
                assertEquals("QUEUED" to 0, job.state to job.attempt)

                w.sql("UPDATE source_account SET externalUserId = 'u1'")
                w.graph.wake(WakeReason.TIMER)
                assertEquals(listOf(f1), w.graph.db.recordingDao().safeRecordingIds(), "the right account downloads it")
            }
        } finally {
            w.close()
        }
    }

    /**
     * P3-WR-02: a stored backoff wakes the app when it runs out, with no tap and no background sync, even when the
     * timer was first armed for a later time.
     */
    @Test
    fun backoffWakesTheAppWhenItRunsOut() {
        val w = world()
        try {
            runBlocking {
                w.graph.syncEngine.syncOnce()
                w.sql("UPDATE job SET state = 'WAITING_REMOTE', nextRunAtMs = ${w.clock.now + 1_800_000}")
                w.graph.wake(WakeReason.APP_OPEN) // the timer is armed for 30 minutes from now
                w.sql("UPDATE job SET state = 'QUEUED', attempt = 1, nextRunAtMs = ${w.clock.now + 200}")
                w.graph.wake(WakeReason.TIMER)
                assertEquals(emptyList(), w.graph.db.recordingDao().safeRecordingIds(), "control: the backoff is respected")
                w.clock.now += 1_000
            }
            eventually("row Safe with no further wake") { w.graph.library.rows.value.any { it.vaultState == VaultState.SAFE } }
        } finally {
            w.close()
        }
    }

    /** P3-WR-02: a job that came due while a pass ran is still woken for, one base backoff later, never in a loop. */
    @Test
    fun aJobThatCameDueDuringThePassIsStillWokenFor() {
        val w = world()
        try {
            runBlocking {
                assertEquals(null, w.graph.db.jobDao().nextWakeAt(w.graph.jobRunner.kinds), "nothing queued: no timer")
                w.graph.syncEngine.syncOnce()
                val past = w.clock.now - 60_000
                w.sql("UPDATE job SET nextRunAtMs = $past")
                assertEquals(past, w.graph.db.jobDao().nextWakeAt(w.graph.jobRunner.kinds))
                assertEquals(30_000, AppGraph.wakeDelayMs(past, w.clock.now))
                assertEquals(6_000, AppGraph.wakeDelayMs(w.clock.now + 5_000, w.clock.now))
                w.graph.wake(WakeReason.APP_OPEN)
                assertEquals(null, w.graph.db.jobDao().nextWakeAt(w.graph.jobRunner.kinds), "a finished job arms nothing")
            }
        } finally {
            w.close()
        }
    }

    /** P3-WR-02: "Sync now" and "Retry download" do not wait out a backoff; a background wake does. */
    @Test
    fun syncNowRunsAJobInBackoff() {
        val w = world()
        val f1 = Ids.fromNaturalKey("plaud:u1/f1")
        try {
            runBlocking {
                w.graph.syncEngine.syncOnce()
                w.sql("UPDATE job SET attempt = 9, errorKind = 'NETWORK', nextRunAtMs = ${w.clock.now + 4 * 3_600_000}")
                w.graph.wake(WakeReason.TIMER)
                assertEquals(emptyList(), w.graph.db.recordingDao().safeRecordingIds(), "control: a background wake respects it")
                w.graph.wake(WakeReason.SYNC_NOW)
                assertEquals(listOf(f1), w.graph.db.recordingDao().safeRecordingIds())
            }
        } finally {
            w.close()
        }
    }

    /** No grant (never connected): wake does the startup work and the jobs, and never calls Plaud. */
    @Test
    fun wakeWithoutGrantNeverCallsPlaud() {
        val w = world(grant = false)
        try {
            runBlocking { w.graph.wake(WakeReason.APP_OPEN) }
            assertEquals(0, w.net.log.size)
            assertEquals(emptyList(), w.graph.library.rows.value)
        } finally {
            w.close()
        }
    }

    /** LocalPrefs (C-02): the device id is created once and survives a new instance; no secret is ever in it. */
    @Test
    fun prefsKeepTheDeviceId() {
        val w = world()
        try {
            val id = w.graph.prefs.deviceId
            assertEquals(id, LocalPrefs(w.platform.dataDir).deviceId)
            w.graph.prefs[PrefKey.PLAYBACK_SPEED] = "1.5"
            assertEquals("1.5", LocalPrefs(w.platform.dataDir)[PrefKey.PLAYBACK_SPEED])
            val text = Files.readString(w.platform.dataDir.resolve("prefs.properties"))
            assertTrue(TOKEN !in text && "rt_" !in text, "prefs must never hold a secret")
        } finally {
            w.close()
        }
    }

    /**
     * T-17: the seeded refresh token is refused (`invalid_grant`) once the access token runs out → a lasting
     * NEEDS_RECONNECT alert + one notifier call; the waiting download parks as WAITING_REMOTE/AUTH and no
     * recording row changes; a reconnect through the browser clears both the alert and the notification.
     */
    @Test
    fun authLossIsVisible() {
        val w = world { recordings += FakePlaud.Rec("f2", "Fixture recording two", 1_763_990_100_000L, 4_000L, downloadAvailable = false) }
        try {
            runBlocking { w.graph.wake(WakeReason.APP_OPEN) }
            // rows is stateIn(scope, Eagerly): it settles just after wake() returns, so wait for the snapshot.
            eventually("two rows, one Safe") { w.graph.library.rows.value.let { r -> r.size == 2 && r.any { it.vaultState == VaultState.SAFE } } }
            val ids = w.graph.library.rows.value.map { it.id }
            assertEquals(2, ids.size)
            val before = runBlocking { ids.map { w.graph.db.recordingDao().getById(it) } }
            val waiting = ids.single { w.graph.library.rows.value.first { r -> r.id == it }.vaultState != VaultState.SAFE }
            assertEquals("REMOTE_NOT_READY", runBlocking { w.graph.db.jobDao().byDedupe("DOWNLOAD_AUDIO", waiting) }?.errorKind)
            assertTrue(w.platform.alerts.isEmpty())

            // The seeded install registered this client (DCR) before it held a grant.
            w.net.plaud.auth.clients["client-test"] = listOf(PlaudConstants.ANDROID_REDIRECT)
            // The access token runs out: the next call refreshes, and FakePlaud refuses the refresh token.
            w.clock.now += 2 * 3_600_000L
            runBlocking { w.graph.wake(WakeReason.TIMER) }

            assertEquals(PlaudAuthState.NeedsReconnect, w.graph.plaudAuth.state.value)
            eventually("NEEDS_RECONNECT alert") { AppAlert(AlertKind.NEEDS_RECONNECT, null) in w.graph.library.alerts.value }
            eventually("notifier call") { "notify:NEEDS_RECONNECT:null" in w.platform.alerts }
            assertEquals(1, w.platform.alerts.count { it == "notify:NEEDS_RECONNECT:null" })
            assertEquals(1, w.net.log.count { it.path == "/token" }, "one refresh, refused")
            val job = runBlocking { w.graph.db.jobDao().byDedupe("DOWNLOAD_AUDIO", waiting) }!!
            assertEquals("WAITING_REMOTE", job.state)
            assertEquals("AUTH", job.errorKind)
            assertEquals(before, runBlocking { ids.map { w.graph.db.recordingDao().getById(it) } })
            assertEquals(VaultState.WAITING_FOR_PLAUD, w.graph.library.rows.value.first { it.id == waiting }.vaultState)
            assertEquals(com.markxailabs.markora.ui.settings.AccountState.NEEDS_RECONNECT, w.graph.settings.state.value.plaud.state)

            w.graph.settings.connectPlaud()
            eventually("alert cleared") { w.graph.library.alerts.value.none { it.kind == AlertKind.NEEDS_RECONNECT } }
            eventually("notification cleared") { "clear:NEEDS_RECONNECT" in w.platform.alerts }
            assertTrue(w.graph.plaudAuth.state.value is PlaudAuthState.Connected)
            assertEquals(1, w.platform.alerts.count { it == "notify:NEEDS_RECONNECT:null" }, "no second notify")
            eventually("account row connected") {
                w.graph.settings.state.value.plaud.state == com.markxailabs.markora.ui.settings.AccountState.CONNECTED
            }
        } finally {
            w.close()
        }
    }

    /**
     * P3-WR-06, T-17: a grant that cannot be read (a lost Android Keystore key) is a lost sign-in and says so, even
     * with every recording safe and nothing to download. Plaud is never called with it.
     */
    @Test
    fun unreadableGrantRaisesNeedsReconnect() {
        val clock = TestClock()
        val s3 = FakeS3()
        val net = FakeNet(FakePlaud(bearer = TOKEN, s3Host = s3.host), s3)
        val base = JvmTestPlatform(net, TOKEN, clock.now)
        val platform = object : PlatformServices by base {
            override val secretStore = object : SecretStore by base.secretStore {
                override suspend fun get(key: SecretKey): SecretRead =
                    if (key == SecretKey.PLAUD_GRANT) SecretRead.Corrupt else base.secretStore.get(key)
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val graph = AppGraph(platform, net.engine, scope, clock)
        try {
            runBlocking { graph.wake(WakeReason.TIMER) }
            assertEquals(PlaudAuthState.NeedsReconnect, graph.plaudAuth.state.value)
            eventually("NEEDS_RECONNECT alert") { AppAlert(AlertKind.NEEDS_RECONNECT, null) in graph.library.alerts.value }
            eventually("notifier call") { "notify:NEEDS_RECONNECT:null" in base.alerts }
            assertEquals(0, net.log.size)
        } finally {
            scope.cancel()
            kotlinx.coroutines.runBlocking { scope.coroutineContext[kotlinx.coroutines.Job]?.join() } // a live query must not meet a closed database
            graph.db.close()
        }
    }

    /**
     * P5-WR-09, T-17: Plaud renews the sign-in but then refuses the fresh token too. No sync can work until the user
     * reconnects, so the alert says so; reconnecting clears it.
     */
    @Test
    fun aRefusedFreshTokenIsVisible() {
        val w = world(grant = false)
        fun alerted() = AppAlert(AlertKind.NEEDS_RECONNECT, null) in w.graph.library.alerts.value
        try {
            w.graph.settings.connectPlaud()
            eventually("synced and downloaded") { w.graph.library.rows.value.any { it.vaultState == VaultState.SAFE } }
            w.net.plaud.mcpStatuses += listOf(401, 401)
            runBlocking { w.graph.wakeAndWait(WakeReason.TIMER) } // the sign-in's own pass may still be running
            assertTrue(w.net.plaud.mcpStatuses.isEmpty(), "control: both were answered")
            eventually("NEEDS_RECONNECT alert") { alerted() }
            eventually("notifier call") { "notify:NEEDS_RECONNECT:null" in w.platform.alerts }

            w.graph.settings.connectPlaud()
            eventually("alert cleared") { !alerted() }
        } finally {
            w.close()
        }
    }

    /** P3-WR-03, WINDOWS #34: the first sign-in syncs and downloads by itself. */
    @Test
    fun connectingPlaudStartsASync() {
        val w = world(grant = false)
        try {
            w.graph.settings.connectPlaud()
            eventually("synced and downloaded") { w.graph.library.rows.value.any { it.vaultState == VaultState.SAFE } }
        } finally {
            w.close()
        }
    }

    /** P3-WR-03: a reconnect frees the downloads that were waiting for the sign-in, without their 30 minutes. */
    @Test
    fun reconnectingPlaudFreesTheParkedDownloads() {
        val w = world()
        w.net.plaud.auth.clients["client-test"] = listOf(PlaudConstants.ANDROID_REDIRECT)
        try {
            runBlocking {
                w.graph.syncEngine.syncOnce()
                w.sql("UPDATE job SET state = 'WAITING_REMOTE', errorKind = 'AUTH', nextRunAtMs = ${w.clock.now + 1_800_000}")
            }
            w.graph.settings.reconnectPlaud()
            eventually("the parked download ran") { w.graph.library.rows.value.any { it.vaultState == VaultState.SAFE } }
        } finally {
            w.close()
        }
    }

    /** P3-WR-03, the Drive half: connecting Drive retries the picked files that were waiting for it. */
    @Test
    fun connectingDriveRetriesItsPendingFiles() {
        val clock = TestClock()
        val s3 = FakeS3()
        val net = FakeNet(FakePlaud(bearer = TOKEN, s3Host = s3.host), s3)
        val auth = LoopbackDriveAuth(
            FakeAuthBrowser(redirect = "http://127.0.0.1:53682/callback") { net.drive.approve(it) },
            InMemorySecretStore(),
            HttpClients(net.engine),
            net.drive.clientId,
            net.drive.clientSecret,
            clock,
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val graph = AppGraph(JvmTestPlatform(net, TOKEN, clock.now, grant = false, driveAuth = auth), net.engine, scope, clock)
        try {
            net.drive.addFile("pk1", "Picked.ogg", listOf("anywhere"), bytes, "audio/ogg")
            runBlocking { graph.db.driveInboxDao().upsertSeen("pk1", null, null, clock.now) }
            graph.settings.connectDrive()
            eventually("the pending file imported") { runBlocking { graph.db.driveInboxDao().byId("pk1")?.state } == DriveInboxState.IMPORTED.name }
        } finally {
            runBlocking { scope.coroutineContext[Job]!!.cancelAndJoin() }
            graph.db.close()
        }
    }

    /** P3-WR-17: the app starts before the Keychain is unlocked. Once it is, the next wake retries the pending Drive files. */
    @Test
    fun driveComesBackWhenTheKeychainUnlocks() {
        val clock = TestClock()
        val s3 = FakeS3()
        val net = FakeNet(FakePlaud(bearer = TOKEN, s3Host = s3.host), s3)
        val inner = InMemorySecretStore()
        val keychain = object : SecretStore by inner {
            @Volatile var locked = false
            override suspend fun get(key: SecretKey): SecretRead = if (locked) SecretRead.Unavailable else inner.get(key)
        }
        fun auth() = LoopbackDriveAuth(
            FakeAuthBrowser(redirect = "http://127.0.0.1:53682/callback") { net.drive.approve(it) },
            keychain, HttpClients(net.engine), net.drive.clientId, net.drive.clientSecret, clock,
        )
        runBlocking { auth().connect() } // an earlier run of the app
        keychain.locked = true
        val drive = auth()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val graph = AppGraph(JvmTestPlatform(net, TOKEN, clock.now, grant = false, driveAuth = drive), net.engine, scope, clock)
        fun state() = runBlocking { graph.db.driveInboxDao().byId("pk1")?.state }
        try {
            eventually("the launch read") { drive.state.value == DriveAuthState.Unavailable }
            net.drive.addFile("pk1", "Picked.ogg", listOf("anywhere"), bytes, "audio/ogg")
            runBlocking {
                graph.db.driveInboxDao().upsertSeen("pk1", null, null, clock.now)
                graph.wake(WakeReason.TIMER)
            }
            assertEquals(DriveInboxState.NEW.name, state(), "control: still locked")
            keychain.locked = false
            runBlocking { graph.wake(WakeReason.TIMER) }
            assertEquals(DriveAuthState.Connected, drive.state.value)
            assertEquals(DriveInboxState.IMPORTED.name, state())
        } finally {
            runBlocking { scope.coroutineContext[Job]!!.cancelAndJoin() }
            graph.db.close()
        }
    }

    /** D-02, D-28: disconnect revokes and forgets the grant; the recording, its blob row and the vault file stay. */
    @Test
    fun disconnectKeepsRecordings() {
        val w = world()
        try {
            runBlocking { w.graph.wake(WakeReason.APP_OPEN) }
            // `rows` follows Room's invalidation asynchronously; wake() returning does not mean the flow has caught up.
            eventually("row Safe") { w.graph.library.rows.value.singleOrNull()?.vaultState == VaultState.SAFE }
            val row = w.graph.library.rows.value.single()
            assertEquals(VaultState.SAFE, row.vaultState)
            val recBefore = runBlocking { w.graph.db.recordingDao().getById(row.id) }!!
            val blobBefore = runBlocking { w.graph.db.audioBlobDao().get(sha) }!!
            val file = w.platform.dataDir.resolve("vault/audio/$sha.ogg")
            assertEquals("ap-southeast-1", w.graph.settings.state.value.plaud.region)

            w.graph.settings.disconnectPlaud()
            eventually("grant removed") { runBlocking { w.platform.secretStore.get(SecretKey.PLAUD_GRANT) } == SecretRead.Missing }
            eventually("Disconnected") { w.graph.plaudAuth.state.value == PlaudAuthState.Disconnected }

            assertEquals(1, w.net.log.count { it.host == FakePlaud.HOST && it.path == "/revoke" })
            assertEquals(recBefore, runBlocking { w.graph.db.recordingDao().getById(row.id) })
            assertEquals(blobBefore, runBlocking { w.graph.db.audioBlobDao().get(sha) })
            assertTrue(Files.readAllBytes(file).contentEquals(bytes))
            assertEquals(sha, MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)).toHexString())
            assertEquals(VaultState.SAFE, w.graph.library.rows.value.single().vaultState)
            eventually("account row not connected") {
                w.graph.settings.state.value.plaud.state == com.markxailabs.markora.ui.settings.AccountState.NOT_CONNECTED
            }
        } finally {
            w.close()
        }
    }

    /** C-01: exactly one `FACT PLAY started` per load, once the player first reports PLAYING past 0. */
    /** P4-WR-02: Play on a file that vanished since the last check marks it lost instead of playing nothing. */
    @Test
    fun playOnAVanishedFileMarksItLost() {
        val w = world()
        try {
            runBlocking { w.graph.wake(WakeReason.APP_OPEN) }
            eventually("row Safe") { w.graph.library.rows.value.singleOrNull()?.vaultState == VaultState.SAFE }
            val id = w.graph.library.rows.value.single().id
            val probe = FakePlayer()
            w.graph.library.play(id, probe)
            eventually("path known") { probe.loads.isNotEmpty() }
            w.net.s3.hold = CompletableDeferred() // the re-download must not put the file back before the check below
            Files.delete(java.nio.file.Paths.get(probe.loads.first()))
            val player = FakePlayer(PlayerState(PlayerStatus.ERROR, 0, null, 1.0f, com.markxailabs.markora.player.PlayerError.FILE_MISSING))
            w.graph.library.play(id, player)
            eventually("row no longer Safe") { w.graph.library.rows.value.single().vaultState != VaultState.SAFE }
            assertTrue("play" !in player.calls, "play() was called on a missing file")
        } finally {
            w.close()
        }
    }

    @Test
    fun playFactEmitted() {
        val w = world()
        val lines = CopyOnWriteArrayList<String>()
        val previous = AppLog.sink
        AppLog.sink = { lines += it }
        try {
            runBlocking { w.graph.wake(WakeReason.APP_OPEN) }
            eventually("row Safe") { w.graph.library.rows.value.singleOrNull()?.vaultState == VaultState.SAFE }
            lines.clear() // the wake's own sync/download FACT lines (02-10 C-01 producers) are not this test's subject
            val id = w.graph.library.rows.value.single().id
            val player = FakePlayer()
            fun facts() = lines.filter { it.startsWith("FACT ") }

            w.graph.library.play(id, player)
            eventually("play called") { "play" in player.calls }
            player.state.value = PlayerState(PlayerStatus.PLAYING, 0, null, 1.0f, null)
            runBlocking { delay(100) }
            assertEquals(emptyList(), facts(), "position 0 is not yet playing")
            player.state.value = PlayerState(PlayerStatus.PLAYING, 250, null, 1.0f, null)
            eventually("first fact") { facts().isNotEmpty() }
            player.state.value = PlayerState(PlayerStatus.PLAYING, 500, null, 1.0f, null)
            runBlocking { delay(100) }
            assertEquals(listOf("FACT PLAY started: source=PLAUD ext=ogg"), facts())

            player.state.value = PlayerState(PlayerStatus.IDLE, 0, null, 1.0f, null) // a new load resets the engine
            w.graph.library.play(id, player)
            eventually("second load") { player.loads.size == 2 && player.calls.count { it == "play" } == 2 }
            player.state.value = PlayerState(PlayerStatus.PLAYING, 250, null, 1.0f, null)
            eventually("second fact") { facts().size == 2 }
            runBlocking { delay(100) }
            assertEquals(List(2) { "FACT PLAY started: source=PLAUD ext=ogg" }, facts())
        } finally {
            AppLog.sink = previous
            w.close()
        }
    }

    /**
     * A file shared into a cold app (02-14): the Android host starts the import in onCreate, before the shell is on
     * screen, so the batch's notice is posted while nothing collects it. It must still reach the snackbar once the
     * library shows (UI-SPEC "Import (snackbars; one per batch)"), never vanish.
     */
    @Test
    fun importNoticeWaitsForTheLibrary() = runComposeUiTest {
        val w = world(grant = false)
        val lines = CopyOnWriteArrayList<String>()
        val previous = AppLog.sink
        AppLog.sink = { lines += it }
        try {
            val cbr = Paths.get(System.getProperty("markora.fixtures")).resolve("cbr.mp3")
            w.graph.library.import(listOf(ImportSource({ Files.newInputStream(cbr) }, "cbr.mp3")))
            // The batch line is written as the notice is built, the statement before it is posted.
            eventually("batch notice built") { lines.any { it.contains("import.batch") } }
            runBlocking { delay(200) }
            setContent {
                AppTheme(darkTheme = false) {
                    Box(Modifier.requiredSize(400.dp, 800.dp)) {
                        AdaptiveShell(w.graph.library, w.graph.settings, w.graph.platform::newPlayer, windowAdaptiveInfo = adaptiveInfo(400, 800))
                    }
                }
            }
            waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Imported \"cbr\".").fetchSemanticsNodes().isNotEmpty() }
            onNodeWithText("Show recording").assertExists()
        } finally {
            AppLog.sink = previous
            w.close()
        }
    }

    /**
     * 02-14: a URI the Android host refuses before opening it (an own-app provider, D-17) is counted in the same
     * batch snackbar as the files it imported, and its line is the UI-SPEC own-provider line.
     */
    @Test
    fun hostRefusalJoinsTheBatchNotice() = runComposeUiTest {
        val w = world(grant = false)
        try {
            setContent {
                AppTheme(darkTheme = false) {
                    Box(Modifier.requiredSize(400.dp, 800.dp)) {
                        AdaptiveShell(w.graph.library, w.graph.settings, w.graph.platform::newPlayer, windowAdaptiveInfo = adaptiveInfo(400, 800))
                    }
                }
            }
            val cbr = Paths.get(System.getProperty("markora.fixtures")).resolve("cbr.mp3")
            w.graph.library.import(listOf(ImportSource({ Files.newInputStream(cbr) }, "cbr.mp3")), listOf(RefuseReason.OWN_APP_URI))
            waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Imported 1 of 2. 1 couldn't be imported.").fetchSemanticsNodes().isNotEmpty() }
            onNodeWithText("Show refused files").performClick()
            onNodeWithText("This file can't be imported from here.").assertExists()
            eventually("one imported row") { w.graph.library.rows.value.count { it.source == SourceKind.IMPORT } == 1 }
        } finally {
            w.close()
        }
    }

    /**
     * 02-17 Task 2 (DRIVE-BUILD: FALLBACK) closes the verifier's "DriveInbox is built but nothing calls it": the real
     * Settings buttons reach it through the graph. "Import from Drive" → Picker → the ledger and a DRIVE recording;
     * "Choose watched folder…" → the host chooser → LocalPrefs → the next wake scans the folder into the vault.
     */
    @Test
    fun driveFallbackWiring() = runComposeUiTest {
        val clock = TestClock()
        val s3 = FakeS3()
        val net = FakeNet(FakePlaud(bearer = TOKEN, s3Host = s3.host), s3)
        val auth = LoopbackDriveAuth(
            FakeAuthBrowser(redirect = "http://127.0.0.1:53682/callback") { net.drive.approve(it) },
            InMemorySecretStore(),
            HttpClients(net.engine),
            net.drive.clientId,
            net.drive.clientSecret,
            clock,
        )
        val watched = createTempDirectory("drive-for-desktop").resolve("Plaud exports").also { Files.createDirectories(it) }
        val platform = JvmTestPlatform(net, TOKEN, clock.now, grant = false, driveAuth = auth, chosenFolder = watched)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val graph = AppGraph(platform, net.engine, scope, clock)
        try {
            runBlocking { auth.connect() }
            net.drive.addFile("pk1", "Picked.ogg", listOf("anywhere"), bytes, "audio/ogg")
            net.drive.pickedIds = listOf("pk1")
            setContent {
                AppTheme(darkTheme = false) {
                    val ui by graph.settings.state.collectAsState()
                    SettingsScreen(ui, graph.settings.actions)
                }
            }
            waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Import from Drive") and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
            onNode(hasText("Import from Drive") and hasClickAction()).performClick()
            eventually("the picked file imported") { runBlocking { graph.db.driveInboxDao().byId("pk1")?.state } == DriveInboxState.IMPORTED.name }
            val rec = runBlocking { graph.db.recordingDao().getById(Ids.fromNaturalKey("drive:pk1")) }
            assertEquals(SourceKind.DRIVE.name, rec?.sourceKind)
            assertEquals(sha, rec?.audioSha256)

            val mp3 = Files.readAllBytes(Paths.get(System.getProperty("markora.fixtures")).resolve("cbr.mp3"))
            val mp3Sha = MessageDigest.getInstance("SHA-256").digest(mp3).toHexString()
            watched.resolve("note.mp3").also {
                Files.write(it, mp3)
                Files.setLastModifiedTime(it, FileTime.fromMillis(clock.now - 120_000))
            }
            onNodeWithText("Choose watched folder…").performClick()
            waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Watched folder: Plaud exports").fetchSemanticsNodes().isNotEmpty() }
            eventually("the watched file imported on the wake") {
                runBlocking { graph.db.recordingDao().getById(Ids.fromNaturalKey("file:$mp3Sha")) } != null
            }
            assertEquals(watched, LocalPrefs(platform.dataDir).watchedFolder, "kept per device in LocalPrefs")
            assertEquals(0, net.log.count { it.method != "GET" && it.method != "POST" }, "Drive and Plaud stay read-only")
        } finally {
            runBlocking { scope.coroutineContext[Job]!!.cancelAndJoin() }
            graph.db.close()
        }
    }

    /**
     * P3-WR-16: a watched folder that was moved away or cannot be read is not an empty one. Settings stops naming it as
     * watched, the wake logs the failure by class only, and it is watched again as soon as it is back.
     */
    @Test
    fun missingWatchedFolderIsNotAnEmptyOne() {
        val clock = TestClock()
        val s3 = FakeS3()
        val net = FakeNet(FakePlaud(bearer = TOKEN, s3Host = s3.host), s3)
        val auth = LoopbackDriveAuth(
            FakeAuthBrowser { net.drive.approve(it) }, InMemorySecretStore(), HttpClients(net.engine),
            net.drive.clientId, net.drive.clientSecret, clock,
        )
        val parent = createTempDirectory("drive-for-desktop")
        val watched = Files.createDirectories(parent.resolve("Plaud exports"))
        val platform = JvmTestPlatform(net, TOKEN, clock.now, grant = false, driveAuth = auth, chosenFolder = watched)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val graph = AppGraph(platform, net.engine, scope, clock)
        val lines = CopyOnWriteArrayList<String>()
        val previous = AppLog.sink
        AppLog.sink = { lines += it }
        fun shown() = graph.settings.state.value.watchedFolder!!.name
        try {
            graph.settings.chooseWatchedFolder()
            eventually("scanned") { lines.any { it.startsWith("drive.local listed=0") } }
            eventually("control: an empty folder is watched") { shown() == "Plaud exports" }

            Files.move(watched, parent.resolve("moved"))
            lines.clear()
            runBlocking { graph.wake(WakeReason.TIMER) }
            assertTrue(lines.none { it.startsWith("drive.local") }, "a missing folder was reported as an empty one")
            assertTrue(lines.any { "step=watchedFolder error=NoSuchFileException" in it }, "$lines")
            assertTrue(lines.none { "Plaud exports" in it || parent.toString() in it }, "a folder name reached the log")
            eventually("the row stops naming it") { shown() == null }
            assertEquals(watched, graph.prefs.watchedFolder, "the choice is kept")

            Files.createDirectories(watched).toFile().setReadable(false)
            runBlocking { graph.wake(WakeReason.TIMER) }
            if (!Files.isReadable(watched)) assertEquals(null, shown(), "unreadable") // root (a container) reads anything
            watched.toFile().setReadable(true)
            runBlocking { graph.wake(WakeReason.TIMER) }
            eventually("watched again") { shown() == "Plaud exports" }
        } finally {
            AppLog.sink = previous
            runBlocking { scope.coroutineContext[Job]!!.cancelAndJoin() }
            graph.db.close()
        }
    }

    private companion object {
        const val TITLE = "Fixture recording one"
        const val TOKEN = "at_graph_fixture_0001" // pragma: allowlist secret gitleaks:allow (synthetic test bearer)
    }
}
