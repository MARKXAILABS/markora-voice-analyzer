package com.markxailabs.markora.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executor
import kotlin.coroutines.resume
import androidx.media3.common.Player as ExoPlayerApi

private const val TICK_MS = 250L // D-20 discretion: seek-bar cadence, ~4 Hz (D-22)

/**
 * The Android [Player] (C-10, D-20, D-22): a MediaController onto [PlaybackService]'s ExoPlayer. It owns no
 * engine, so a fold/unfold that disposes this object (and its controller) leaves playback running; the next
 * AndroidPlayer connects to the same session and reads the live state on connection.
 *
 * Threading: the controller lives on the main looper. Controls may be called from any thread; they run on main.
 * State comes from the controller's snapshot on every event plus a 250 ms position ticker while playing.
 */
class AndroidPlayer(context: Context) : Player {
    private val main = Handler(Looper.getMainLooper())
    private val onMainExecutor = Executor { main.post(it) }
    private val _state = MutableStateFlow(PlayerState(PlayerStatus.IDLE, 0, null, 1.0f, null))
    override val state: StateFlow<PlayerState> = _state.asStateFlow()

    /**
     * The sample MIME of the loaded audio track as ExoPlayer selected it ("audio/opus" vs "audio/vorbis" for
     * the two Ogg codecs). Read by the device suite to prove codec routing, as `DesktopPlayer.decodePath` is.
     */
    @Volatile
    var trackMime: String? = null
        private set

    // Main thread only.
    private var controller: MediaController? = null
    private var durationHintMs: Long? = null
    private val remembered = RememberedCommands(
        sendSpeed = { speed -> control { it.setPlaybackSpeed(speed) } },
        sendSkipSilence = { on -> control { it.sendCustomCommand(SessionCommand(SKIP_SILENCE, Bundle.EMPTY), skipSilenceArgs(on)) } },
    )

    /** What the current load shows until its item is with the controller; a load that failed stays until the next one. */
    private var load: PlayerState? = null

    /** Where a grouped Ogg's Opus stream is copied for playback ([decodableFile]); app cache, never the vault. */
    private val playbackCopy = File(context.cacheDir, "playback/current.ogg")

    private val future = context.applicationContext.let { app ->
        MediaController.Builder(app, SessionToken(app, ComponentName(app, PlaybackService::class.java)))
            .setApplicationLooper(Looper.getMainLooper())
            .buildAsync()
    }
    private val listener = object : ExoPlayerApi.Listener {
        override fun onEvents(player: ExoPlayerApi, events: ExoPlayerApi.Events) = refresh()
    }
    private val tick = Runnable { refresh() }

    init {
        future.addListener({
            controller = runCatching { future.get() }.getOrNull()
            controller?.addListener(listener)
            remembered.onConnected()
            // Joining mid-playback (after a fold): pick up what the service is already doing. After the
            // assignment: refresh() reads `controller`, and a steady PLAYING session sends no event to wake it.
            refresh()
        }, onMainExecutor)
    }

    override suspend fun load(path: String, durationHintMs: Long?) = withContext(Dispatchers.Main.immediate) {
        (this@AndroidPlayer).durationHintMs = durationHintMs
        showLoad(PlayerStatus.LOADING, null)
        val c = connected() ?: return@withContext showLoad(PlayerStatus.ERROR, PlayerError.OUTPUT_UNAVAILABLE)
        val source = switchTo(c, File(path), playbackCopy) ?: return@withContext showLoad(PlayerStatus.ERROR, PlayerError.FILE_MISSING)
        load = null
        // Again: a media button can reach the emptied player during the copy. pause() so the new item never inherits
        // "play" (lands PAUSED, as on the Mac); stop() so prepare() always masks the controller to BUFFERING: no stale
        // READY/ENDED can end the wait below early.
        c.pause()
        c.stop()
        c.setMediaItem(MediaItem.fromUri(Uri.fromFile(source)))
        c.prepare()
        refresh()
        state.first { it.status != PlayerStatus.LOADING } // READY→PAUSED, or ERROR: ExoPlayer always reaches one
        Unit
    }

    private suspend fun connected(): MediaController? = suspendCancellableCoroutine { cont ->
        future.addListener({ cont.resume(runCatching { future.get() }.getOrNull()) }, onMainExecutor)
    }

    private fun showLoad(status: PlayerStatus, error: PlayerError?) {
        load = PlayerState(status, 0, durationHintMs, _state.value.speed, error).also { _state.value = it }
    }

    override fun play() = control { c ->
        if (!mayPlay(load, _state.value)) return@control
        if (c.playbackState == ExoPlayerApi.STATE_ENDED) c.seekTo(0)
        c.play()
    }

    override fun pause() = control { it.pause() }

    override fun seekTo(ms: Long) = control { it.seekTo(clampSkip(ms, 0, knownDuration(it))) }

    override fun skipBy(deltaMs: Long) = control { it.seekTo(clampSkip(it.currentPosition, deltaMs, knownDuration(it))) }

    override fun setSpeed(speed: Float) {
        val s = clampSpeed(speed) // throws on the caller's thread, as the contract says
        onMain { remembered.setSpeed(s) }
    }

    override fun setSkipSilence(on: Boolean) = onMain { remembered.setSkipSilence(on) }

    /** Releases this controller only. The service keeps playing if it was (D-20); it stops itself when idle. */
    override fun close() {
        onMain {
            main.removeCallbacks(tick)
            controller?.removeListener(listener)
            controller = null
            load = null
            MediaController.releaseFuture(future)
        }
        _state.value = PlayerState(PlayerStatus.IDLE, 0, null, _state.value.speed, null)
    }

