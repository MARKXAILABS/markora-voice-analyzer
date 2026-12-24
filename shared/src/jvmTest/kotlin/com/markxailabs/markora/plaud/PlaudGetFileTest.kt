package com.markxailabs.markora.plaud

import androidx.room3.useReaderConnection
import com.markxailabs.markora.core.AppLog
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
import com.markxailabs.markora.privacy.SENTINEL_URL_SIG
import com.markxailabs.markora.sync.SyncEngine
import com.markxailabs.markora.sync.SyncOutcome
import com.markxailabs.markora.vault.DownloadJob
import com.markxailabs.markora.vault.VaultStore
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.io.path.createTempDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Downloads through Plaud's live `get_file{file_id}` → `presigned_url` (D-07 amendment 2026-12-06, C-06, gap item 2
 * of 02-GAP-PLAUD-RESHAPE.md). FakePlaud replays the live reply shape with synthetic values.
 */
class PlaudGetFileTest {
    private val fixture: Path = Paths.get(System.getProperty("markora.fixtures")).resolve("opus.ogg")
    private val bytes = Files.readAllBytes(fixture)
    private val fixtureSha = MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()
    private val recordingId = Ids.fromNaturalKey("plaud:u1/f1")

    private inner class World {
        val dir: Path = createTempDirectory("getfile")
        val clock = TestClock()
        val s3 = FakeS3()
        val plaud = FakePlaud(bearer = TOKEN, s3Host = s3.host)
        val net = FakeNet(plaud, s3)
        val http = HttpClients(net.engine)
        val client = PlaudMcpClient(http, StaticPlaudAuth(TOKEN))
        val db: VaultDatabase = openVaultDatabase(dir.resolve("vault.db"))
        val vault = VaultStore(dir)
        val runner = JobRunner(db, mapOf(JobKind.DOWNLOAD_AUDIO to DownloadJob(db, vault, client, http, clock)), clock)
        val sync = SyncEngine(db, client, clock)
        val lines = CopyOnWriteArrayList<String>()

        init {
            s3.put("/audio/f1.ogg", bytes)
            plaud.recordings += FakePlaud.Rec("f1", "Fixture recording one", 1_763_990_000_000L, FIXTURE_DURATION_MS)
        }

        /** The `tools/call` requests in order, each as (name, arguments). */
        fun toolCalls(): List<Pair<String, JsonObject>> = net.log
            .filter { it.host == FakePlaud.HOST && it.path == "/mcp" && it.body.contains("\"tools/call\"") }
            .map { r ->
                val params = Json.parseToJsonElement(r.body).jsonObject["params"]!!.jsonObject
                params["name"]!!.jsonPrimitive.content to params["arguments"]!!.jsonObject
            }

        fun entries(sub: String): List<Path> = dir.resolve(sub).let { if (Files.isDirectory(it)) it.listDirectoryEntries() else emptyList() }

        fun mcpBodies(): List<String> = net.log.filter { it.host == FakePlaud.HOST && it.path == "/mcp" }.map { it.body }
    }

    private fun world(block: suspend World.() -> Unit) = runBlocking {
        val w = World()
        val previous = AppLog.sink
        AppLog.sink = { w.lines += it }
        try {
            w.block()
        } finally {
            AppLog.sink = previous
            w.db.close()
        }
    }

    /** C-06 get_file: the live reply shape resolves to an available AUDIO download carrying the raw duration. */
    @Test
    fun getFileLiveShape() = world {
        val d = client.resolveDownload("f1")
        val calls = toolCalls()
        assertEquals(listOf("get_file"), calls.map { it.first }, "the download must resolve through get_file only")
        assertEquals(buildJsonObject { put("file_id", "f1") }, calls.single().second, "get_file takes file_id and nothing else")
        assertTrue(d.available)
        assertEquals("AUDIO", d.variant)
        assertNull(d.expiresAtMs)
        assertEquals(FIXTURE_DURATION_MS, d.durationRaw)
        assertEquals(plaud.presignedUrl("f1"), d.url)
        assertFalse(d.toString().contains("X-Amz"), "the presigned URL reached toString")
    }

    /** SYNC-01/SYNC-02 tracer: sync → get_file → presigned S3 GET → verified into the vault → Safe. */
    @Test
    fun downloadThroughGetFileIsSafe() = world {
        assertEquals(SyncOutcome.OK, sync.syncOnce())
        runner.runDue()
        assertEquals(fixtureSha, db.recordingDao().getById(recordingId)?.audioSha256)
        assertEquals(listOf(recordingId), db.recordingDao().safeRecordingIds())
        assertEquals("DONE", db.jobDao().byDedupe(JobKind.DOWNLOAD_AUDIO.name, recordingId)?.state)
        assertTrue(mcpBodies().none { it.contains("\"get_recording\"") }, "a request still named the removed tool")
        // C-01: the per-download container and duration-unit facts the live run records (unknowns of the gap).
        assertTrue("FACT PLAUD audio container: ogg-opus" in lines, lines.joinToString("\n"))
        assertTrue("FACT PLAUD duration_unit: ms" in lines, lines.joinToString("\n"))
    }

