package com.markxailabs.markora.vault

import androidx.room3.useReaderConnection
import androidx.room3.useWriterConnection
import com.markxailabs.markora.audio.OggDemux
import com.markxailabs.markora.audio.OggOpusReader
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Ids
import com.markxailabs.markora.db.JobEntity
import com.markxailabs.markora.db.RecordingEntity
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.db.openVaultDatabase
import com.markxailabs.markora.fakes.FakeNet
import com.markxailabs.markora.fakes.FakePlaud
import com.markxailabs.markora.fakes.FakeS3
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.jobs.JobKind
import com.markxailabs.markora.jobs.JobRunner
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.plaud.PlaudAccount
import com.markxailabs.markora.plaud.PlaudDownload
import com.markxailabs.markora.plaud.PlaudError
import com.markxailabs.markora.plaud.PlaudPage
import com.markxailabs.markora.plaud.PlaudSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.security.MessageDigest
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * D-07 / D-09 / C-04 / C-05 durability on fakes: Range + If-Match resume, a server that ignores the range,
 * a changed object (412), an expired URL (403), disk full, an unfinished Plaud upload, auth loss, the
 * backoff cap, lease expiry, duplicate bytes and a failed verification. After every case the database
 * holds no presigned-URL text (T-12).
 */
class DownloadJobTest {
    private val fixture: Path = Paths.get(System.getProperty("markora.fixtures")).resolve("opus.ogg")
    private val bytes: ByteArray = Files.readAllBytes(fixture)
    private val fixtureSha = MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()

    /** resolveDownload only (the MCP client is covered by TracerE2ETest); counts calls, injects errors. */
    private class StubPlaud(private val s3Host: String) : PlaudSource {
        var resolves = 0
        var available = true
        var error: PlaudError? = null
        var durationRaw: Long? = null
        override suspend fun account(): PlaudAccount = error("unused")
        override suspend fun listPage(cursor: String?): PlaudPage = error("unused")
        override suspend fun resolveDownload(fileId: String): PlaudDownload {
            resolves++
            error?.let { throw it }
            return PlaudDownload(
                "https://$s3Host/audio/$fileId.ogg?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Expires=3600&X-Amz-Signature=$SIG",
                null, "AUDIO", available, durationRaw,
            )
        }
    }

    /** A vault whose disk can be made full: writes fail with ENOSPC's message, free space is settable. */
    private class TestVault(dir: Path, clock: TestClock) : VaultStore(dir, clock) {
        @Volatile var writesFail = false
        @Volatile var free = Long.MAX_VALUE
        override fun freeBytes(): Long = free
        override fun openStaging(id: String, append: Boolean): OutputStream {
            val real = super.openStaging(id, append)
            if (!writesFail) return real
            return object : OutputStream() {
                override fun write(b: Int) = throw IOException("No space left on device")
                override fun write(b: ByteArray, off: Int, len: Int) = throw IOException("No space left on device")
                override fun close() = real.close()
            }
        }
    }

    private inner class World {
        val dir: Path = createTempDirectory("download")
        val clock = TestClock()
        val s3 = FakeS3()
        val net = FakeNet(FakePlaud(s3Host = s3.host), s3)
        val http = HttpClients(net.engine)
        val plaud = StubPlaud(s3.host)
        val db: VaultDatabase = openVaultDatabase(dir.resolve("vault.db"))
        val vault = TestVault(dir, clock)
        val handler = DownloadJob(db, vault, plaud, http, clock)
        val runner = JobRunner(db, mapOf(JobKind.DOWNLOAD_AUDIO to handler), clock, freeBytes = vault::freeBytes)

        suspend fun recording(fileId: String, discoveredAtMs: Long = clock.now, durationMs: Long = FIXTURE_DURATION_MS): String {
            val id = Ids.fromNaturalKey("plaud:u1/$fileId")
            s3.objects.putIfAbsent("/audio/$fileId.ogg", bytes)
            db.recordingDao().insertIgnore(rec(id, fileId, discoveredAtMs, durationMs))
            db.jobDao().enqueue(JobKind.DOWNLOAD_AUDIO.name, id, clock.now)
            return id
        }

        suspend fun sql(statement: String) = db.useWriterConnection { c -> c.usePrepared(statement) { it.step() } }
        suspend fun job(id: String): JobEntity = assertNotNull(db.jobDao().byDedupe(JobKind.DOWNLOAD_AUDIO.name, id))
        fun staging(id: String): Path = dir.resolve("vault/staging/$id.part")
        fun s3Gets() = net.log.filter { it.host == s3.host }
        fun header(r: FakeNet.Request, name: String) = r.headers.entries.firstOrNull { it.key.equals(name, true) }?.value?.singleOrNull()

        suspend fun runAt(ms: Long) {
            clock.now = ms
            runner.runDue()
        }
    }

