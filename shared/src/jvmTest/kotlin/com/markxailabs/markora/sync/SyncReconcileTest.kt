package com.markxailabs.markora.sync

import androidx.room3.useWriterConnection
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Ids
import com.markxailabs.markora.db.AudioBlobEntity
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
import com.markxailabs.markora.privacy.ALL_SENTINELS
import com.markxailabs.markora.privacy.SENTINEL_TITLE
import com.markxailabs.markora.vault.DownloadJob
import com.markxailabs.markora.vault.VaultStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * SYNC-01 completeness and crash safety on fakes (C-07, D-05): every sync lists every page, saves each page before
 * asking for the next, never stops at a known item, restarts at page 1 after an interruption, and runs once for
 * concurrent callers. Also the C-01 FACT lines the app itself writes.
 */
class SyncReconcileTest {
    private val bytes = Files.readAllBytes(Paths.get(System.getProperty("markora.fixtures")).resolve("opus.ogg"))

    private inner class World {
        val dir: Path = createTempDirectory("reconcile")
        val clock = TestClock()
        val s3 = FakeS3()
        val plaud = FakePlaud(bearer = TOKEN, s3Host = s3.host)
        val net = FakeNet(plaud, s3)
        val http = HttpClients(net.engine)
        val source = PlaudMcpClient(http, StaticPlaudAuth(TOKEN))
        val db: VaultDatabase = openVaultDatabase(dir.resolve("vault.db"))
        val sync = SyncEngine(db, source, clock)
        val runner = JobRunner(db, mapOf(JobKind.DOWNLOAD_AUDIO to DownloadJob(db, VaultStore(dir, clock), source, http, clock)), clock)
        val accountId = Ids.fromNaturalKey("plaud-account:u1")

        fun rec(fileId: String, createdAtMs: Long, available: Boolean = false, title: String = "Recording $fileId") =
            FakePlaud.Rec(fileId, title, createdAtMs, 4_000L, downloadAvailable = available)

        fun id(fileId: String) = Ids.fromNaturalKey("plaud:u1/$fileId")

        /** The `list_files` requests in order, each as its `page` argument (1-based). */
        fun listPages(from: Int = 0): List<Int?> = net.log.drop(from)
            .filter { it.body.contains("\"list_files\"") }
            .map { Regex("\"page\":(\\d+)").find(it.body)?.groupValues?.get(1)?.toInt() }

        suspend fun exec(sql: String) = db.useWriterConnection { t -> t.usePrepared(sql) { it.step() } }

        suspend fun runAt(ms: Long) {
            clock.now = ms
            runner.runDue()
        }
    }

    private fun world(block: suspend World.() -> Unit) = runBlocking {
        val w = World()
        try {
            w.block()
        } finally {
            w.db.close()
        }
    }

    /** D-05: a late upload with an older recorded date sits on page 3 behind known items; it is still found. */
    @Test
    fun lateUploadOlderDate() = world {
        plaud.pageSize = 2
        plaud.recordings += (1..4).map { rec("f$it", 1_763_000_000_000L + it * 60_000L) }
        assertEquals(SyncOutcome.OK, sync.syncOnce())
        val oldest = plaud.recordings.minOf { it.createdAtMs }
        plaud.recordings += rec("late", oldest - 86_400_000L) // listed last, dated before every known item
        val mark = net.log.size

        assertEquals(SyncOutcome.OK, sync.syncOnce())

        assertEquals(listOf(1, 2, 3), listPages(mark), "the sync stopped at a known item")
        val late = assertNotNull(db.recordingDao().getById(id("late")))
        assertEquals(oldest - 86_400_000L, late.recordedAtMs)
        assertEquals(5, db.recordingDao().knownPlaudIds(accountId).size)
    }