    /** D-13 amendment (WINDOWS #41): a `duration` in seconds verifies as well, and the fact names the unit. */
    @Test
    fun durationInSecondsIsSafe() = world {
        plaud.durationUnit = "s"
        assertEquals(SyncOutcome.OK, sync.syncOnce())
        runner.runDue()
        assertEquals(listOf(recordingId), db.recordingDao().safeRecordingIds())
        assertTrue("FACT PLAUD duration_unit: s" in lines, lines.joinToString("\n"))
    }

    /** A `duration` matching the measured length in neither unit quarantines the bytes: DAMAGED, never Safe. */
    @Test
    fun durationMatchingNeitherUnitIsDamaged() = world {
        plaud.getFileDuration = JsonPrimitive(50_000)
        assertEquals(SyncOutcome.OK, sync.syncOnce())
        runner.runDue()
        val job = db.jobDao().byDedupe(JobKind.DOWNLOAD_AUDIO.name, recordingId)
        assertEquals("FAILED", job?.state)
        assertEquals("VERIFY_FAILED", job?.errorKind)
        assertEquals(emptyList(), db.recordingDao().safeRecordingIds())
        assertEquals(1, entries("vault/quarantine").size, "the rejected bytes are quarantined whole")
        assertTrue(lines.any { "reason=DURATION_MISMATCH" in it }, lines.joinToString("\n"))
        assertTrue("FACT PLAUD duration_unit: none" in lines, lines.joinToString("\n"))
    }

    /** Whether `presigned_url` serves audio is a gap unknown: a zip body is never committed, and the fact says `zip`. */
    @Test
    fun zipBodyIsNeverCommitted() = world {
        s3.put("/audio/f1.ogg", byteArrayOf(0x50, 0x4B, 0x03, 0x04) + ByteArray(64) { (it * 7 + 1).toByte() })
        assertEquals(SyncOutcome.OK, sync.syncOnce())
        runner.runDue()
        val job = db.jobDao().byDedupe(JobKind.DOWNLOAD_AUDIO.name, recordingId)
        assertEquals("FAILED", job?.state)
        assertEquals("VERIFY_FAILED", job?.errorKind)
        assertEquals(emptyList(), db.recordingDao().safeRecordingIds())
        assertEquals(emptyList(), entries("vault/audio"), "a non-audio body reached the vault")
        assertTrue("FACT PLAUD audio container: zip" in lines, lines.joinToString("\n"))
    }

    private suspend fun World.apiChanged(): String =
        assertFailsWith<PlaudError.ApiChanged> { client.resolveDownload("f1") }.code

    private fun World.shapeLines() = lines.filter { it.startsWith("FACT PLAUD get_file shape: ") }

    /** C-06: no `presigned_url` key is a shape change, never a default; the reply's shape (no value) is logged once. */
    @Test
    fun getFileMissingPresignedUrl() = world {
        plaud.getFileDropField = "presigned_url"
        assertEquals("missing:presigned_url", apiChanged())
        val shape = shapeLines().single()
        for (bad in listOf("X-Amz", "Fixture recording one", "f1")) assertFalse(shape.contains(bad), "the shape line carries $bad")
    }

    /** D-07: JSON null or an empty `presigned_url` means Plaud is not ready: wait, never fail; shape logged once per client. */
    @Test
    fun getFileNotReadyWaits() {
        world {
            plaud.recordings[0] = FakePlaud.Rec("f1", "Fixture recording one", 1_763_990_000_000L, FIXTURE_DURATION_MS, downloadAvailable = false)
            assertFalse(client.resolveDownload("f1").available)
            assertFalse(client.resolveDownload("f1").available)
            plaud.presignedOverride = JsonPrimitive("")
            assertFalse(client.resolveDownload("f1").available)
            assertEquals(1, shapeLines().size, "the not-ready shape is logged once per client instance: ${shapeLines()}")
        }
        world {
            plaud.recordings[0] = FakePlaud.Rec("f1", "Fixture recording one", 1_763_990_000_000L, FIXTURE_DURATION_MS, downloadAvailable = false)
            assertEquals(SyncOutcome.OK, sync.syncOnce())
            runner.runDue()
            val job = db.jobDao().byDedupe(JobKind.DOWNLOAD_AUDIO.name, recordingId)
            assertEquals("WAITING_REMOTE", job?.state)
            assertEquals("REMOTE_NOT_READY", job?.errorKind)
        }
    }

