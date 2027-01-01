package com.markxailabs.markora.app

import androidx.compose.foundation.MutatePriority
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import com.markxailabs.markora.audio.OggOpusReader
import com.markxailabs.markora.core.SystemClock
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.db.openVaultDatabase
import com.markxailabs.markora.player.Player
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.transcribe.TranscribeRequests
import com.markxailabs.markora.ui.AppTheme
import com.markxailabs.markora.ui.detail.DetailActions
import com.markxailabs.markora.ui.detail.RecordingDetail
import com.markxailabs.markora.ui.library.LocalDateText
import com.markxailabs.markora.ui.library.RecordingRowModel
import com.markxailabs.markora.ui.shell.SystemDateText
import com.markxailabs.markora.ui.transcript.FollowState
import com.markxailabs.markora.ui.transcript.TranscriptLine
import com.markxailabs.markora.ui.transcript.TranscriptUi
import com.markxailabs.markora.ui.transcript.rememberFollowState
import com.markxailabs.markora.vault.VaultState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Path

/**
 * The transcript of the one recording in a database [file] made for a test, on the app's own detail: for timing it (T-18). The
 * released app never uses this. It opens no vault (T-03-38-1): a file that lies in a vault's folder is refused before it is
 * opened. No database type is in its signature, so a host can use it.
 *
 * Every function that waits comes back when what it did has been drawn. They are for the main thread, and need [Screen] on screen.
 */
class TranscriptFile(file: Path, scope: CoroutineScope) : AutoCloseable {
    private class Drawn(val scope: CoroutineScope, val follow: FollowState, val density: Float)

    private val db = openVaultDatabase(notOfAVault(file))
    private val own = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))
    private val player = StandIn()
    private val transcript = TranscriptController(db, own, TranscribeRequests(db, SystemClock, "test-file")) { _, _, atMs -> player.seekTo(atMs) }
    private val recording = own.async { db.recordingDao().observeLibraryRows().first().first() }
    private val shown = MutableStateFlow<RecordingRowModel?>(null)
    private val drawn = MutableStateFlow<Drawn?>(null)

    private val lines: List<TranscriptLine> get() = (transcript.ui.value as TranscriptUi.Loaded).lines

    init {
        own.launch { transcript.attach(player, MutableStateFlow(recording.await().id)) }
    }

    @Composable
    fun Screen(modifier: Modifier = Modifier) {
        val row = shown.collectAsState().value ?: return
        val ui by transcript.ui.collectAsState()
        val line by transcript.currentLine.collectAsState()
        val follow = rememberFollowState(row.id)
        val now = Drawn(rememberCoroutineScope(), follow, LocalDensity.current.density)
        SideEffect { drawn.value = now }
        AppTheme {
            CompositionLocalProvider(LocalDateText provides SystemDateText) {
                RecordingDetail(row, player.state, DetailActions(onRename = {}), modifier, transcript = ui, currentLine = line, transcriptActions = transcript.actions, follow = follow)
            }
        }
    }

    private suspend fun <T> draw(act: suspend (Drawn) -> T): T {
        val on = drawn.filterNotNull().first()
        return on.scope.async { act(on).also { withFrameNanos {} } }.await() // the next frame begins when that one is drawn
    }

    /** The database is open, as it is in the app before a recording is tapped. */
    suspend fun ready() {
        recording.await()
    }

    /** Opens the recording, until its first line stands there. */
    suspend fun open() {
        val r = recording.await()
        transcript.open(r.id)
        shown.value = RecordingRowModel(r.id, r.title, r.recordedAtMs, r.durationMs, SourceKind.valueOf(r.sourceKind), VaultState.SAFE, null, remoteGone = false, folderId = null)
        draw { on -> snapshotFlow { on.follow.list.layoutInfo.visibleItemsInfo.any { it.key is Long } }.first { it } } // a line's key is its id
    }

    /** Jumps to the first line that begins at [atMs] or later. */
    suspend fun goTo(atMs: Long) = draw { on -> on.follow.list.scrollToItem(lines.indexOfFirst { it.startMs >= atMs } + on.follow.itemsBefore) }

    /** Waits for the mark of the current line on one that begins at [fromMs] or later: where that one begins. */
    suspend fun marked(fromMs: Long): Long = draw { on -> snapshotFlow { on.follow.line?.let { lines[it].startMs } }.first { it != null && it >= fromMs }!! }

    /** The player says that it plays at [atMs]. */
    suspend fun playAt(atMs: Long) {
        player.state.update { it.copy(status = PlayerStatus.PLAYING, positionMs = atMs) }
        draw { withFrameNanos {} }
    }

    /** Opens the find bar with [text], until it says how often that is there: so often. The time it waits for more letters is in it. */
    suspend fun find(text: String): Int {
        transcript.actions.onFind!!()
        transcript.actions.onFindText(text)
        val found = transcript.actions.find.first { it?.found?.query == text }!!.found!!
        draw { withFrameNanos {} }
        return found.matches.size
    }

    fun endFind() = transcript.actions.onCloseFind()

    /** Scrolls down through the lines at one speed, as a finger would that never lets go. */
    suspend fun scroll(dpPerSecond: Int, forMs: Long) = draw { on ->
        on.follow.list.scroll(MutatePriority.UserInput) {
            val start = withFrameNanos { it }
            var last = start
            while (last - start < forMs * 1_000_000) {
                val now = withFrameNanos { it }
                scrollBy(dpPerSecond * on.density * (now - last) / 1_000_000_000f)
                last = now
            }
        }
    }

    override fun close() {
        own.cancel()
        runBlocking { own.coroutineContext[Job]?.join() } // a live query must not meet a closed database
        db.close()
    }

    /** Plays nothing: it is where it is told to be. */
    private class StandIn : Player {
        override val state = MutableStateFlow(PlayerState(PlayerStatus.PAUSED, 0, null, 1f, null))
        override suspend fun load(path: String, durationHintMs: Long?) = Unit
        override fun play() = Unit
        override fun pause() = Unit
        override fun seekTo(ms: Long) = state.update { it.copy(positionMs = ms) }
        override fun skipBy(deltaMs: Long) = Unit
        override fun setSpeed(speed: Float) = Unit
        override fun close() = Unit
    }

    companion object {
        /** What lies beside the database in the app's own folder; `audio` is in `vault`, where a path could lead as well. */
        private val OF_A_VAULT = listOf("prefs.properties", "audio", "vault")

        private fun notOfAVault(file: Path): Path {
            require(Files.isRegularFile(file)) { "the transcript file is not there" } // SQLite would make an empty one
            val real = file.toRealPath() // a link must not lead into a vault
            val beside = OF_A_VAULT.filter { Files.exists(real.resolveSibling(it)) }
            require(beside.isEmpty()) { "refused: beside this file is $beside, so the folder is a vault's" }
            return real
        }

        /** Reads the page index of an Ogg/Opus file, as the app does before it plays or sends one: how long the sound is, in ms. */
        fun measureAudio(path: Path): Long = OggOpusReader(path).use { (it.lastGranule - it.startGranule - it.preSkip) / 48 }
    }
}
