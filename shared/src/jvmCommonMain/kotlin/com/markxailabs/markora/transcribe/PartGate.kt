package com.markxailabs.markora.transcribe

import com.markxailabs.markora.core.Clock
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * Asked before each new part is sent (#c-07-lane). A no ends the job's pass, never counts as an attempt and is asked again
 * later: [AndroidGate] and the proof runner's stop use it.
 */
fun interface PartGate {
    suspend fun mayStart(uploadMs: Long): Boolean

    companion object {
        val OPEN = PartGate { true }

        /** A part that is cut off by the end of the process may be paid for twice, so it starts only with this much time left. */
        const val MIN_LEFT_MS = 360_000L

        /** The background rule (D-01): [deadlineMs] is a time of the app's clock, null when nobody ends the process. */
        fun enoughTime(deadlineMs: Long?, nowMs: Long): Boolean = deadlineMs == null || deadlineMs - nowMs >= MIN_LEFT_MS
    }
}

/**
 * Android's rule (D-01, #c-07-lane), asked anew at every part, because Android may end a process that is neither on the screen nor
 * held by a worker: yes while the app is on the screen, else only with [PartGate.MIN_LEFT_MS] left of a worker at work.
 *
 * A no is never for good. The part waits for the app to come back or for the next worker, which runs every 30 minutes, and
 * `AppGraph` makes it due at once for either of them.
 */
class AndroidGate(private val clock: Clock) : PartGate {
    private val screens = AtomicInteger() // the app's activities between their start and their stop
    private val ends = CopyOnWriteArrayList<Long>() // one for each worker at work

    val onScreen: Boolean get() = screens.get() > 0

    fun started() {
        screens.incrementAndGet()
    }

    fun stopped() {
        screens.decrementAndGet()
    }

    /** [work] is a worker's, and it holds the process until [endMs] by the clock, or until it returns or is cancelled. */
    suspend fun held(endMs: Long, work: suspend () -> Unit) {
        ends += endMs
        try {
            work()
        } finally {
            ends -= endMs
        }
    }

    override suspend fun mayStart(uploadMs: Long): Boolean {
        val now = clock.nowMs()
        return onScreen || ends.any { PartGate.enoughTime(it, now) }
    }
}
