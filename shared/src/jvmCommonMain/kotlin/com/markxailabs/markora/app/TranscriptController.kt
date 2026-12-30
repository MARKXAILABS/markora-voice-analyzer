package com.markxailabs.markora.app

import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.player.Player
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.transcribe.TranscribeRequests
import com.markxailabs.markora.transcript.PackedWords
import com.markxailabs.markora.transcript.WordBorder
import com.markxailabs.markora.ui.transcript.SpeakerLabel
import com.markxailabs.markora.ui.transcript.TranscriptActions
import com.markxailabs.markora.ui.transcript.TranscriptLine
import com.markxailabs.markora.ui.transcript.TranscriptUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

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
    private val goTo: (recordingId: String, player: Player, atMs: Long) -> Unit,
) {
    private class Source(val player: Player, val loadedId: StateFlow<String?>)

    private val runs = db.transcriptDao()
    private val source = MutableStateFlow<Source?>(null)
    private val _ui = MutableStateFlow<TranscriptUi>(TranscriptUi.Empty)
    private var openId: String? = null
    private var reading: Job? = null
    private var going: Job? = null

    val ui: StateFlow<TranscriptUi> = _ui.asStateFlow()

    /** The index of the line being played; null before the first one, and while another recording is loaded. */
    val currentLine: StateFlow<Int?> = source
        .flatMapLatest { s -> if (s == null) flowOf(null) else combine(_ui, s.loadedId, s.player.state, ::lineAt) }
        .stateIn(scope, SharingStarted.Eagerly, null)

    val actions = TranscriptActions(onTranscribe = ::transcribe, onGoTo = ::goToWord, isPaid = ::isPaid)

    /** Shows the transcript of [recordingId]. Opening the same one again does nothing, unless it could not be read. */
    fun open(recordingId: String?) {
        if (recordingId == openId && _ui.value != TranscriptUi.Unreadable) return
        openId = recordingId
        reading?.cancel()
        _ui.value = if (recordingId == null) TranscriptUi.Empty else TranscriptUi.Loading
        reading = recordingId?.let { id -> scope.launch { read(id) } }
    }

    /** The player whose place [currentLine] follows, and which recording it has loaded. */
    fun attach(player: Player, loadedId: StateFlow<String?>) {
        source.value = Source(player, loadedId)
    }

    private suspend fun read(recordingId: String) = try {
        // With a run on screen a newer one on its way changes nothing, so its lines are read once.
        runs.observeCurrentRun(recordingId).map { it.runId to (it.runId == null && it.onItsWay) }.distinctUntilChanged().collectLatest { (run, onItsWay) ->
            _ui.value = when {
                run != null -> loaded(recordingId, run)
                onItsWay -> TranscriptUi.Waiting
                else -> TranscriptUi.Empty
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AppLog.event("transcript.open", "outcome" to "UNREADABLE", "error" to e::class.simpleName)
        _ui.value = TranscriptUi.Unreadable
    }

    private suspend fun loaded(recordingId: String, run: String) = TranscriptUi.Loaded(
        recordingId = recordingId,
        lines = runs.lines(run).map { TranscriptLine(it.id, it.startMs, it.endMs, it.speakerId, it.text, it.edited) },
        speakers = runs.speakers(recordingId).map { SpeakerLabel(it.id, it.name ?: "Speaker ${it.ordinal}") },
    )

    private fun transcribe(recordingId: String, language: String) {
        scope.launch {
            val outcome = try {
                requests.request(recordingId, language)::class.simpleName
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) { // a full disk: nothing was asked for, and the button is still there
                "REFUSED ${e::class.simpleName}"
            }
            AppLog.event("transcript.ask", "outcome" to outcome)
        }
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
        val player = source.value?.player ?: return
        going?.cancel()
        going = scope.launch { goTo(shown.recordingId, player, offset?.let { wordStart(line.id, it) } ?: line.startMs) }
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

/** The word at a character offset. The space after a word belongs to it; before the first word is the first one. */
internal fun wordAt(words: List<WordBorder>, offset: Int): WordBorder? = words.lastOrNull { it.charStart <= offset } ?: words.firstOrNull()

private fun lineAt(ui: TranscriptUi, loadedId: String?, player: PlayerState): Int? {
    if (ui !is TranscriptUi.Loaded || ui.recordingId != loadedId) return null
    if (player.status == PlayerStatus.IDLE || player.status == PlayerStatus.LOADING) return null // its position is not this recording's yet
    // Starts never fall, so this finds how many are at or before the position; a pause belongs to the line before it.
    val started = -ui.lines.binarySearch { if (it.startMs <= player.positionMs) -1 else 1 } - 1
    return (started - 1).takeIf { it >= 0 }
}
