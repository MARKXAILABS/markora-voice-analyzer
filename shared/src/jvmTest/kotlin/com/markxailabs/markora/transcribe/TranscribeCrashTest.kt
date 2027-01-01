package com.markxailabs.markora.transcribe

import com.markxailabs.markora.core.Hlc
import com.markxailabs.markora.fakes.FakeDeepgram
import com.markxailabs.markora.fakes.FakeDeepgram.Act
import com.markxailabs.markora.fakes.Killed
import com.markxailabs.markora.jobs.JobHandler
import com.markxailabs.markora.jobs.JobRunner
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * T-01, T-05, T-12: a run killed at any write, or on a disk that refuses one, ends complete, and each part is paid once or, where
 * the answer was really lost, twice with a row that says so. Counts are exact, never "at most".
 */
class TranscribeCrashTest {
    /** [requests] at Deepgram and [sent] rows with `sentAtMs`, once the run is complete. */
    private class KillPoint(val name: String, val requests: Int, val sent: Int, val step: RunWrite? = null, val after: Boolean = false)

    private val killPoints = listOf(
        KillPoint("before the chunk row", 1, 1, RunWrite.PART),
        KillPoint("after the chunk row", 1, 1, RunWrite.PART, after = true),
        KillPoint("before UPLOADING", 1, 1, RunWrite.UPLOADING),
        KillPoint("after UPLOADING", 1, 1, RunWrite.UPLOADING, after = true),
        KillPoint("before SENT", 1, 1, RunWrite.SENT),
        // The one point where the two differ: SENT is committed and the last block was still held back.
        KillPoint("after SENT, the last block still held", 1, 2, RunWrite.SENT, after = true),
        KillPoint(WHOLE_BODY, 2, 2),
        KillPoint("before DONE", 2, 2, RunWrite.DONE),
        KillPoint("after DONE", 1, 1, RunWrite.DONE, after = true),
        KillPoint("before the final transaction", 1, 1, RunWrite.LINES),
        KillPoint(IN_LINES, 1, 1),
        KillPoint("after the final transaction", 1, 1, RunWrite.LINES, after = true),
        KillPoint(BEFORE_FINISH, 1, 1),
        KillPoint(AFTER_FINISH, 1, 1),
    )

    @Test
    fun killAtEveryWrite() {
        assertTrue(killPoints.size >= 12)
        for (at in killPoints) with(RunWorld()) {
            var run = ""
            var dead = false
            fun die(): Nothing {
                dead = true
                throw Killed(at.name)
            }
            if (at.name == WHOLE_BODY) deepgram.next(Act.Kill)
            launch(
                onWrite = { step, after -> if (dead || (step == at.step && after == at.after)) die() }, // a dead process writes no more
                wrap = { job -> if (at.name == BEFORE_FINISH) JobHandler { job.run(it); die() } else job },
                nextHlc = { if (at.name == IN_LINES) die() else Hlc.next(null, clock.now, RunWorld.DEVICE) },
            ) {
                run = ask()
                if (at.name == AFTER_FINISH) pass() else assertFailsWith<Killed>(at.name) { pass() }
            }
            var launches = 0
            do launch { pass() } while (++launches < 5 && !finished(run))
            launch {
                pass() // one more, to see that nothing follows
                val done = assertNotNull(runs.get(run))
                assertNotNull(done.completedAtMs, at.name)
                assertEquals(listOf("Hello", "there."), runs.lines(run).map { it.text }, at.name)
                assertEquals(1, runs.parts(run).size, at.name)
                assertEquals("DONE" to null, state(run), at.name)
                println("killAtEveryWrite | ${at.name} | expected ${at.requests} and ${at.sent} | seen ${deepgram.requests} and ${rows().count { it.sentAtMs != null }}")
                assertEquals(at.requests to at.sent, deepgram.requests to rows().count { it.sentAtMs != null }, "${at.name}: requests, sent rows")
                val charged = rows().filter { it.sentAtMs != null }
                assertEquals(charged.dropLast(1).map { it.id }, charged.drop(1).map { it.resubmitOfId }, "${at.name}: a second send names the first")
                assertEquals(0, rows().count { it.state == "UPLOADING" || it.state == "SENT" }, at.name)
            }
        }
    }

    private fun RunWorld.finished(run: String): Boolean {
        var done = false
        launch { done = job(run).state == "DONE" }
        return done
    }

