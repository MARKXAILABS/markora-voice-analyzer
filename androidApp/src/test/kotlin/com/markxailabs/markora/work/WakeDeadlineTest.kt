package com.markxailabs.markora.work

import com.markxailabs.markora.transcribe.PartGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
        return PartGate.enoughTime(WakeWorker.deadlineMs(startMs, inFront = false), nowMs = deadlineMs - left.inWholeMilliseconds)
    }

    @Test
    fun deadlineIsNineMinutesFromStart() = assertEquals(startMs + 540_000L, WakeWorker.deadlineMs(startMs, inFront = false))

    @Test
    fun fiveMinutesFiftyNineRefuses() = assertFalse(starts(left = 5.minutes + 59.seconds))

    @Test
    fun sixMinutesExactlyAllows() = assertTrue(starts(left = 6.minutes))

    /** Android does not end the app that is on the screen, so nothing is held back there. */
    @Test
    fun theAppInFrontHasNoDeadline() {
        assertNull(WakeWorker.deadlineMs(startMs, inFront = true))
        assertTrue(PartGate.enoughTime(WakeWorker.deadlineMs(startMs, inFront = true), nowMs = startMs + 8.minutes.inWholeMilliseconds))
    }
}
