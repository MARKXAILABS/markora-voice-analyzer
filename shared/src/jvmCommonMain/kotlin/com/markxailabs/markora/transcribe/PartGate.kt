package com.markxailabs.markora.transcribe

/**
 * Asked before each new part is sent (#c-07-lane). A no ends the job's pass, never counts as an attempt and is asked again
 * later: Android's background deadline and the proof runner's stop use it.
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
