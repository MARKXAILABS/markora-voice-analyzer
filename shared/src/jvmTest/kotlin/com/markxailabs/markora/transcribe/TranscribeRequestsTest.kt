package com.markxailabs.markora.transcribe

import androidx.room3.useReaderConnection
import com.markxailabs.markora.core.Hlc
import com.markxailabs.markora.db.TranscriptChunkEntity
import com.markxailabs.markora.db.TranscriptEntity
import com.markxailabs.markora.db.TranscriptRunRow
import com.markxailabs.markora.fakes.FakeDeepgram
import com.markxailabs.markora.fakes.FakeDeepgram.Act
import com.markxailabs.markora.fakes.Killed
import com.markxailabs.markora.jobs.JobErrorKind
import com.markxailabs.markora.jobs.JobHandler
import com.markxailabs.markora.transcript.Span
import com.markxailabs.markora.transcript.SpanRole
import com.markxailabs.markora.transcript.SttParams
import com.markxailabs.markora.transcript.spansJson
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** #c-08-requests, D-02, D-14: a person can ask as often as they like and pays once for each language. */
class TranscribeRequestsTest {
    private fun small(seed: Int = 1) = FakeDeepgram.plaudLike(seed, bytes = 100_000)

    private suspend fun RunWorld.Launch.count(table: String): Int = db.useReaderConnection { c ->
        c.usePrepared("SELECT COUNT(*) FROM $table") { it.step(); it.getInt(0) }
    }

    private suspend fun RunWorld.Launch.newest(recording: String): TranscriptRunRow = runs.observeRuns(recording).first().first()

    /** T-03-17-2: the one statement that is not Room's reads an id as a value, never as SQL. */
    @Test
    fun anIdIsNeverSql() = with(RunWorld()) {
        launch {
            val recording = import(small())
            val run = request(recording)
            pass()
            assertTrue(assertNotNull(requests.facts(run)).let { it.words > 0 && it.speakers > 0 }, "control: this run has words")
            val odd = "x' OR '1'='1"
            runs.insertRun(assertNotNull(runs.get(run)).copy(id = odd, completedAtMs = null, activeHlc = null))
            db.jobDao().enqueueTranscript(odd, recording, clock.now)
            val facts = assertNotNull(requests.facts(odd))
            assertEquals(listOf<Any?>(0L, 0L, null), listOf(facts.words, facts.speakers, facts.httpStatus), "the words of the other run")
        }
    }

    @Test
    fun sameSettingsKeptResult() = with(RunWorld()) {
        launch {
            val recording = import(small())
            val multi = request(recording)
            pass()
            val hindi = request(recording, "hi")
            pass()
            assertRequests(2)
            assertEquals(hindi, runs.currentRun(recording)?.id, "control: the last one is the current one")
            val (kept, shown) = assertNotNull(runs.get(multi)) to assertNotNull(runs.get(hindi))
            val job = job(multi)

            clock.now -= 86_400_000 // also with a clock that was set back
            assertEquals(RequestResult.KeptResult(multi), requests.request(recording, "multi"))
            assertEquals(multi, runs.currentRun(recording)?.id)
            val now = assertNotNull(runs.get(multi))
            assertTrue(assertNotNull(now.activeHlc) > assertNotNull(shown.activeHlc))
            assertEquals(kept.copy(activeHlc = now.activeHlc), now, "nothing else of the run changes")
            assertEquals(shown, runs.get(hindi))
            assertEquals(job, job(multi), "a kept run is not queued again")

            clock.now += 86_400_000
            repeat(2) { pass() }
            assertRequests(2, "asking again sent nothing")
            assertEquals(listOf(2, 2, 2), listOf(count("transcript"), count("job"), count("provider_request")), "no new row")

            assertEquals(RequestResult.KeptResult(hindi), requests.request(recording, "hi"))
            assertEquals(hindi, runs.currentRun(recording)?.id, "and back")
        }
    }

