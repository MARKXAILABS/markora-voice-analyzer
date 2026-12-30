package com.markxailabs.markora.ui.transcript

import androidx.compose.runtime.Stable

/** One line as the screen shows it, without its words. */
data class TranscriptLine(
    val id: Long,
    val startMs: Long,
    val endMs: Long,
    val speakerId: String?,
    val text: String,
    val edited: Boolean,
) {
    override fun toString() = "TranscriptLine(id=$id, startMs=$startMs, endMs=$endMs, speakerId=$speakerId, chars=${text.length}, edited=$edited)"
}

/** What the screen calls a speaker: the name the user gave, else "Speaker 2". */
data class SpeakerLabel(val id: String, val name: String) {
    override fun toString() = "SpeakerLabel(id=$id)"
}

/** The transcript of the open recording. The place being played is not in it: that index comes on its own (D-15). */
sealed interface TranscriptUi {
    data object Loading : TranscriptUi

    /** There is none, and none is on its way. */
    data object Empty : TranscriptUi

    /** None yet; one is on its way. */
    data object Waiting : TranscriptUi

    /** The database could not be read. Not [Empty]: that would offer to pay for a transcript that is there. */
    data object Unreadable : TranscriptUi

    data class Loaded(val recordingId: String, val lines: List<TranscriptLine>, val speakers: List<SpeakerLabel>) : TranscriptUi {
        override fun toString() = "Loaded(recordingId=$recordingId, lines=${lines.size}, speakers=${speakers.size})"
    }
}

/** Every act of the transcript, built by its controller, so a new one needs no change in the shell. Null: the act is absent. */
@Stable
class TranscriptActions(
    /** Asks for a transcript of a recording in a language (a Deepgram code or `multi`). It may cost money: only a priced confirm calls it. */
    val onTranscribe: ((recordingId: String, language: String) -> Unit)? = null,
    /** Goes to the word at a character offset of a line, or to the line's start without one. Never starts sound. */
    val onGoTo: ((line: TranscriptLine, offset: Int?) -> Unit)? = null,
    /** Whether [onTranscribe] would use a kept answer and send nothing (D-02). False when that is not known: then a price is shown. */
    val isPaid: suspend (recordingId: String, language: String) -> Boolean = { _, _ -> false },
)
