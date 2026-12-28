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
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.privacy.SENTINEL_TITLE
import com.markxailabs.markora.sync.SyncEngine
import com.markxailabs.markora.sync.SyncOutcome
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Path
import java.time.Instant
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

        val accountId = Ids.fromNaturalKey("plaud-account:u1")

        suspend fun recordingCount() = db.useReaderConnection { c -> c.usePrepared("SELECT COUNT(*) FROM recording") { it.step(); it.getLong(0) } }

        /** One INCOMPLETE sync refused for [reason]: API_CHANGED, the reason logged, the reply shape logged, the line set cleared. */
        suspend fun assertRefused(reason: String) {
            val all = lines.joinToString("\n")
            assertEquals(SyncOutcome.INCOMPLETE, sync.syncOnce(), all)
            val log = lines.joinToString("\n")
            assertTrue(lines.any { it.startsWith("sync outcome=INCOMPLETE error=API_CHANGED ") && it.endsWith(" reason=$reason") }, "expected reason=$reason\n$log")
            assertTrue(lines.any { it.startsWith("FACT PLAUD list_files shape: ") }, "no shape line for $reason\n$log")
            assertEquals("API_CHANGED", db.syncStateDao().get(accountId)?.lastErrorKind)
            lines.clear()
        }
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

    /** C-06, T-02-23-2: a page with more items than its echoed page_size is refused; nothing reads it as complete. */
    @Test
    fun pageOverflowIsApiChanged() = world {
        plaud.pageSize = 20
        plaud.recordings += recs(25)
        plaud.replyFieldOverride = "page_size" to JsonPrimitive(10)
        assertRefused("page-overflow")
        assertEquals(0L, recordingCount())
    }

    /** C-06, T-02-23-2: a reply for another page than the one asked for is refused. */
    @Test
    fun pageEchoMismatch() = world {
        plaud.recordings += recs(3)
        plaud.replyFieldOverride = "page" to JsonPrimitive(7)
        assertRefused("page-echo")
        assertEquals(0L, recordingCount())
    }

    /** C-07, T-02-23-3: a page that adds no new id while a next page is pending is a list that never advances. */
    @Test
    fun pageRepeatIsApiChanged() = world {
        plaud.ignorePage = true
        plaud.recordings += recs(60)
        // Bounded: without the guard this list never ends (each page echoes a new page number), so fail, never hang.
        assertEquals(SyncOutcome.INCOMPLETE, withTimeout(30_000) { sync.syncOnce() })
        assertTrue(lines.any { it.startsWith("sync outcome=INCOMPLETE error=API_CHANGED page=2 ") && it.endsWith(" reason=page-repeat") }, lines.joinToString("\n"))
        assertEquals("API_CHANGED", db.syncStateDao().get(accountId)?.lastErrorKind)
        assertEquals(listOf(1, 2), listPages())
    }

    /** C-07, T-02-23-3: more than maxPages pages with more pending ends INCOMPLETE (page-cap); no seen row is marked. */
    @Test
    fun pageCapIsIncomplete() = world {
        plaud.recordings += (1..5).map { FakePlaud.Rec("old$it", "$SENTINEL_TITLE old $it", BASE_MS + it, 4_000L, downloadAvailable = false) }
        assertEquals(SyncOutcome.OK, sync.syncOnce())
        plaud.recordings.clear()
        plaud.recordings += recs(45)
        plaud.pageSize = 10
        lines.clear()

        val capped = SyncEngine(db, source, clock, maxPages = 3)
        assertEquals(SyncOutcome.INCOMPLETE, capped.syncOnce())

        assertTrue(lines.any { it.startsWith("sync outcome=INCOMPLETE error=API_CHANGED ") && it.endsWith(" reason=page-cap") }, lines.joinToString("\n"))
        assertEquals(listOf(1, 2, 3), listPages().takeLast(3), "the cap allows exactly maxPages pages")
        assertEquals(1 + 3, listPages().size, "a fourth page was requested past the cap")
        for (n in 1..5) {
            val old = db.recordingDao().getById(id("old$n"))!!
            assertEquals(0, old.missedListCount, "a capped list marked old$n")
            assertNull(old.remoteGoneAtMs)
        }
        assertEquals(5, db.syncStateDao().get(accountId)?.lastRemoteCount, "the last COMPLETE list's total stays")
    }

    /** C-07: ids repeat across offset pages; each counts once in O-2 and lastRemoteCount; no total → never MISMATCH. */
    @Test
    fun duplicatesAcrossPagesCountOnce() = world {
        val base = recs(55)
        plaud.recordings += base.take(50) + base[49] + base.drop(51) // the 51st repeats the 50th's id
        plaud.reportedTotal = null

        assertEquals(SyncOutcome.OK, sync.syncOnce(), lines.joinToString("\n"))

        assertTrue("FACT O-2 list_total: 54" in lines, lines.filter { it.startsWith("FACT ") }.joinToString("\n"))
        assertEquals(54, db.syncStateDao().get(accountId)?.lastRemoteCount)
        val event = assertNotNull(lines.singleOrNull { it.startsWith("sync outcome=OK ") }, lines.joinToString("\n"))
        assertTrue(" duplicates=1" in event, event)
        assertEquals(54L, recordingCount())
    }

    /** C-06, gap item 5: every required field, missing or mistyped, fails loudly with its code and a shape; never a default. */
    @Test
    fun requiredFieldsFailLoudly() = world {
        plaud.recordings += recs(2)
        for (key in listOf("data", "page", "page_size")) {
            plaud.dropReplyField = key
            assertRefused("missing:$key")
        }
        plaud.dropReplyField = null
        for (key in listOf("id", "name", "created_at", "start_at", "duration")) {
            plaud.dropItemField = key
            assertRefused("missing:$key")
        }
        plaud.dropItemField = null
        assertEquals(0L, recordingCount(), "a refused page wrote rows")

        val replyCases = listOf<Pair<Pair<String, JsonElement>, String>>(
            ("data" to JsonArray(listOf(JsonPrimitive(1)))) to "data-item",
            ("page_size" to JsonPrimitive("50")) to "type:page_size",
            ("page_size" to JsonPrimitive(0)) to "type:page_size",
        )
        for ((override, reason) in replyCases) {
            plaud.replyFieldOverride = override
            assertRefused(reason)
        }
        plaud.replyFieldOverride = null
        val itemCases = listOf<Pair<Pair<String, JsonElement>, String>>(
            ("duration" to JsonPrimitive("5")) to "type:duration",
            ("duration" to JsonPrimitive(-1)) to "type:duration",
            ("created_at" to JsonPrimitive(BASE_MS)) to "type:created_at",
            ("name" to JsonPrimitive(7)) to "type:name",
        )
        for ((override, reason) in itemCases) {
            plaud.itemFieldOverride = override
            assertRefused(reason)
        }
        assertEquals(0L, recordingCount(), "a refused page wrote rows")

        plaud.itemFieldOverride = "name" to JsonNull
        assertEquals(SyncOutcome.OK, sync.syncOnce(), lines.joinToString("\n"))
        assertEquals(PlaudMcpClient.UNTITLED, db.recordingDao().getById(id("f1"))?.title)
    }

    /** C-06, T-02-23-5: ISO Z, ISO offset, epoch ms and epoch s parse to the same instant; a zone-less time is refused. */
    @Test
    fun timeFormatsParsedOrRefused() {
        for (format in listOf(FakePlaud.TimeFormat.ISO_Z, FakePlaud.TimeFormat.ISO_OFFSET, FakePlaud.TimeFormat.EPOCH_MS, FakePlaud.TimeFormat.EPOCH_S)) world {
            plaud.timeFormat = format
            val recs = recs(3) // whole seconds, so epoch s loses nothing
            plaud.recordings += recs
            assertEquals(SyncOutcome.OK, sync.syncOnce(), "$format\n" + lines.joinToString("\n"))
            for (rec in recs) assertEquals(rec.createdAtMs, db.recordingDao().getById(id(rec.fileId))?.recordedAtMs, "$format")
        }
        world {
            plaud.timeFormat = FakePlaud.TimeFormat.NO_ZONE
            plaud.recordings += recs(3)
            assertRefused("format:created_at")
            assertEquals(0L, recordingCount())
        }
        world {
            plaud.timeFormat = FakePlaud.TimeFormat.NO_ZONE
            plaud.recordings += recs(3)
            assertEquals(SyncOutcome.INCOMPLETE, sync.syncOnce())
            assertEquals(
                listOf("FACT PLAUD list_files time_format: created_at=9999-99-99T99:99:99 start_at=9999-99-99T99:99:99"),
                lines.filter { it.startsWith("FACT PLAUD list_files time_format: ") },
                "the refused format still leaves its signature",
            )
        }
    }

    /** D-10 amendment: recordedAt is the earlier of start_at and created_at; page 1's ordering counts show which. */
    @Test
    fun recordedAtIsTheEarlierTime() = world {
        plaud.createdBeforeStart = true
        val recs = recs(3)
        plaud.recordings += recs

        assertEquals(SyncOutcome.OK, sync.syncOnce(), lines.joinToString("\n"))

        for (rec in recs) assertEquals(rec.createdAtMs - 60_000L, db.recordingDao().getById(id(rec.fileId))?.recordedAtMs)
        val page1 = assertNotNull(lines.singleOrNull { it.startsWith("FACT PLAUD list_files page1: ") }, lines.joinToString("\n"))
        assertTrue(" start_after_created=3" in page1, page1)
    }

    /**
     * C-01, T-02-23-6: page 1 writes the time-value signatures and the ordering/span counts once, never a value; with
     * 4 s recordings one span cannot match both units, so span_is_s / span_is_ms name the list's duration unit.
     */
    @Test
    fun page1FactsCarryNoValue() {
        for ((unit, spans) in listOf("ms" to "span_is_s=0 span_is_ms=3", "s" to "span_is_s=3 span_is_ms=0")) world {
            plaud.durationUnit = unit
            val recs = (1..3).map { FakePlaud.Rec("fileid_q${it}x7", "$SENTINEL_TITLE q$it", BASE_MS + it * 60_000L, 4_000L, downloadAvailable = false) }
            plaud.recordings += recs

            assertEquals(SyncOutcome.OK, sync.syncOnce(), lines.joinToString("\n"))

            assertEquals(
                listOf("FACT PLAUD list_files time_format: created_at=9999-99-99T99:99:99Z start_at=9999-99-99T99:99:99Z"),
                lines.filter { it.startsWith("FACT PLAUD list_files time_format: ") },
            )
            assertEquals(
                listOf("FACT PLAUD list_files page1: items=3 team_files=0 start_before_created=3 start_equals_created=0 start_after_created=0 $spans"),
                lines.filter { it.startsWith("FACT PLAUD list_files page1: ") },
                unit,
            )
            val values = recs.flatMap { r ->
                listOf(r.fileId, r.name, Instant.ofEpochMilli(r.createdAtMs).toString(), Instant.ofEpochMilli(r.createdAtMs + r.durationMs).toString())
            } + SENTINEL_TITLE
            for (line in lines) for (v in values) assertFalse(line.contains(v), "a log line carries a value: ${line.take(80)}")
        }
        world {
            plaud.pageSize = 10
            plaud.recordings += recs(12)
            assertEquals(SyncOutcome.OK, sync.syncOnce(), lines.joinToString("\n"))
            assertEquals(listOf(1, 2), listPages())
            assertEquals(1, lines.count { it.startsWith("FACT PLAUD list_files time_format: ") }, "time_format repeated on page 2")
            assertEquals(1, lines.count { it.startsWith("FACT PLAUD list_files page1: ") }, "page1 repeated on page 2")
            assertTrue(lines.any { it.startsWith("FACT PLAUD list_files page1: items=10 ") }, lines.joinToString("\n"))
        }
    }

    private companion object {
        const val BASE_MS = 1_763_000_000_000L
        const val TOKEN = "at_listfiles_fixture_0001" // pragma: allowlist secret gitleaks:allow (synthetic test bearer)
    }
}