    @Test
    fun answerSurvivesKillBeforeAssembly() = with(RunWorld()) {
        var run = ""
        launch(onWrite = { step, after -> if (step == RunWrite.DONE && after) throw Killed("after DONE") }) {
            run = ask()
            assertFailsWith<Killed> { pass() }
            assertEquals(listOf("DONE"), history())
            assertEquals(0, runs.lines(run).size)
        }
        launch {
            pass()
            assertRequests(1)
            assertEquals(2, runs.lines(run).size)
            assertEquals("DONE" to null, state(run))
        }
    }

    @Test
    fun wholeOrAbsent() = with(RunWorld()) {
        var run = ""
        launch(nextHlc = { throw Killed("the lines are inserted, the run is not complete") }) {
            run = ask()
            assertFailsWith<Killed> { pass() }
        }
        launch {
            assertEquals(0, runs.lines(run).size)
            assertEquals(0, runs.speakers(assertNotNull(runs.get(run)).recordingId).size)
            assertNull(runs.get(run)?.completedAtMs)
            pass()
            assertEquals(2, runs.lines(run).size)
            assertEquals(2, runs.speakers(assertNotNull(runs.get(run)).recordingId).size)
            assertNotNull(runs.get(run)?.completedAtMs)
            assertRequests(1)
        }
    }

    /** The write fails before it is made, or fails although it was: either way the bytes in memory are enough. */
    @Test
    fun doneWriteFailsOnce() {
        for (made in listOf(false, true)) with(RunWorld()) {
            var tries = 0
            launch(onWrite = { step, after -> if (step == RunWrite.DONE && after == made && ++tries == 1) throw IOException("disk full") }) {
                val run = ask()
                pass()
                assertRequests(1)
                assertEquals(listOf("DONE"), history())
                assertEquals(2, runs.lines(run).size)
                assertEquals(listOf<Any?>("DONE", 0, null), job(run).let { listOf(it.state, it.attempt, it.errorDetail) })
            }
            assertEquals(2, tries, "control: the first failed, the second did not")
        }
    }

    /**
     * [act] meets a disk that refuses the writes in [refused] as long as the first pass lasts. The end is kept: the job says "this
     * device", no attempt counts, and the next decision, of whatever part, finds the row as [ended]. A relaunch gives the same, or what
     * [relaunched] says: an answer that was only in memory is lost then.
     */
    private fun refusedForGood(
        act: Act, refused: Set<RunWrite>, stale: String, ended: String, alive: Pair<List<String>, Int>, relaunched: Pair<List<String>, Int> = alive,
    ) {
        for (relaunch in listOf(false, true)) with(RunWorld()) {
            val (history, requests) = if (relaunch) relaunched else alive
            var run = ""
            var full = true
            var tries = 0
            deepgram.next(act)
            suspend fun RunWorld.Launch.secondPass() {
                pass()
                assertEquals(history, history(), "relaunch: $relaunch")
                assertRequests(requests)
                assertEquals(listOf<Any?>("DONE", 0, null), job(run).let { listOf(it.state, it.attempt, it.errorDetail) })
                assertEquals(2, runs.lines(run).size)
            }
            launch(onWrite = { step, after -> if (full && !after && step in refused) { tries++; throw IOException("disk full") } }) {
                run = ask()
                pass()
                assertEquals(3, tries)
                assertEquals(listOf(stale), history(), "control: the disk took no end")
                assertEquals(
                    listOf<Any?>("QUEUED", "NETWORK", 0, "local", clock.now + JobRunner.BASE_BACKOFF_MS),
                    job(run).let { listOf(it.state, it.errorKind, it.attempt, it.errorDetail, it.nextRunAtMs) },
                )
                full = false
                if (!relaunch) {
                    assertEquals(SendDecision.Send(null), ledger.decide("another part"))
                    assertEquals(listOf(ended), history())
                    secondPass()
                }
            }
            if (relaunch) launch { secondPass() }
        }
    }

    /** MO-WR-05: the answer is kept, so it is not paid for again while the process lives. */
    @Test
    fun doneWriteFailsForGood() =
        refusedForGood(Act.Answer(), setOf(RunWrite.DONE), "SENT", "DONE", listOf("DONE") to 1, relaunched = listOf("LOST", "DONE(re 0)") to 2)

    @Test
    fun failedWriteFailsForGood() =
        refusedForGood(Act.Break(), setOf(RunWrite.FAILED), "UPLOADING", "FAILED", listOf("FAILED", "DONE") to 1)

