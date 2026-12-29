package com.markxailabs.markora.app

import com.markxailabs.markora.db.JobEntity
import com.markxailabs.markora.db.RecordingEntity
import com.markxailabs.markora.db.TranscriptEntity
import com.markxailabs.markora.drive.DriveAuth
import com.markxailabs.markora.drive.DriveAuthState
import com.markxailabs.markora.fakes.FakeNet
import com.markxailabs.markora.fakes.FakePlaud
import com.markxailabs.markora.fakes.FakeS3
import com.markxailabs.markora.fakes.JvmTestPlatform
import com.markxailabs.markora.fakes.LocalDeepgram
import com.markxailabs.markora.fakes.LocalDeepgram.Reply
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.importer.ImportOutcome
import com.markxailabs.markora.importer.ImportSource
import com.markxailabs.markora.jobs.JobErrorKind
import com.markxailabs.markora.jobs.JobHandler
import com.markxailabs.markora.jobs.JobKind
import com.markxailabs.markora.jobs.JobOutcome
import com.markxailabs.markora.jobs.JobRunner
import com.markxailabs.markora.privacy.SENTINEL_KEY
import com.markxailabs.markora.secrets.SecretKey
import com.markxailabs.markora.transcribe.PartGate
import com.markxailabs.markora.transcribe.RequestResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.file.Files
import java.nio.file.Paths
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * D-01: the transcription lane inside the running [AppGraph]. The graph's one engine is [LocalDeepgram], which answers for
 * every host, so a request to Plaud or Drive would be counted there too.
 */
class TranscribeLaneTest {
    private class World(gate: PartGate) {
        val clock = TestClock()
        val server = LocalDeepgram().apply { answer(Reply(body = SPEECH)) }
        private val noNet = FakeS3().let { FakeNet(FakePlaud(bearer = "unused", s3Host = it.host), it) }
        private val platform = JvmTestPlatform(noNet, "unused", clock.now, grant = false, driveAuth = ConnectedDrive)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val graph = AppGraph(platform, server.engine, scope, clock, gate)
        val db = graph.db

        suspend fun saveKey() = platform.secretStore.put(SecretKey.DEEPGRAM_KEY, SENTINEL_KEY)

        suspend fun import(fixture: String): String {
            val file = Paths.get(System.getProperty("markora.fixtures")).resolve(fixture)
            val outcome = graph.importer.import(listOf(ImportSource({ Files.newInputStream(file) }, fixture))).outcomes.single()
            return assertIs<ImportOutcome.Imported>(outcome).recordingId
        }

        suspend fun ask(recording: String): String =
            assertIs<RequestResult.Queued>(graph.transcripts.request(recording, "multi")).transcriptId

        suspend fun job(kind: JobKind, key: String): JobEntity = assertNotNull(db.jobDao().byDedupe(kind.name, key))
        suspend fun awaitState(run: String, state: String) = eventually(state) { job(JobKind.TRANSCRIBE, run).state == state }
        fun paths() = server.requests.map { it.path }

        suspend fun eventually(what: String, check: suspend () -> Boolean) {
            withTimeoutOrNull(5_000) { while (!check()) delay(10) } ?: throw AssertionError("timed out waiting for: $what")
        }
    }

    private fun world(gate: PartGate = PartGate.OPEN, check: suspend World.() -> Unit) = runBlocking {
        val w = World(gate)
        try {
            w.saveKey()
            w.check()
        } finally {
            w.scope.coroutineContext[Job]!!.cancelAndJoin() // a live query must not meet a closed database
            w.server.close()
            w.db.close()
        }
    }

    @Test
    fun requestRunsWithoutPlaud() = world {
        val recording = import("plaud-shape.ogg")
        db.driveInboxDao().upsertSeen("pk1", null, null, clock.now) // a picked Drive file still waits for the next wake
        val run = ask(recording)
        awaitState(run, "DONE")

        assertEquals(run, db.transcriptDao().currentRun(recording)?.id)
        assertEquals(listOf("Hello there."), db.transcriptDao().lines(run).map { it.text })
        assertEquals(listOf("/v1/listen"), paths(), "no Plaud and no Drive request")

        graph.wake(WakeReason.TIMER)
        assertTrue(paths().any { "/drive/" in it }, "control: a full wake would have asked Drive, and it would be seen: ${paths()}")
        assertEquals(1, paths().count { it == "/v1/listen" })
    }

