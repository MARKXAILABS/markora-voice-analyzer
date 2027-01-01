package com.markxailabs.markora.transcript

import com.markxailabs.markora.jobs.JobErrorKind
import com.markxailabs.markora.jobs.JobState
import com.markxailabs.markora.transcript.TranscriptState.FAILED
import com.markxailabs.markora.transcript.TranscriptState.NOT_TRANSCRIBED
import com.markxailabs.markora.transcript.TranscriptState.NO_SPEECH
import com.markxailabs.markora.transcript.TranscriptState.ON_HOLD
import com.markxailabs.markora.transcript.TranscriptState.QUEUED
import com.markxailabs.markora.transcript.TranscriptState.TRANSCRIBED
import com.markxailabs.markora.transcript.TranscriptState.TRANSCRIBING
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** D-19 and the UI-SPEC's "Which state shows": the first rule that matches wins. */
class TranscriptStateTest {
    /** [run]: null = no current run, else whether it has any line. */
    private fun derive(job: JobState? = null, error: JobErrorKind? = null, run: Boolean? = null, safe: Boolean = true) =
        deriveTranscriptState(safe, run != null, run == true, job?.name, error?.name)

    @Test
    fun precedence() {
        fun case(expected: TranscriptState?, what: String, got: TranscriptState?) = assertEquals(expected, got, what)

        // Rule 1: nothing to say about audio that is not here, whatever a job left behind.
        for (job in listOf(null) + JobState.entries) case(null, "not safe, no run, job $job", derive(job, safe = false))

        // Rule 2: what is under way, also over a finished run and with a cause of its last try.
        case(TRANSCRIBING, "running", derive(JobState.RUNNING))
        case(TRANSCRIBING, "a re-run at work", derive(JobState.RUNNING, run = true))
        case(QUEUED, "waiting", derive(JobState.QUEUED))
        case(QUEUED, "between two automatic retries", derive(JobState.QUEUED, JobErrorKind.HTTP_5XX))
        case(QUEUED, "waiting for the provider or for the gate", derive(JobState.WAITING_REMOTE))
        case(QUEUED, "a re-run waits", derive(JobState.QUEUED, run = true))
        case(QUEUED, "an answer lost for the first time is sent again by itself", derive(JobState.QUEUED, JobErrorKind.NETWORK))

        // Rule 3: what is there to read stays, whatever became of a re-run and of the audio.
        case(TRANSCRIBED, "transcribed", derive(JobState.DONE, run = true))
        case(NO_SPEECH, "no speech found", derive(JobState.DONE, run = false))
        case(TRANSCRIBED, "a held re-run", derive(JobState.BLOCKED, JobErrorKind.AUTH, run = true))
        case(TRANSCRIBED, "a failed re-run", derive(JobState.FAILED, JobErrorKind.REJECTED_AUDIO, run = true))
        case(TRANSCRIBED, "a re-run lost twice", derive(JobState.BLOCKED, JobErrorKind.MAYBE_CHARGED, run = true))
        case(NO_SPEECH, "a failed re-run over a silent recording", derive(JobState.FAILED, JobErrorKind.HTTP_5XX, run = false))
        case(TRANSCRIBED, "the audio was lost later", derive(JobState.DONE, run = true, safe = false))
        case(TRANSCRIBED, "a run from another device has no job here", derive(run = true))

        // Rule 4: it stopped.
        case(ON_HOLD, "no key, or the key was refused", derive(JobState.BLOCKED, JobErrorKind.AUTH))
        case(ON_HOLD, "no credit", derive(JobState.BLOCKED, JobErrorKind.NO_CREDIT))
        case(FAILED, "an answer lost for the second time", derive(JobState.BLOCKED, JobErrorKind.MAYBE_CHARGED))
        for (error in listOf(null) + JobErrorKind.entries) case(FAILED, "failed: $error", derive(JobState.FAILED, error))

        // Rule 5: nobody asked yet. A missing key makes no job, so it reads the same.
        case(NOT_TRANSCRIBED, "no run and no job, with or without a key", derive())
    }

    @Test
    fun percentOnlyWithSeveralParts() {
        assertEquals(39, transcriptPct(13, 33))
        assertEquals(0, transcriptPct(0, 33))
        assertEquals(0, transcriptPct(null, 33))
        assertEquals(50, transcriptPct(1, 2))
        assertEquals(99, transcriptPct(33, 33), "never 100 while it runs: the lines are not there yet")
        assertNull(transcriptPct(0, 1))
        assertNull(transcriptPct(1, 1))
        assertNull(transcriptPct(0, 0))
        assertNull(transcriptPct(null, null), "not planned yet")
    }

    /** The words are fixed (D-19). Only the running one can hold a number. */
    @Test
    fun everyWordNamesTheTranscript() {
        val words = TranscriptState.entries.associateWith { transcriptStateWord(it, null) }
        assertEquals(
            mapOf(
                NOT_TRANSCRIBED to "Not transcribed", QUEUED to "Transcript queued", TRANSCRIBING to "Transcribing",
                ON_HOLD to "Transcript on hold", FAILED to "Transcript failed", TRANSCRIBED to "Transcribed", NO_SPEECH to "No speech found",
            ),
            words,
        )
        assertEquals("Transcribing 40%", transcriptStateWord(TRANSCRIBING, 40))
        for (s in TranscriptState.entries - TRANSCRIBING) assertEquals(words[s], transcriptStateWord(s, 40))
    }
}
