package com.markxailabs.markora.desktop.player

import com.markxailabs.markora.audio.OggOpusReader
import org.concentus.OpusDecoder as ConcentusDecoder
import org.concentus.OpusException
import java.nio.file.Path
import kotlin.math.roundToLong

/**
 * Desktop Opus decoder (D-25, split from the Phase-1 OpusPlayer in 02-05): Concentus decode and seek over
 * [OggOpusReader]. Speed and output live in [DesktopPlayer] (Sonic via [stream], javax.sound line).
 *
 * Timeline: output sample 0 is the first sample after the pre-skip; the last is trimmed to the final
 * granule (RFC 7845 end trimming). PCM is 48 kHz, 16-bit, interleaved.
 */
class OpusDecoder(path: Path) : PcmDecoder {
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
    private var decoder = ConcentusDecoder(RATE, channels)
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
        decoder = ConcentusDecoder(RATE, channels)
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
            if (!decode(pk.data, n) && !decode(null, n)) frame.fill(0, 0, n * channels) // silence if even PLC fails
            val from = maxOf(pos, emitFrom)
            val to = minOf(pos + n, end)
            val start = pos
            pos += n
            if (to > from) return frame.copyOfRange(((from - start) * channels).toInt(), ((to - start) * channels).toInt())
            if (pos >= end) return null
        }
        return null
    }

    /**
     * One packet (null = conceal a lost one) into [frame]; false when Concentus cannot. Besides [OpusException] a
     * malformed packet can trip its internal asserts (`AssertionError`, an Error no caller catches) or an index
     * check half-way through a frame: the decoder's state is then unknown, so a new one takes over.
     */
    private fun decode(packet: ByteArray?, n: Int): Boolean = try {
        decoder.decode(packet, 0, packet?.size ?: 0, frame, 0, n, false)
        true
    } catch (e: OpusException) {
        false
    } catch (e: RuntimeException) {
        decoder = ConcentusDecoder(RATE, channels)
        false
    } catch (e: AssertionError) {
        decoder = ConcentusDecoder(RATE, channels)
        false
    }

    /**
     * Moves the cursor to [seconds] (clamped to the stream): page-index binary search, decoding starts
     * 80 ms early for decoder convergence and is discarded up to the exact sample. Returns the time of
     * the first sample the next [read] returns.
     */
    fun seekTo(seconds: Double): Double =
        (position(base + (seconds * RATE).roundToLong()) - base) / RATE.toDouble()

    override fun seekToFrame(frame: Long): Long = position(base + frame) - base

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
    }
}
