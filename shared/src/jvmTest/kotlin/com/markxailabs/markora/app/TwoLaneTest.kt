package com.markxailabs.markora.app

import androidx.room3.useReaderConnection
import androidx.room3.useWriterConnection
import com.markxailabs.markora.core.Hlc
import com.markxailabs.markora.core.HlcStamps
import com.markxailabs.markora.core.Ids
import com.markxailabs.markora.db.JobEntity
import com.markxailabs.markora.db.SpeakerEntity
import com.markxailabs.markora.db.TranscriptEditEntity
import com.markxailabs.markora.db.TranscriptEntity
import com.markxailabs.markora.fakes.FakeDeepgram
import com.markxailabs.markora.fakes.FakeDeepgram.Act
import com.markxailabs.markora.fakes.FakeNet
import com.markxailabs.markora.fakes.FakePlaud
import com.markxailabs.markora.fakes.FakeS3
import com.markxailabs.markora.fakes.JvmTestPlatform
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.importer.ImportOutcome
import com.markxailabs.markora.importer.ImportSource
import com.markxailabs.markora.jobs.JobKind
import com.markxailabs.markora.library.FolderResult
import com.markxailabs.markora.privacy.SENTINEL_KEY
import com.markxailabs.markora.secrets.SecretKey
import com.markxailabs.markora.transcribe.AndroidGate
import com.markxailabs.markora.transcribe.PartGate
import com.markxailabs.markora.transcribe.RequestResult
import com.markxailabs.markora.transcribe.TranscribeRequests
import io.ktor.client.engine.mock.MockEngine
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Paths
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * T-16, D-01: downloads and transcripts side by side in one [AppGraph], on one database, with Plaud, S3 and Deepgram behind
 * one engine. `f1` is a recording that Plaud lists; transcripts are asked for recordings that were imported.
 */
class TwoLaneTest {
    private class World(private val gate: PartGate, grant: Boolean, val clock: TestClock) {
        val deepgram = FakeDeepgram()
        val s3 = FakeS3().apply { put("/audio/f1.ogg", Files.readAllBytes(Paths.get(System.getProperty("markora.fixtures")).resolve("opus.ogg"))) }
        val net = FakeNet(FakePlaud(bearer = TOKEN, s3Host = s3.host).apply { recordings += FakePlaud.Rec("f1", "Fixture", 1_763_990_000_000L, 5_006L) }, s3)
        val platform = JvmTestPlatform(net, TOKEN, clock.now, grant)
        private val engine = MockEngine { req ->
            val fake = if (req.url.host == "api.deepgram.com") deepgram.engine else net.engine
            fake.config.requestHandlers.single()(req)
        }
        var scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var graph = AppGraph(platform, engine, scope, clock, gate)
        val db get() = graph.db

        suspend fun stop() {
            scope.coroutineContext[Job]!!.cancelAndJoin() // a live query must not meet a closed database
            db.close()
        }

        /** The app is ended and started again on the same folder. */
        suspend fun restart() {
            stop()
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            graph = AppGraph(platform, engine, scope, clock, gate)
        }

        suspend fun import(seed: Int = 1): String {
            val ogg = FakeDeepgram.plaudLike(seed, bytes = 100_000)
            return assertIs<ImportOutcome.Imported>(graph.importer.import(listOf(ImportSource({ ogg.inputStream() }, "Fixture"))).outcomes.single()).recordingId
        }

        /** A run that waits in the table. Nobody has started the lane for it. */
        suspend fun queue(recording: String): String =
            assertIs<RequestResult.Queued>(TranscribeRequests(db, clock, graph.prefs.deviceId).request(recording, "multi")).transcriptId

        suspend fun job(run: String): JobEntity = assertNotNull(db.jobDao().byDedupe(JobKind.TRANSCRIBE.name, run))
        suspend fun awaitState(run: String, state: String) = eventually("$state, not ${job(run).state}") { job(run).state == state }
        suspend fun download(): String? = db.jobDao().byDedupe(JobKind.DOWNLOAD_AUDIO.name, F1)?.state
        fun syncs() = net.log.count { "\"list_files\"" in it.body }