    @Test
    fun downloadLaneUntouched() = world {
        for (id in listOf("due", "held", "asked")) db.recordingDao().insertIgnore(plaudRecording(id))
        db.jobDao().enqueue(JobKind.DOWNLOAD_AUDIO.name, "held", clock.now)
        JobRunner(db, mapOf(JobKind.DOWNLOAD_AUDIO to JobHandler { JobOutcome.Blocked(JobErrorKind.DISK_FULL) }), clock, freeBytes = { 0 }).runDue()
        db.jobDao().enqueue(JobKind.DOWNLOAD_AUDIO.name, "due", clock.now)
        val held = job(JobKind.DOWNLOAD_AUDIO, "held")
        assertEquals("BLOCKED" to "DISK_FULL", held.state to held.errorKind)
        val due = job(JobKind.DOWNLOAD_AUDIO, "due")

        clock.now += 1_000
        graph.transcribeRunner.runDue()
        assertEquals(due, job(JobKind.DOWNLOAD_AUDIO, "due"))
        assertEquals(held, job(JobKind.DOWNLOAD_AUDIO, "held"))

        db.transcriptDao().insertRun(TranscriptEntity("t", "asked", "ab".repeat(32), "d", "deepgram", "nova-3", "multi", "language=multi", clock.now))
        db.jobDao().enqueueTranscript("t", "asked", clock.now)
        val asked = job(JobKind.TRANSCRIBE, "t")
        graph.jobRunner.runDue()
        assertTrue(job(JobKind.DOWNLOAD_AUDIO, "due") != due, "control: the download lane had its pass")
        assertEquals(asked, job(JobKind.TRANSCRIBE, "t"))
    }

    @Test
    fun runsOnce() = world {
        val recording = import("plaud-shape.ogg")
        val runs = List(2) { scope.async { ask(recording) } }.awaitAll()
        assertEquals(1, runs.toSet().size, "two taps, one run")
        awaitState(runs.first(), "DONE")
        assertEquals(RequestResult.KeptResult(runs.first()), graph.transcripts.request(recording, "multi"))
        graph.wakeTranscribe()
        assertEquals(listOf("/v1/listen"), paths())
        assertEquals(1, db.transcriptDao().speakers(recording).size)
    }

    /**
     * A wake that finds the lane busy is not lost: the pass goes round once more. One pass tries a job once, so the first
     * run, refused and due again while the second one uploads, needs that round.
     */
    @Test
    fun wakeDuringAPassGoesRoundAgain() = world {
        val (first, second) = import("plaud-shape.ogg") to import("opus.ogg")
        server.answer(Reply(status = 408, delayMs = 300), Reply(body = SPEECH, delayMs = 500), Reply(body = SPEECH))
        val a = ask(first)
        eventually("the first upload") { server.requests.isNotEmpty() }
        val b = ask(second)
        eventually("the second upload") { server.requests.size == 2 }
        clock.now += JobRunner.BASE_BACKOFF_MS
        graph.wakeTranscribe()
        awaitState(b, "DONE")
        awaitState(a, "DONE")
        assertEquals(3, paths().size)
    }

    /** The host's gate reaches the job: with a no nothing is sent, and the run waits. */
    @Test
    fun gateOfTheHostIsAsked() = world(gate = { false }) {
        val run = ask(import("plaud-shape.ogg"))
        awaitState(run, "WAITING_REMOTE")
        assertEquals(emptyList(), paths())
    }

    private fun plaudRecording(id: String) = RecordingEntity(
        id = id, sourceKind = "PLAUD", sourceAccountId = null, sourceKey = id, title = "Fixture", userTitle = null,
        userTitleHlc = null, recordedAtMs = 1, durationMs = 9_000, audioVariant = "AUDIO", audioSha256 = null,
        duplicateOfId = null, folderId = null, folderHlc = null, sourceUpdatedAtMs = null, sourceSchemaVersion = null,
        sourceMetaJson = null, plaudContentTypes = null, missedListCount = 0, remoteGoneAtMs = null, discoveredAtMs = 1,
    )

    private object ConnectedDrive : DriveAuth {
        override val state = MutableStateFlow<DriveAuthState>(DriveAuthState.Connected)
        override suspend fun connect() = Unit
        override suspend fun bearer() = "drive-token"
        override suspend fun disconnect() = Unit
        override suspend fun pick(allowMultiple: Boolean, allowFolders: Boolean, mimeTypes: List<String>) = emptyList<String>()
    }

    private companion object {
        /** Long enough for both fixtures. */
        val SPEECH = """
            {"metadata":{"duration":5.1},"results":{"utterances":[{"words":[
             {"word":"hello","punctuated_word":"Hello","start":0.1,"end":0.4,"speaker":0},
             {"word":"there","punctuated_word":"there.","start":0.5,"end":0.9,"speaker":0}]}]}}
        """.trimIndent().encodeToByteArray()
    }
}
