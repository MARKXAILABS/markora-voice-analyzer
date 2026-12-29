package com.markxailabs.markora.db

import androidx.room3.useReaderConnection
import androidx.room3.useWriterConnection
import androidx.room3.withWriteTransaction
import com.markxailabs.markora.core.Hlc
import com.markxailabs.markora.core.Ids
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.jobs.JobHandler
import com.markxailabs.markora.jobs.JobKind
import com.markxailabs.markora.jobs.JobOutcome
import com.markxailabs.markora.jobs.JobRunner
import kotlinx.coroutines.runBlocking
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * D-01, D-11, D-13: one transcription run is one job and one set of rows. It is asked for, carried out by a runner,
 * stored with its raw answer, and read back as lines.
 */
class TranscriptRunTest {
    private val clock = TestClock()
    private val db: VaultDatabase = openVaultDatabase(createTempDirectory("transcript-run").resolve("vault.db"))
    private val runs = db.transcriptDao()
    private val requests = db.providerRequestDao()

    @AfterTest fun close() = db.close()

    private suspend fun recording(id: String) {
        db.recordingDao().insertIgnore(
            RecordingEntity(
                id = id, sourceKind = "PLAUD", sourceAccountId = null, sourceKey = id, title = "Fixture", userTitle = null,
                userTitleHlc = null, recordedAtMs = 1, durationMs = 9_000, audioVariant = "AUDIO", audioSha256 = null,
                duplicateOfId = null, folderId = null, folderHlc = null, sourceUpdatedAtMs = null, sourceSchemaVersion = null,
                sourceMetaJson = null, plaudContentTypes = null, missedListCount = 0, remoteGoneAtMs = null, discoveredAtMs = 1,
            ),
        )
    }

    private suspend fun run(id: String, recordingId: String) = runs.insertRun(
        TranscriptEntity(
            id = id, recordingId = recordingId, audioSha256 = "ab".repeat(32), deviceId = DEVICE, provider = "deepgram",
            model = "nova-3", language = "multi", params = "language=multi", createdAtMs = clock.now,
        ),
    )

    private suspend fun upload(id: String) {
        recording("r")
        requests.insert(
            ProviderRequestEntity(
                id = id, recordingId = "r", deviceId = DEVICE, provider = "deepgram", payloadKey = KEY,
                state = ProviderRequestState.UPLOADING.name, uploadMs = 9_000, startedAtMs = clock.now,
            ),
        )
    }

    private suspend fun request(id: String): ProviderRequestEntity = assertNotNull(requests.get(id))

    private suspend fun sql(statement: String) = db.useWriterConnection { c -> c.usePrepared(statement) { it.step() } }

    private suspend fun ints(sql: String): List<Int> = db.useReaderConnection { t ->
        t.usePrepared(sql) { st -> buildList { while (st.step()) add(st.getInt(0)) } }
    }

    /** What a real handler does for one part, through the DAOs only. The lines go in out of order on purpose. */
    private fun handler() = JobHandler { job ->
        val run = assertNotNull(runs.get(job.dedupeKey))
        val spans = """[{"role":"CORE","srcStartMs":0,"srcEndMs":9000}]"""
        runs.insertPart(TranscriptChunkEntity(run.id, idx = 0, spans = spans, uploadMs = 9_000, payloadKey = KEY))
        upload("req")
        assertEquals(1, requests.markSent("req", clock.now))
        assertEquals(1, requests.markDone("req", ANSWER, "dg-1", 200, clock.now))
        db.withWriteTransaction {
            runs.insertSpeakers(listOf(SpeakerEntity("s1", run.recordingId, 1), SpeakerEntity("s2", run.recordingId, 2)))
            runs.insertLines(listOf(line(run.id, 2, "s1"), line(run.id, 0, "s1"), line(run.id, 1, "s2")))
            assertEquals(1, runs.complete(run.id, clock.now, Hlc.next(null, clock.now, DEVICE)))
        }
        JobOutcome.Done(run.id)
    }

    private fun line(run: String, idx: Int, speaker: String) = TranscriptSegmentEntity(
        transcriptId = run, idx = idx, startMs = idx * 3_000L, endMs = idx * 3_000L + 2_500, speakerId = speaker,
        text = "line $idx", words = byteArrayOf(idx.toByte(), 9),
    )

    @Test
    fun runThroughTheLane() = runBlocking {
        recording("r")
        run("t", "r")
        db.jobDao().enqueueTranscript("t", "r", clock.now)
        assertNull(runs.currentRun("r"), "nothing to show before the run is complete")

        JobRunner(db, mapOf(JobKind.TRANSCRIBE to handler()), clock).runDue()

        val job = assertNotNull(db.jobDao().byDedupe(JobKind.TRANSCRIBE.name, "t"))
        assertEquals(listOf("DONE", "t", "r", null), listOf(job.state, job.resultRef, job.recordingId, job.errorDetail))
        assertEquals("t", runs.currentRun("r")?.id)
        val lines = runs.lines("t")
        assertEquals(
            listOf(Triple(0L, "s1", "line 0"), Triple(3_000L, "s2", "line 1"), Triple(6_000L, "s1", "line 2")),
            lines.map { Triple(it.startMs, it.speakerId, it.text) },
        )
        assertContentEquals(byteArrayOf(1, 9), runs.words(lines[1].id), "the words of the line that was asked for")
        assertEquals(listOf(1, 2), runs.speakers("r").map { it.ordinal })
        assertEquals(listOf(KEY), runs.parts("t").map { it.payloadKey })
        assertContentEquals(ANSWER, requests.answer(DEVICE, KEY), "the stored bytes are the ones that came in")
        assertNull(requests.answer("other-device", KEY))
    }

