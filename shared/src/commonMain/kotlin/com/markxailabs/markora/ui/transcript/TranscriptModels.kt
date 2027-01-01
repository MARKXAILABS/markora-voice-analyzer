package com.markxailabs.markora.ui.transcript

import androidx.compose.runtime.Stable
import com.markxailabs.markora.db.SpeakerEntity
import com.markxailabs.markora.transcript.Match
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow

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

/** What a speaker is called without a name. */
internal val SpeakerEntity.numbered: String get() = "Speaker $ordinal"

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

/** Another run took the place of the one on screen: how many of the user's [edits] and speaker [names] it shows (D-12). */
data class TranscriptUpdated(val edits: Int, val names: Int) {
    /** The copy of the UI-SPEC: a part with nothing in it is left out. */
    val message: String get() {
        val kept = listOf(edits to "edit", names to "speaker name").filter { it.first > 0 }.joinToString(" and ") { (n, what) -> if (n == 1) "1 $what" else "$n ${what}s" }
        return if (kept.isEmpty()) "Transcript updated." else "Transcript updated. $kept kept."
    }
}

/** A message for the snackbar. [undo] is the act its "Undo" takes back; null: there is no button. */
data class TranscriptNotice(val message: String, val undo: String? = null)

/** A write that was refused, wherever the user's text still stands. */
internal const val NOT_SAVED = "Couldn't save. Your text is still here; try again."

/** The refused acts that have no text of the user's to keep: that one is still here would not be true of them. */
internal const val NOT_UNDONE = "Couldn't undo. Nothing was changed; try again."
internal const val MACHINE_TEXT_NOT_BACK = "Couldn't bring back Deepgram's text. Your text is unchanged; try again."

/** The line [lineId] showed [shown] when the user chose, and shall read [text]. */
data class LineChange(val lineId: Long, val shown: String, val text: String) {
    override fun toString() = "LineChange(lineId=$lineId, shown=${shown.length}, text=${text.length})"
}

/** What came of an act on the text or on a name (D-16, D-17). */
sealed interface EditResult {
    /** It is stored. [act] is its stamp: Undo is offered for this one act. [lines] and [speakers] are those that look different now. */
    data class Done(val act: String, val lines: List<TranscriptLine> = emptyList(), val speakers: List<SpeakerLabel> = emptyList()) : EditResult {
        override fun toString() = "Done(act=$act, lines=${lines.size}, speakers=${speakers.size})"
    }

    /** There was nothing to change, so nothing is stored. */
    data object Unchanged : EditResult

    /** The text is not the one the user chose in any more, or the act to undo is not the last one. Nothing is stored: look again. */
    data object Stale : EditResult

    /** It could not be stored. The transcript is as it was, and the user's draft is still to be saved. */
    data object Refused : EditResult
}

/** The line that is being edited and what the user has typed so far (D-16). The controller has it, not the screen: a fold or a scroll cannot drop it. */
data class LineDraft(
    val lineId: Long,
    val text: String,
    val caret: Int = text.length,
    /** What the line's mark was when the editor was opened. An open draft has stored nothing, so it changes nothing about the mark. */
    val edited: Boolean = false,
    val saving: Boolean = false,
    /** The last save was refused, and nothing has been typed or tried since. */
    val failed: Boolean = false,
    /** What the line reads in the database. An undo can change that under the open editor. */
    val reads: String = text,
    /** The text is the user's. False until the first letter in an editor that was opened on the line as it reads: what stands there then is nothing to store. */
    val typed: Boolean = true,
) {
    override fun toString() = "LineDraft(lineId=$lineId, chars=${text.length}, saving=$saving, failed=$failed)"
}

/** A count that is ready: every place of [query] in [lines], which are the lines it was counted in. A replace changes these places and no other. */
class Found(val query: String, val wholeWords: Boolean, val lines: List<TranscriptLine>, val matches: List<Match>) {
    private val byLine = matches.groupBy { it.line }