    @Test
    fun unfinishedIsReturned() = with(RunWorld()) {
        launch {
            var wakes = 0
            val requests = TranscribeRequests(db, clock, RunWorld.DEVICE, wake = { wakes++ }, ledger = ledger)

            // Waiting out a backoff: due now, and its attempts still count.
            deepgram.next(Act.Answer(503))
            val first = import(small(1))
            val waiting = request(first)
            pass()
            assertEquals(1 to true, job(waiting).let { it.attempt to (it.nextRunAtMs > clock.now) }, "control")
            assertEquals(RequestResult.Queued(waiting), requests.request(first, "multi"))
            assertEquals(listOf<Any?>("QUEUED", 1, clock.now), job(waiting).let { listOf(it.state, it.attempt, it.nextRunAtMs) })
            assertRequests(1, "asking alone sends nothing")

            // At work: the row is not touched.
            val answer = CompletableDeferred<Unit>()
            deepgram.next(Act.Answer(before = { answer.await() }))
            val pass = CoroutineScope(Dispatchers.Default).async { runner.runDue() }
            RunWorld.eventually("the upload") { deepgram.requests == 2 }
            val running = job(waiting)
            assertEquals("RUNNING", running.state)
            assertEquals(RequestResult.Queued(waiting), requests.request(first, "multi"))
            assertEquals(running, job(waiting))
            answer.complete(Unit)
            pass.await()
            assertEquals("DONE" to null, state(waiting))
            assertRequests(2)

            // Failed: it starts afresh, and the part that Deepgram refused goes out once more.
            deepgram.next(Act.Answer(400))
            val second = import(small(2))
            val failed = request(second)
            pass()
            assertEquals("FAILED" to "REJECTED_AUDIO", state(failed), "control")
            assertEquals(RequestResult.Queued(failed), requests.request(second, "multi"))
            assertEquals(listOf<Any?>("QUEUED", null, 0, clock.now), job(failed).let { listOf(it.state, it.errorKind, it.attempt, it.nextRunAtMs) })
            pass()
            assertEquals("DONE" to null, state(failed))
            assertRequests(4)

            // Held because it may have been charged twice: asking again is no yes to a third charge.
            deepgram.next(Act.Drop, Act.Drop)
            val third = import(small(3))
            val held = request(third)
            repeat(3) { pass() }
            assertEquals("BLOCKED" to "MAYBE_CHARGED", state(held), "control")
            assertEquals(RequestResult.Queued(held), requests.request(third, "multi"))
            assertEquals("QUEUED", job(held).state)
            pass()
            assertEquals("BLOCKED" to "MAYBE_CHARGED", state(held))
            assertRequests(6)

            assertEquals(4, wakes, "each of the four started the lane")
            assertEquals(3 to 3, count("transcript") to count("job"), "never doubled")
        }
    }

    @Test
    fun twoTapsOneRun() = with(RunWorld()) {
        launch {
            val recording = import(small())
            val languages = listOf("multi", "hi", "en", "de", "fr", "es", "it", "ja", "nl", "pt")
            languages.forEachIndexed { i, language ->
                val asked = coroutineScope { List(2) { async(Dispatchers.Default) { requests.request(recording, language) } }.awaitAll() }
                assertEquals(1, asked.toSet().size, "$asked")
                assertIs<RequestResult.Queued>(asked.first())
                assertEquals(i + 1 to i + 1, count("transcript") to count("job"), language)
            }
            pass()
            assertRequests(languages.size, "one for each language")
        }
    }

    @Test
    fun duplicateSharesPayment() = with(RunWorld()) {
        launch {
            val first = import(small())
            val run = request(first)
            pass()
            assertRequests(1)

            val copy = duplicateOf(first)
            val own = request(copy)
            pass()
            assertEquals("DONE" to null, state(own))
            assertRequests(1, "the answer is there already")
            assertEquals(1, rows().size)
            assertEquals(own to run, runs.currentRun(copy)?.id to runs.currentRun(first)?.id)
            assertEquals(runs.lines(run).map { it.text }, runs.lines(own).map { it.text })
            assertTrue(runs.lines(own).none { line -> line.id in runs.lines(run).map { it.id } }, "lines of its own")
            assertTrue(runs.speakers(copy).none { s -> s.id in runs.speakers(first).map { it.id } }, "speakers of its own")
        }
    }