    /** C-06: a field of the wrong type is ApiChanged naming the field, never a default. */
    @Test
    fun getFileWrongTypes() = world {
        plaud.presignedOverride = JsonPrimitive(7)
        assertEquals("type:presigned_url", apiChanged())
        plaud.presignedOverride = null
        for (bad in listOf(JsonPrimitive("5006"), JsonPrimitive(-1))) {
            plaud.getFileDuration = bad
            assertEquals("type:duration", apiChanged(), "duration $bad")
        }
        plaud.getFileDuration = null
        plaud.getFileDropField = "id"
        assertEquals("missing:id", apiChanged())
    }

    /** SYNC-02: a reply for another recording is refused before any byte is fetched, so nothing is stored under the wrong id. */
    @Test
    fun getFileIdEcho() {
        world {
            plaud.getFileIdOverride = "f2"
            assertEquals("id-echo", apiChanged())
        }
        world {
            plaud.getFileIdOverride = "f2"
            assertEquals(SyncOutcome.OK, sync.syncOnce())
            runner.runDue()
            val job = db.jobDao().byDedupe(JobKind.DOWNLOAD_AUDIO.name, recordingId)
            assertEquals("QUEUED", job?.state, "API_CHANGED retries")
            assertEquals("API_CHANGED", job?.errorKind)
            assertEquals(emptyList(), db.recordingDao().safeRecordingIds())
            assertEquals(emptyList(), entries("vault/audio"), "bytes were committed for a reply naming another id")
            assertTrue(net.log.none { it.host == s3.host }, "S3 was fetched for a reply naming another id")
        }
    }

    /**
     * T-12 / T-02-22-1: the presigned URL stays in memory. An S3 403 re-resolves through get_file within the same attempt;
     * the signature reaches no log line, exception, toString, DB cell or DB file byte, and S3 never sees Authorization.
     */
    @Test
    fun presignedUrlNeverLeaks() = world {
        val texts = ArrayList<String>()
        texts += client.resolveDownload("f1").toString()
        plaud.getFileIdOverride = "f2"
        texts += assertFailsWith<PlaudError.ApiChanged> { client.resolveDownload("f1") }.toString()
        plaud.getFileIdOverride = null
        plaud.presignedOverride = JsonPrimitive(7)
        texts += assertFailsWith<PlaudError.ApiChanged> { client.resolveDownload("f1") }.toString()
        plaud.presignedOverride = null

        s3.expire403 = 1
        assertEquals(SyncOutcome.OK, sync.syncOnce())
        val before = toolCalls().count { it.first == "get_file" }
        runner.runDue()
        assertEquals(listOf(recordingId), db.recordingDao().safeRecordingIds())
        assertEquals(2, toolCalls().count { it.first == "get_file" } - before, "the 403 re-resolves through get_file once")
        val job = db.jobDao().byDedupe(JobKind.DOWNLOAD_AUDIO.name, recordingId)
        assertEquals("DONE", job?.state)
        assertEquals(0, job?.attempt, "the re-resolve is not an attempt")
        assertEquals(0, s3.authorizationSeen)

        val sig = SENTINEL_URL_SIG
        assertTrue(lines.isNotEmpty())
        assertTrue(lines.none { it.contains(sig) }, "a log line carries the presigned URL")
        assertTrue(texts.none { it.contains(sig) || it.contains("X-Amz") }, "an exception or toString carries the presigned URL: $texts")
        val cells = TABLES.flatMap { db.cells(it) }
        assertTrue(cells.isNotEmpty())
        assertTrue(cells.none { it.contains(sig) }, "a DB cell carries the presigned URL")
        for (f in dir.listDirectoryEntries("vault.db*")) {
            assertFalse(Files.readAllBytes(f).decodeToString().contains(sig), "DB file bytes carry the presigned URL")
        }
    }

    private suspend fun VaultDatabase.cells(table: String): List<String> = useReaderConnection { c ->
        c.usePrepared("SELECT * FROM $table") { st ->
            buildList {
                while (st.step()) for (i in 0 until st.getColumnCount()) if (!st.isNull(i)) add(st.getText(i))
            }
        }
    }

    private companion object {
        val TABLES = listOf("source_account", "sync_state", "folder", "audio_blob", "recording", "drive_inbox_item", "job")
        const val TOKEN = "at_getfile_fixture_0001" // pragma: allowlist secret gitleaks:allow (synthetic test bearer)
        const val FIXTURE_DURATION_MS = 5_006L // opus.ogg: 5 s sweep (ffprobe 5.0065 s), as TracerE2ETest
    }
}
