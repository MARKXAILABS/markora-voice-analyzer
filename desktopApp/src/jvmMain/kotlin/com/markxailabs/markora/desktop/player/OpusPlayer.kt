package com.markxailabs.markora.desktop.player

import com.markxailabs.markora.audio.OggOpusReader
import org.concentus.OpusDecoder
import org.concentus.OpusException
import sonic.Sonic
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import kotlin.concurrent.thread
import kotlin.math.roundToLong

/**
 * Desktop Opus player (D-25): Concentus decode over [OggOpusReader], Sonic speed, javax.sound output.
 *
 * Timeline: output sample 0 is the first sample after the pre-skip; the last is trimmed to the final
 * granule (RFC 7845 end trimming). PCM is 48 kHz, 16-bit, interleaved.
 */
class OpusPlayer(path: Path) : PcmDecoder {
    data class DecodeStats(val samples: Long, val seconds: Double, val truncated: Boolean)

    private val reader = OggOpusReader(path)
    override val sampleRate: Int get() = RATE
    override val channels: Int get() = reader.channels

    /** Granule of output sample 0. */
    private val base = reader.startGranule + reader.preSkip
    private val end = reader.lastGranule

    /** Samples per channel on the output timeline. */
    val totalSamples: Long = maxOf(0L, end - base)
    override val totalFrames: Long get() = totalSamples
    val durationSeconds: Double get() = totalSamples / RATE.toDouble()

    private var packets: Iterator<OggOpusReader.Packet> = emptyList<OggOpusReader.Packet>().iterator()
    private var decoder = OpusDecoder(RATE, channels)
    private val frame = ShortArray(MAX_FRAME * channels)
    private var pos = 0L // granule of the next decoded sample
    private var emitFrom = 0L // granule of the first sample read() may return

    init {
        position(base)
    }