    @Test
    fun lostWriteFailsForGood() =
        refusedForGood(Act.Drop, setOf(RunWrite.LOST), "SENT", "LOST", listOf("LOST", "DONE(re 0)") to 2)

    /** Two answers are kept at once. One that the disk still refuses does not hold up the other, and each part finds its own. */
    @Test
    fun twoAnswersAreKept() = with(RunWorld()) {
        var refuse = 6
        launch(onWrite = { step, after -> if (!after && step == RunWrite.DONE && refuse-- > 0) throw IOException("disk full") }) {
            val recording = import(FakeDeepgram.plaudLike(1))
            val answers = mapOf("first" to byteArrayOf(1), "second" to byteArrayOf(2))
            for ((id, answer) in answers) {
                assertTrue(ledger.open(id, recording, "part $id", 1_000, null))
                ledger.markSent(id)
                assertFalse(assertFailsWith<EndNotWritten> { ledger.markDone(id, answer, 200) }.stillNot)
            }
            assertEquals(listOf("SENT", "SENT"), history(), "control: the disk took neither")
            refuse = 3
            assertTrue(assertFailsWith<EndNotWritten> { ledger.decide("part first") }.stillNot)
            assertEquals(listOf("DONE", "SENT"), history().sorted(), "one of the two is stored")
            for ((id, answer) in answers) {
                assertEquals(SendDecision.UseAnswer(id), ledger.decide("part $id"))
                assertContentEquals(answer, ledger.answer("part $id"))
            }
        }
    }

    /** What the server answered is kept with the end, so the rule that follows is the one for that answer. */
    @Test
    fun keptEndKeepsItsStatus() = with(RunWorld()) {
        var full = true
        deepgram.next(Act.Answer(504), Act.Answer(504))
        launch(onWrite = { step, after -> if (full && !after && step == RunWrite.FAILED) throw IOException("disk full") }) {
            val run = ask()
            pass()
            full = false
            repeat(3) { pass() }
            assertEquals(listOf("FAILED504", "FAILED504(re 0)"), history())
            assertEquals("BLOCKED" to "MAYBE_CHARGED", state(run))
            assertRequests(2)
        }
    }

    @Test
    fun deviceThatNeverWrites() = with(RunWorld()) {
        val ends = setOf(RunWrite.DONE, RunWrite.FAILED, RunWrite.LOST)
        launch(onWrite = { step, after -> if (!after && step in ends) throw IOException("disk full") }) {
            val run = ask()
            val attempts = List(15) {
                pass()
                job(run).attempt
            }
            assertEquals((0..11).toList(), attempts.distinct(), "the first pass is free, each later one counts")
            assertEquals(listOf<Any?>("FAILED", "NETWORK", "local"), job(run).let { listOf(it.state, it.errorKind, it.errorDetail) })
            assertRequests(1)
            requests.tryAgainAnyway(run) // a tap cannot allow what the ledger does not know
            pass()
            assertRequests(1)
        }
    }

    @Test
    fun relaunchDoesNotWaitForTheLease() = with(RunWorld()) {
        var run = ""
        launch(onWrite = { step, after -> if (step == RunWrite.SENT && after) throw Killed("uploading") }) {
            run = ask()
            assertFailsWith<Killed> { pass() }
            assertEquals("RUNNING", job(run).state)
            assertTrue(assertNotNull(job(run).leaseUntilMs) > clock.now, "control: the dead process still holds it")
        }
        launch {
            runner.runDue()
            assertEquals("DONE" to null, state(run))
        }
    }

    /** The app is closed, not killed, while the answer is on its way: nobody will read it, so its row must not look alive. */
    @Test
    fun stoppedWhileItWaits() = with(RunWorld()) {
        deepgram.next(Act.Answer(before = { CompletableDeferred<Unit>().await() }))
        launch {
            val run = ask()
            val pass = CoroutineScope(Dispatchers.Default).launch { runner.runDue() }
            RunWorld.eventually("the upload") { deepgram.requests == 1 }
            pass.cancelAndJoin()
            assertEquals(listOf("LOST"), history())
            pass()
            assertRequests(2)
            assertEquals("DONE" to null, state(run))
        }
    }

    private companion object {
        const val WHOLE_BODY = "after the whole body, no answer yet"
        const val IN_LINES = "inside the final transaction"
        const val BEFORE_FINISH = "before the job's end is written"
        const val AFTER_FINISH = "after the job's end is written"
    }
}