    private fun world(block: suspend World.() -> Unit) = runBlocking {
        val w = World()
        try {
            w.block()
            w.assertNoUrlStored()
        } finally {
            w.db.close()
        }
    }

    private suspend fun World.assertNoUrlStored() {
        val cells = db.useReaderConnection { c ->
            TABLES.flatMap { t ->
                c.usePrepared("SELECT * FROM $t") { st ->
                    buildList { while (st.step()) for (i in 0 until st.getColumnCount()) if (!st.isNull(i)) add(st.getText(i)) }
                }
            }
        }
        for (bad in listOf("X-Amz-Signature", SIG)) assertEquals(0, cells.count { it.contains(bad) }, "a stored value contains $bad")
        for (f in dir.listDirectoryEntries("vault.db*")) {
            val text = Files.readAllBytes(f).decodeToString()
            assertFalse(text.contains("X-Amz-Signature") || text.contains(SIG), "DB file bytes carry a URL")
        }
    }

    private suspend fun World.assertSafeWithFixture(id: String) {
        assertEquals(fixtureSha, db.recordingDao().getById(id)?.audioSha256)
        assertTrue(id in db.recordingDao().safeRecordingIds())
        assertEquals("DONE", job(id).state)
        val file = dir.resolve("vault/audio/$fixtureSha.ogg")
        assertTrue(Files.readAllBytes(file).contentEquals(bytes), "vault bytes differ from the fixture")
        assertFalse(staging(id).exists(), "staging left behind")
    }

    @Test
    fun resumeWithRange() = world {
        val id = recording("f1")
        val cut = bytes.size * 40 / 100
        s3.truncateNextAt = cut // the connection drops after 40%
        runAt(clock.now)
        val afterDrop = job(id)
        assertEquals("QUEUED", afterDrop.state)
        assertEquals(cut.toLong(), Files.size(staging(id)), "the partial is kept")
        val etag = s3.etagOf(bytes)
        assertEquals(etag, afterDrop.remoteRef, "the ETag (never the URL) is stored for the resume")

        runAt(afterDrop.nextRunAtMs)
        val resume = s3Gets().last()
        assertEquals("bytes=$cut-", header(resume, "Range"))
        assertEquals(etag, header(resume, "If-Match"))
        assertSafeWithFixture(id)
        assertEquals(1, s3Gets().count { header(it, "Range") != null })
    }

    /**
     * P5-WR-03: a real drop is an exception, not a short body. The body breaks twice (a fresh GET, then a resumed one)
     * and one connection never opens: each time the bytes received stay, and the next attempt asks only for the rest.
     */
    @Test
    fun brokenConnectionKeepsThePartialAndResumes() = world {
        val id = recording("f1")
        val etag = s3.etagOf(bytes)
        val (a, b) = bytes.size / 4 to bytes.size / 3
        fun assertWaitingToResume(attempt: Int, have: Int) = runBlocking {
            assertEquals(listOf("QUEUED", "NETWORK", attempt, etag), job(id).let { listOf(it.state, it.errorKind, it.attempt, it.remoteRef) })
            assertNull(job(id).errorDetail, "handled as a drop, not caught as an unexpected failure")
            assertEquals(have.toLong(), job(id).progressDone)
            assertEquals(clock.now + JobRunner.backoffMs(attempt), job(id).nextRunAtMs)
            assertTrue(Files.readAllBytes(staging(id)).contentEquals(bytes.copyOf(have)), "the first $have bytes are kept")
        }
        fun breakAfter(n: Int, onDisk: Int) {
            s3.breakNextAt = n
            s3.breakWhen = { staging(id).let { it.exists() && Files.size(it) >= onDisk } }
        }
        breakAfter(a, onDisk = a)
        runAt(clock.now)
        assertWaitingToResume(attempt = 1, have = a)

        breakAfter(b, onDisk = a + b)
        runAt(job(id).nextRunAtMs)
        assertWaitingToResume(attempt = 2, have = a + b)

        s3.refuseConnections = 1
        runAt(job(id).nextRunAtMs)
        assertWaitingToResume(attempt = 3, have = a + b)

        runAt(job(id).nextRunAtMs)
        assertEquals(listOf(null, "bytes=$a-", "bytes=${a + b}-", "bytes=${a + b}-"), s3Gets().map { header(it, "Range") })
        assertEquals(listOf(null, etag, etag, etag), s3Gets().map { header(it, "If-Match") })
        assertSafeWithFixture(id)
    }