        suspend fun sql(statement: String) = db.useWriterConnection { c -> c.usePrepared(statement) { it.step() } }
        suspend fun rowsSent() = db.useReaderConnection { c -> c.usePrepared("SELECT COUNT(*) FROM provider_request") { it.step(); it.getInt(0) } }

        suspend fun eventually(what: String, check: suspend () -> Boolean) {
            withTimeoutOrNull(5_000) { while (!check()) delay(10) } ?: throw AssertionError("timed out waiting for: $what")
        }
    }

    private fun world(
        gate: PartGate = PartGate.OPEN, grant: Boolean = true, clock: TestClock = TestClock(), check: suspend World.() -> Unit,
    ) = runBlocking(Dispatchers.Default) {
        val w = World(gate, grant, clock)
        try {
            w.platform.secretStore.put(SecretKey.DEEPGRAM_KEY, SENTINEL_KEY)
            w.check()
        } finally {
            w.stop()
        }
    }

    @Test
    fun hangingTranscriptDoesNotBlockSync() = world {
        val answer = CompletableDeferred<Unit>()
        deepgram.next(Act.Answer(before = { answer.await() }))
        val run = queue(import())

        withTimeout(5_000) { graph.wake(WakeReason.TIMER) } // it starts the other lane and does not wait for it
        assertEquals("DONE", download())
        eventually("the upload") { deepgram.requests == 1 }
        val before = syncs()
        withTimeout(5_000) { graph.wake(WakeReason.SYNC_NOW) }
        assertEquals(before + 1, syncs(), "a sync beside the hanging transcript")
        assertNull(graph.syncEngine.lastFailure.value)
        assertEquals("RUNNING", job(run).state, "control: it hung all the time")

        answer.complete(Unit)
        awaitState(run, "DONE")
        assertEquals(1, deepgram.requests)
    }

    @Test
    fun hangingDownloadDoesNotBlockTranscript() = world {
        val file = CompletableDeferred<Unit>()
        s3.hold = file
        val first = scope.launch { graph.wake(WakeReason.APP_OPEN) }
        eventually("the download") { net.log.any { it.host == s3.host } }

        val asked = assertIs<RequestResult.Queued>(graph.transcripts.request(import(1), "multi")).transcriptId
        awaitState(asked, "DONE")
        val waiting = queue(import(2))
        graph.wake(WakeReason.TIMER) // joins the hanging pass, and starts the other lane all the same
        awaitState(waiting, "DONE")
        assertEquals("RUNNING", download(), "control: it hung all the time")

        file.complete(Unit)
        withTimeout(5_000) { first.join() }
        assertEquals("DONE", download())
    }

    @Test
    fun otherPlaudAccountStillTranscribes() = world {
        graph.syncEngine.syncOnce() // queues f1 without running it
        sql("UPDATE source_account SET externalUserId = 'someone-else'")
        val run = queue(import())
        graph.wake(WakeReason.TIMER)
        awaitState(run, "DONE")
        assertEquals("DIFFERENT_ACCOUNT", graph.syncEngine.lastFailure.value?.errorKind, "control")
        assertEquals("QUEUED", download())
        assertEquals(0, net.log.count { "\"get_file\"" in it.body })
    }

    @Test
    fun retryTimerRunsTheLaneOnly() = world {
        graph.wakeAndWait(WakeReason.WORKER) // both lanes are idle after it, so each wake below has a pass of its own
        val (syncs, plaud) = syncs() to net.log.size
        assertEquals(1, syncs, "control: a full wake syncs, and it would be seen")
        deepgram.next(Act.Answer(503))
        val run = queue(import())
        graph.wakeTranscribe()
        assertEquals("QUEUED" to "HTTP_5XX", job(run).let { it.state to it.errorKind })

        sql("UPDATE job SET nextRunAtMs = ${clock.now + 200} WHERE kind = 'TRANSCRIBE'")
        graph.wakeTranscribe() // not due yet: it only sets the timer afresh
        assertEquals(1, deepgram.requests, "control: the backoff is respected")
        clock.now += 1_000
        awaitState(run, "DONE") // nobody wakes the app
        assertEquals(2, deepgram.requests)
        assertEquals(syncs to plaud, syncs() to net.log.size, "no sync and no other request to Plaud")
    }

