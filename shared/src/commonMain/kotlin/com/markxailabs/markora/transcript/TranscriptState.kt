package com.markxailabs.markora.transcript

/** What the UI says about a recording's transcript, beside and never instead of its audio's state (D-19). Never stored. */
enum class TranscriptState { NOT_TRANSCRIBED, QUEUED, TRANSCRIBING, ON_HOLD, FAILED, TRANSCRIBED, NO_SPEECH }

/**
 * Derives the state from the row's columns: the recording's current run and its newest TRANSCRIBE job, whose values are
 * the `JobState` and `JobErrorKind` names. Null = no badge. First match wins (UI-SPEC "Which state shows"):
 *  1. the audio is not safe here and there is nothing to read: no badge;
 *  2. a run is at work, or waits (also between automatic retries): Transcribing, Queued, over a finished run too;
 *  3. there is a current run: Transcribed, or No speech found. A held or failed re-run never hides it;
 *  4. the job stopped: Failed, also when an answer was lost again and may be charged; held for a key or credit: On hold;
 *  5. otherwise nobody asked yet: Not transcribed.
 */
fun deriveTranscriptState(
    audioSafe: Boolean,
    hasCurrentRun: Boolean,
    currentRunHasWords: Boolean,
    jobState: String?,
    jobErrorKind: String?,
): TranscriptState? = when {
    !audioSafe && !hasCurrentRun -> null
    jobState == "RUNNING" -> TranscriptState.TRANSCRIBING
    jobState == "QUEUED" || jobState == "WAITING_REMOTE" -> TranscriptState.QUEUED
    hasCurrentRun -> if (currentRunHasWords) TranscriptState.TRANSCRIBED else TranscriptState.NO_SPEECH
    jobState == "FAILED" || (jobState == "BLOCKED" && jobErrorKind == "MAYBE_CHARGED") -> TranscriptState.FAILED
    jobState == "BLOCKED" -> TranscriptState.ON_HOLD
    else -> TranscriptState.NOT_TRANSCRIBED
}

/** Finished parts of all parts, for a run at work; null with one part, which has nothing to count. 100 is said by the finished run only. */
fun transcriptPct(partsDone: Long?, partsTotal: Long?): Int? =
    if (partsTotal == null || partsTotal <= 1) null else ((partsDone ?: 0) * 100 / partsTotal).toInt().coerceIn(0, 99)

/** The fixed word of a state (D-19). It names the transcript, so nobody takes it for the state of the audio. */
fun transcriptStateWord(state: TranscriptState, pct: Int?): String = when (state) {
    TranscriptState.NOT_TRANSCRIBED -> "Not transcribed"
    TranscriptState.QUEUED -> "Transcript queued"
    TranscriptState.TRANSCRIBING -> if (pct == null) "Transcribing" else "Transcribing $pct%"
    TranscriptState.ON_HOLD -> "Transcript on hold"
    TranscriptState.FAILED -> "Transcript failed"
    TranscriptState.TRANSCRIBED -> "Transcribed"
    TranscriptState.NO_SPEECH -> "No speech found"
}