    @Test
    fun rangeIgnored() = world {
        val id = recording("f1")
        s3.truncateNextAt = bytes.size / 3
        runAt(clock.now)
        s3.ignoreRange = true // the server answers the Range request with 200 and the whole object
        runAt(job(id).nextRunAtMs)
        assertEquals("bytes=${bytes.size / 3}-", header(s3Gets().last(), "Range"))
        assertSafeWithFixture(id)
    }

    @Test
    fun etagChanged() = world {
        val id = recording("f1")
        s3.truncateNextAt = bytes.size / 2
        runAt(clock.now)
        s3.ifMatchFails = 1 // the object changed: 412
        runAt(job(id).nextRunAtMs)
        val gets = s3Gets()
        assertEquals(3, gets.size)
        assertNotNull(header(gets[1], "If-Match"))
        assertNull(header(gets[2], "Range"), "after 412 the download restarts from zero")
        assertNull(header(gets[2], "If-Match"), "after 412 the old ETag is cleared")
        assertSafeWithFixture(id)
        assertEquals(1, job(id).attempt, "only the dropped connection counted")
    }

    // ---- P5-WR-05: every way a resume could splice the wrong bytes onto a partial ----

    /** A partial whose object cannot be pinned (no stored ETag) is never resumed. */
    @Test
    fun partialWithoutAnEtagStartsOver() = world {
        val id = recording("f1")
        s3.truncateNextAt = bytes.size / 2
        runAt(clock.now)
        db.jobDao().setRemoteRef(job(id).id, null, clock.now)
        runAt(job(id).nextRunAtMs)
        assertNull(header(s3Gets().last(), "Range"), "nothing to pin the partial to: a fresh GET")
        assertEquals(2, s3Gets().size)
        assertSafeWithFixture(id)
    }

    /** A 206 that does not say it continues exactly where the partial ends is not appended. */
    @Test
    fun wrongContentRangeStartsOver() {
        val n = bytes.size
        for (range in listOf(null, "bytes 0-${n - 1}/$n", "bytes ${n / 2 + 1}-${n - 1}/$n", "bytes ${n / 2}-${n - 1}/*", "nonsense")) {
            world {
                val id = recording("f1")
                s3.truncateNextAt = n / 2
                runAt(clock.now)
                s3.contentRangeOverride = { range }
                runAt(job(id).nextRunAtMs)
                val gets = s3Gets()
                assertEquals(3, gets.size, "Content-Range $range")
                assertEquals("bytes=${n / 2}-", header(gets[1], "Range"))
                assertNull(header(gets[2], "Range"), "Content-Range $range: from zero")
                assertNull(header(gets[2], "If-Match"))
                assertSafeWithFixture(id)
                assertEquals(1, job(id).attempt, "only the dropped connection counted")
            }
        }
    }

    /** A 416 for an object of another size than the partial: the partial is not that object, so it starts over. */
    @Test
    fun rangeNotSatisfiableForAnotherSizeStartsOver() = world {
        val id = recording("f1")
        Files.createDirectories(staging(id).parent)
        Files.write(staging(id), bytes + ByteArray(10)) // longer than the object
        db.jobDao().setRemoteRef(job(id).id, s3.etagOf(bytes), clock.now)
        runAt(clock.now)
        val gets = s3Gets()
        assertEquals(2, gets.size)
        assertEquals("bytes=${bytes.size + 10}-", header(gets[0], "Range"))
        assertNull(header(gets[1], "Range"))
        assertSafeWithFixture(id)
    }