    /** The timer is set also when the startup sweep fails: the lane would otherwise stand still until somebody opens the app. */
    @Test
    fun failedSweepIsTriedAgain() = world(grant = false) {
        val recording = import()
        val run = queue(recording)
        sql("UPDATE job SET nextRunAtMs = ${clock.now + 200} WHERE kind = 'TRANSCRIBE'")
        db.providerRequestDao().open("dead", recording, graph.prefs.deviceId, "deepgram", "another part", 1_000, null, clock.now)
        sql("CREATE TRIGGER sweep_fails BEFORE UPDATE ON provider_request BEGIN SELECT RAISE(ABORT, 'database or disk is full'); END")
        graph.wakeTranscribe()
        clock.now += 1_000
        graph.wakeTranscribe()
        assertEquals("QUEUED" to 0, job(run).state to deepgram.requests, "without its sweep the lane runs nothing")

        sql("UPDATE job SET nextRunAtMs = ${clock.now + 200} WHERE kind = 'TRANSCRIBE'")
        graph.wakeTranscribe()
        sql("DROP TRIGGER sweep_fails")
        clock.now += 1_000
        awaitState(run, "DONE")
        assertEquals("FAILED", db.providerRequestDao().get("dead")?.state)
    }

    @Test
    fun wakeAndWaitWaitsForBoth() {
        for (transcriptEndsFirst in listOf(true, false)) world {
            val answer = CompletableDeferred<Unit>()
            val file = CompletableDeferred<Unit>()
            s3.hold = file
            deepgram.next(Act.Answer(before = { answer.await() }))
            val run = queue(import())

            val cancelled = scope.launch { graph.wakeAndWait(WakeReason.WORKER) }
            eventually("both lanes at work") { deepgram.requests == 1 && net.log.any { it.host == s3.host } }
            withTimeout(5_000) { cancelled.cancelAndJoin() }
            assertEquals("RUNNING" to "RUNNING", job(run).state to download(), "both passes go on without their caller")

            val worker = scope.launch { graph.wakeAndWait(WakeReason.WORKER) }
            if (transcriptEndsFirst) answer.complete(Unit) else file.complete(Unit)
            eventually("the first lane's end") { (if (transcriptEndsFirst) job(run).state else download()) == "DONE" }
            delay(200)
            assertTrue(worker.isActive, "it left while a lane was at work, transcript first = $transcriptEndsFirst")
            answer.complete(Unit)
            file.complete(Unit)
            withTimeout(5_000) { worker.join() }
            assertEquals("DONE" to "DONE", job(run).state to download())
            assertEquals(1, deepgram.requests)
        }
    }

    @Test
    fun gateRefusalIsNotAnAttempt() {
        var asked = 0
        suspend fun World.assertHeld(run: String, what: String) {
            assertEquals(listOf<Any?>("WAITING_REMOTE", 0, clock.now + 30_000), job(run).let { listOf(it.state, it.attempt, it.nextRunAtMs) }, what)
            assertEquals(0 to 0, deepgram.uploads.size to rowsSent(), what)
        }
        world(gate = { asked++; false }, grant = false) {
            val run = queue(import())
            repeat(3) {
                graph.wakeAndWait(WakeReason.WORKER)
                assertHeld(run, "the host's no, ask ${it + 1}")
                clock.now += 30_000
            }
            assertEquals(3, asked)
        }

        // Android's deadline. The host's gate may write down money, so it is asked only for a part that has its time.
        asked = 0
        for (lift in listOf("a later deadline", "the app was opened", "no deadline", "the wake is long over")) world(gate = { asked++; true }, grant = false) {
            val run = queue(import())
            val deadline = clock.now + PartGate.MIN_LEFT_MS - 1
            graph.wakeAndWait(WakeReason.WORKER, deadlineMs = deadline)
            assertHeld(run, "one millisecond short of 6 minutes")
            clock.now += 30_000
            graph.wakeTranscribe() // as the lane's timer does
            assertHeld(run, "the deadline holds for the lane's own wakes too")
            clock.now = deadline + 30_000
            graph.wakeTranscribe()
            assertHeld(run, "Android is ending the process now")
            assertEquals(0, asked, lift)

            sql("UPDATE job SET nextRunAtMs = 0")
            clock.now = deadline + 60_000 - if (lift == "the wake is long over") 0 else 1 // only the last one is about the time
            when (lift) {
                "a later deadline" -> graph.wakeAndWait(WakeReason.WORKER, deadlineMs = clock.now + PartGate.MIN_LEFT_MS)
                "the app was opened" -> graph.wake(WakeReason.APP_OPEN)
                "no deadline" -> graph.wakeAndWait(WakeReason.WORKER)
                else -> graph.wakeTranscribe()
            }
            awaitState(run, "DONE")
            assertEquals(1 to 1, asked to deepgram.requests, lift)
            asked = 0
        }
    }

