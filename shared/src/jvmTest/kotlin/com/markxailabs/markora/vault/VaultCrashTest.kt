package com.markxailabs.markora.vault

import com.markxailabs.markora.core.Ids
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
import com.markxailabs.markora.plaud.PlaudPage
import com.markxailabs.markora.plaud.PlaudSource
import kotlinx.coroutines.runBlocking
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.security.MessageDigest
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Stands for process death: an Error, so the JobRunner does not catch it and the job stays RUNNING. */
class SimulatedCrash(val step: CommitStep) : Error("simulated crash at $step")

/**
 * D-07 commit order / D-13 / T-02 / T-03: a crash at every commit step, then a restart (fresh VaultStore,
 * reopened DB, startup check, the dead lease expiring, runDue), never shows a recording safe without its
 * file and hash; the interrupted download resumes. Files lost or truncated out of band are demoted to
 * MISSING by the startup check, re-queued, and restored by a byte-identical re-download.
 */
class VaultCrashTest {
    private val bytes: ByteArray = Files.readAllBytes(Paths.get(System.getProperty("markora.fixtures")).resolve("opus.ogg"))
    private val fixtureSha = MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()
    private val dir: Path = createTempDirectory("crash")
    private val clock = TestClock()
    private val s3 = FakeS3().also { it.put("/audio/f1.ogg", bytes) }
    private val net = FakeNet(FakePlaud(s3Host = s3.host), s3)
    private val http = HttpClients(net.engine)
    private val id = Ids.fromNaturalKey("plaud:u1/f1")

    private val plaud = object : PlaudSource {
        override suspend fun account(): PlaudAccount = error("unused")
        override suspend fun listPage(cursor: String?): PlaudPage = error("unused")
        override suspend fun listFolders(): List<com.markxailabs.markora.plaud.PlaudFolder> = error("not used by downloads")
        override suspend fun resolveDownload(fileId: String) =
            PlaudDownload("https://${s3.host}/audio/$fileId.ogg?X-Amz-Signature=x", null, "AUDIO", true)
    }

    /** One process lifetime: its own VaultStore and DB handle on the same data directory. */
    private inner class Process(crashAt: CommitStep?) {
        var armed = crashAt != null
        val vault = VaultStore(dir, clock) { step -> if (armed && step == crashAt) { armed = false; throw SimulatedCrash(step) } }
        val db: VaultDatabase = openVaultDatabase(dir.resolve("vault.db"))
        val runner = JobRunner(db, mapOf(JobKind.DOWNLOAD_AUDIO to DownloadJob(db, vault, plaud, http, clock)), clock)
    }

    private fun process(crashAt: CommitStep? = null, block: suspend Process.() -> Unit) = runBlocking {
        val p = Process(crashAt)
        try { p.block() } finally { p.db.close() }
    }

    private suspend fun Process.seed() {
        db.recordingDao().insertIgnore(
            RecordingEntity(
                id = id, sourceKind = "PLAUD", sourceAccountId = null, sourceKey = "f1", title = "Fixture", userTitle = null,
                userTitleHlc = null, recordedAtMs = 1, durationMs = 5_006L, audioVariant = "AUDIO", audioSha256 = null,
                duplicateOfId = null, folderId = null, folderHlc = null, sourceUpdatedAtMs = null, sourceSchemaVersion = null,
                sourceMetaJson = null, plaudContentTypes = null, missedListCount = 0, remoteGoneAtMs = null,
                discoveredAtMs = clock.now,
            ),
        )
        db.jobDao().enqueue(JobKind.DOWNLOAD_AUDIO.name, id, clock.now)
    }

    private val target get() = dir.resolve("vault/audio/$fixtureSha.ogg")