    /** T-05: a log written by a trigger sees every UPDATE that touches the row, so a second statement could not hide. */
    @Test
    fun answerAndDoneTogether() = runBlocking {
        upload("req")
        requests.markSent("req", clock.now)
        request("req").let { assertEquals("SENT" to null, it.state to it.responseGz) }
        assertNull(requests.answer(DEVICE, KEY))
        sql("CREATE TABLE seen (both INTEGER NOT NULL)")
        sql(
            """CREATE TRIGGER seen_update AFTER UPDATE ON provider_request
               BEGIN INSERT INTO seen VALUES (NEW.state = 'DONE' AND NEW.responseGz IS NOT NULL); END""",
        )

        clock.now += 5
        assertEquals(1, requests.markDone("req", ANSWER, "dg-1", 200, clock.now))

        assertEquals(listOf(1), ints("SELECT both FROM seen"), "one UPDATE, and it wrote both")
        val row = request("req")
        assertEquals(
            listOf("DONE", "dg-1", 200, clock.now),
            listOf(row.state, row.providerRequestId, row.httpStatus, row.endedAtMs),
        )
        assertContentEquals(ANSWER, row.responseGz)
        assertEquals(0, requests.markDone("req", byteArrayOf(0), "dg-2", 200, clock.now), "a paid answer is written once")
        assertContentEquals(ANSWER, requests.answer(DEVICE, KEY))
    }

    /** D-01: each state is reached only from the ones before it; a late answer still turns a lost row into a paid one. */
    @Test
    fun aRequestMovesForwardOnly() = runBlocking {
        upload("cut")
        assertEquals(0, requests.markLost("cut", clock.now), "an upload that broke was never sent whole")
        assertEquals(1, requests.markFailed("cut", null, "NETWORK", clock.now))
        assertEquals(0, requests.markSent("cut", clock.now))
        assertEquals(0, requests.markDone("cut", ANSWER, null, 200, clock.now))
        assertEquals("FAILED", request("cut").state)

        upload("late")
        requests.markSent("late", clock.now)
        assertEquals(1, requests.markLost("late", clock.now))
        assertEquals(0, requests.markFailed("late", 500, "HTTP_5XX", clock.now))
        assertEquals(1, requests.agree("late", clock.now))
        assertEquals(0, requests.agree("late", clock.now + 1), "the first yes keeps its time")
        assertEquals(1, requests.markDone("late", ANSWER, null, 200, clock.now))
        request("late").let { assertEquals(listOf("DONE", clock.now), listOf(it.state, it.agreedAtMs)) }
        assertEquals(0, requests.agree("late", clock.now), "a paid row needs no yes")
    }

    @Test
    fun newerRunWins() = runBlocking {
        recording("r")
        val first = Hlc.next(null, clock.now, DEVICE)
        val second = Hlc.next(first, clock.now, DEVICE)
        for (id in listOf("a", "b", "unfinished")) run(id, "r")
        runs.complete("b", clock.now, second)
        runs.complete("a", clock.now + 1_000, first)
        assertEquals("b", runs.currentRun("r")?.id, "the greatest activeHlc decides, not the time of completion")

        sql("UPDATE transcript SET activeHlc = '9' WHERE id = 'unfinished'")
        assertEquals("b", runs.currentRun("r")?.id, "an unfinished run is never current")
        assertEquals(0, runs.complete("a", clock.now, Hlc.next(second, clock.now, DEVICE)), "a run completes once")

        recording("other")
        assertNull(runs.currentRun("other"))
    }

    @Test
    fun askedTwiceOneJob() = runBlocking {
        recording("r")
        for (id in listOf("t", "t2")) run(id, "r")
        db.jobDao().enqueueTranscript("t", "r", clock.now)
        db.jobDao().enqueueTranscript("t", "r", clock.now + 1)
        assertEquals(listOf(1), ints("SELECT COUNT(*) FROM job"))
        assertEquals(clock.now, db.jobDao().byDedupe(JobKind.TRANSCRIBE.name, "t")?.createdAtMs)
        db.jobDao().enqueueTranscript("t2", "r", clock.now)
        assertEquals(listOf(2), ints("SELECT COUNT(*) FROM job"), "a second run of the same recording is its own job")
    }

    private companion object {
        const val DEVICE = "device-1"
        const val KEY = "payload-key-1" // pragma: allowlist secret
        val ANSWER = byteArrayOf(31, -117, 8, 0, 42)
    }
}