    /**
     * Android's rule in the whole lane (D-01, #c-07-lane). The clock stands still, so a part that starts did not wait for its
     * next try in 30 s: a worker that finds the other parts done would be over before that, again and again.
     */
    @Test
    fun androidStartsAPartOnTheScreenOrInAWorkersTime() {
        val clock = TestClock()
        val android = AndroidGate(clock)
        world(android, grant = false, clock) {
            val run = queue(import())
            suspend fun assertHeld(why: String) = assertEquals("WAITING_REMOTE" to 0, job(run).state to deepgram.uploads.size, why)
            graph.wakeTranscribe()
            assertHeld("the app is not on the screen and no worker holds its process")
            android.held(clock.now + PartGate.MIN_LEFT_MS - 1) { graph.wakeAndWait(WakeReason.WORKER) }
            assertHeld("a worker that is over too soon")
            android.held(clock.now + 540_000) {}
            graph.wakeTranscribe()
            assertHeld("a worker that has returned")

            android.held(clock.now + PartGate.MIN_LEFT_MS) { graph.wakeAndWait(WakeReason.WORKER) }
            assertEquals("DONE" to 1, job(run).state to deepgram.requests, "the next worker with enough time")
        }
    }

    /** The user is back in an app that was never closed: what was held back goes on, and nobody has asked about the credit. */
    @Test
    fun backOnTheScreenTheHeldPartStarts() {
        val clock = TestClock()
        val android = AndroidGate(clock)
        world(android, grant = false, clock) {
            android.started()
            deepgram.next(Act.Answer(402))
            val unpaid = queue(import(1))
            graph.wakeTranscribe()
            assertEquals("BLOCKED" to "NO_CREDIT", job(unpaid).let { it.state to it.errorKind }, "control")
            android.stopped()
            val run = queue(import(2))
            graph.wakeTranscribe()
            assertEquals("WAITING_REMOTE" to 1, job(run).state to deepgram.requests, "the app was left")

            android.started()
            graph.backOnScreen()
            awaitState(run, "DONE")
            assertEquals("BLOCKED" to 2, job(unpaid).state to deepgram.requests, "the run without credit is not sent again")
        }
    }

    @Test
    fun atMostTwoAtOnce() = world(grant = false) {
        val answers = List(3) { CompletableDeferred<Unit>() }
        val (open, most) = AtomicInteger() to AtomicInteger()
        for (a in answers) deepgram.next(
            Act.Answer(before = {
                most.accumulateAndGet(open.incrementAndGet(), ::maxOf)
                a.await()
                open.decrementAndGet()
            }),
        )
        val runs = (1..3).map { queue(import(it)) }
        graph.wake(WakeReason.TIMER)
        eventually("two uploads") { deepgram.requests == 2 }
        delay(200)
        assertEquals(2, deepgram.uploads.size, "the third waits")
        assertEquals(listOf("QUEUED", "RUNNING", "RUNNING"), runs.map { job(it).state }.sorted())

        answers[0].complete(Unit)
        eventually("the third upload") { deepgram.requests == 3 }
        answers.forEach { it.complete(Unit) }
        for (run in runs) awaitState(run, "DONE")
        assertEquals(2 to 3, most.get() to deepgram.requests, "one part each")
    }

