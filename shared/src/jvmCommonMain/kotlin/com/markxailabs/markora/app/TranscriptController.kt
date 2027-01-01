package com.markxailabs.markora.app

import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.core.SystemClock
import com.markxailabs.markora.db.ProviderRequestState
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.db.SpeakerEntity
import com.markxailabs.markora.db.TranscriptEntity
import com.markxailabs.markora.db.TranscriptRunRow
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.jobs.JobErrorKind
import com.markxailabs.markora.jobs.JobState
import com.markxailabs.markora.player.Player
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.transcribe.EditedRun
import com.markxailabs.markora.transcribe.RequestResult
import com.markxailabs.markora.transcribe.TranscribeRequests
import com.markxailabs.markora.transcript.Match
import com.markxailabs.markora.transcript.OVERLAP_MS
import com.markxailabs.markora.transcript.PackedWords
import com.markxailabs.markora.transcript.Span
import com.markxailabs.markora.transcript.SttPrice
import com.markxailabs.markora.transcript.WholeFileLimit
import com.markxailabs.markora.transcript.WordBorder
import com.markxailabs.markora.transcript.findAll
import com.markxailabs.markora.transcript.replaceIn
import com.markxailabs.markora.transcript.tidy
import com.markxailabs.markora.transcript.wholeFileLimit
import com.markxailabs.markora.ui.transcript.CardAct
import com.markxailabs.markora.ui.transcript.CardState
import com.markxailabs.markora.ui.transcript.EditResult
import com.markxailabs.markora.ui.transcript.FindUi
import com.markxailabs.markora.ui.transcript.Found
import com.markxailabs.markora.ui.transcript.Hold
import com.markxailabs.markora.ui.transcript.LineChange
import com.markxailabs.markora.ui.transcript.LineDraft
import com.markxailabs.markora.ui.transcript.MACHINE_TEXT_NOT_BACK
import com.markxailabs.markora.ui.transcript.NOT_SAVED
import com.markxailabs.markora.ui.transcript.NOT_UNDONE
import com.markxailabs.markora.ui.transcript.RunFault
import com.markxailabs.markora.ui.transcript.TranscriptActions
import com.markxailabs.markora.ui.transcript.TranscriptCardModel
import com.markxailabs.markora.ui.transcript.TranscriptLine
import com.markxailabs.markora.ui.transcript.TranscriptNotice
import com.markxailabs.markora.ui.transcript.TranscriptUi
import com.markxailabs.markora.ui.transcript.TranscriptUpdated
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap

/** What the card of a recording without a run depends on beside the recording: is a Deepgram key saved, does this device transcribe new recordings by itself (D-04). */
data class CardSetup(val hasKey: Boolean = true, val transcribesNew: Boolean = true, val isMac: Boolean = true)