    /** A server that refuses every start ends the attempt after two restarts, and the next attempt starts clean. */
    @Test
    fun restartsAreBounded() = world {
        val id = recording("f1")
        s3.refuse412 = 1_000
        runAt(clock.now)
        val j = job(id)
        assertEquals(3, s3Gets().size, "one GET and two restarts")
        assertEquals(listOf("QUEUED", "HTTP_4XX", 1), listOf(j.state, j.errorKind, j.attempt))
        assertNull(j.remoteRef)
        assertFalse(staging(id).exists())
        s3.refuse412 = 0
        runAt(j.nextRunAtMs)
        assertSafeWithFixture(id)
    }

    /** A whole-object reply of unknown length cannot be checked for completeness: nothing is written, a partial stays. */
    @Test
    fun missingContentLengthIsRetried() = world {
        val id = recording("f1")
        s3.omitContentLength = true
        runAt(clock.now)
        assertEquals("QUEUED" to "HTTP_5XX", job(id).let { it.state to it.errorKind })
        assertFalse(staging(id).exists())

        s3.omitContentLength = false
        s3.truncateNextAt = bytes.size / 2
        runAt(job(id).nextRunAtMs)
        s3.omitContentLength = true
        s3.ignoreRange = true
        runAt(job(id).nextRunAtMs)
        assertEquals((bytes.size / 2).toLong(), Files.size(staging(id)), "the partial is kept")
        s3.omitContentLength = false
        s3.ignoreRange = false
        runAt(job(id).nextRunAtMs)
        assertEquals("bytes=${bytes.size / 2}-", header(s3Gets().last(), "Range"), "and resumed")
        assertSafeWithFixture(id)
    }

    /** A body longer than its declared length is not the object it claims to be. */
    @Test
    fun longerBodyThanDeclaredIsRejected() = world {
        val id = recording("f1")
        s3.wrongContentLength = bytes.size - 100L
        runAt(clock.now)
        assertRejected(id)
    }

    /** Bytes that rotted in the partial between two attempts are caught by verify, whatever kind of ETag S3 gave. */
    @Test
    fun corruptedPartialIsNeverStored() {
        for (multipart in listOf(false, true)) {
            world {
                val id = recording("f1")
                s3.multipartEtag = multipart // a `-N` ETag is no MD5: only the Ogg page checksums can tell
                s3.truncateNextAt = bytes.size / 2
                runAt(clock.now)
                val partial = Files.readAllBytes(staging(id))
                partial[200] = (partial[200].toInt() xor 0x01).toByte()
                Files.write(staging(id), partial)
                runAt(job(id).nextRunAtMs)
                assertEquals("bytes=${bytes.size / 2}-", header(s3Gets().last(), "Range"), "control: it did resume")
                assertRejected(id)

                db.jobDao().enqueue(JobKind.DOWNLOAD_AUDIO.name, id, clock.now)
                runAt(clock.now)
                assertNull(header(s3Gets().last(), "Range"), "the retry starts from zero")
                assertSafeWithFixture(id)
            }
        }
    }

    /**
     * The same damage where nothing could tell: an MP3 has no page checksums and a `-N` ETag is no MD5, so a resumed
     * copy of it would be stored as Safe. That partial starts over; with a plain MD5 to check against, it resumes.
     */
    @Test
    fun aPartialNothingCanCheckIsNotResumed() {
        val mp3 = Files.readAllBytes(fixture.resolveSibling("cbr.mp3"))
        for (multipart in listOf(true, false)) for (cut in listOf(mp3.size / 2, mp3.size)) world { // mp3.size: killed before the commit
            val id = recording("f1")
            s3.put("/audio/f1.ogg", mp3)
            s3.multipartEtag = multipart
            val partial = mp3.copyOf(cut)
            if (multipart) partial[cut / 2] = (partial[cut / 2].toInt() xor 0x01).toByte()
            Files.createDirectories(staging(id).parent)
            Files.write(staging(id), partial)
            db.jobDao().setRemoteRef(job(id).id, s3.etagOf(mp3), clock.now)
            runAt(clock.now)

            assertEquals("DONE", job(id).state)
            val sha = assertNotNull(db.recordingDao().getById(id)?.audioSha256)
            assertTrue(Files.readAllBytes(vault.pathFor(sha, "mp3")).contentEquals(mp3), "damaged bytes were stored as Safe")
            assertFalse(staging(id).exists())
            assertEquals(if (multipart) null else "bytes=$cut-", header(s3Gets().single(), "Range"), "multipart=$multipart cut=$cut")
        }
    }

