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
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.privacy.SENTINEL_TITLE
import com.markxailabs.markora.sync.SyncEngine
import com.markxailabs.markora.sync.SyncOutcome
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Sync lists through Plaud's live `list_files{page, page_size}` (D-03 amendment 2026-12-06, C-06, C-07, gap items 1
 * and 5 of 02-GAP-PLAUD-RESHAPE.md): page 1-based with page_size 50, the list ends only on a page shorter than the
 * ECHOED page_size (a server that clamps the size still pages to the end), and every page lands as rows.
 */
class PlaudListFilesTest {
    private inner class World {
        val dir: Path = createTempDirectory("listfiles")
        val clock = TestClock()
        val s3 = FakeS3()
        val plaud = FakePlaud(bearer = TOKEN, s3Host = s3.host).apply { toolNames = FakePlaud.RESHAPED_TOOLS }
        val net = FakeNet(plaud, s3)
        val source = PlaudMcpClient(HttpClients(net.engine), StaticPlaudAuth(TOKEN))
        val db: VaultDatabase = openVaultDatabase(dir.resolve("vault.db"))
        val sync = SyncEngine(db, source, clock)
        val lines = CopyOnWriteArrayList<String>()

        fun recs(n: Int, durationMs: Long = 4_000L) = (1..n).map {
            FakePlaud.Rec("f$it", "$SENTINEL_TITLE $it", BASE_MS + it * 60_000L, durationMs, downloadAvailable = false)
        }

        fun id(fileId: String) = Ids.fromNaturalKey("plaud:u1/$fileId")

        /** The `list_files` requests in order, each as its `arguments` object. */
        fun listArgs(): List<JsonObject> = net.log
            .filter { it.path == "/mcp" && it.body.contains("\"list_files\"") }
            .map { Json.parseToJsonElement(it.body).jsonObject["params"]!!.jsonObject["arguments"]!!.jsonObject }

        fun listPages(): List<Int> = listArgs().map { it["page"]!!.jsonPrimitive.int }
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

    /** C-06: the live shape syncs; exactly `{page:1, page_size:50}` is sent; recordedAt is the earlier time; no URL is kept. */
    @Test
    fun listFilesLiveShapeSyncs() = world {
        val recs = recs(3)
        plaud.recordings += recs

        assertEquals(SyncOutcome.OK, sync.syncOnce(), lines.joinToString("\n"))

        assertEquals(JsonObject(mapOf("page" to JsonPrimitive(1), "page_size" to JsonPrimitive(50))), listArgs().first())
        for (rec in recs) {
            val row = assertNotNull(db.recordingDao().getById(id(rec.fileId)), "${rec.fileId} was not imported")
            assertEquals(rec.createdAtMs, row.recordedAtMs, "recordedAt is not start_at, the earlier time")
            assertEquals(rec.name, row.title)
            assertNull(row.durationMs, "the list duration was stored before its unit is settled (WINDOWS #41)")
            val meta = assertNotNull(row.sourceMetaJson)
            for (bad in listOf("presigned_url", "X-Amz")) assertFalse(meta.contains(bad), "sourceMetaJson keeps $bad")
        }
        assertTrue(net.log.filter { it.path == "/mcp" }.none { it.body.contains("\"list_recordings\"") }, "the removed list tool was called")
    }

    /** C-07: 120 recordings at page_size 50 → pages 1, 2, 3 (50, 50, 20), ending on the short page; every row lands. */
    @Test
    fun pagesUntilShortPage() = world {
        plaud.recordings += recs(120)

        assertEquals(SyncOutcome.OK, sync.syncOnce(), lines.joinToString("\n"))

        assertEquals(listOf(1, 2, 3), listPages())
        assertTrue(listArgs().all { it["page_size"] == JsonPrimitive(50) }, "every page asks for page_size 50")
        assertEquals(120, db.recordingDao().knownPlaudIds(Ids.fromNaturalKey("plaud-account:u1")).size)
    }

    /**
     * T-02-23-1: a server that clamps page_size to 20 echoes 20; the list pages 20, 20, 5 to the end. Judging the end
     * against the requested 50 would stop after page 1 and drop 25 recordings.
     */
    @Test
    fun clampedPageSizeStillPagesToTheEnd() = world {
        plaud.pageSize = 20
        plaud.recordings += recs(45)

        assertEquals(SyncOutcome.OK, sync.syncOnce(), lines.joinToString("\n"))

        assertEquals(listOf(1, 2, 3), listPages())
        assertEquals(45, db.recordingDao().knownPlaudIds(Ids.fromNaturalKey("plaud-account:u1")).size, "the clamp dropped recordings")
        assertTrue("FACT PAGE limit_accepted: 20" in lines, lines.filter { it.startsWith("FACT ") }.joinToString("\n"))
    }

    private companion object {
        const val BASE_MS = 1_763_000_000_000L
        const val TOKEN = "at_listfiles_fixture_0001" // pragma: allowlist secret gitleaks:allow (synthetic test bearer)
    }
}
