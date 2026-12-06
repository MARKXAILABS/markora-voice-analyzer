package com.markxailabs.markora.plaud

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
import com.markxailabs.markora.sync.SyncEngine
import com.markxailabs.markora.sync.SyncOutcome
import com.markxailabs.markora.vault.DownloadJob
import com.markxailabs.markora.vault.VaultStore
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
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
import kotlin.test.Test
import kotlin.test.assertEquals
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
    }

    private companion object {
        const val TOKEN = "at_getfile_fixture_0001" // pragma: allowlist secret gitleaks:allow (synthetic test bearer)
        const val FIXTURE_DURATION_MS = 5_006L // opus.ogg: 5 s sweep (ffprobe 5.0065 s), as TracerE2ETest
    }
}