    private suspend fun World.assertRejected(id: String) {
        val j = job(id)
        assertEquals("FAILED" to "VERIFY_FAILED", j.state to j.errorKind)
        assertNull(j.remoteRef, "the ETag goes with the rejected bytes")
        assertNull(db.recordingDao().getById(id)?.audioSha256)
        assertEquals(emptyList(), db.recordingDao().safeRecordingIds())
        assertFalse(staging(id).exists())
        assertEquals(1, dir.resolve("vault/quarantine").listDirectoryEntries().size, "kept in quarantine, not deleted")
        assertTrue(dir.resolve("vault/audio").let { !it.exists() || it.listDirectoryEntries().isEmpty() })
    }

    @Test
    fun urlExpired() = world {
        val id = recording("f1")
        s3.expire403 = 1
        runAt(clock.now)
        assertEquals(2, plaud.resolves, "a 403 fetches a fresh URL inside the attempt")
        assertEquals(0, job(id).attempt)
        assertSafeWithFixture(id)

        val id2 = recording("f2")
        s3.expire403 = 10 // still expired after two re-resolves
        val before = plaud.resolves
        runAt(clock.now)
        val j = job(id2)
        assertEquals(3, plaud.resolves - before)
        assertEquals("QUEUED", j.state)
        assertEquals("URL_EXPIRED", j.errorKind)
        assertEquals(0, j.attempt, "URL expiry never counts as an attempt")
    }

    @Test
    fun diskFull() = world {
        val id = recording("f1")
        val cut = bytes.size / 4
        s3.truncateNextAt = cut
        runAt(clock.now)
        assertEquals(cut.toLong(), Files.size(staging(id)))

        vault.writesFail = true // ENOSPC on the first write of the resume
        runAt(job(id).nextRunAtMs)
        assertEquals("BLOCKED", job(id).state)
        assertEquals("DISK_FULL", job(id).errorKind)
        assertEquals(cut.toLong(), Files.size(staging(id)), "the partial is kept, unchanged")

        vault.writesFail = false
        vault.free = JobRunner.SPACE_MARGIN_BYTES // still no room for the rest plus the margin
        runAt(clock.now + 3_600_000)
        assertEquals("BLOCKED", job(id).state, "no space yet: stays blocked")

        vault.free = Long.MAX_VALUE // space returns
        runAt(clock.now + 60_000)
        assertSafeWithFixture(id)
        assertEquals("bytes=$cut-", header(s3Gets().last(), "Range"), "it resumed, not restarted")

        // Pre-flight: a fresh download with no room never starts writing.
        val id2 = recording("f2")
        vault.free = 1
        runAt(clock.now)
        assertEquals("BLOCKED", job(id2).state)
        assertFalse(staging(id2).exists(), "nothing written when the pre-flight fails")
    }

    @Test
    fun remoteNotReady() = world {
        val id = recording("f1")
        plaud.available = false
        runAt(clock.now)
        var j = job(id)
        assertEquals("WAITING_REMOTE", j.state)
        assertEquals("REMOTE_NOT_READY", j.errorKind)
        assertEquals(clock.now + 1_800_000, j.nextRunAtMs)
        repeat(20) {
            runAt(job(id).nextRunAtMs)
            j = job(id)
            assertEquals("WAITING_REMOTE", j.state, "cycle $it")
            assertEquals(0, j.attempt)
        }
        assertEquals(21, plaud.resolves)
        assertEquals(VaultState.WAITING_FOR_PLAUD, deriveVaultState(null, null, null, j.state, j.phase, j.errorKind))
        plaud.available = true
        runAt(j.nextRunAtMs)
        assertSafeWithFixture(id)
    }

    @Test
    fun authLost() = world {
        val id = recording("f1")
        plaud.error = PlaudError.NeedsReconnect()
        runAt(clock.now)
        val j = job(id)
        assertEquals("WAITING_REMOTE", j.state)
        assertEquals("AUTH", j.errorKind)
        assertEquals(clock.now + 1_800_000, j.nextRunAtMs)
        assertEquals(0, j.attempt)
        assertTrue(s3Gets().isEmpty())
    }