    /** The invariant (T-03): derived-safe implies the file exists with exactly the recorded hash. */
    private suspend fun Process.assertNeverFalselySafe() {
        val sha = db.recordingDao().getById(id)?.audioSha256
        if (id in db.recordingDao().safeRecordingIds()) {
            val file = dir.resolve("vault/audio/$sha.ogg")
            assertTrue(file.exists(), "safe without a file")
            assertEquals(sha, MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)).toHexString(), "safe with other bytes")
        }
    }

    private fun crashThenRestart(step: CommitStep, expectResumeWithoutRedownload: Boolean) {
        process(crashAt = step) {
            seed()
            val crash = assertFailsWith<SimulatedCrash> { runner.runDue() }
            assertEquals(step, crash.step)
            assertNull(db.recordingDao().getById(id)?.audioSha256, "a crash at $step must leave the recording not safe")
            assertFalse(id in db.recordingDao().safeRecordingIds())
            assertEquals("RUNNING", db.jobDao().byDedupe(JobKind.DOWNLOAD_AUDIO.name, id)?.state, "the dead process keeps its lease")
            assertNeverFalselySafe()
        }
        val getsBefore = net.log.count { it.host == s3.host }
        process {
            assertEquals(0, vault.startupCheck(db))
            clock.now += 300_001 // the dead process's lease expires
            runner.runDue()
            assertNeverFalselySafe()
            assertEquals(fixtureSha, db.recordingDao().getById(id)?.audioSha256, "recovered after a crash at $step")
            assertTrue(id in db.recordingDao().safeRecordingIds())
            assertContentEquals(bytes, Files.readAllBytes(target))
            assertFalse(Files.isWritable(target))
            assertEquals(emptyList(), dir.resolve("vault/staging").listDirectoryEntries())
            val after = net.log.filter { it.host == s3.host }.drop(getsBefore)
            if (expectResumeWithoutRedownload) {
                assertEquals(1, after.size)
                assertEquals("bytes=${bytes.size}-", after.single().headers["Range"]?.single(), "the whole partial resumed, not refetched")
            } else {
                assertTrue(after.isNotEmpty())
            }
            assertEquals(1, dir.resolve("vault/audio").listDirectoryEntries().size, "never two copies")
        }
    }

    @Test fun crashAtFsyncFile() = crashThenRestart(CommitStep.FSYNC_FILE, expectResumeWithoutRedownload = true)

    @Test fun crashAtVerify() = crashThenRestart(CommitStep.VERIFY, expectResumeWithoutRedownload = true)

    @Test fun crashAtMove() = crashThenRestart(CommitStep.MOVE, expectResumeWithoutRedownload = true)

    @Test fun crashAtFsyncDir() = crashThenRestart(CommitStep.FSYNC_DIR, expectResumeWithoutRedownload = false)

    @Test fun crashAtDbCommit() = crashThenRestart(CommitStep.DB_COMMIT, expectResumeWithoutRedownload = false)

    @Test
    fun startupCheckDemotesMissingFileAndRedownloadRestores() {
        process { seed(); runner.runDue(); assertTrue(id in db.recordingDao().safeRecordingIds()) }
        Files.delete(target) // removed out of band (another app, a user in Finder)
        process {
            assertEquals(1, vault.startupCheck(db))
            assertMissingAndRequeued()
            assertEquals(0, vault.startupCheck(db), "an already-lost blob is not counted twice")
            runner.runDue()
            assertRestored()
        }
    }

    @Test
    fun startupCheckDemotesTruncatedFileAndRepairsThroughQuarantine() {
        process { seed(); runner.runDue() }
        target.toFile().setWritable(true)
        RandomAccessFile(target.toFile(), "rw").use { it.setLength(bytes.size / 2L) } // truncated out of band
        process {
            assertEquals(1, vault.startupCheck(db))
            assertMissingAndRequeued()
            runner.runDue()
            assertRestored()
            val q = dir.resolve("vault/quarantine").listDirectoryEntries()
            assertEquals(1, q.size, "the truncated copy is quarantined, never overwritten")
            assertEquals(bytes.size / 2L, Files.size(q.single()))
        }
    }

    @Test
    fun startupCheckOnHealthyVaultChangesNothing() {
        process { seed(); runner.runDue() }
        process {
            assertEquals(0, vault.startupCheck(db))
            assertNull(db.audioBlobDao().get(fixtureSha)?.localLostAtMs)
            assertEquals("DONE", db.jobDao().byDedupe(JobKind.DOWNLOAD_AUDIO.name, id)?.state)
        }
    }

    private suspend fun Process.assertMissingAndRequeued() {
        val blob = assertNotNull(db.audioBlobDao().get(fixtureSha))
        assertEquals(clock.now, blob.localLostAtMs)
        val rec = assertNotNull(db.recordingDao().getById(id))
        assertEquals(fixtureSha, rec.audioSha256, "the recording keeps its hash (recording_never_unsafe)")
        assertFalse(id in db.recordingDao().safeRecordingIds())
        val job = assertNotNull(db.jobDao().byDedupe(JobKind.DOWNLOAD_AUDIO.name, id))
        assertEquals("QUEUED", job.state, "the Plaud recording is re-queued")
        assertEquals(VaultState.MISSING, deriveVaultState(rec.audioSha256, blob.localLostAtMs, blob.decodeStatus, "DONE", null, null))
    }

    private suspend fun Process.assertRestored() {
        assertNull(db.audioBlobDao().get(fixtureSha)?.localLostAtMs, "markRestored cleared the lost marker")
        assertTrue(id in db.recordingDao().safeRecordingIds())
        assertContentEquals(bytes, Files.readAllBytes(target))
        assertEquals("DONE", db.jobDao().byDedupe(JobKind.DOWNLOAD_AUDIO.name, id)?.state)
        assertNeverFalselySafe()
    }
}
