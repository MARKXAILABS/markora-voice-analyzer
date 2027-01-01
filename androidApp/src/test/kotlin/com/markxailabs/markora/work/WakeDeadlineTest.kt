package com.markxailabs.markora.work

import com.markxailabs.markora.transcribe.AndroidGate
import com.markxailabs.markora.transcribe.PartGate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** D-01: a background run starts no part that Android would cut off, because a part cut off is paid for twice. */
class WakeDeadlineTest {
    private val startMs = 1_766_000_000_000L // a time of day, as the app's clock gives it

    /** The answer of the lane's own gate with [left] of the run to go. */
    private fun starts(left: Duration): Boolean {
        val deadlineMs = startMs + 9.minutes.inWholeMilliseconds
        return PartGate.enoughTime(WakeWorker.deadlineMs(startMs), nowMs = deadlineMs - left.inWholeMilliseconds)
    }

    @Test
    fun deadlineIsNineMinutesFromStart() = assertEquals(startMs + 540_000L, WakeWorker.deadlineMs(startMs))

    @Test
    fun fiveMinutesFiftyNineRefuses() = assertFalse(starts(left = 5.minutes + 59.seconds))

    @Test
    fun sixMinutesExactlyAllows() = assertTrue(starts(left = 6.minutes))

    private var now = startMs
    private val gate = AndroidGate { now }

    /** Whether an hour of sound may go out [at] after the start of the run. */
    private suspend fun mayStart(at: Duration): Boolean {
        now = startMs + at.inWholeMilliseconds
        return gate.mayStart(3_600_000)
    }

    /**
     * #c-07-lane: a worker names its end also when the app is on the screen as it starts. Android does not end the app that is on
     * the screen, so nothing is held back there, but only as long as it is there.
     */
    @Test
    fun theAppInFrontHasNoDeadline() = runBlocking {
        gate.started()
        gate.held(WakeWorker.deadlineMs(startMs)) {
            assertTrue("on the screen", mayStart(8.minutes))
            gate.stopped()
            assertTrue("left, 6 minutes to go", mayStart(3.minutes))
            assertFalse("left, the second part of a long recording", mayStart(4.minutes + 48.seconds))
            gate.started()
            assertTrue("back again", mayStart(4.minutes + 48.seconds))
        }
    }

    @Test
    fun ofSeveralWorkersTheLatestEndCounts() = runBlocking {
        val first = WakeWorker.deadlineMs(startMs)
        gate.held(first) {
            gate.held(first + 7.minutes.inWholeMilliseconds) { assertTrue("the later one", mayStart(10.minutes)) }
            assertFalse("the later one is over", mayStart(10.minutes))
            assertTrue("the earlier one is not", mayStart(1.minutes))
        }
        assertFalse("nothing holds the process", mayStart(1.minutes))
    }

    /** A share can open a second screen of the app, which starts before the first one stops. */
    @Test
    fun theAppIsOnTheScreenWhileOneOfItsScreensIs() = runBlocking {
        assertFalse("a process that a worker started", mayStart(0.minutes))
        gate.started()
        gate.started()
        gate.stopped()
        assertTrue(mayStart(0.minutes))
        gate.stopped()
        assertFalse(mayStart(0.minutes))
    }
}