    @Test
    fun backoffCap() = world {
        val id = recording("f1")
        s3.fail500 = 1_000
        val delays = ArrayList<Long>()
        while (true) {
            runAt(job(id).nextRunAtMs)
            val j = job(id)
            if (j.state == "FAILED") break
            assertEquals("QUEUED", j.state)
            assertEquals("HTTP_5XX", j.errorKind)
            delays += j.nextRunAtMs - clock.now
            assertTrue(delays.size < 20, "never reached FAILED")
        }
        val s = 1_000L
        assertEquals(listOf(30, 60, 120, 240, 480, 960, 1_920, 3_840, 7_680, 15_360).map { it * s }, delays)
        val failed = job(id)
        assertEquals(11, failed.attempt, "the attempt whose delay reaches 6 h ends FAILED")
        assertEquals("HTTP_5XX", failed.errorKind)
        assertEquals(VaultState.NEEDS_ATTENTION, deriveVaultState(null, null, null, failed.state, failed.phase, failed.errorKind))

        db.jobDao().enqueue(JobKind.DOWNLOAD_AUDIO.name, id, clock.now) // the next sync
        val requeued = job(id)
        assertEquals("QUEUED", requeued.state)
        assertEquals(0, requeued.attempt)
        assertEquals(JobRunner.MAX_BACKOFF_MS, JobRunner.backoffMs(11))
    }

    @Test
    fun leaseExpiry() = world {
        val expired = recording("f1")
        val live = recording("f2")
        val now = clock.now
        assertEquals(1, db.jobDao().claim(job(expired).id, "dead-runner", now, now + 300_000)) // then the process died
        assertEquals(1, db.jobDao().claim(job(live).id, "live-runner", now + 200_000, now + 500_000)) // still running

        runAt(now + 300_001)
        assertSafeWithFixture(expired) // the expired lease was claimed by this runner
        val j = job(live)
        assertEquals("RUNNING", j.state, "a live lease is not claimed")
        assertEquals("live-runner", j.leaseOwner)
        assertEquals(1, s3Gets().size, "the live job did not run a second time")
    }

    @Test
    fun duplicate() = world {
        val first = recording("f1", discoveredAtMs = clock.now)
        runAt(clock.now)
        val second = recording("f2", discoveredAtMs = clock.now + 1)
        runAt(clock.now + 1_000)
        assertSafeWithFixture(first)
        assertSafeWithFixture(second)
        assertEquals(first, db.recordingDao().getById(second)?.duplicateOfId)
        assertNull(db.recordingDao().getById(first)?.duplicateOfId)
        assertEquals(listOf(dir.resolve("vault/audio/$fixtureSha.ogg")), dir.resolve("vault/audio").listDirectoryEntries())
        assertEquals(1, db.useReaderConnection { c -> c.usePrepared("SELECT COUNT(*) FROM audio_blob") { it.step(); it.getLong(0) } })
    }

    /** P4-CR-01 / P3-WR-10: B commits before A, the file is lost, both come back: one of the two stays in the library. */
    @Test
    fun duplicatesNeverPointAtEachOther() = world {
        val (a, b) = listOf(recording("f1"), recording("f2")).sorted() // same discovery time, so the id breaks the tie
        handler.run(job(b))
        handler.run(job(a))
        assertEquals(b, db.recordingDao().getById(a)?.duplicateOfId, "control: the later commit is the duplicate")

        Files.move(dir.resolve("vault/audio/$fixtureSha.ogg"), dir.resolve("lost.ogg"))
        assertEquals(1, vault.startupCheck(db))
        handler.run(job(b))
        handler.run(job(a))
        assertEquals(setOf(a, b), db.recordingDao().safeRecordingIds().toSet())
        assertEquals(listOf(b), db.recordingDao().observeLibraryRows().first().map { it.id }, "exactly one row is shown")

        // The query itself refuses both ways into a cycle, whatever a caller passes.
        assertEquals(0, db.recordingDao().setDuplicateOf(b, a), "a duplicate is never an original")
        assertEquals(b, db.recordingDao().firstByAudio(fixtureSha)?.id, "the original is preferred over an earlier duplicate")
    }