    /** Those in line [i], as long as it still reads what was counted. */
    fun inLine(i: Int, line: TranscriptLine): List<Match> = byLine[i]?.takeIf { lines[i].text == line.text }.orEmpty()

    override fun toString() = "Found(chars=${query.length}, lines=${lines.size}, matches=${matches.size})"
}

/** The open find bar (UI-SPEC Surface 3). The controller has it, as it has the draft: a fold cannot close it. */
data class FindUi(
    val query: String = "",
    val by: String = "",
    val wholeWords: Boolean = false,
    /** The last count that is ready. It may be one for an earlier [query], until the next one is; null while nothing is typed. */
    val found: Found? = null,
    /** Which match the user is on. */
    val at: Int = 0,
    /** Where to go on once the match the user is on has been replaced: in this line, so many characters before its end. */
    val goOn: Pair<Int, Int>? = null,
    /** Counts the times the bar was asked for, so that once more is a change: the text to look for is selected then. */
    val asked: Int = 0,
) {
    val current: Match? get() = found?.matches?.getOrNull(at)

    override fun toString() = "FindUi(query=${query.length}, by=${by.length}, wholeWords=$wholeWords, found=$found, at=$at, asked=$asked)"
}

/** What the one button of a card does, and the word on it. */
enum class CardAct(val label: String) {
    TRANSCRIBE("Transcribe…"),
    OPEN_SETTINGS("Open Settings"),
    TRY_NOW("Try now"),
    RETRY("Retry transcription"),
    TRY_ANYWAY("Try again anyway"),
}

/** Why a part has no answer. [DEVICE] is every cause that neither the network nor Deepgram has named. */
enum class RunFault { NO_CONNECTION, BUSY, PROVIDER, DEVICE, REFUSED_AUDIO }

/** What a held run waits for. */
enum class Hold { NO_KEY, KEY_REFUSED, NO_CREDIT }

/** What there is to say about a transcript that is not there. A price is a text of `SttPrice`, "about" included; null: the length is not known. */
sealed interface CardState {
    val act: CardAct? get() = null

    data object NeedsKey : CardState {
        override val act get() = CardAct.OPEN_SETTINGS
    }

    data class NotTranscribed(val durationMs: Long?, val price: String?) : CardState {
        override val act get() = CardAct.TRANSCRIBE
    }

    /** New recordings are not transcribed here by themselves (D-04), so another device may have done this one. */
    data class NotHere(val price: String?, val onMac: Boolean) : CardState {
        override val act get() = CardAct.TRANSCRIBE
    }

    /** [retryAtMs] is null while it only waits its turn. [eachTry] is the price of a try whose upload broke. */
    data class Queued(val retryAtMs: Long? = null, val fault: RunFault? = null, val eachTry: String? = null) : CardState {
        override val act get() = CardAct.TRY_NOW.takeIf { retryAtMs != null }
    }

    /** Android's background time is too short for the next part. */
    data object WaitsForApp : CardState
    data object Transcribing : CardState

    data class OnHold(val why: Hold) : CardState {
        override val act get() = if (why == Hold.NO_CREDIT) CardAct.TRY_NOW else CardAct.OPEN_SETTINGS
    }

    /** [price]: of everything that has no answer yet. */
    data class Failed(val fault: RunFault, val price: String?) : CardState {
        override val act get() = CardAct.RETRY
    }

    data object NeedsUpdate : CardState

    /** The same part was lost twice (P-1 stage 2). [price]: of that part alone. */
    data class AnswerLost(val price: String, val unsentParts: Long, val unsentPrice: String?) : CardState {
        override val act get() = CardAct.TRY_ANYWAY
    }

    data object NoSpeech : CardState

    /** The file is longer than one of its format may be (D-03). No try can help, so there is no act. */
    data object TooLong : CardState

    /** The same for one that is larger, and not too long as far as anybody knows. */
    data object TooLarge : CardState
    data object Unreadable : CardState
}

