package com.markxailabs.markora.privacy

import com.markxailabs.markora.app.AppGraph
import com.markxailabs.markora.app.WakeReason
import com.markxailabs.markora.fakes.JvmTestPlatform
import com.markxailabs.markora.importer.ImportSource
import com.markxailabs.markora.plaud.PlaudAuthState
import com.markxailabs.markora.ui.library.ImportNotice
import com.markxailabs.markora.vault.VaultState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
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
import com.markxailabs.markora.settings.KeyTestResult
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
import io.ktor.client.engine.okhttp.OkHttp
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
 * not in the DB file bytes. Scope: the key test, 02-01's single happy sync + download path and (02-20)
 * [fullGraphSweep] over the whole assembled app; the S3 fault paths' log hygiene in depth is 02-04's
 * `DownloadJobTest.errorPathsLogNoUrl`.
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

    /**
     * P3-CR-02 / P4-CR-02: a key with an invisible character that is already stored. The production engine refuses
     * the header while building the request (nothing is sent), with a message that holds the whole x-api-key value.
     */
    @Test
    fun storedKeyWithInvisibleCharacterNeverEscapes() {
        val store = InMemorySecretStore()
        val tester = KeyTestClient(HttpClients(OkHttp.create()))
        for (p in listOf(Provider.ANTHROPIC, Provider.DEEPGRAM)) { // Anthropic first: its message is the one with the key
            runBlocking { store.put(p.secretKey, SENTINEL_KEY + "\u200B") }
            val result = runCatching { recorded { tester.test(p, ProviderKeys(store).read(p)!!) } }
            assertClean("$p: a throwable's toString", surfaces)
            assertEquals(KeyTestResult.REJECTED, result.getOrNull(), "$p")
        }
        assertEquals(Provider.entries.size, logged.count { it.startsWith("KEY_TEST ") }, "one line per test")
        assertClean("a log line", logged)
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

    /**
     * T-12 over the assembled app (02-20): the whole AppGraph on the JVM test platform — connect through the
     * browser, sync, a download whose first S3 GET is a 403, an import of a file named [SENTINEL_NAME], a key
     * save + test with [SENTINEL_KEY], disconnect — leaves no sentinel in a log line, a throwable's toString,
     * any controller state's toString, the DB bytes (bar the title, which is legitimate data), the prefs file
     * or any other file under the data dirs except vault audio.
     */
    @Test
    fun fullGraphSweep() {
        val clock = TestClock()
        val fixtures = Paths.get(System.getProperty("markora.fixtures"))
        val s3 = FakeS3().apply {
            put("/audio/f1.ogg", Files.readAllBytes(fixtures.resolve("opus.ogg")))
            expire403 = 1
        }
        val plaud = FakePlaud(bearer = null, s3Host = s3.host) // only tokens minted by the OAuth flow work
        plaud.recordings += FakePlaud.Rec("f1", SENTINEL_TITLE, 1_763_990_000_000L, 5_006L)
        val net = FakeNet(plaud, s3)
        val platform = JvmTestPlatform(net, bearer = "unused", nowMs = clock.now, grant = false)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val graph = AppGraph(platform, net.engine, scope, clock)
        val notices = CopyOnWriteArrayList<ImportNotice>()
        scope.launch { graph.library.importResults.collect { notices += it } }
        try {
            graph.settings.connectPlaud()
            eventually("connected") { graph.plaudAuth.state.value is PlaudAuthState.Connected }
            recorded { graph.wake(WakeReason.SYNC_NOW) }
            eventually("Plaud recording safe") { graph.library.rows.value.any { it.vaultState == VaultState.SAFE } }
            assertEquals(0, s3.expire403, "the 403 was served")
            assertTrue(net.log.any { "X-Amz-Signature=SENTINEL" in "${it.path}?${it.query}" }, "the sentinel URL was fetched")

            graph.library.import(listOf(ImportSource({ Files.newInputStream(fixtures.resolve("cbr.mp3")) }, SENTINEL_NAME)))
            eventually("import notice") { notices.isNotEmpty() }
            assertEquals(1, notices.single().imported)

            graph.settings.saveKey(Provider.DEEPGRAM, SENTINEL_KEY)
            eventually("key tested") {
                graph.settings.state.value.keys.first { it.provider == Provider.DEEPGRAM }.status.atMs != null
            }

            graph.settings.disconnectPlaud()
            eventually("disconnected") { graph.plaudAuth.state.value == PlaudAuthState.Disconnected }
            assertEquals(1, net.log.count { it.path == "/revoke" })
            eventually("settings row") { graph.settings.state.value.plaud.state == AccountState.NOT_CONNECTED }

            val lib = graph.library
            surfaces += listOf(
                lib.rows.value, lib.alerts.value, lib.syncing.value, lib.lastSyncedAtMs.value, lib.selected.value,
                lib.empty.value, lib.plaudRegion.value, graph.settings.state.value, notices.toList(),
                lib.visible.value, lib.query.value, lib.folders.value,
            ).map { it.toString() }
            assertEquals(2, lib.rows.value.size, "the Plaud recording and the import")
        } finally {
            scope.cancel()
            kotlinx.coroutines.runBlocking { scope.coroutineContext[kotlinx.coroutines.Job]?.join() } // a live query must not meet a closed database
            graph.db.close()
        }

        // The import's title is its sanitised name stem: legitimate in the DB, a file name anywhere else.
        val nameStem = SENTINEL_NAME.substringBeforeLast('.')
        val strict = ALL_SENTINELS + nameStem + "code_SENTINEL"
        assertTrue(logged.isNotEmpty(), "the run logs something")
        assertClean("a log line", logged, strict)
        assertClean("a throwable/state toString", surfaces, strict)

        val dbFiles = platform.dataDir.listDirectoryEntries("vault.db*")
        val dbBytes = dbFiles.joinToString("\n") { String(Files.readAllBytes(it), Charsets.ISO_8859_1) }
        assertTrue(SENTINEL_TITLE in dbBytes, "control: the scan reads real rows")
        assertClean("the DB bytes", listOf(dbBytes), strict - SENTINEL_TITLE - nameStem + "X-Amz-Signature")

        val prefs = platform.dataDir.resolve("prefs.properties")
        assertTrue(Files.exists(prefs), "control: prefs were written")
        val others = listOf(platform.dataDir, platform.noBackupDir).flatMap { root ->
            Files.walk(root).use { paths ->
                paths.filter { Files.isRegularFile(it) }
                    .filter { "/vault/audio/" !in it.toString().replace('\\', '/') && !it.fileName.toString().startsWith("vault.db") }
                    .toList()
            }
        }
        assertTrue(prefs in others)
        for (f in others) assertClean("data file ${root(platform, f)}", listOf(String(Files.readAllBytes(f), Charsets.ISO_8859_1)), strict)
    }

    private fun root(p: JvmTestPlatform, f: Path) = p.dataDir.relativize(f).toString().takeIf { f.startsWith(p.dataDir) } ?: "nobackup"

    private fun eventually(what: String, check: () -> Boolean) = runBlocking {
        withTimeoutOrNull(10_000) { while (!check()) delay(10) } ?: throw AssertionError("timed out waiting for: $what")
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