    /**
     * P5-WR-12: a file laid out like Plaud's own (the Opus stream grouped with a non-audio one), broken halfway and
     * resumed, ends Safe with the right length; what the Android player is given (the demuxed copy) and what the Mac reads
     * hold the whole audio.
     */
    @Test
    fun plaudShapedRecordingEndsSafeAndPlayable() = world {
        val shape = fixture.resolveSibling("plaud-shape.ogg")
        val shapeBytes = Files.readAllBytes(shape)
        val shapeSha = MessageDigest.getInstance("SHA-256").digest(shapeBytes).toHexString()
        s3.put("/audio/p1.ogg", shapeBytes)
        plaud.durationRaw = 2 // seconds: `get_file`'s unit is not known, either is accepted
        val id = recording("p1", durationMs = 2_002)
        s3.truncateNextAt = shapeBytes.size / 2
        runAt(clock.now)
        runAt(job(id).nextRunAtMs)

        assertEquals("bytes=${shapeBytes.size / 2}-", header(s3Gets().last(), "Range"), "control: resumed inside a page")
        assertEquals("DONE" to shapeSha, job(id).let { it.state to it.resultRef })
        assertEquals(listOf(id), db.recordingDao().safeRecordingIds())
        val blob = assertNotNull(db.audioBlobDao().get(shapeSha))
        assertEquals(listOf("ogg", 2_002L, "SHA+LEN+ETAG+OGGCRC+DUR"), listOf(blob.ext, blob.durationMs, blob.verifyMethod))
        val stored = vault.pathFor(shapeSha, blob.ext)
        assertTrue(Files.readAllBytes(stored).contentEquals(shapeBytes), "stored as Plaud sent it, both streams")

        val demuxed = dir.resolve("play.ogg")
        assertTrue(OggDemux.opusOnly(stored, demuxed), "grouped streams: Android plays the demuxed copy")
        assertEquals(shapeBytes.size - 635L, Files.size(demuxed), "without the 7 pages of the other stream, which Android cannot play")
        val want = OggOpusReader(shape).use { r -> r.packets().map { it.data.toList() }.toList() }
        assertEquals(101, want.size, "control: 2 s of 20 ms packets")
        for (played in listOf(stored, demuxed)) OggOpusReader(played).use { r ->
            assertFalse(r.truncated)
            assertEquals(want, r.packets().map { it.data.toList() }.toList())
            assertEquals(96_120, r.lastGranule)
        }
    }

    @Test
    fun verifyRejected() = world {
        val id = recording("f1")
        s3.flipByteAt = 200 // one flipped byte; the ETag is still the original object's MD5
        runAt(clock.now)
        val j = job(id)
        assertEquals("FAILED", j.state)
        assertEquals("VERIFY_FAILED", j.errorKind)
        val rec = assertNotNull(db.recordingDao().getById(id))
        assertNull(rec.audioSha256, "a rejected download never makes the recording safe")
        assertFalse(id in db.recordingDao().safeRecordingIds())
        assertEquals(VaultState.DAMAGED, deriveVaultState(rec.audioSha256, null, null, j.state, j.phase, j.errorKind))
        assertEquals(1, dir.resolve("vault/quarantine").listDirectoryEntries().size, "the bad bytes are quarantined, not deleted")
        assertFalse(staging(id).exists())
        assertFalse(dir.resolve("vault/audio").exists() && dir.resolve("vault/audio").listDirectoryEntries().isNotEmpty())

        db.jobDao().enqueue(JobKind.DOWNLOAD_AUDIO.name, id, clock.now) // the next sync re-queues it
        assertEquals("QUEUED", job(id).state)
        assertEquals(0, job(id).attempt)
        s3.flipByteAt = null
        runAt(clock.now)
        assertSafeWithFixture(id)
    }