    /** Places the cursor so the next [read] starts at granule [target]. Returns that granule. */
    private fun position(target: Long): Long {
        val g = target.coerceIn(base, maxOf(base, end))
        val preroll = maxOf(reader.startGranule, g - PREROLL)
        // Last page whose end granule is <= preroll: packets completing on it end before the preroll.
        var lo = 0
        var hi = reader.pages.size - 1
        var page = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val gr = granuleAtOrBefore(mid)
            if (gr in 0..preroll) { page = mid; lo = mid + 1 } else if (gr < 0) lo = mid + 1 else hi = mid - 1
        }
        while (page >= 0 && reader.pages[page].granule < 0) page-- // anchor on the page that carries the granule
        val seq = reader.packets(maxOf(page, 0)).iterator()
        pos = if (page >= 0) reader.pages[page].granule else reader.startGranule
        decoder = OpusDecoder(RATE, channels)
        // Skip without decoding: packets that complete on the anchor page, then whole packets before the preroll.
        val pending = ArrayList<OggOpusReader.Packet>(1)
        while (seq.hasNext()) {
            val pk = seq.next()
            if (page >= 0 && pk.pageIndex == page) continue
            val n = OggOpusReader.samplesIn(pk.data)
            if (pos + n <= preroll) { pos += n; continue }
            pending += pk
            break
        }
        packets = (pending.asSequence() + seq.asSequence()).iterator()
        emitFrom = g
        return g
    }

    /** Granule of page [i], or of the nearest earlier page that has one (-1 if none). */
    private fun granuleAtOrBefore(i: Int): Long {
        var j = i
        while (j >= 0 && reader.pages[j].granule < 0) j--
        return if (j < 0) -1 else reader.pages[j].granule
    }

    /**
     * Next chunk of interleaved PCM from the cursor, or null at the end of the stream. Never throws for a
     * malformed packet (WR-06): an empty or unparseable one is skipped (0 samples, as in [position]); one
     * that parses but fails to decode is concealed (PLC) for exactly its own duration.
     */
    override fun read(): ShortArray? {
        while (packets.hasNext()) {
            val pk = packets.next()
            val n = OggOpusReader.samplesIn(pk.data)
            if (n == 0) continue
            try {
                decoder.decode(pk.data, 0, pk.data.size, frame, 0, n, false)
            } catch (e: OpusException) {
                conceal(n)
            }
            val from = maxOf(pos, emitFrom)
            val to = minOf(pos + n, end)
            val start = pos
            pos += n
            if (to > from) return frame.copyOfRange(((from - start) * channels).toInt(), ((to - start) * channels).toInt())
            if (pos >= end) return null
        }
        return null
    }

    private fun conceal(n: Int) {
        try {
            decoder.decode(null, 0, 0, frame, 0, n, false)
        } catch (e: OpusException) {
            frame.fill(0, 0, n * channels) // silence if even PLC fails
        }
    }

    /**
     * Moves the cursor to [seconds] (clamped to the stream): page-index binary search, decoding starts
     * 80 ms early for decoder convergence and is discarded up to the exact sample. Returns the time of
     * the first sample the next [read] returns.
     */
    fun seekTo(seconds: Double): Double =
        (position(base + (seconds * RATE).roundToLong()) - base) / RATE.toDouble()

    override fun seekToFrame(frame: Long): Long = position(base + frame) - base

    /**
     * PCM from the cursor time-stretched by Sonic at [speed] with pitch kept (pitch 1.0), as interleaved
     * 16-bit chunks. Reads at most [inputSeconds] of source audio.
     */
    fun stream(speed: Float, inputSeconds: Double = Double.POSITIVE_INFINITY): Sequence<ShortArray> = sequence {
        val sonic = Sonic(RATE, channels).apply { setSpeed(speed); setPitch(1.0f) }
        val out = ShortArray(OUT_CHUNK * channels)
        fun drain(): List<ShortArray> {
            val chunks = ArrayList<ShortArray>()
            while (sonic.samplesAvailable() > 0) {
                val n = sonic.readShortFromStream(out, OUT_CHUNK)
                if (n <= 0) break
                chunks += out.copyOf(n * channels)
            }
            return chunks
        }
        var left = if (inputSeconds.isInfinite()) Long.MAX_VALUE else (inputSeconds * RATE).toLong()
        while (left > 0) {
            var pcm = read() ?: break
            if (pcm.size / channels > left) pcm = pcm.copyOf((left * channels).toInt())
            left -= pcm.size / channels
            sonic.writeShortToStream(pcm, pcm.size / channels)
            yieldAll(drain())
        }
        sonic.flushStream()
        yieldAll(drain())
    }

    data class PlayStats(val seconds: Double, val wallS: Double, val underruns: Int)

    /**
     * Plays [seconds] of output from the cursor at [speed] through a `SourceDataLine` (48 kHz, 16-bit,
     * signed, little-endian) on a background thread. An underrun is a write that finds the line's
     * buffer empty after the first second. Do not use this player from another thread until it completes.
     */
    fun play(speed: Float, seconds: Double): CompletableFuture<PlayStats> {
        val result = CompletableFuture<PlayStats>()
        thread(name = "opus-play", isDaemon = true) {
            try {
                result.complete(playBlocking(speed, seconds))
            } catch (e: Throwable) {
                result.completeExceptionally(e)
            }
        }
        return result
    }

    private fun playBlocking(speed: Float, seconds: Double): PlayStats {
        val format = AudioFormat(RATE.toFloat(), 16, channels, true, false)
        val line = AudioSystem.getSourceDataLine(format)
        line.open(format, RATE * 2 * channels / 2) // 0.5 s buffer
        val t0 = System.nanoTime()
        var written = 0L
        var underruns = 0
        val limit = (seconds * RATE).toLong()
        try {
            line.start()
            var bytes = ByteArray(0)
            for (chunk in stream(speed)) {
                if (written >= limit) break
                if (written >= RATE && line.available() == line.bufferSize) underruns++
                if (bytes.size < chunk.size * 2) bytes = ByteArray(chunk.size * 2)
                for (i in chunk.indices) {
                    bytes[2 * i] = chunk[i].toInt().toByte()
                    bytes[2 * i + 1] = (chunk[i].toInt() shr 8).toByte()
                }
                line.write(bytes, 0, chunk.size * 2)
                written += chunk.size / channels
            }
            line.drain()
        } finally {
            line.close()
        }
        return PlayStats(written / RATE.toDouble(), (System.nanoTime() - t0) / 1e9, underruns)
    }

    /** Decodes the whole stream from the start and counts output samples per channel. */
    fun decodeAll(): DecodeStats {
        position(base)
        var n = 0L
        while (true) n += (read() ?: break).size / channels
        return DecodeStats(n, n / RATE.toDouble(), reader.truncated)
    }

    override fun close() = reader.close()

    companion object {
        const val RATE = 48000
        private const val MAX_FRAME = 5760 // 120 ms at 48 kHz, Opus maximum
        private const val PREROLL = 3840L // 80 ms of decoder convergence before a seek target
        private const val OUT_CHUNK = 4096 // stretched samples per channel per yielded chunk
    }
}
