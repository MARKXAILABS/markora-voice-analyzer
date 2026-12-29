package com.markxailabs.markora.desktop.player

import com.markxailabs.markora.importer.AudioSniffer
import com.markxailabs.markora.player.Player
import com.markxailabs.markora.player.PlayerError
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.concurrent.withLock

/** Where decoded, speed-adjusted PCM goes. Every call is non-blocking so the playback thread stays responsive. */
interface AudioOutput : AutoCloseable {
    fun open(sampleRate: Int, channels: Int)

    /** Queues up to [frames] frames of interleaved [pcm] starting at frame [offset]; returns frames taken. */
    fun write(pcm: ShortArray, offset: Int, frames: Int): Int

    /** Frames written but not yet played. */
    fun queuedFrames(): Int
    fun start()
    fun stop()
    fun flush()
}

/** javax.sound line: 16-bit signed little-endian at the decoder's rate, 0.5 s buffer (D-25). */
class SourceDataLineOutput : AudioOutput {
    private var line: SourceDataLine? = null
    private var frameBytes = 0
    private var bytes = ByteArray(0)

    override fun open(sampleRate: Int, channels: Int) {
        val format = AudioFormat(sampleRate.toFloat(), 16, channels, true, false)
        frameBytes = 2 * channels
        line = AudioSystem.getSourceDataLine(format).apply { open(format, sampleRate * frameBytes / 2) }
    }

    override fun write(pcm: ShortArray, offset: Int, frames: Int): Int {
        val l = line ?: return 0
        val n = minOf(frames, l.available() / frameBytes)
        if (n <= 0) return 0
        val ch = frameBytes / 2
        if (bytes.size < n * frameBytes) bytes = ByteArray(n * frameBytes)
        for (i in 0 until n * ch) {
            val v = pcm[offset * ch + i].toInt()
            bytes[2 * i] = v.toByte()
            bytes[2 * i + 1] = (v shr 8).toByte()
        }
        return l.write(bytes, 0, n * frameBytes) / frameBytes
    }

    override fun queuedFrames(): Int = line?.let { (it.bufferSize - it.available()) / frameBytes } ?: 0
    override fun start() { line?.start() }
    override fun stop() { line?.stop() }
    override fun flush() { line?.flush() }
    override fun close() { line?.close(); line = null }
}

/**
 * The Mac [Player] (D-21, D-22): [openDecoder] picks Concentus for Ogg/Opus and AudioToolbox for everything
 * else, Sonic changes speed with pitch kept ([stream]), and one playback thread per loaded file feeds the
 * [AudioOutput]. Controls only set state under [lock]; the playback thread owns the decoder and the output, and
 * only it closes them: a native handle freed while that thread reads it would kill the JVM.
 */
