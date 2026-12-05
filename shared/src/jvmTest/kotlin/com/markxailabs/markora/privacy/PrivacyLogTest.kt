package com.markxailabs.markora.privacy

import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.db.openVaultDatabase
import com.markxailabs.markora.fakes.FakeNet
import com.markxailabs.markora.fakes.FakePlaud
import com.markxailabs.markora.fakes.FakeS3
import com.markxailabs.markora.fakes.InMemorySecretStore
import com.markxailabs.markora.fakes.StaticPlaudAuth
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.jobs.JobKind
import com.markxailabs.markora.jobs.JobRunner
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.plaud.PlaudMcpClient
import com.markxailabs.markora.secrets.Secret
import com.markxailabs.markora.settings.KeyPresence
import com.markxailabs.markora.settings.KeyTestClient
import com.markxailabs.markora.settings.Provider
import com.markxailabs.markora.settings.ProviderKeys
import com.markxailabs.markora.settings.statusKind
import com.markxailabs.markora.sync.SyncEngine
import com.markxailabs.markora.sync.SyncOutcome
import com.markxailabs.markora.ui.settings.AccountRow
import com.markxailabs.markora.ui.settings.AccountState
import com.markxailabs.markora.ui.settings.KeyStatus
import com.markxailabs.markora.ui.settings.ProviderKeyRow
import com.markxailabs.markora.ui.settings.SettingsUiState
import com.markxailabs.markora.vault.DownloadJob
import com.markxailabs.markora.vault.VaultStore
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.io.path.createTempDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * T-12 / D-28 / C-08: sentinel key, token, title and presigned-URL values planted through the fakes appear
 * in no AppLog line, no thrown exception's toString, no result/outcome/UI-state toString, and (URL, key)
 * not in the DB file bytes. Scope: the key test and 02-01's single happy sync + download path; the S3
 * fault paths' log hygiene is 02-04's `DownloadJobTest.errorPathsLogNoUrl`.
 */
class PrivacyLogTest {
    private val logged = CopyOnWriteArrayList<String>()
    private val surfaces = CopyOnWriteArrayList<String>() // toString of every result, outcome, state and throwable
    private val savedSink = AppLog.sink

    @BeforeTest fun captureLogs() { AppLog.sink = { logged += it } }

    @AfterTest fun restoreLogs() { AppLog.sink = savedSink }

    private fun assertClean(what: String, lines: List<String>, sentinels: List<String> = ALL_SENTINELS) {
        for (s in sentinels) {
            val hits = lines.filter { s in it }
            assertEquals(emptyList(), hits, "$what carries $s")
        }
    }

    /** Runs [block], recording any throwable's toString as a surface before rethrowing it. */
    private fun <T> recorded(block: suspend () -> T): T = try {
        runBlocking { block() }
    } catch (t: Throwable) {
        surfaces += t.toString()
        generateSequence(t.cause) { it.cause }.forEach { surfaces += it.toString() }
        throw t
    }

    @Test
    fun keysNeverLogged() {
        val keys = ProviderKeys(InMemorySecretStore())
        val echo = """{"error":{"message":"invalid x-api-key $SENTINEL_KEY"},"key":"$SENTINEL_KEY"}"""
        val rows = mutableListOf<ProviderKeyRow>()
        for (p in Provider.entries) {
            surfaces += recorded { keys.save(p, "  $SENTINEL_KEY  ") }.toString()
            val presence = recorded { keys.last4(p) }
            surfaces += presence.toString()
            for (status in listOf(HttpStatusCode.OK, HttpStatusCode.Unauthorized, HttpStatusCode.Forbidden)) {
                val tester = KeyTestClient(HttpClients(MockEngine { respond(echo, status) }))
                val result = recorded { tester.test(p, keys.read(p)!!) }
                surfaces += result.toString()
                rows += ProviderKeyRow(p, (presence as KeyPresence.Present).last4, KeyStatus(result.statusKind, 1L))
            }
            surfaces += recorded { keys.read(p) }.toString()
        }
        surfaces += SettingsUiState(AccountRow(AccountState.CONNECTED), rows, isMac = true, nowMs = 2L).toString()
        surfaces += Secret(SENTINEL_KEY).toString()

        assertEquals(Provider.entries.size * 3, logged.count { it.startsWith("KEY_TEST ") }, "one line per test")
        assertClean("a log line", logged)
        assertClean("a result/state toString", surfaces)
        assertTrue(surfaces.any { "c0de" in it }, "the last 4 is the only part of the key a surface shows")
    }

    private class World(val dir: Path, val outcome: SyncOutcome)

    /** 02-01's single happy path, every planted value a sentinel: bearer, title, presigned-URL signature. */
    private fun syncAndDownload(): World {
        val dir = createTempDirectory("privacy")
        val clock = TestClock()
        val bytes = Files.readAllBytes(Paths.get(System.getProperty("markora.fixtures")).resolve("opus.ogg"))
        val s3 = FakeS3().apply { put("/audio/f1.ogg", bytes) }
        val plaud = FakePlaud(bearer = SENTINEL_AT, s3Host = s3.host)
        plaud.recordings += FakePlaud.Rec("f1", SENTINEL_TITLE, 1_763_990_000_000L, 5_006L)
        val net = FakeNet(plaud, s3)
        val http = HttpClients(net.engine)
        val source = PlaudMcpClient(http, StaticPlaudAuth(SENTINEL_AT))
        val db = openVaultDatabase(dir.resolve("vault.db"))
        try {
            val runner = JobRunner(db, mapOf(JobKind.DOWNLOAD_AUDIO to DownloadJob(db, VaultStore(dir), source, http, clock)), clock)
            val outcome = recorded { SyncEngine(db, source, clock).syncOnce() }
            recorded { runner.runDue() }
            assertTrue(net.log.any { "X-Amz-Signature=SENTINEL" in "${it.path}?${it.query}" }, "the sentinel URL was really fetched")
            assertEquals(1, recorded { db.recordingDao().safeRecordingIds() }.size, "the download completed")
            return World(dir, outcome)
        } finally {
            db.close()
        }
    }

    @Test
    fun downloadPathsClean() {
        val w = syncAndDownload()
        assertEquals(SyncOutcome.OK, w.outcome)
        surfaces += w.outcome.toString()
        assertTrue(logged.isNotEmpty(), "the sync and download log something")
        assertClean("a log line", logged)
        assertClean("an outcome/throwable toString", surfaces)
    }

    @Test
    fun dbHoldsNoUrlOrKey() {
        val w = syncAndDownload()
        runBlocking { ProviderKeys(InMemorySecretStore()).save(Provider.DEEPGRAM, SENTINEL_KEY) }
        val files = w.dir.listDirectoryEntries("vault.db*")
        assertTrue(files.isNotEmpty())
        val bytes = files.joinToString("\n") { String(Files.readAllBytes(it), Charsets.ISO_8859_1) }
        assertTrue(SENTINEL_TITLE in bytes, "control: the scan reads real rows (the title legitimately lives in the DB)")
        for (bad in listOf(SENTINEL_URL_SIG, "X-Amz-Signature", SENTINEL_KEY, SENTINEL_AT)) {
            assertTrue(bad !in bytes, "the DB file bytes carry $bad")
        }
    }
}