    private fun control(block: (MediaController) -> Unit) = onMain {
        controller?.let {
            block(it)
            refresh() // the controller masks position/state at once, so the bar does not jump back
        }
    }

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == main.looper) block() else main.post(block)
    }

    private fun knownDuration(c: MediaController): Long? = c.duration.takeIf { it != C.TIME_UNSET && it >= 0 }

    private fun refresh() {
        val c = controller ?: return
        val audio = c.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
        trackMime = audio.firstOrNull { it.isSelected }?.getTrackFormat(0)?.sampleMimeType
        val (status, error) = mapExoState(c.playbackState, c.isPlaying, c.playerError?.errorCode).let { mapped ->
            // ExoPlayer plays an item whose only audio no decoder supports as silence, with no error (ALAC on a
            // phone with no ALAC decoder, 02-12): that is an unsupported format, not playback. Judged at READY
            // only: while a new item prepares, the controller can still hold the previous item's tracks.
            val ready = c.playbackState == ExoPlayerApi.STATE_READY
            if (ready && mapped.second == null && audio.isNotEmpty() && audio.none { it.isSupported }) {
                PlayerStatus.ERROR to PlayerError.UNSUPPORTED_FORMAT
            } else {
                mapped
            }
        }
        val shown = shownState(
            load,
            PlayerState(
                status = status,
                positionMs = c.currentPosition.coerceAtLeast(0),
                durationMs = knownDuration(c) ?: durationHintMs,
                speed = c.playbackParameters.speed,
                error = error,
            ),
        )
        _state.value = shown
        main.removeCallbacks(tick)
        if (shown.status == PlayerStatus.PLAYING) main.postDelayed(tick, TICK_MS)
    }
}

/**
 * The choices that hold for every recording, kept because a command sent before the controller connects goes nowhere: a
 * saved speed was lost on a slow start. [onConnected] sends them again. With no choice made it sends nothing, so a
 * controller that joins after a fold leaves the session as it plays.
 */
internal class RememberedCommands(private val sendSpeed: (Float) -> Unit, private val sendSkipSilence: (Boolean) -> Unit) {
    private var speed: Float? = null
    private var skipSilence: Boolean? = null

    fun setSpeed(speed: Float) {
        this.speed = speed
        sendSpeed(speed)
    }

    fun setSkipSilence(on: Boolean) {
        skipSilence = on
        sendSkipSilence(on)
    }

    fun onConnected() {
        speed?.let(sendSpeed)
        skipSilence?.let(sendSkipSilence)
    }
}

/**
 * Stops and empties the player before anything that takes time (the copy) or can fail, so the recording before this
 * one is never heard under the new title (P1-WR-03). Null when [file] is gone, else the file to play ([playbackFile]).
 */
// ponytail: one demuxed copy, rewritten on each load (a 1 h Plaud file is ~45 MB); a DataSource that maps
// the Opus pages in place avoids the copy if load time ever matters.
internal suspend fun switchTo(c: ExoPlayerApi, file: File, copy: File): File? {
    c.pause()
    c.stop()
    c.clearMediaItems()
    if (!withContext(Dispatchers.IO) { file.isFile }) return null
    return playbackFile(file, copy)
}

/** The state to show: a load under way or failed wins over the controller, which knows nothing of it yet. */
internal fun shownState(load: PlayerState?, controller: PlayerState): PlayerState = load?.copy(speed = controller.speed) ?: controller

/** Play reaches the controller only when it holds the loaded item, and never one that failed (as on the Mac). */
internal fun mayPlay(load: PlayerState?, shown: PlayerState): Boolean = load == null && shown.status != PlayerStatus.ERROR

/** Media3 playback state + error code → the shared status (pure, so the JVM unit test covers it). */
fun mapExoState(playbackState: Int, isPlaying: Boolean, errorCode: Int?): Pair<PlayerStatus, PlayerError?> {
    if (errorCode != null) {
        val error = when (errorCode) {
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> PlayerError.FILE_MISSING
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            -> PlayerError.UNSUPPORTED_FORMAT
            in 5000..5999 -> PlayerError.OUTPUT_UNAVAILABLE // the ERROR_CODE_AUDIO_TRACK_* block
            else -> PlayerError.DECODE_FAILED // malformed container, decoder init/decode failures, other IO
        }
        return PlayerStatus.ERROR to error
    }
    val status = when (playbackState) {
        ExoPlayerApi.STATE_BUFFERING -> PlayerStatus.LOADING
        ExoPlayerApi.STATE_READY -> if (isPlaying) PlayerStatus.PLAYING else PlayerStatus.PAUSED
        ExoPlayerApi.STATE_ENDED -> PlayerStatus.ENDED
        else -> PlayerStatus.IDLE
    }
    return status to null
}

/** D-22: 0.75×–2× ([SPEED_PRESETS] range); anything outside throws IllegalArgumentException. */
fun clampSpeed(speed: Float): Float {
    require(speed in SPEED_PRESETS.first()..SPEED_PRESETS.last()) { "speed must be within ${SPEED_PRESETS.first()}..${SPEED_PRESETS.last()}" }
    return speed
}

/** [positionMs] + [deltaMs] kept inside 0..[durationMs] (no upper bound while the duration is unknown). */
fun clampSkip(positionMs: Long, deltaMs: Long, durationMs: Long?): Long {
    val target = (positionMs + deltaMs).coerceAtLeast(0)
    return if (durationMs == null) target else target.coerceAtMost(durationMs)
}