    /** D-05, C-07: a connection lost while fetching page 2 keeps page 1's rows, records INCOMPLETE, marks nothing. */
    @Test
    fun pageSavedBeforeNext() = world {
        plaud.pageSize = 2
        plaud.recordings += (1..3).map { rec("old$it", 1_762_000_000_000L + it) }
        assertEquals(SyncOutcome.OK, sync.syncOnce())
        // Plaud now lists two new recordings first; the old three would each be a first miss if a guard ran.
        plaud.recordings.clear()
        plaud.recordings += listOf(rec("new1", 1_763_000_000_001L), rec("new2", 1_763_000_000_002L), rec("new3", 1_763_000_000_003L))
        plaud.failListAtPage = 2

        assertEquals(SyncOutcome.INCOMPLETE, sync.syncOnce())

        assertNotNull(db.recordingDao().getById(id("new1")), "page 1 was not saved before page 2 was requested")
        assertNotNull(db.recordingDao().getById(id("new2")))
        assertNull(db.recordingDao().getById(id("new3")), "page 3 cannot exist after page 2 failed")
        assertNotNull(db.jobDao().byDedupe(JobKind.DOWNLOAD_AUDIO.name, id("new1")), "page 1's jobs were enqueued with it")
        for (n in 1..3) {
            val old = db.recordingDao().getById(id("old$n"))!!
            assertEquals(0, old.missedListCount, "an incomplete list marked old$n")
            assertNull(old.remoteGoneAtMs)
        }
        val state = assertNotNull(db.syncStateDao().get(accountId))
        assertEquals("INCOMPLETE", state.lastOutcome)
        assertEquals("NETWORK", state.lastErrorKind)
        assertEquals(3, state.lastRemoteCount, "the last COMPLETE list's total stays")
        assertEquals(SyncFailure("NETWORK", 2), sync.lastFailure.value)
    }

    /** C-07: no cursor is stored; the sync after an interruption starts again at page 1 and completes. */
    @Test
    fun restartAtPageOne() = world {
        plaud.pageSize = 2
        plaud.recordings += (1..5).map { rec("f$it", 1_763_000_000_000L + it) }
        plaud.failListAtPage = 2
        assertEquals(SyncOutcome.INCOMPLETE, sync.syncOnce())
        plaud.failListAtPage = null
        val mark = net.log.size

        assertEquals(SyncOutcome.OK, sync.syncOnce())

        assertEquals(listOf(1, 2, 3), listPages(mark), "the second sync did not restart at page 1")
        assertEquals(5, db.recordingDao().knownPlaudIds(accountId).size)
        assertNull(sync.lastFailure.value)
        assertNull(db.syncStateDao().get(accountId)?.lastErrorKind, "a complete list clears the error")
    }