    /** [TranscribeRequests.isPaid] is asked first; then the request is made and its uploads are counted. */
    @Test
    fun isPaidMatchesRequest() = with(RunWorld()) {
        suspend fun RunWorld.Launch.check(what: String, recording: String, language: String, paid: Boolean) {
            assertEquals(paid, requests.isPaid(recording, language), what)
            val before = deepgram.requests
            requests.request(recording, language)
            pass()
            assertRequests(before + if (paid) 0 else 1, what)
        }

        var refused = ""
        var malformed = ""
        var killed = ""
        var stopAtLines = false
        launch(onWrite = { step, after -> if (stopAtLines && step == RunWrite.LINES && !after) throw Killed("the answer is stored, no line is") }) {
            val first = import(small(1))
            check("never asked for", first, "multi", paid = false)
            check("completed", first, "multi", paid = true)
            check("another language", first, "hi", paid = false)
            check("both completed, the older one", first, "multi", paid = true)
            val copy = duplicateOf(first)
            check("the same audio in another recording", copy, "multi", paid = true)
            check("the same audio, a language nobody asked for", copy, "en", paid = false)
            check("and now the first one has that too", first, "en", paid = true)

            refused = import(small(2))
            deepgram.next(Act.Answer(400))
            request(refused)
            pass()
            check("refused, so not paid", refused, "multi", paid = false)

            malformed = import(small(3))
            deepgram.next(Act.Answer(body = "not an answer".encodeToByteArray()))
            val run = request(malformed)
            pass()
            assertEquals("FAILED" to "API_CHANGED", state(run), "control")
            check("paid, and the app cannot read it", malformed, "multi", paid = true)

            // Another device's run and answer are not seen here (D-04): this device would pay again.
            val foreign = import(small(4))
            val sha = assertNotNull(assertNotNull(db.recordingDao().getById(foreign)).audioSha256)
            runs.insertRun(TranscriptEntity("far", foreign, sha, "device-2", "deepgram", "nova-3", "multi", SttParams.query("multi"), clock.now))
            runs.complete("far", clock.now, Hlc.next(null, clock.now, "device-2"))
            check("paid by another device", foreign, "multi", paid = false)

            // Lost twice. Nothing is sent without the user's yes, but nothing is kept either, so the dialog must not say so.
            deepgram.next(Act.Drop, Act.Drop)
            val lost = import(small(6))
            val lostRun = request(lost)
            repeat(3) { pass() }
            assertEquals("BLOCKED" to "MAYBE_CHARGED", state(lostRun), "control")
            assertEquals(false, requests.isPaid(lost, "multi"))
            assertEquals(false, requests.isPaid("nobody", "multi"))

            killed = import(small(7))
            request(killed)
            stopAtLines = true
            assertFailsWith<Killed> { pass() }
        }
        stopAtLines = false
        launch { check("answered, and the app was killed before its lines", killed, "multi", paid = true) }
        Unit
    }

    /** Parts that are not planned yet are still to be paid for, also when every planned one has its answer. */
    @Test
    fun isPaidNeedsEveryPart() = with(RunWorld()) {
        launch {
            val recording = import(small())
            val run = request(recording)
            suspend fun paid(done: Long, total: Long): Boolean {
                db.jobDao().setProgress(job(run).id, done, total, clock.now)
                return requests.isPaid(recording, "multi")
            }
            assertEquals(false, paid(0, 2), "nothing is planned")
            partByHand(run, recording, 0, answered = true)
            assertEquals(false, paid(1, 2), "the second part is not planned yet")
            partByHand(run, recording, 1, answered = false)
            assertEquals(false, paid(1, 2), "the second part has no answer")
            assertTrue(ledger.open("second", recording, "key-$run-1", 1_001, null))
            ledger.markSent("second", 1)
            assertEquals(false, paid(1, 2), "the second part is on its way")
            ledger.markDone("second", gzip("{}".encodeToByteArray()), 200)
            assertEquals(true, paid(2, 2))
            assertEquals(0, deepgram.requests)
        }
    }

    private suspend fun RunWorld.Launch.partByHand(run: String, recording: String, idx: Int, answered: Boolean, id: String = "$run-$idx") {
        val start = idx * 1_000L
        runs.insertPart(TranscriptChunkEntity(run, idx, spansJson(listOf(Span(SpanRole.CORE, start, start + 1_000))), 1_000L + idx, "key-$run-$idx"))
        if (!answered) return
        assertTrue(ledger.open(id, recording, "key-$run-$idx", 1_000L + idx, null))
        ledger.markSent(id, 1)
        ledger.markDone(id, gzip("{}".encodeToByteArray()), 200)
    }