    @Test
    fun hlcAfterClockSetBack() = world(grant = false) {
        val today = clock.now
        val recording = import()
        suspend fun stamp() = assertNotNull(db.recordingDao().getById(recording)).userTitleHlc
        clock.now = today + 86_400_000
        graph.library.renameRecording(recording, "Tomorrow")
        val tomorrow = assertNotNull(stamp())

        clock.now = today
        restart()
        graph.library.renameRecording(recording, "Today")
        val renamed = assertNotNull(stamp())
        assertTrue(renamed > tomorrow, "$renamed must sort after $tomorrow")
        assertEquals("Today", db.recordingDao().getById(recording)?.userTitle)

        // Each column that holds a stamp, v1 and v2: the newest one is found wherever it lies.
        var hours = 48L
        fun later() = Hlc.next(null, today + ++hours * 3_600_000, "device-2")
        suspend fun found(column: String, write: suspend (String) -> Unit) {
            val stored = later()
            write(stored)
            assertEquals(stored, db.transcriptDao().greatestHlc(), column)
        }
        found("recording.userTitleHlc") { db.recordingDao().setUserTitle(recording, "x", it) }
        found("recording.folderHlc") { db.recordingDao().moveToFolder(recording, null, it) }
        found("folder.nameHlc") { db.folderDao().insertUser("folder", "Work", it, clock.now) }
        found("folder.deletedHlc") { db.folderDao().softDelete("folder", clock.now, it) }
        db.transcriptDao().insertRun(TranscriptEntity("t", recording, "ab".repeat(32), "device-2", "deepgram", "nova-3", "hi", "language=hi", clock.now))
        found("transcript.activeHlc") { db.transcriptDao().complete("t", clock.now, it) }
        found("speaker.nameHlc") { db.transcriptDao().insertSpeakers(listOf(SpeakerEntity("s", recording, 1, "Asha", it))) }
        found("transcript_edit.hlc") { db.transcriptDao().insertEdits(listOf(TranscriptEditEntity("e", recording, 0, 1, "a", "b", "batch", it))) }
        found("transcript_edit.revokedHlc") { sql("UPDATE transcript_edit SET revokedHlc = '$it'") }
        restart()
        val last = assertNotNull(db.transcriptDao().greatestHlc())
        assertTrue(graph.nextHlc() > last)
    }

    @Test
    fun firstStampWaitsForTheSeed() = world(grant = false) {
        val recording = import()
        val stored = Hlc.next(null, clock.now + 86_400_000, graph.prefs.deviceId)
        val seed = CompletableDeferred<String?>()
        val reads = AtomicInteger()
        fun library(stamps: HlcStamps) = LibraryController(db, graph.vault, graph.importer, scope, clock, {}, prefs = graph.prefs, hlc = stamps::next)
        val held = library(HlcStamps(clock, graph.prefs.deviceId) { reads.incrementAndGet(); seed.await() })

        val rename = scope.launch { held.renameRecording(recording, "Asked for at once") }
        val folders = (1..3).map { scope.async { held.createFolder("Folder $it") } }
        eventually("the seed is asked for") { reads.get() == 1 }
        delay(200)
        assertTrue(rename.isActive && folders.all { it.isActive })
        assertNull(db.recordingDao().getById(recording)?.userTitle, "nothing is stamped")

        seed.complete(stored)
        withTimeout(5_000) { rename.join() }
        val made = folders.awaitAll().map { assertNotNull(db.folderDao().byId(assertIs<FolderResult.Ok>(it).id)).nameHlc }
        val stamps = made + db.recordingDao().getById(recording)?.userTitleHlc
        assertTrue(stamps.all { assertNotNull(it) > stored }, "$stamps must sort after $stored")
        assertEquals(4 to 1, stamps.toSet().size to reads.get(), "four stamps, one read")

        // A seed that cannot be read refuses the act, as a full disk does, and the next act reads it again.
        var broken = true
        val again = library(HlcStamps(clock, graph.prefs.deviceId) { if (broken) throw IOException("disk") else stored })
        assertEquals(FolderResult.NotEditable, again.createFolder("Refused"))
        broken = false
        val ok = assertIs<FolderResult.Ok>(again.createFolder("Accepted"))
        assertTrue(assertNotNull(db.folderDao().byId(ok.id)?.nameHlc) > stored)
    }

    private companion object {
        const val TOKEN = "fixture-token"
        val F1 = Ids.fromNaturalKey("plaud:u1/f1")
    }
}