/** The card where the transcript would be, or the notice above the one that is there: facts of the newest run, no sentence. */
data class TranscriptCardModel(
    val state: CardState,
    /** Null: there is no run. */
    val transcriptId: String? = null,
    val partsDone: Long = 0,
    val partsTotal: Long = 0,
    /** An answer did not come and the part goes out once more by itself (P-1 stage 1). There is nothing for the user to do then. */
    val sentAgain: Boolean = false,
) {
    val act: CardAct? get() = if (sentAgain) null else state.act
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
    /** Does the [CardAct] of the card that is on screen: "Try now", "Retry transcription" and "Try again anyway". The others are the screen's own. */
    val onCardAct: ((card: TranscriptCardModel) -> Unit)? = null,
    /** The open drafts, by recording. Only the shown recording's has an editor; another one is there because its save was refused. */
    val drafts: StateFlow<Map<String, LineDraft>> = MutableStateFlow(emptyMap()),
    /** Opens the editor of a line, with the caret at a character offset or at the end. The line edited before is saved first. */
    val onEdit: ((line: TranscriptLine, offset: Int?) -> Unit)? = null,
    /** Every change of the text or the caret in the editor of a line. One that is open no more is not heard: its field outlives it by a frame. */
    val onDraft: (lineId: Long, text: String, caret: Int) -> Unit = { _, _, _ -> },
    /** "Save" and Return. */
    val onSaveDraft: () -> Unit = {},
    /** "Keep as it was" and Escape in the editor's own field: the only ways to drop a draft. */
    val onDropDraft: () -> Unit = {},
    /** A back event while an editor is open: Back on the phone, and on the Mac an Escape that no field took. Both save. */
    val onBack: () -> Unit = {},
    /** Plays from the start of a line. */
    val onPlayFrom: ((line: TranscriptLine) -> Unit)? = null,
    /** "Use Deepgram's text". */
    val onUseMachineText: ((line: TranscriptLine) -> Unit)? = null,
    /** Asks for the name of a speaker: [naming] is that one then. */
    val onRenameSpeaker: ((speakerId: String) -> Unit)? = null,
    /** The speaker whose name is asked for; null: nobody's. */
    val naming: StateFlow<SpeakerEntity?> = MutableStateFlow(null),
    /** "Save name". A blank one gives the speaker its number back. */
    val onSaveName: suspend (speakerId: String, name: String) -> EditResult = { _, _ -> EditResult.Unchanged },
    /** "Keep name", and the end of every rename. */
    val onEndNaming: () -> Unit = {},
    /** There is a change of the text to take back. */
    val canUndo: StateFlow<Boolean> = MutableStateFlow(false),
    /** Takes back the act [only] and no other one; null: the last one, whichever it is. */
    val onUndo: (only: String?) -> Unit = {},
    /** What the snackbar of the open recording says, each delivered once: so one screen reads it, and no other. */
    val notices: Flow<TranscriptNotice> = emptyFlow(),
    /** The find bar; null: it is closed. */
    val find: StateFlow<FindUi?> = MutableStateFlow(null),
    /** "Find and replace": opens the bar. In the open one the text to look for is selected. */
    val onFind: (() -> Unit)? = null,
    val onFindText: (String) -> Unit = {},
    val onReplaceText: (String) -> Unit = {},
    val onWholeWords: () -> Unit = {},
    /** Goes so many matches on; from the last one to the first, and back. */
    val onFindStep: (Int) -> Unit = {},
    /** Changes the match the user is on, or every one that was counted. */
    val onReplace: (all: Boolean) -> Unit = {},
    val onCloseFind: () -> Unit = {},
) {
    /** The snackbar's offer to undo that stands now. */
    internal var offer: Job? = null

    /** "Undo last change" and Cmd+Z. An offer that stands ends with it: it may be about the change that is gone now. */
    fun undoLast() {
        offer?.cancel()
        onUndo(null)
    }
}