    @Test
    fun retryKeepsParts() {
        // Through the job: the answer is there and only the lines could not be written.
        with(RunWorld()) {
            var diskFull = true
            launch(onWrite = { step, _ -> if (diskFull && step == RunWrite.LINES) throw IOException("disk full") }) {
                val run = request(import(small()))
                repeat(20) { pass() }
                assertEquals("FAILED", job(run).state, "control: it gave up")
                assertRequests(1)
                diskFull = false
                requests.retry(run)
                pass()
                assertEquals("DONE" to null, state(run))
                assertRequests(1, "the part that is done is not sent again")
            }
        }
        // Several parts, by the rule that the job asks before each one: two are answered, one is refused, one was never sent.
        with(RunWorld()) {
            launch {
                val recording = import(small())
                val run = request(recording)
                partByHand(run, recording, 0, answered = true)
                partByHand(run, recording, 1, answered = false)
                partByHand(run, recording, 2, answered = true)
                partByHand(run, recording, 3, answered = false)
                repeat(Ledger.MAX_COMPLETE_5XX) {
                    assertTrue(ledger.open("refused-$it", recording, "key-$run-1", 1_001, null))
                    ledger.markSent("refused-$it", 1)
                    ledger.markFailed("refused-$it", 503, JobErrorKind.HTTP_5XX)
                }
                suspend fun decisions() = runs.parts(run).map { ledger.decide(it.payloadKey) }
                assertEquals(SendDecision.GiveUp(JobErrorKind.HTTP_5XX), decisions()[1], "control: the run would fail on it")
                val sent = rows().size

                requests.retry(run)
                assertEquals(
                    listOf(SendDecision.UseAnswer("$run-0"), SendDecision.Send(null), SendDecision.UseAnswer("$run-2"), SendDecision.Send(null)),
                    decisions(),
                )
                assertEquals(sent, rows().size, "the tap itself sends nothing")
                assertEquals(0, deepgram.requests)
            }
        }
    }

    @Test
    fun observeRunsEmits() = with(RunWorld()) {
        launch {
            val recording = import(small())
            var seen: List<TranscriptRunRow>? = null
            val watching = CoroutineScope(Dispatchers.Default).launch { runs.observeRuns(recording).collect { seen = it } }
            suspend fun sees(what: String, check: (List<TranscriptRunRow>) -> Boolean) = RunWorld.eventually(what) { seen?.let(check) == true }
            sees("no run yet") { it.isEmpty() }

            val run = request(recording)
            sees("a new run") { it.singleOrNull()?.jobState == "QUEUED" }
            assertEquals(
                TranscriptRunRow(
                    transcriptId = run, language = "multi", completedAtMs = null, jobState = "QUEUED", jobErrorKind = null, localFault = false,
                    nextRunAtMs = clock.now, partsDone = 0, partsTotal = 0, partsPlanned = 0, uploadMsPlanned = 0, lastSpans = null,
                    requestState = null, requestHttpStatus = null, requestResubmitOfId = null, requestUploadMs = null,
                ),
                seen?.single(),
            )

            val answer = CompletableDeferred<Unit>()
            deepgram.next(Act.Answer(400, before = { answer.await() }))
            val pass = CoroutineScope(Dispatchers.Default).async { runner.runDue() }
            sees("a running one") { it.single().let { r -> r.jobState == "RUNNING" && r.requestState == "SENT" && r.partsTotal == 1L } }
            answer.complete(Unit)
            pass.await()
            sees("a failed one") { it.single().let { r -> r.jobState == "FAILED" && r.jobErrorKind == "REJECTED_AUDIO" && r.requestHttpStatus == 400 } }

            requests.retry(run)
            pass()
            sees("a completed one") { it.single().let { r -> r.jobState == "DONE" && r.completedAtMs == clock.now && r.partsDone == 1L } }
            assertRequests(2)

            val newer = request(recording, "hi")
            sees("the newest first") { rows -> rows.map { it.transcriptId } == listOf(newer, run) }
            request(duplicateOf(recording))
            assertEquals(listOf(newer, run), runs.observeRuns(recording).first().map { it.transcriptId }, "no run of another recording")
            assertRequests(2)
            watching.cancelAndJoin()
            assertTrue(TranscriptRunRow::class.java.declaredFields.none { it.type == ByteArray::class.java }, "no blob")
        }
    }