    /** SYNC-01 concurrency: two syncOnce calls at the same time run ONE list pass and share its outcome. */
    @Test
    fun singleFlight() = world {
        plaud.recordings += (1..3).map { rec("f$it", 1_763_000_000_000L + it) }
        plaud.listDelayMs = 300
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val a = scope.async { sync.syncOnce() }
            val b = scope.async { sync.syncOnce() }
            assertEquals(SyncOutcome.OK, a.await())
            assertEquals(SyncOutcome.OK, b.await())
        } finally {
            scope.cancel()
        }
        assertEquals(listOf<Int?>(1), listPages(), "two list passes ran")
        assertEquals(1, net.log.count { it.body.contains("\"initialize\"") })
        val mark = net.log.size
        assertEquals(SyncOutcome.OK, sync.syncOnce(), "a later call runs again")
        assertEquals(listOf<Int?>(1), listPages(mark))
    }

    /** D-07, C-05: after a sync every not-safe Plaud recording has a QUEUED job; a safe one keeps its DONE job. */
    @Test
    fun reQueueNotSafe() = world {
        plaud.recordings += (1..4).map { rec("f$it", 1_763_000_000_000L + it) }
        assertEquals(SyncOutcome.OK, sync.syncOnce())
        // f3 was safe until the startup check found its file gone; f4 is safe.
        for ((f, sha, lost) in listOf(Triple("f3", "c".repeat(64), clock.now), Triple("f4", "d".repeat(64), null))) {
            db.audioBlobDao().insertIgnore(AudioBlobEntity(sha, "0".repeat(32), 10, "ogg", "audio/ogg", 4_000, "UNCHECKED", 1, "SHA", null, id(f), lost))
            assertEquals(1, db.recordingDao().setAudio(id(f), sha))
        }
        exec("UPDATE job SET state = 'FAILED', attempt = 6, errorKind = 'HTTP_5XX' WHERE dedupeKey = '${id("f1")}'")
        exec("UPDATE job SET state = 'BLOCKED', errorKind = 'DISK_FULL' WHERE dedupeKey = '${id("f2")}'")
        exec("UPDATE job SET state = 'DONE' WHERE dedupeKey IN ('${id("f3")}', '${id("f4")}')")

        assertEquals(SyncOutcome.OK, sync.syncOnce())

        for (f in listOf("f1", "f2", "f3")) {
            val job = assertNotNull(db.jobDao().byDedupe(JobKind.DOWNLOAD_AUDIO.name, id(f)))
            assertEquals("QUEUED", job.state, "$f is not safe and was not re-queued")
            assertEquals(0, job.attempt)
        }
        assertEquals("DONE", db.jobDao().byDedupe(JobKind.DOWNLOAD_AUDIO.name, id("f4"))?.state, "a safe recording was re-queued")
        assertEquals(db.recordingDao().notSafeIds(accountId).toSet(), setOf(id("f1"), id("f2"), id("f3")))
    }

    /**
     * P3-CR-03: an object that fails verification every time costs one download a day, not one per sync, and one
     * quarantined copy. The user's "Download audio again" still runs at once, and other failures are still
     * re-queued by every sync ([reQueueNotSafe]).
     */
    @Test
    fun badObjectIsNotRefetchedOnEverySync() = world {
        s3.put("/audio/f1.ogg", bytes)
        s3.flipByteAt = 200 // every response is damaged the same way
        plaud.recordings += rec("f1", 1_763_000_000_000L, available = true)
        fun gets() = net.log.count { it.host == s3.host }
        fun quarantined() = Files.list(dir.resolve("vault/quarantine")).use { it.toList() }
        val start = clock.now

        for (n in 0..2) {
            clock.now = start + n * 30 * 60_000L
            assertEquals(SyncOutcome.OK, sync.syncOnce())
            runner.runDue()
        }
        assertEquals("VERIFY_FAILED", db.jobDao().byDedupe(JobKind.DOWNLOAD_AUDIO.name, id("f1"))?.errorKind)
        assertEquals(1, gets(), "three syncs downloaded the bad object more than once")
        assertEquals(1, quarantined().size)

        // What LibraryController.retryDownload does: immediate, and the same bytes are not kept twice.
        db.jobDao().enqueue(JobKind.DOWNLOAD_AUDIO.name, id("f1"), clock.now)
        runner.runDue()
        assertEquals(2, gets(), "the user's retry must not wait")
        assertEquals(1, quarantined().size, "an identical copy was quarantined twice")
        val kept = quarantined().single()

        s3.flipByteAt = 201 // different bad bytes: a new copy, and the old one stays
        db.jobDao().enqueue(JobKind.DOWNLOAD_AUDIO.name, id("f1"), clock.now)
        runner.runDue()
        assertEquals(2, quarantined().size, "different bytes are always kept")
        assertTrue(Files.exists(kept), "a quarantined file was removed")

        s3.flipByteAt = null // Plaud serves good bytes again: the sync a day later picks them up by itself
        clock.now += 24 * 3_600_000L
        assertEquals(SyncOutcome.OK, sync.syncOnce())
        runner.runDue()
        assertTrue(id("f1") in db.recordingDao().safeRecordingIds(), "never retried after the delay")
        assertEquals(2, quarantined().size, "quarantined audio is never removed")
    }

    /**
     * C-01 FACT producers: a complete 3-item list and downloads with plain ETags write exactly the PLAUD tools, list_files
     * page-1, O-2, PAGE and O-5 lines; a resumed download writes its Range status (206, or 200 when the server ignores Range). The first
     * not-ready `get_file` reply writes its shape once per client (C-01 amendment 2026-12-06); it runs beside the first
     * download, so it is asserted by count and content, not position. No captured line carries a sentinel, a file_id or a title.
     */
    @Test
    fun factLines() = world {
        val lines = CopyOnWriteArrayList<String>()
        val previous = AppLog.sink
        AppLog.sink = { lines += it }
        try {
            val ids = listOf("fileid_a71c", "fileid_b82d", "fileid_c93e")
            plaud.recordings += ids.mapIndexed { i, f ->
                rec(f, 1_763_000_000_000L + i, available = i == 0, title = "$SENTINEL_TITLE recording $i")
            }
            for (f in ids) s3.put("/audio/$f.ogg", bytes)

            assertEquals(SyncOutcome.OK, sync.syncOnce())
            runAt(clock.now) // the first downloads in one GET; the others wait on Plaud

            // The second one resumes after a dropped connection (206); the third after one whose Range is ignored (200).
            for ((i, ignoreRange) in listOf(1 to false, 2 to true)) {
                plaud.recordings[i] = rec(ids[i], 1_763_000_000_000L + i, available = true, title = "$SENTINEL_TITLE recording $i")
                s3.ignoreRange = false
                s3.truncateNextAt = bytes.size / 3
                runAt(clock.now + 31 * 60_000L) // past the 30-minute WaitRemote re-check
                val job = db.jobDao().byDedupe(JobKind.DOWNLOAD_AUDIO.name, id(ids[i]))!!
                assertEquals("QUEUED", job.state, "the truncated GET should leave a resumable partial")
                s3.ignoreRange = ignoreRange
                runAt(job.nextRunAtMs)
                assertEquals("DONE", db.jobDao().byDedupe(JobKind.DOWNLOAD_AUDIO.name, id(ids[i]))?.state)
            }

            // Per-tool schema lines are asserted in PlaudMcpClientTest.toolSchemasLoggedAsShape (one per tool, 5 here).
            val notReadyShape = "FACT PLAUD get_file shape: "
            assertEquals(
                listOf(
                    notReadyShape + "{contributed_at:null,created_at:str,duration:int,id:str,is_team_file:bool,name:str," +
                        "note_list:[0x],presigned_url:null,serial_number:null,source_list:[0x],start_at:str}",
                ),
                lines.filter { it.startsWith(notReadyShape) },
                "the not-ready get_file shape is logged exactly once per client",
            )
            val facts = lines.filter {
                it.startsWith("FACT ") && !it.startsWith("FACT PLAUD tool ") && !it.startsWith("FACT PLAUD token scope") &&
                    !it.startsWith(notReadyShape)
            }
            assertEquals(
                listOf(
                    "FACT PLAUD tools: " + FakePlaud.RESHAPED_TOOLS.sorted().joinToString(","), // initialize's tools/list (WINDOWS #35)
                    // list page 1 (C-01 amendment 2026-12-06): the first item's time signatures, then the page's counts
                    "FACT PLAUD list_files time_format: created_at=9999-99-99T99:99:99Z start_at=9999-99-99T99:99:99Z",
                    "FACT PLAUD list_files page1: items=3 team_files=0 start_before_created=3 start_equals_created=0 " +
                        "start_after_created=0 span_is_s=0 span_is_ms=3",
                    "FACT O-2 list_total: 3",
                    "FACT PAGE limit_accepted: 50", // the page_size list_files echoed on page 1
                    "FACT O-2 coverage: none", // list_files reports no coverage or sources
                    "FACT O-5 etag_plain_md5: yes",
                    "FACT PLAUD audio container: ogg-opus",
                    "FACT PLAUD duration_unit: ms",
                    "FACT O-5 range_status: 206",
                    "FACT O-5 etag_plain_md5: yes",
                    "FACT PLAUD audio container: ogg-opus",
                    "FACT PLAUD duration_unit: ms",
                    "FACT O-5 range_status: 200",
                    "FACT O-5 etag_plain_md5: yes",
                    "FACT PLAUD audio container: ogg-opus",
                    "FACT PLAUD duration_unit: ms",
                ),
                facts,
            )
            assertTrue(lines.size > facts.size, "the event log was captured too")
            for (line in lines) {
                for (bad in ALL_SENTINELS + ids + "X-Amz-") assertFalse(line.contains(bad), "a log line carries $bad: ${line.take(60)}")
            }
            val md5 = MessageDigest.getInstance("MD5").digest(bytes).toHexString()
            assertTrue(lines.none { it.contains(md5) }, "an ETag value reached the log")
        } finally {
            AppLog.sink = previous
        }
    }

    private companion object {
        const val TOKEN = "at_reconcile_fixture_0001" // pragma: allowlist secret gitleaks:allow (synthetic test bearer)
    }
}
