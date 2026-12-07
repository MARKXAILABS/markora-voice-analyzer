package com.markxailabs.markora.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.session.MediaController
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
            // Joining mid-playback (after a fold): pick up what the service is already doing. After the
            // assignment: refresh() reads `controller`, and a steady PLAYING session sends no event to wake it.
            refresh()
        }, onMainExecutor)
    }

    override suspend fun load(path: String, durationHintMs: Long?) {
        _state.value = PlayerState(PlayerStatus.LOADING, 0, durationHintMs, _state.value.speed, null)
        val file = File(path)
        if (!withContext(Dispatchers.IO) { file.isFile }) {
            _state.value = PlayerState(PlayerStatus.ERROR, 0, durationHintMs, _state.value.speed, PlayerError.FILE_MISSING)
            return
        }
        // ponytail: one demuxed copy, rewritten on each load (a 1 h Plaud file is ~45 MB); a DataSource that maps
        // the Opus pages in place avoids the copy if load time ever matters. A failed copy plays the original,
        // whose error the player then reports.
        val source = withContext(Dispatchers.IO) { runCatching { decodableFile(file, playbackCopy) }.getOrDefault(file) }
        val connected = suspendCancellableCoroutine { cont ->
            future.addListener({
                val c = runCatching { future.get() }.getOrNull()
                if (c != null) {
                    this.durationHintMs = durationHintMs
                    // pause() so the new item never inherits "play" from the last one (lands PAUSED, as on the Mac);
                    // stop() so prepare() always masks the controller to BUFFERING: no stale READY/ENDED
                    // from the previous item can end the wait below early.
                    c.pause()
                    c.stop()
                    c.setMediaItem(MediaItem.fromUri(Uri.fromFile(source)))
                    c.prepare()
                    refresh()
                }
                cont.resume(c != null)
            }, onMainExecutor)
        }
        if (!connected) {
            _state.value = PlayerState(PlayerStatus.ERROR, 0, durationHintMs, _state.value.speed, PlayerError.OUTPUT_UNAVAILABLE)
            return
        }
        state.first { it.status != PlayerStatus.LOADING } // READY→PAUSED, or ERROR: ExoPlayer always reaches one
    }

    override fun play() = control { c ->
        if (_state.value.error == PlayerError.UNSUPPORTED_FORMAT) return@control // never play an undecodable item as silence
        if (c.playbackState == ExoPlayerApi.STATE_ENDED) c.seekTo(0)
        c.play()
    }

    override fun pause() = control { it.pause() }

    override fun seekTo(ms: Long) = control { it.seekTo(clampSkip(ms, 0, knownDuration(it))) }

    override fun skipBy(deltaMs: Long) = control { it.seekTo(clampSkip(it.currentPosition, deltaMs, knownDuration(it))) }

    override fun setSpeed(speed: Float) {
        val s = clampSpeed(speed) // throws on the caller's thread, as the contract says
        control { it.setPlaybackSpeed(s) }
    }

    /** Releases this controller only. The service keeps playing if it was (D-20); it stops itself when idle. */
    override fun close() {
        onMain {
            main.removeCallbacks(tick)
            controller?.removeListener(listener)
            controller = null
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
        _state.value = PlayerState(
            status = status,
            positionMs = c.currentPosition.coerceAtLeast(0),
            durationMs = knownDuration(c) ?: durationHintMs,
            speed = c.playbackParameters.speed,
            error = error,
        )
        main.removeCallbacks(tick)
        if (status == PlayerStatus.PLAYING) main.postDelayed(tick, TICK_MS)
    }
}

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