    @Test
    fun errorPathsLogNoUrl() {
        val lines = java.util.concurrent.CopyOnWriteArrayList<String>()
        val texts = ArrayList<String>()
        val old = AppLog.sink
        AppLog.sink = { lines += it }
        try {
            world { // urlExpired, exhausted
                val id = recording("f1")
                s3.expire403 = 10
                texts += handler.runCatching { run(job(id)) }.let { it.getOrNull().toString() + it.exceptionOrNull().toString() }
                runAt(clock.now)
                texts += job(id).toString()
            }
            world { // backoffCap: repeated 500s
                val id = recording("f1")
                s3.fail500 = 100
                texts += handler.runCatching { run(job(id)) }.let { it.getOrNull().toString() + it.exceptionOrNull().toString() }
                repeat(4) { runAt(job(id).nextRunAtMs) }
                texts += job(id).toString()
            }
            world { // verifyRejected
                val id = recording("f1")
                s3.flipByteAt = 10
                runAt(clock.now)
                texts += job(id).toString()
                val id2 = recording("f2")
                s3.flipByteAt = 10
                texts += handler.runCatching { run(job(id2)) }.let { it.getOrNull().toString() + it.exceptionOrNull().toString() }
            }
        } finally {
            AppLog.sink = old
        }
        assertTrue(lines.any { it.startsWith("job ") }, "the runner logged nothing: the sweep would be vacuous")
        assertTrue(lines.any { it.contains("VERIFY_FAILED") })
        for (text in lines + texts) {
            assertFalse(text.contains("X-Amz-Signature") || text.contains(SIG), "a URL leaked: $text")
        }
    }

    private fun rec(id: String, fileId: String, discoveredAtMs: Long, durationMs: Long) = RecordingEntity(
        id = id, sourceKind = "PLAUD", sourceAccountId = null, sourceKey = fileId, title = "Fixture", userTitle = null,
        userTitleHlc = null, recordedAtMs = 1, durationMs = durationMs, audioVariant = "AUDIO", audioSha256 = null,
        duplicateOfId = null, folderId = null, folderHlc = null, sourceUpdatedAtMs = null, sourceSchemaVersion = null,
        sourceMetaJson = null, plaudContentTypes = null, missedListCount = 0, remoteGoneAtMs = null, discoveredAtMs = discoveredAtMs,
    )

    /**
     * P3-WR-12: one 429 quiets every download until Plaud's Retry-After, not just its own. The calls already in flight
     * (two at a time) are the only ones made; no attempt is counted, a killed runner's job waits too, a job that waits
     * longer keeps its time, and all of them download once the time has passed.
     */
    @Test
    fun rateLimitQuietsEveryDownload() = world {
        val ids = (1..6).map { recording("f$it") }
        val later = recording("later").also { sql("UPDATE job SET nextRunAtMs = ${clock.now + 3_600_000} WHERE dedupeKey = '$it'") }
        sql("UPDATE job SET state = 'RUNNING', leaseOwner = 'killed', leaseUntilMs = ${clock.now - 1} WHERE dedupeKey = '${ids[5]}'")
        val start = clock.now
        plaud.error = PlaudError.RateLimited(600_000)
        runner.runDue()
        assertTrue(plaud.resolves in 1..2, "Plaud was asked ${plaud.resolves} times after it said stop")
        for (id in ids) job(id).let { assertEquals(Triple("QUEUED", 0, start + 600_000), Triple(it.state, it.attempt, it.nextRunAtMs)) }
        assertEquals(start + 3_600_000, job(later).nextRunAtMs)
        assertEquals(start + 600_000, db.jobDao().nextWakeAt(runner.kinds), "the app wakes when the wait is over")

        plaud.error = null
        val asked = plaud.resolves
        runAt(start + 599_999)
        assertEquals(asked, plaud.resolves, "not before the time Plaud gave")
        runAt(start + 600_000)
        assertEquals(ids.sorted(), db.recordingDao().safeRecordingIds())
    }

    /** P3-WR-12: a Retry-After that is missing, absurd or negative waits at least the base backoff and at most the cap. */
    @Test
    fun rateLimitWaitIsBounded() = world {
        val id = recording("f1")
        for ((given, wait) in listOf(null to 30_000L, 1_000L to 30_000L, -5L to 30_000L, Long.MAX_VALUE to 6 * 3_600_000L)) {
            plaud.error = PlaudError.RateLimited(given)
            runAt(job(id).nextRunAtMs)
            assertEquals(clock.now + wait, job(id).nextRunAtMs, "Retry-After $given")
        }
    }

    private companion object {
        const val SIG = "SIGSENTINELd0wn" // pragma: allowlist secret (synthetic presigned-URL signature)
        const val FIXTURE_DURATION_MS = 5_006L
        val TABLES = listOf("source_account", "sync_state", "folder", "audio_blob", "recording", "drive_inbox_item", "job")
    }
}
