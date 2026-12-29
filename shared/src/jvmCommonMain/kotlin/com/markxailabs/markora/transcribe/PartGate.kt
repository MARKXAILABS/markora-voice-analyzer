package com.markxailabs.markora.transcribe

/**
 * Asked before each new part is sent (#c-07-lane). A no ends the job's pass, never counts as an attempt and is asked again
 * later: Android's background deadline and the proof runner's stop use it.
 */
fun interface PartGate {
    suspend fun mayStart(uploadMs: Long): Boolean

    companion object {
        val OPEN = PartGate { true }
    }
}