/**
 * The transcript of the open recording (#c-10-screen, D-15). Its lines are read once per run; what stays observed is which
 * run is the current one. It follows the player itself and gives the screen only [currentLine], never the player's state.
 * [goTo] is the way back to [LibraryController.goTo]. Logs hold counts and class names, never an id or a word.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TranscriptController(
    private val db: VaultDatabase,
    private val scope: CoroutineScope,
    private val requests: TranscribeRequests,
    private val clock: Clock = SystemClock,
    /** Again after each change in Settings. */
    private val setup: Flow<CardSetup> = flowOf(CardSetup()),
    /** What the find bar counts with. */
    private val search: (lines: List<String>, query: String, wholeWords: Boolean) -> List<Match> = ::findAll,
    /** Goes there and starts the sound. */
    private val playFrom: (recordingId: String, player: Player, atMs: Long) -> Unit = { _, _, _ -> },
    /** Keeps a correction that the database refused beyond the end of the app. */
    private val kept: LocalPrefs? = null,
    /** Goes there and never starts it. */
    private val goTo: (recordingId: String, player: Player, atMs: Long) -> Unit,
) {
    private class Source(val player: Player, val loadedId: StateFlow<String?>)

    private val runs = db.transcriptDao()
    private val source = MutableStateFlow<Source?>(null)
    private val _ui = MutableStateFlow<TranscriptUi>(TranscriptUi.Empty)
    private var openId: String? = null
    private var reading: Job? = null
    private var going: Job? = null

    @Volatile private var stamps: suspend () -> String = { error("no source of stamps") }
    private val edits = TranscriptEdits(db) { stamps() }

    /** Held while an act writes and the list follows, and while a list is read. It is not the hold on the card, which is for acts on a run. */
    private val changing = Mutex()

    private val _card = MutableStateFlow<TranscriptCardModel?>(null)

    /** The recordings whose card an act is at work for, one entry per act, and how many acts have ended: so no two moments are equal. */
    private data class Acts(val running: List<String> = emptyList(), val ended: Int = 0)

    private val acts = MutableStateFlow(Acts())

    val ui: StateFlow<TranscriptUi> = _ui.asStateFlow()

    /** What the run that speaks (`observeRuns`) says while it is not complete, or that there is none (D-06, D-19); null: nothing. */
    val card: StateFlow<TranscriptCardModel?> = _card.asStateFlow()

    private val _updates = Channel<TranscriptUpdated>(capacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** One for each time another run takes the place of the one on screen, delivered once. It waits while nobody reads, as `importResults` does. */
    val updates: Flow<TranscriptUpdated> = _updates.receiveAsFlow()

    /** The index of the line being played; null before the first one, and while another recording is loaded. */
    val currentLine: StateFlow<Int?> = source
        .flatMapLatest { s -> if (s == null) flowOf(null) else combine(_ui, s.loadedId, s.player.state, ::lineAt) }
        .stateIn(scope, SharingStarted.Eagerly, null)

    /** What is typed in the open editor, by recording. One whose save was refused when the user left stays here until its recording is opened again. */
    private val _drafts = MutableStateFlow<Map<String, LineDraft>>(emptyMap())
    private val saving = Mutex()

    /** What was [kept] in an earlier life and is not compared with its line yet, by recording. Until then nothing else touches it. */
    private val waiting: MutableMap<String, KeptDraft> = ConcurrentHashMap(kept?.keptDrafts().orEmpty())
    private val comparing = Mutex()

    /** Recordings with a draft of an earlier life that has not been on the screen in this one. The user may have dropped it, so nothing stores it before. */
    private val unseen: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** What there is to say about an act in the open recording, beside [updates]. */
    private val _notices = Channel<TranscriptNotice>(capacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val _canUndo = MutableStateFlow(false)
    private val _naming = MutableStateFlow<SpeakerEntity?>(null)
    private val _find = MutableStateFlow<FindUi?>(null)
    private var replacing: Job? = null

    val actions = TranscriptActions(
        onTranscribe = ::transcribe, onGoTo = ::goToWord, isPaid = ::isPaid, onCardAct = ::act,
        drafts = _drafts.asStateFlow(), onEdit = ::editLine, onDraft = ::typed, onSaveDraft = { leaveDraft(openId) }, onDropDraft = { dropDraft(openId) },
        onBack = { leaveDraft(openId) }, onPlayFrom = ::playFrom, onUseMachineText = ::backToMachine,
        onRenameSpeaker = ::askName, naming = _naming.asStateFlow(), onSaveName = ::renameSpeaker, onEndNaming = { _naming.value = null },
        canUndo = _canUndo.asStateFlow(), onUndo = ::undo,
        // The one reader of [updates]: a second one would take half of them.
        notices = merge(_notices.receiveAsFlow(), updates.map { TranscriptNotice(it.message) }),
        find = _find.asStateFlow(), onFind = ::openFind, onFindText = ::lookFor, onReplaceText = { by -> _find.update { it?.copy(by = by) } },
        onWholeWords = { _find.update { it?.copy(wholeWords = !it.wholeWords) } }, onFindStep = ::step, onReplace = ::replaceFound, onCloseFind = { _find.value = null },
    )

    /** Shows the transcript of [recordingId]. Opening the same one again does nothing, unless it could not be read. */
    fun open(recordingId: String?) {
        if (recordingId == openId && _ui.value != TranscriptUi.Unreadable) return
        leaveDraft(openId)
        openId = recordingId
        reading?.cancel()
        _ui.value = if (recordingId == null) TranscriptUi.Empty else TranscriptUi.Loading
        _card.value = null
        _naming.value = null
        _canUndo.value = false
        _find.value = null
        do { // what was not shown yet was about the recording that is left
            val dropped = _notices.tryReceive().isSuccess || _updates.tryReceive().isSuccess
        } while (dropped)
        reading = recordingId?.let { id ->
            scope.launch {
                launch { watch(id) }
                launch { watchUndo(id) }
                launch { watchFind() }
                read(id)
            }
        }
    }

    private fun editLine(line: TranscriptLine, offset: Int?) {
        val of = openId ?: return
        scope.launch {
            if (_drafts.value[of]?.lineId == line.id || !saveDraft(of)) return@launch
            // No list is being read meanwhile, so an editor only ever opens on a line that is there and stays (see [read]).
            changing.withLock {
                val now = (_ui.value as? TranscriptUi.Loaded)?.takeIf { it.recordingId == of }?.lines?.firstOrNull { it.id == line.id } ?: return@withLock
                val caret = offset?.coerceIn(0, now.text.length) ?: now.text.length
                _drafts.update { if (of in it) it else it + (of to LineDraft(now.id, now.text, caret, now.edited, typed = false)) }
            }
        }
    }

    private fun typed(lineId: Long, text: String, caret: Int) = draftIn(openId) {
        if (it.lineId == lineId) it.copy(text = text, caret = caret, failed = false, typed = it.typed || text != it.text) else it
    }

    private fun dropDraft(of: String?) {
        draftIn(of ?: return) { it.takeIf { draft -> draft.saving } } // what is being stored cannot be taken back here any more
        if (of !in _drafts.value) keep(of)
    }

    /** Changes the draft of a recording, if there is one; null takes it away. */
    private fun draftIn(of: String?, change: (LineDraft) -> LineDraft?) = _drafts.update { all ->
        val draft = all[of ?: return@update all] ?: return@update all
        change(draft)?.let { all + (of to it) } ?: (all - of)
    }

    /**
     * What is [kept] of a recording becomes what is typed for it in [_drafts] at that moment, or goes when there is nothing. [onlyKept]:
     * not if nothing is kept yet. The lock of the files is the last one taken, and nothing waits inside it.
     */
    private fun keep(of: String, onlyKept: Boolean = false) {
        if (of in waiting) return
        kept?.keepDraft(of) { was ->
            if (onlyKept && was == null) null else _drafts.value[of]?.takeIf { it.typed }?.let { KeptDraft(it.lineId, it.text, it.reads) }
        }
    }

    /**
     * Compares what was kept in an earlier life with its line (#c-10-screen). If the line still reads what it read then, the text is
     * an open draft that was refused, and every rule for those holds. If it reads like the text, or anything else, or is gone, there
     * is nothing to offer. When the rows cannot be read this throws, and the text goes on waiting.
     */
    private suspend fun offerKept() {
        if (waiting.isEmpty()) return
        comparing.withLock {
            for ((of, draft) in waiting.toMap()) {
                val run = runs.runOfLine(draft.lineId)?.takeIf { it.recordingId == of }
                val line = run?.let { linesOf(it) }?.firstOrNull { it.id == draft.lineId }
                if (line != null && line.text == draft.reads && tidy(line.text) != tidy(draft.text)) {
                    unseen += of
                    _drafts.update { if (of in it) it else it + (of to LineDraft(line.id, draft.text, edited = line.edited, failed = true, reads = draft.reads)) }
                }
                waiting.remove(of)
                keep(of)
            }
        }
    }

    /** Leaves the editor and does not wait. While it is being left already there is nothing to do, so a second tap is none. */
    private fun leaveDraft(of: String?) {
        if (_drafts.value[of ?: return]?.saving != false || of in unseen) return
        draftIn(of) { it.copy(saving = true, failed = false) }
        scope.launch { saveDraft(of) }
    }

    /**
     * Stores the draft of a recording and closes its editor; every way out of a line but the two that drop it comes here (D-16).
     * False: it was refused, and the editor stays with its text. Whoever comes second waits, and finds nothing left to do.
     */
    private suspend fun saveDraft(of: String): Boolean = saving.withLock {
        while (true) { // once more for what was typed during the save
            val draft = _drafts.value[of] ?: break
            draftIn(of) { it.copy(saving = true, failed = false) }
            var stored: Boolean? = null
            try {
                val result = if (draft.typed) saveLine(draft.lineId, draft.text) else EditResult.Unchanged // an undo may have changed the line since
                stored = result is EditResult.Done || result == EditResult.Unchanged
                if (result is EditResult.Done) say(of, TranscriptNotice("Line saved.", result.act)) // a refusal stands in the editor
            } finally {
                draftIn(of) { if (stored == true && it.text == draft.text) null else it.copy(saving = false, failed = stored == false) }
                if (stored == false || of !in _drafts.value) keep(of)
            }
            if (stored == false) return@withLock false
        }
        true
    }

    /**
     * Stores what is typed anywhere, and comes back when that is done or refused: for the pause of the app and its end. A refused
     * draft stays, and so does one that is [unseen]. Every text is [kept] before the database is asked for anything: a quit waits
     * 3 seconds and no longer (03-40).
     */
    suspend fun flushDraft() {
        for (of in _drafts.value.keys) keep(of)
        try {
            offerKept()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.event("transcript.kept", "outcome" to "UNREADABLE", "error" to e::class.simpleName)
        }
        for (of in _drafts.value.keys) if (of !in unseen) saveDraft(of)
    }

    /** The player whose place [currentLine] follows, and which recording it has loaded. */
    fun attach(player: Player, loadedId: StateFlow<String?>) {
        source.value = Source(player, loadedId)
    }

    /** The one source of stamps of this process, `AppGraph.nextHlc`. It comes from the library, as the player does; until then every edit is refused. */
    fun stampWith(nextHlc: suspend () -> String) {
        stamps = nextHlc
    }

    private suspend fun read(recordingId: String) = try {
        offerKept()
        var shown: String? = null
        // With a run on screen a newer one on its way changes nothing, so its lines are read once.
        runs.observeCurrentRun(recordingId).map { it.runId to (it.runId == null && it.onItsWay) }.distinctUntilChanged().collectLatest { (current, onItsWay) ->
            do {
                // The rows of another run are other lines. While one of this run is edited they stay as they are, and the new run is shown after it.
                val edited = changing.withLock {
                    val edited = runOf(_drafts.value[recordingId])?.takeIf { it != current }
                    val run = edited ?: current
                    if (edited != null && edited == shown) return@withLock edited
                    // Its lines hold the edits already: the transaction that made it the current one wrote them.
                    val update = if (run == null || shown == null || run == shown) null else TranscriptUpdated(runs.editsInForce(recordingId), runs.namesIn(run))
                    _ui.value = when {
                        // The lines and the news that they are coming never stand together.
                        run != null -> loaded(recordingId, run).also { _card.update { it?.takeIf { card -> card.transcriptId != run } } }
                        onItsWay -> TranscriptUi.Waiting
                        else -> TranscriptUi.Empty
                    }
                    unseen -= recordingId
                    shown = run
                    update?.let(_updates::trySend)
                    edited
                }
                if (edited != null) _drafts.first { recordingId !in it }
            } while (edited != null)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AppLog.event("transcript.open", "outcome" to "UNREADABLE", "error" to e::class.simpleName)
        _ui.value = TranscriptUi.Unreadable
    }

    private suspend fun runOf(draft: LineDraft?): String? = draft?.let { runs.runOfLine(it.lineId) }?.id

    private suspend fun loaded(recordingId: String, run: String) = TranscriptUi.Loaded(
        recordingId = recordingId,
        lines = runs.get(run)?.let { linesOf(it) }.orEmpty(),
        speakers = runs.speakers(recordingId).map(::labelOf),
    )

    /** The lines of a run as they read with today's edits. An act writes them into the current run alone, so an older one has them only here. */
    private suspend fun linesOf(run: TranscriptEntity): List<TranscriptLine> {
        if (runs.currentRun(run.recordingId)?.id == run.id) return runs.lines(run.id).map { TranscriptLine(it.id, it.startMs, it.endMs, it.speakerId, it.text, it.edited) }
        val rows = runs.segments(run.id)
        val now = EditedRun(run, rows, runs.edits(run.recordingId).filter { it.revokedHlc == null })
        return rows.mapIndexed { i, row ->
            val text = now.lines[i].line.text
            TranscriptLine(row.id, row.startMs, row.endMs, row.speakerId, text, edited = text != now.machine[i].text)
        }
    }

    /** Saves the text of a line (D-16). The draft is the caller's until this says [EditResult.Done] or [EditResult.Unchanged]. */
    suspend fun saveLine(lineId: Long, text: String): EditResult = change { it.save(lineId, text) }

    /** Puts [by] in the place of [matches], which `findAll` gave for the texts of [lines]: all of them, or none when a text is another one by now. */
    suspend fun replace(lines: List<TranscriptLine>, matches: List<Match>, by: String): EditResult = change { edits ->
        edits.replace(matches.groupBy { it.line }.map { (i, inLine) -> LineChange(lines[i].id, lines[i].text, replaceIn(lines[i].text, inLine, by)) })
    }

    /** "Use Deepgram's text". */
    suspend fun useMachineText(lineId: Long): EditResult = change { it.restore(lineId) }

    /** Undo in the open recording. [only]: the [EditResult.Done.act] it was offered for; null: the last one, whichever it is. */
    suspend fun undoLast(only: String? = null): EditResult {
        val recordingId = openId ?: return EditResult.Unchanged
        return change { it.undo(recordingId, only) }
    }

    /** A blank [name] gives the speaker its number back (D-17). */
    suspend fun renameSpeaker(speakerId: String, name: String): EditResult = change { it.rename(speakerId, name) }

    /**
     * Runs in the app's own scope: a screen that goes away saves its draft first, and must not take the act with it. The lines are
     * not observed (D-15), so what changed is put into the loaded list, and [changing] keeps a list that is being read at the
     * same time from bringing the old text back.
     */
    private suspend fun change(act: suspend (TranscriptEdits) -> EditResult): EditResult = scope.async {
        changing.withLock {
            val result = act(edits)
            if (result is EditResult.Done) {
                val lines = result.lines.associateBy { it.id }
                val speakers = result.speakers.associateBy { it.id }
                val open = _ui.value as? TranscriptUi.Loaded
                // The list is read again when a line that changed is not in it: it is new, or a newer run has landed. Or when none changed: then
                // the current run had heard the user's words itself, and the list may be that of an older one.
                val inList = lines.isNotEmpty() && open?.lines?.mapTo(HashSet()) { it.id }.orEmpty().containsAll(lines.keys)
                val again = if (open == null || inList || speakers.isNotEmpty()) null else reread(open.recordingId)
                _ui.update { ui ->
                    if (again != null) return@update again
                    if (ui !is TranscriptUi.Loaded) return@update ui
                    ui.copy(
                        lines = if (lines.isEmpty()) ui.lines else ui.lines.map { lines[it.id] ?: it },
                        speakers = if (speakers.isEmpty()) ui.speakers else ui.speakers.map { speakers[it.id] ?: it },
                    )
                }
                // An undo changes the line under its open editor. Without this the next start would take that for something newer.
                for ((of, draft) in _drafts.value) {
                    val line = lines[draft.lineId] ?: again?.lines?.firstOrNull { it.id == draft.lineId } ?: continue
                    draftIn(of) { if (it.lineId == line.id) it.copy(reads = line.text) else it }
                    keep(of, onlyKept = true)
                }
            }
            result
        }
    }.await()

    /** Null when it cannot be read: the act is stored all the same. An open draft keeps the run of its line here too, unless this is the act that stores it. */
    private suspend fun reread(recordingId: String): TranscriptUi.Loaded? = try {
        (runOf(_drafts.value[recordingId]?.takeIf { !it.saving }) ?: runs.currentRun(recordingId)?.id)?.let { loaded(recordingId, it) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AppLog.event("transcript.open", "outcome" to "UNREADABLE", "error" to e::class.simpleName)
        null
    }

    /**
     * Keeps [card] true. While an act of this card runs, the card stays as the tap left it: an act has several writes, and between
     * them the rows still say what they said before. When it has ended they are observed afresh, and nothing that was read before
     * is drawn any more.
     */
    private suspend fun watch(recordingId: String) = try {
        acts.collectLatest { now ->
            if (recordingId in now.running) return@collectLatest
            combine(runs.observeRuns(recordingId), setup) { rows, setup -> rows.firstOrNull() to setup }.collect { (run, setup) ->
                val recording = db.recordingDao().getById(recordingId)
                val blob = recording?.audioSha256?.let { db.audioBlobDao().get(it) }
                val card = recording?.let { cardFrom(run, setup, it.sourceKind, blob?.durationMs ?: it.durationMs, clock.nowMs(), blob?.sizeBytes, blob?.durationMs) }
                _card.update { if (acts.value == now) card else it }
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AppLog.event("transcript.card", "outcome" to "UNREADABLE", "error" to e::class.simpleName)
    }

    private fun transcribe(recordingId: String, language: String) {
        hold(recordingId)
        val shown = _card.value?.takeIf { it.act == CardAct.TRANSCRIBE }
        val queued = shown?.let(::leave)
        ask("transcript.ask", recordingId, queued, shown) { requests.request(recordingId, language) }
    }

    /** "Try now", "Retry transcription" and "Try again anyway". */
    private fun act(card: TranscriptCardModel) {
        val run = card.transcriptId ?: return
        val recordingId = openId ?: return
        hold(recordingId)
        val queued = leave(card) ?: return release(recordingId) // the second tap finds nothing
        ask("transcript.act", recordingId, queued, card) {
            when (card.act) {
                CardAct.TRY_NOW -> requests.tryNow()
                CardAct.RETRY -> requests.retry(run)
                CardAct.TRY_ANYWAY -> requests.tryAgainAnyway(run)
                else -> Unit
            }
        }
    }

    /** M-08: leaves the state that offers the act, before anything is asked for. Null when [card] is not on screen any more. */
    private fun leave(card: TranscriptCardModel): TranscriptCardModel? =
        card.copy(state = CardState.Queued(), sentAgain = false).takeIf { _card.compareAndSet(card, it) }

    /** Before [leave], so that [watch] cannot draw between the two. */
    private fun hold(recordingId: String) = acts.update { it.copy(running = it.running + recordingId) }

    private fun release(recordingId: String) = acts.update { Acts(it.running - recordingId, it.ended + 1) }

    /** When nothing came of [what], the act is there again: [shown] takes the place of [queued]. Ends the [hold] on the card. */
    private fun ask(event: String, recordingId: String, queued: TranscriptCardModel?, shown: TranscriptCardModel?, what: suspend () -> Any) {
        scope.launch {
            val result = try {
                what()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) { // a full disk
                e
            }
            if (queued != null && (result is Exception || result == RequestResult.NotSafe || result == RequestResult.Unknown)) _card.compareAndSet(queued, shown)
            AppLog.event(event, "outcome" to if (result is Exception) "REFUSED ${result::class.simpleName}" else result::class.simpleName)
        }.invokeOnCompletion { release(recordingId) } // however it ended
    }

    /** A vault that cannot answer has promised nothing: the dialog then shows the price. */
    private suspend fun isPaid(recordingId: String, language: String): Boolean = try {
        requests.isPaid(recordingId, language)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AppLog.event("transcript.paid", "outcome" to "UNREADABLE", "error" to e::class.simpleName)
        false
    }

    private fun goToWord(line: TranscriptLine, offset: Int?) {
        val shown = _ui.value as? TranscriptUi.Loaded ?: return
        if (_drafts.value[shown.recordingId]?.lineId != line.id) leaveDraft(shown.recordingId)
        val player = source.value?.player ?: return
        going?.cancel()
        going = scope.launch { goTo(shown.recordingId, player, offset?.let { wordStart(line.id, it) } ?: line.startMs) }
    }

    private fun playFrom(line: TranscriptLine) {
        val shown = _ui.value as? TranscriptUi.Loaded ?: return
        if (_drafts.value[shown.recordingId]?.lineId != line.id) leaveDraft(shown.recordingId)
        val player = source.value?.player ?: return
        going?.cancel()
        playFrom(shown.recordingId, player, line.startMs)
    }

    /** An open draft is stored first, whichever line it is of: so the user's words are in the transcript, where Undo finds them. */
    private fun backToMachine(line: TranscriptLine) {
        val of = openId ?: return
        scope.launch {
            if (!saveDraft(of)) return@launch
            when (val result = useMachineText(line.id)) {
                is EditResult.Done -> say(of, TranscriptNotice("Deepgram's text is back.", result.act))
                EditResult.Refused -> say(of, TranscriptNotice(MACHINE_TEXT_NOT_BACK))
                else -> Unit
            }
        }
    }

    /**
     * An open draft stays as it is: what is taken back is an act that was stored, and the draft is none yet. The last change may be
     * off the screen or an old one, so what was done is said; [only] is the "Undo" beside a message that has named it.
     */
    private fun undo(only: String?) {
        val of = openId ?: return
        scope.launch {
            val result = change { it.undo(of, only) }
            if (result == EditResult.Refused) say(of, TranscriptNotice(NOT_UNDONE))
            if (result is EditResult.Done && only == null) {
                val n = result.lines.size
                say(of, TranscriptNotice(if (n == 1) "1 line changed back." else "$n lines changed back.", result.act))
            }
        }
    }

    /** Nothing when [of] has been left: its "Undo" would stand over another text. */
    private fun say(of: String, notice: TranscriptNotice) {
        if (of == openId) _notices.trySend(notice)
    }

    private suspend fun watchUndo(recordingId: String) = try {
        runs.observeChanged(recordingId).collect { _canUndo.value = it }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AppLog.event("transcript.undo", "outcome" to "UNREADABLE", "error" to e::class.simpleName)
    }

    private fun openFind() {
        if (_ui.value is TranscriptUi.Loaded) _find.update { it?.copy(asked = it.asked + 1) ?: FindUi() }
    }

    private fun lookFor(text: String) = _find.update { it?.copy(query = text, found = it.found.takeIf { text.isNotEmpty() }) }

    private fun step(by: Int) = _find.update { find ->
        val found = find?.found?.takeIf { it.matches.isNotEmpty() && it.isFor(find) } ?: return@update find // the next count is on its way, and says where to begin
        find.copy(at = (find.at + by).mod(found.matches.size))
    }

    private fun Found.isFor(find: FindUi) = query == find.query && wholeWords == find.wholeWords

    /** What is to be counted. The lines are compared as a list, not one by one: each change of a text makes a new one. */
    private class Wanted(val query: String, val wholeWords: Boolean, val lines: List<TranscriptLine>) {
        override fun equals(other: Any?) = other is Wanted && query == other.query && wholeWords == other.wholeWords && lines === other.lines
        override fun hashCode() = query.hashCode()
    }

    /**
     * Keeps the count of the find bar true (D-16): it counts anew [SEARCH_AFTER_MS] after the last letter, and at once when the lines
     * have changed. A new search ends the one before (T-03-21-2), and what was counted stands until the next count is ready.
     */
    private suspend fun watchFind() {
        var typed = ""
        combine(_find, _ui) { find, ui ->
            if (find == null || find.query.isEmpty() || ui !is TranscriptUi.Loaded) null else Wanted(find.query, find.wholeWords, ui.lines)
        }.distinctUntilChanged().collectLatest { wanted ->
            val types = wanted != null && wanted.query != typed
            if (types) delay(SEARCH_AFTER_MS)
            typed = wanted?.query.orEmpty()
            if (wanted == null) return@collectLatest
            val matches = withContext(Dispatchers.Default) { search(wanted.lines.map { it.text }, wanted.query, wanted.wholeWords) }
            val found = Found(wanted.query, wanted.wholeWords, wanted.lines, matches)
            _find.update { find ->
                if (find == null || !found.isFor(find)) return@update find
                // On from where the user was, or from behind what was just replaced.
                val (line, from) = find.goOn?.takeIf { wanted.lines !== find.found?.lines }?.let { (i, rest) -> i to (wanted.lines.getOrNull(i)?.text?.length ?: 0) - rest }
                    ?: find.current?.let { it.line to it.start } ?: (0 to 0)
                find.copy(found = found, at = matches.indexOfFirst { it.line > line || it.line == line && it.start >= from }.coerceAtLeast(0), goOn = null)
            }
        }
    }

    /**
     * "Replace" and "Replace all": what changes is what was counted, or nothing (T-03-21-1). While a count is on its way the tap does
     * nothing. An open draft is stored first. A line that reads another way by then makes the whole act [EditResult.Stale], and the
     * new number is there as soon as the line is.
     */
    private fun replaceFound(all: Boolean) {
        val of = openId ?: return
        val find = _find.value ?: return
        val found = find.found?.takeIf { it.isFor(find) && it.lines === (_ui.value as? TranscriptUi.Loaded)?.lines } ?: return
        val matches = if (all) found.matches else listOfNotNull(find.current)
        if (matches.isEmpty() || replacing?.isActive == true) return
        replacing = scope.launch {
            if (!saveDraft(of)) return@launch
            if (!all) matches.single().let { m -> _find.update { it?.copy(goOn = m.line to tidy(found.lines[m.line].text.substring(m.end)).length) } }
            val result = replace(found.lines, matches, find.by)
            if (result !is EditResult.Done) _find.update { it?.copy(goOn = null) }
            when (result) {
                is EditResult.Done -> say(of, TranscriptNotice(if (matches.size == 1) "Replaced 1 match." else "Replaced ${matches.size} matches.", result.act))
                EditResult.Refused -> say(of, TranscriptNotice(NOT_SAVED))
                EditResult.Unchanged -> if (!all) step(1) // it reads like that already
                EditResult.Stale -> Unit
            }
        }
    }

    private fun askName(speakerId: String) {
        val of = openId ?: return
        scope.launch {
            try {
                val speaker = runs.speaker(speakerId)
                if (of == openId) _naming.value = speaker
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.event("transcript.speaker", "outcome" to "UNREADABLE", "error" to e::class.simpleName)
            }
        }
    }

    /** Null when the line has no readable words: its own start is the next best place. */
    private suspend fun wordStart(lineId: Long, offset: Int): Long? = try {
        runs.words(lineId)?.let { wordAt(PackedWords.decode(it), offset) }?.startMs
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AppLog.event("transcript.words", "outcome" to "UNREADABLE", "error" to e::class.simpleName)
        null
    }
}

/** UI-SPEC Surface 3: how long the typing has rested when the search begins. */
private const val SEARCH_AFTER_MS = 200L

/**
 * The card's facts from the [run] that speaks for a recording and from [setup]. Null: that run is complete, so its lines say the rest.
 * [durationMs] may be the listed length. [sizeBytes] and [vaultMs] are the vault's own, the two that a refusal is judged by.
 */
internal fun cardFrom(
    run: TranscriptRunRow?, setup: CardSetup, sourceKind: String, durationMs: Long?, nowMs: Long, sizeBytes: Long? = null, vaultMs: Long? = durationMs,
): TranscriptCardModel? {
    if (run == null) {
        val price = SttPrice.aboutUsdOf(durationMs, "multi")
        return TranscriptCardModel(
            when {
                !setup.hasKey -> CardState.NeedsKey
                // An import is on this device alone, so no other one can have done it.
                !setup.transcribesNew && (sourceKind == SourceKind.PLAUD.name || sourceKind == SourceKind.DRIVE.name) -> CardState.NotHere(price, setup.isMac)
                else -> CardState.NotTranscribed(durationMs, price)
            },
        )
    }
    if (run.completedAtMs != null) return null
    val fault = faultOf(run)
    fun failed() = when (run.jobErrorKind) {
        JobErrorKind.API_CHANGED.name -> CardState.NeedsUpdate
        JobErrorKind.TOO_LONG.name -> if (sizeBytes != null && wholeFileLimit(sizeBytes, vaultMs) == WholeFileLimit.SIZE) CardState.TooLarge else CardState.TooLong
        else -> CardState.Failed(fault, restMs(run, durationMs)?.let { SttPrice.aboutUsd(it, run.language) })
    }
    val state = when (JobState.valueOf(run.jobState)) {
        JobState.QUEUED -> if (run.jobErrorKind == null || run.nextRunAtMs <= nowMs) {
            CardState.Queued()
        } else {
            val broke = fault == RunFault.NO_CONNECTION && run.requestState == ProviderRequestState.FAILED.name
            CardState.Queued(run.nextRunAtMs, fault, run.requestUploadMs?.takeIf { broke }?.let { SttPrice.aboutUsd(it, run.language) })
        }
        JobState.WAITING_REMOTE -> CardState.WaitsForApp
        JobState.RUNNING -> CardState.Transcribing
        JobState.BLOCKED -> when (run.jobErrorKind) {
            JobErrorKind.AUTH.name -> CardState.OnHold(if (setup.hasKey && run.requestHttpStatus in KEY_REFUSED) Hold.KEY_REFUSED else Hold.NO_KEY)
            JobErrorKind.NO_CREDIT.name -> CardState.OnHold(Hold.NO_CREDIT)
            JobErrorKind.MAYBE_CHARGED.name -> CardState.AnswerLost(
                SttPrice.aboutUsd(run.requestUploadMs ?: lastPart(run).sumOf { it.srcEndMs - it.srcStartMs }, run.language),
                (run.partsTotal - run.partsPlanned).coerceAtLeast(0),
                unsentMs(run, durationMs)?.let { SttPrice.aboutUsd(it, run.language) },
            )
            else -> failed()
        }
        JobState.FAILED -> failed()
        JobState.DONE -> return null // written after the run is complete
    }
    val going = state is CardState.Queued || state == CardState.Transcribing || state == CardState.WaitsForApp
    val noAnswer = run.requestState == ProviderRequestState.LOST.name || run.requestHttpStatus == TIMED_OUT || run.requestResubmitOfId != null
    return TranscriptCardModel(
        state, run.transcriptId, run.partsDone, run.partsTotal,
        sentAgain = going && noAnswer && run.requestState != ProviderRequestState.DONE.name,
    )
}

private val KEY_REFUSED = setOf(401, 403)

/** Deepgram gave up on the request; as with a lost answer the part goes out once more (D-06). */
private const val TIMED_OUT = 504

/** The job stores NETWORK for much that is not the network, so the cause comes from this device's own word first, then from the last answer. */
private fun faultOf(run: TranscriptRunRow): RunFault {
    val status = run.requestHttpStatus
    return when {
        run.jobErrorKind == JobErrorKind.REJECTED_AUDIO.name -> RunFault.REFUSED_AUDIO
        run.localFault || run.jobErrorKind == JobErrorKind.VERIFY_FAILED.name -> RunFault.DEVICE
        status == 429 -> RunFault.BUSY
        status == 408 || status == 422 || status in 500..599 && status != TIMED_OUT -> RunFault.PROVIDER
        status == null && run.jobErrorKind == JobErrorKind.NETWORK.name -> RunFault.NO_CONNECTION
        else -> RunFault.DEVICE
    }
}

private fun lastPart(run: TranscriptRunRow): List<Span> = run.lastSpans?.let { Json.decodeFromString<List<Span>>(it) }.orEmpty()

/** The audio of the parts that have no place in the plan yet, each with its overlap. Null: there is none, or the length is not known. */
private fun unsentMs(run: TranscriptRunRow, durationMs: Long?): Long? {
    if (durationMs == null || durationMs <= 0) return null
    val last = lastPart(run)
    if (last.isEmpty()) return SttPrice.uploadMsOf(durationMs)
    val parts = run.partsTotal - run.partsPlanned
    return if (parts > 0) (durationMs - last.last().srcEndMs).coerceAtLeast(0) + parts * OVERLAP_MS else null
}

/** What a retry still has to send. Null: nothing, or the length is not known. */
private fun restMs(run: TranscriptRunRow, durationMs: Long?): Long? {
    if (durationMs == null || durationMs <= 0) return null
    val open = if (run.partsPlanned > run.partsDone) lastPart(run).sumOf { it.srcEndMs - it.srcStartMs } else 0
    return (open + (unsentMs(run, durationMs) ?: 0)).takeIf { it > 0 }
}

/** The word at a character offset. The space after a word belongs to it; before the first word is the first one. */
internal fun wordAt(words: List<WordBorder>, offset: Int): WordBorder? = words.lastOrNull { it.charStart <= offset } ?: words.firstOrNull()

private fun lineAt(ui: TranscriptUi, loadedId: String?, player: PlayerState): Int? {
    if (ui !is TranscriptUi.Loaded || ui.recordingId != loadedId) return null
    if (player.status == PlayerStatus.IDLE || player.status == PlayerStatus.LOADING) return null // its position is not this recording's yet
    // Starts never fall, so this finds how many are at or before the position; a pause belongs to the line before it.
    val started = -ui.lines.binarySearch { if (it.startMs <= player.positionMs) -1 else 1 } - 1
    return (started - 1).takeIf { it >= 0 }
}
