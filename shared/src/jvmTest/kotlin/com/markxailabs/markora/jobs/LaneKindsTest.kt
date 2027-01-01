package com.markxailabs.markora.jobs

import com.markxailabs.markora.db.JobEntity
import com.markxailabs.markora.db.RecordingEntity
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.db.openVaultDatabase
import com.markxailabs.markora.fakes.TestClock
import kotlinx.coroutines.runBlocking
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * D-01: two lanes share one job table. A runner claims, wakes for, hurries and frees after a full disk only the kinds it
 * has handlers for, so a download never notices that transcripts exist, and the other way round.
 */
class LaneKindsTest {
    private val clock = TestClock()
    private val db: VaultDatabase = openVaultDatabase(createTempDirectory("lanes").resolve("vault.db"))
    private val dao = db.jobDao()

    @AfterTest fun close() = db.close()

    /** One download and one transcript of the same recording, both queued and due now. */
    private suspend fun queueBoth() {
        db.recordingDao().insertIgnore(
            RecordingEntity(
                id = "r", sourceKind = "PLAUD", sourceAccountId = null, sourceKey = "r", title = "Fixture", userTitle = null,
                userTitleHlc = null, recordedAtMs = 1, durationMs = 1_000, audioVariant = "AUDIO", audioSha256 = null,
                duplicateOfId = null, folderId = null, folderHlc = null, sourceUpdatedAtMs = null, sourceSchemaVersion = null,
                sourceMetaJson = null, plaudContentTypes = null, missedListCount = 0, remoteGoneAtMs = null, discoveredAtMs = 1,
            ),
        )
        dao.enqueue(DOWNLOAD, "r", clock.now)
        dao.enqueueTranscript("t", "r", clock.now)
    }

    private suspend fun download(): JobEntity = assertNotNull(dao.byDedupe(DOWNLOAD, "r"))
    private suspend fun transcript(): JobEntity = assertNotNull(dao.byDedupe(TRANSCRIBE, "t"))

    private fun runner(kind: JobKind, freeBytes: () -> Long, outcome: () -> JobOutcome) =
        JobRunner(db, mapOf(kind to JobHandler { outcome() }), clock, freeBytes = freeBytes)

    /** As the app's transcription lane is built: one handler, and nobody passes it the free space. */
    private fun transcriber(outcome: () -> JobOutcome = { JobOutcome.Done("t") }) =
        JobRunner(db, mapOf(JobKind.TRANSCRIBE to JobHandler { outcome() }), clock)

    @Test
    fun dueSeesItsOwnKindsOnly() = runBlocking {
        queueBoth()
        assertEquals(listOf(download()), dao.due(listOf(DOWNLOAD), clock.now))
        assertEquals(listOf(transcript()), dao.due(listOf(TRANSCRIBE), clock.now))

        val queued = download()
        transcriber().runDue()
        assertEquals("DONE", transcript().state)
        assertEquals(queued, download(), "the transcript runner left the download QUEUED")

        dao.enqueueTranscript("t2", "r", clock.now)
        val waiting = dao.byDedupe(TRANSCRIBE, "t2")
        runner(JobKind.DOWNLOAD_AUDIO, { Long.MAX_VALUE }) { JobOutcome.Done("r") }.runDue()
        assertEquals("DONE", download().state)
        assertEquals("QUEUED", waiting?.state)
        assertEquals(waiting, dao.byDedupe(TRANSCRIBE, "t2"), "the download runner left the transcript QUEUED")
    }

    @Test
    fun wakeTimeOfItsOwnKinds() = runBlocking {
        queueBoth()
        val start = clock.now
        transcriber { JobOutcome.WaitRemote(start + 1_000) }.runDue()
        runner(JobKind.DOWNLOAD_AUDIO, { Long.MAX_VALUE }) { JobOutcome.WaitRemote(start + 9_000) }.runDue()
        assertEquals(start + 9_000, dao.nextWakeAt(listOf(DOWNLOAD)), "the transcript is due first, and is not its business")
        assertEquals(start + 1_000, dao.nextWakeAt(listOf(TRANSCRIBE)))

        clock.now = start + 9_000
        runner(JobKind.DOWNLOAD_AUDIO, { Long.MAX_VALUE }) { JobOutcome.Done("r") }.runDue()
        assertNull(dao.nextWakeAt(listOf(DOWNLOAD)), "a waiting transcript arms no download timer")
        assertEquals(start + 1_000, dao.nextWakeAt(listOf(TRANSCRIBE)))
    }

    @Test
    fun runNowLeavesOtherLanesAlone() = runBlocking {
        queueBoth()
        transcriber { JobOutcome.Retry(JobErrorKind.NETWORK) }.runDue()
        runner(JobKind.DOWNLOAD_AUDIO, { Long.MAX_VALUE }) { JobOutcome.Retry(JobErrorKind.NETWORK) }.runDue()
        val resting = transcript()
        assertEquals(clock.now + 30_000, resting.nextRunAtMs, "control: it waits out its backoff")

        clock.now += 1
        assertEquals(1, dao.runNow(listOf(DOWNLOAD), clock.now))
        assertEquals(clock.now, download().nextRunAtMs)
        assertEquals(resting, transcript())
    }

    /** Every pass starts by freeing what waits for room, and a runner that is not told the free space takes it as endless. */
    @Test
    fun fullDiskHoldBelongsToItsLane() = runBlocking {
        queueBoth()
        var room = 0L
        var outcome: JobOutcome = JobOutcome.Blocked(JobErrorKind.DISK_FULL)
        val downloads = runner(JobKind.DOWNLOAD_AUDIO, { room }) { outcome }
        downloads.runDue()
        dao.setProgress(download().id, 100, 1_000, clock.now)
        val held = download()
        assertEquals("BLOCKED" to "DISK_FULL", held.state to held.errorKind)

        clock.now += 1_000
        transcriber().runDue()
        assertEquals("DONE", transcript().state, "control: the other lane had its pass")
        assertEquals(held, download(), "a pass of the other lane changed the held download")

        outcome = JobOutcome.Done("r")
        room = JobRunner.SPACE_MARGIN_BYTES + 899
        downloads.runDue()
        assertEquals(held, download(), "one byte short is not room")

        room++
        downloads.runDue()
        assertEquals("DONE", download().state)
    }

    private companion object {
        val DOWNLOAD = JobKind.DOWNLOAD_AUDIO.name
        val TRANSCRIBE = JobKind.TRANSCRIBE.name
    }
}