class DesktopPlayer(
    private val outputFactory: () -> AudioOutput = ::SourceDataLineOutput,
    private val decoderFactory: (Path) -> PcmDecoder = { openDecoder(it) },
) : Player {
    private val _state = MutableStateFlow(PlayerState(PlayerStatus.IDLE, 0, null, 1.0f, null))
    override val state: StateFlow<PlayerState> = _state.asStateFlow()

    /** The decode path of the loaded file (null before a successful load). Read by tests and diagnostics. */
    @Volatile
    var decodePath: DecodePath? = null
        private set

    private val lock = ReentrantLock()
    private val changed = lock.newCondition()
    private var generation = 0 // bumped on every load/close; a playback thread exits when it is stale
    private var playing = false
    private var seekTarget: Long? = null // frame, applied by the playback thread
    private var speed = 1.0f
    private var skipSilence = false
    private var decoder: PcmDecoder? = null // for its duration and rate only; read, seek and close belong to [run]
    private var worker: Thread? = null

    /**
     * The newest [load] or [close] wins (P2-WR-01): this load installs its decoder and publishes a state only while
     * no later one has started, and closes the decoder itself on every path that does not install it.
     */
    override suspend fun load(path: String, durationHintMs: Long?) {
        val gen = stop(PlayerStatus.LOADING, durationHintMs)
        val file = Paths.get(path)
        val ext = file.fileName.toString().substringAfterLast('.', "").lowercase()
        var dec: PcmDecoder? = null // not the block's result: a cancelled withContext would drop that with its handle open
        var route: DecodePath? = null
        var error: PlayerError? = null
        try {
            withContext(Dispatchers.IO) {
                when {
                    !Files.isRegularFile(file) -> error = PlayerError.FILE_MISSING
                    ext !in SUPPORTED_EXTS -> error = PlayerError.UNSUPPORTED_FORMAT
                    else -> try {
                        dec = decoderFactory(file)
                        route = decodePathFor(file)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) { // DecodeException (OSStatus), IOException, malformed Ogg: T-02-05-1
                        error = if ((e as? DecodeException)?.unsupportedFormat == true) PlayerError.UNSUPPORTED_FORMAT else PlayerError.DECODE_FAILED
                    }
                }
            }
            lock.withLock {
                if (gen != generation) return // closed, or a newer load owns the player
                val d = dec
                if (error != null || d == null) {
                    _state.value = PlayerState(PlayerStatus.ERROR, 0, durationHintMs, speed, error)
                    return
                }
                decoder = d
                decodePath = route
                worker = thread(name = "desktop-player", isDaemon = true) { run(d, gen) }
                dec = null // the playback thread owns it now
                _state.value = PlayerState(PlayerStatus.READY, 0, d.durationMs, speed, null)
            }
        } finally {
            dec?.close()
        }
    }

    override fun play() {
        lock.withLock {
            val s = _state.value
            when (s.status) {
                PlayerStatus.READY, PlayerStatus.PAUSED -> Unit
                PlayerStatus.ENDED -> seekTarget = 0
                else -> return
            }
            playing = true
            changed.signalAll()
            _state.value = s.copy(status = PlayerStatus.PLAYING, positionMs = if (s.status == PlayerStatus.ENDED) 0 else s.positionMs)
        }
    }

    override fun pause() {
        lock.withLock {
            if (_state.value.status != PlayerStatus.PLAYING) return
            playing = false
            changed.signalAll()
            _state.update { it.copy(status = PlayerStatus.PAUSED) }
        }
    }

    override fun seekTo(ms: Long) {
        lock.withLock {
            val s = _state.value
            val dec = decoder ?: return
            if (s.status !in SEEKABLE) return
            val target = ms.coerceIn(0, dec.durationMs)
            seekTarget = target * dec.sampleRate / 1000
            changed.signalAll()
            val status = if (s.status == PlayerStatus.ENDED && target < dec.durationMs) PlayerStatus.PAUSED else s.status
            _state.value = s.copy(status = status, positionMs = target)
        }
    }

    override fun skipBy(deltaMs: Long) = seekTo(_state.value.positionMs + deltaMs)

    override fun setSpeed(speed: Float) {
        require(speed in MIN_SPEED..MAX_SPEED) { "speed must be within $MIN_SPEED..$MAX_SPEED" }
        lock.withLock {
            this.speed = speed
            changed.signalAll()
            _state.update { it.copy(speed = speed) }
        }
    }

    override fun setSkipSilence(on: Boolean) {
        lock.withLock {
            skipSilence = on
            changed.signalAll()
        }
    }

    override fun close() {
        stop(PlayerStatus.IDLE, null)
    }

    /** Retires the current load and shows [next]; returns the generation the caller now owns. */
    private fun stop(next: PlayerStatus, durationMs: Long?): Int {
        val gen: Int
        val t = lock.withLock {
            gen = ++generation
            playing = false
            seekTarget = null
            decoder = null
            decodePath = null
            _state.value = PlayerState(next, 0, durationMs, speed, null)
            changed.signalAll()
            worker.also { worker = null }
        }
        t?.join(JOIN_MS) // only so the old file is silent before the next one; nothing is freed here
        return gen
    }

    /** Output frame [at] of the current stream is source frame [source]; from there both go on together. */
    private class Anchor(val at: Long, val source: Long)

    /** The playback thread: applies seeks, speed and skip-silence changes, streams PCM through Sonic, publishes position. */
    private fun run(dec: PcmDecoder, gen: Int) {
        var out: AudioOutput? = null
        try {
            var chunks: Iterator<ShortArray>? = null
            var streamSpeed = 0f
            var streamSkips = false
            val anchors = ArrayDeque(listOf(Anchor(0, 0))) // where the current stream started, then its skips that are not heard yet
            var written = 0L // output frames written since the stream started
            var pending: ShortArray? = null
            var pendingOff = 0
            var started = false
            fun frameNow(): Long {
                val played = written - (out?.queuedFrames() ?: 0)
                while (anchors.size > 1 && anchors[1].at <= played) anchors.removeFirst() // a skip counts once the sound has reached it
                val a = anchors.first()
                return (a.source + ((played - a.at) * streamSpeed).toLong()).coerceIn(0, dec.totalFrames)
            }
            fun publishPosition() = lock.withLock {
                if (gen == generation && seekTarget == null && _state.value.status == PlayerStatus.PLAYING) {
                    _state.update { it.copy(positionMs = frameNow() * 1000 / dec.sampleRate) }
                }
            }
            while (true) {
                var seek: Long?
                var want: Float
                var wantSkips: Boolean
                lock.withLock {
                    if (gen != generation) return
                    if (!playing && started) {
                        out?.stop()
                        started = false
                    }
                    while (gen == generation && !playing && seekTarget == null) changed.await()
                    if (gen != generation) return
                    seek = seekTarget
                    seekTarget = null
                    want = speed
                    wantSkips = skipSilence
                }
                if (seek != null || chunks == null || want != streamSpeed || wantSkips != streamSkips) {
                    val from = seek ?: if (chunks == null) 0L else frameNow()
                    out?.flush()
                    val start = dec.seekToFrame(from)
                    anchors.clear()
                    anchors += Anchor(0, start)
                    written = 0
                    streamSpeed = want
                    streamSkips = wantSkips
                    chunks = (if (wantSkips) dec.stream(want) { at, resume ->
                        if (anchors.last().at == at) anchors.removeLast() // the same pause goes on
                        anchors += Anchor(at, start + resume)
                    } else dec.stream(want)).iterator()
                    pending = null
                    continue
                }
                val o = out
                if (o == null) {
                    try {
                        outputFactory().also { it.open(dec.sampleRate, dec.channels); out = it }
                    } catch (e: Exception) {
                        fail(gen, PlayerError.OUTPUT_UNAVAILABLE)
                        return
                    }
                    continue // an open can be slow: check for a stop before the line starts
                }
                if (!started) {
                    o.start()
                    started = true
                }
                var p = pending
                if (p == null) {
                    if (!chunks.hasNext()) {
                        if (o.queuedFrames() > 0) {
                            publishPosition() // the last half second is still being heard
                            Thread.sleep(IDLE_MS)
                            continue
                        }
                        lock.withLock {
                            if (gen != generation || seekTarget != null) return@withLock
                            playing = false
                            _state.update { it.copy(status = PlayerStatus.ENDED, positionMs = dec.durationMs) }
                        }
                        continue
                    }
                    p = chunks.next()
                    pending = p
                    pendingOff = 0
                }
                val frames = p.size / dec.channels
                val n = o.write(p, pendingOff, frames - pendingOff)
                pendingOff += n
                written += n
                if (pendingOff == frames) pending = null
                publishPosition()
                if (n == 0 && frames > 0) Thread.sleep(IDLE_MS) // a full line; an empty chunk is a pause being left out: read on
            }
        } catch (e: InterruptedException) {
            return
        } catch (e: Exception) { // a decode failure mid-stream (DecodeException from AudioToolbox)
            fail(gen, PlayerError.DECODE_FAILED)
        } finally {
            try {
                out?.close()
            } finally {
                dec.close()
            }
        }
    }

    private fun fail(gen: Int, error: PlayerError) {
        lock.withLock {
            if (gen != generation) return
            playing = false
            _state.update { it.copy(status = PlayerStatus.ERROR, error = error) }
        }
    }

    companion object {
        const val MIN_SPEED = 0.75f
        const val MAX_SPEED = 2.0f
        /** The vault's extensions (C-11 `AudioSniffer.STORED_EXTS`, the single list) plus `.opus`, which [decodePathFor] routes by codec. */
        val SUPPORTED_EXTS: Set<String> = AudioSniffer.STORED_EXTS + "opus"
        private val SEEKABLE = setOf(PlayerStatus.READY, PlayerStatus.PLAYING, PlayerStatus.PAUSED, PlayerStatus.ENDED)
        private const val IDLE_MS = 5L
        private const val JOIN_MS = 2000L
    }
}