    @Test
    fun observeRunsTellsWhy() {
        /** The row after one pass that met [act]. */
        fun after(
            act: Act? = null, requests: Int, wrap: (JobHandler) -> JobHandler = { it }, onWrite: OnWrite = { _, _ -> },
        ): TranscriptRunRow {
            var row: TranscriptRunRow? = null
            with(RunWorld()) {
                act?.let { deepgram.next(it) }
                launch(onWrite, wrap) {
                    val recording = import(FakeDeepgram.plaudLike())
                    request(recording)
                    pass()
                    assertRequests(requests)
                    row = newest(recording)
                }
            }
            return assertNotNull(row)
        }

        val busy = after(Act.Answer(429), requests = 1)
        val offline = after(Act.Break(), requests = 0)
        val trouble = after(Act.Answer(503), requests = 1)
        assertEquals(listOf(429, null, 503), listOf(busy, offline, trouble).map { it.requestHttpStatus })
        assertEquals(listOf("NETWORK", "NETWORK", "HTTP_5XX"), listOf(busy, offline, trouble).map { it.jobErrorKind }, "the word alone does not tell")
        assertEquals(listOf("QUEUED"), listOf(busy, offline, trouble).map { it.jobState }.distinct())

        val thrown = after(requests = 0, wrap = { JobHandler { error("a fault of the app") } })
        val unwritten = after(Act.Answer(503), requests = 1, onWrite = { step, _ -> if (step == RunWrite.FAILED) throw IOException("disk full") })
        assertEquals(listOf(false, false, false, true, true), listOf(busy, offline, trouble, thrown, unwritten).map { it.localFault })

        // A part that is being sent again shows which request it repeats.
        with(RunWorld()) {
            val answer = CompletableDeferred<Unit>()
            deepgram.next(Act.Drop, Act.Answer(before = { answer.await() }))
            launch {
                val recording = import(small())
                request(recording)
                pass()
                assertEquals("LOST" to null, newest(recording).let { it.requestState to it.requestResubmitOfId })
                clock.now += 60_000
                val pass = CoroutineScope(Dispatchers.Default).async { runner.runDue() }
                RunWorld.eventually("the second upload") { deepgram.requests == 2 }
                assertEquals("SENT" to rows().first().id, newest(recording).let { it.requestState to it.requestResubmitOfId })
                answer.complete(Unit)
                pass.await()
                assertRequests(2)
            }
        }

        // Three of five parts are done, the fourth was lost, the fifth is not planned yet.
        with(RunWorld()) {
            launch {
                val recording = import(small())
                val run = request(recording)
                for (idx in 0..2) partByHand(run, recording, idx, answered = true)
                partByHand(run, recording, 3, answered = false)
                assertTrue(ledger.open("fourth", recording, "key-$run-3", 1_003, null))
                ledger.markSent("fourth", 1)
                ledger.markBroken("fourth")
                db.jobDao().setProgress(job(run).id, 3, 5, clock.now)

                val row = newest(recording)
                assertEquals(listOf(3L, 5L, 4L, 4_006L), listOf(row.partsDone, row.partsTotal, row.partsPlanned, row.uploadMsPlanned))
                assertEquals(1, row.partsTotal - row.partsPlanned, "one was never sent")
                assertEquals(spansJson(listOf(Span(SpanRole.CORE, 3_000, 4_000))), row.lastSpans, "where the rest begins")
                assertEquals(listOf<Any?>("LOST", null, 1_003L), listOf(row.requestState, row.requestHttpStatus, row.requestUploadMs))
                assertNull(row.requestResubmitOfId)
                assertEquals(4 to 0, rows().count { it.sentAtMs != null } to deepgram.requests, "made by hand, nothing was uploaded")
            }
        }
    }
}
