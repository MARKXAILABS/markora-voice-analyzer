package com.markxailabs.markora.sync

import androidx.room3.useReaderConnection
import com.markxailabs.markora.core.Ids
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.db.openVaultDatabase
import com.markxailabs.markora.fakes.FakeNet
import com.markxailabs.markora.fakes.FakePlaud
import com.markxailabs.markora.fakes.FakeS3
import com.markxailabs.markora.fakes.StaticPlaudAuth
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.jobs.JobKind
import com.markxailabs.markora.jobs.JobRunner
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.plaud.PlaudMcpClient
import com.markxailabs.markora.vault.DownloadJob
import com.markxailabs.markora.vault.VaultStore
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.security.MessageDigest
import kotlin.io.path.createTempDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * SYNC-01/SYNC-02 tracer on fakes (no account): a Plaud recording is listed, queued, downloaded through a
 * presigned GET, verified into the vault and shows as safe through the derived query (C-04..C-08).
 */
class TracerE2ETest {
    private val fixture: Path = Paths.get(System.getProperty("markora.fixtures")).resolve("opus.ogg")
    private val bytes = Files.readAllBytes(fixture)
    private val fixtureSha = MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()
    private val recordingId = Ids.fromNaturalKey("plaud:u1/f1")

    private class World(val dir: Path, val db: VaultDatabase, val net: FakeNet, val sync: SyncEngine, val runner: JobRunner)

    private fun world(): World {
        val dir = createTempDirectory("tracer")
        val clock = TestClock()
        val s3 = FakeS3()
        s3.put("/audio/f1.ogg", bytes)
        val plaud = FakePlaud(bearer = TOKEN, s3Host = s3.host)
        plaud.recordings += FakePlaud.Rec("f1", "Fixture recording one", 1_763_990_000_000L, FIXTURE_DURATION_MS)
        val net = FakeNet(plaud, s3)
        val http = HttpClients(net.engine)
        val source = PlaudMcpClient(http, StaticPlaudAuth(TOKEN))
        val db = openVaultDatabase(dir.resolve("vault.db"))
        val vault = VaultStore(dir)
        val runner = JobRunner(db, mapOf(JobKind.DOWNLOAD_AUDIO to DownloadJob(db, vault, source, http, clock)), clock)
        return World(dir, db, net, SyncEngine(db, source, clock), runner)
    }

    private fun tracer(check: suspend World.() -> Unit) = runBlocking {
        val w = world()
        try {
            assertEquals(SyncOutcome.OK, w.sync.syncOnce())
            w.runner.runDue()
            w.check()
        } finally {
            w.db.close()
        }
    }

    @Test
    fun happyPath() = runBlocking {
        val w = world()
        try {
            assertEquals(SyncOutcome.OK, w.sync.syncOnce())
            assertEquals(1, w.db.count("recording"))
            val queued = assertNotNull(w.db.jobDao().byDedupe(JobKind.DOWNLOAD_AUDIO.name, recordingId))
            assertEquals("QUEUED", queued.state)
            assertEquals(1, w.db.count("job"))
            assertEquals(emptyList(), w.db.recordingDao().safeRecordingIds())

            w.runner.runDue()

            val rec = assertNotNull(w.db.recordingDao().getById(recordingId))
            assertEquals(fixtureSha, rec.audioSha256)
            assertEquals(pinnedSha("opus.ogg"), rec.audioSha256)
            val file = w.dir.resolve("vault/audio/$fixtureSha.ogg")
            assertTrue(Files.isRegularFile(file), "vault file missing")
            assertContentEquals(bytes, Files.readAllBytes(file))
            assertFalse(Files.isWritable(file), "committed vault file must be read-only")
            assertEquals(emptyList(), w.dir.resolve("vault/staging").listDirectoryEntries(), "staging left behind")
            assertEquals(listOf(recordingId), w.db.recordingDao().safeRecordingIds())
            assertEquals("DONE", w.db.jobDao().byDedupe(JobKind.DOWNLOAD_AUDIO.name, recordingId)?.state)
            val blob = assertNotNull(w.db.audioBlobDao().get(fixtureSha))
            assertEquals(bytes.size.toLong(), blob.sizeBytes)
            assertEquals("SHA+LEN+ETAG+OGGCRC+DUR", blob.verifyMethod) // C-04: every D-13 check ran (02-04)
        } finally {
            w.db.close()
        }
    }

    @Test
    fun noUrlPersisted() = tracer {
        val cells = TABLES.flatMap { db.cells(it) }
        assertTrue(cells.isNotEmpty())
        for (bad in listOf("X-Amz-Signature", "download_url", "presigned_url")) {
            val hits = cells.count { it.contains(bad) }
            assertEquals(0, hits, "a stored value contains $bad")
        }
        val meta = assertNotNull(db.recordingDao().getById(recordingId)?.sourceMetaJson)
        assertTrue(meta.contains("\"extra\""), "raw item JSON is kept, only download_url/presigned_url removed")
        for (f in dir.listDirectoryEntries("vault.db*")) {
            assertFalse(Files.readAllBytes(f).decodeToString().contains("X-Amz-Signature"), "DB file bytes carry a URL")
        }
    }

    @Test
    fun audiences() = tracer {
        val log = net.log.toList()
        val hosts = log.map { it.host }.toSet()
        assertEquals(setOf(FakePlaud.HOST, net.s3.host), hosts, "a request went to another host")
        val s3Calls = log.filter { it.host == net.s3.host }
        assertTrue(s3Calls.isNotEmpty())
        for (r in s3Calls) {
            assertTrue(r.headers.keys.none { it.equals("Authorization", ignoreCase = true) }, "S3 GET carried Authorization")
        }
        assertEquals(0, net.s3.authorizationSeen)
        val plaudCalls = log.filter { it.host == FakePlaud.HOST }
        assertTrue(plaudCalls.size >= 4) // initialize, initialized, get_current_user, list_files, get_file
        for (r in plaudCalls) assertEquals(listOf("Bearer $TOKEN"), r.headers["Authorization"])
    }

    private suspend fun VaultDatabase.count(table: String): Int =
        useReaderConnection { c -> c.usePrepared("SELECT COUNT(*) FROM $table") { st -> st.step(); st.getLong(0).toInt() } }

    private suspend fun VaultDatabase.cells(table: String): List<String> = useReaderConnection { c ->
        c.usePrepared("SELECT * FROM $table") { st ->
            buildList {
                while (st.step()) for (i in 0 until st.getColumnCount()) if (!st.isNull(i)) add(st.getText(i))
            }
        }
    }

    private fun pinnedSha(name: String): String =
        Files.readAllLines(fixture.resolveSibling("SHA256SUMS")).map { it.split("  ") }.single { it[1] == name }[0]

    private companion object {
        const val TOKEN = "at_tracer_fixture_0001" // pragma: allowlist secret gitleaks:allow (synthetic test bearer)
        const val FIXTURE_DURATION_MS = 5_006L // opus.ogg: 5 s sweep + Opus pre-skip/end trimming (ffprobe 5.0065 s)
        val TABLES = listOf("source_account", "sync_state", "folder", "audio_blob", "recording", "drive_inbox_item", "job")
    }
}
