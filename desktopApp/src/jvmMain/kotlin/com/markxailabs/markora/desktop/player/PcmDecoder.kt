package com.markxailabs.markora.desktop.player

import com.markxailabs.markora.player.Kept
import com.markxailabs.markora.player.SilenceRule
import sonic.Sonic
import java.io.Closeable
import java.io.RandomAccessFile
import java.nio.file.Path

/** One decoded audio stream as interleaved signed 16-bit PCM (D-21 `PcmSource`). */
interface PcmDecoder : Closeable {
    val sampleRate: Int
    val channels: Int

    /** Frames (samples per channel) on the output timeline. */
    val totalFrames: Long
    val durationMs: Long get() = totalFrames * 1000 / sampleRate

    /** Next chunk of interleaved PCM from the cursor, or null at the end of the stream. */
    fun read(): ShortArray?

    /** Moves the cursor so the next [read] starts at [frame] (clamped). Returns that frame. */
    fun seekToFrame(frame: Long): Long

    fun seekMs(ms: Long): Long = seekToFrame(ms * sampleRate / 1000) * 1000 / sampleRate
}

/** The two decode paths (D-21 item 3). Named so tests and the AUDIOCHECK line can say which one ran. */
enum class DecodePath { CONCENTUS_OPUS, AUDIOTOOLBOX }

/**
 * Routing by the vault extension (C-11 ext) plus the codec inside an Ogg container: Opus and Vorbis are
 * both stored as `.ogg`, so `ogg`/`opus` files go to Concentus only when the first packet is `OpusHead`;
 * every other file (Vorbis included) goes to AudioToolbox. [ext] defaults to the file name's extension; the
 * decode check (02-11) passes the sniffed one, because a staging file is named `.part` (C-11).
 */
fun decodePathFor(path: Path, ext: String = extOf(path)): DecodePath =
    if ((ext == "ogg" || ext == "opus") && firstPacketIsOpusHead(path)) DecodePath.CONCENTUS_OPUS
    else DecodePath.AUDIOTOOLBOX

fun openDecoder(path: Path, ext: String = extOf(path)): PcmDecoder = when (decodePathFor(path, ext)) {
    DecodePath.CONCENTUS_OPUS -> OpusDecoder(path)
    DecodePath.AUDIOTOOLBOX -> AudioToolboxDecoder(path) // AudioFile detects the container from the bytes (a `.part` name too)
}

private fun extOf(path: Path): String = path.fileName.toString().substringAfterLast('.', "").lowercase()

/** True when the file starts with an Ogg page whose first packet begins with `OpusHead` (RFC 7845 §5.1). */
private fun firstPacketIsOpusHead(path: Path): Boolean = RandomAccessFile(path.toFile(), "r").use { f ->
    val head = ByteArray(minOf(f.length(), 27L + 255 + 8).toInt())
    f.readFully(head)
    if (head.size < 27 || String(head, 0, 4, Charsets.ISO_8859_1) != "OggS") return false
    val start = 27 + (head[26].toInt() and 0xff)
    head.size >= start + 8 && String(head, start, 8, Charsets.ISO_8859_1) == "OpusHead"
}

/**
 * PCM from the cursor time-stretched by Sonic at [speed] with pitch kept (pitch 1.0), as interleaved 16-bit
 * chunks. Reads at most [inputSeconds] of source audio. (Moved from the Phase-1 OpusPlayer, any rate now.)
 *
 * With [onSkip], long pauses are left out ([SilenceRule], D-18). It is called for each piece left out, after every
 * frame before it was yielded: output frame `at` is where the sound goes on from source frame `resume`, both counted
 * from the start of this stream. A chunk can then be empty: a long silence gives nothing to play, and the caller must
 * get the chance to stop between two reads.
 */
fun PcmDecoder.stream(
    speed: Float,
    inputSeconds: Double = Double.POSITIVE_INFINITY,
    onSkip: ((at: Long, resume: Long) -> Unit)? = null,
): Sequence<ShortArray> = sequence {
    val sonic = Sonic(sampleRate, channels).apply { setSpeed(speed); setPitch(1.0f) }
    val out = ShortArray(OUT_CHUNK * channels)
    val rule = if (onSkip != null) SilenceRule(sampleRate, channels) else null
    var held = ShortArray(0) // read, and not yet decided by the rule
    var yielded = 0L
    var inSonic = false
    fun drain(): List<ShortArray> {
        val chunks = ArrayList<ShortArray>()
        while (sonic.samplesAvailable() > 0) {
            val n = sonic.readShortFromStream(out, OUT_CHUNK)
            if (n <= 0) break
            chunks += out.copyOf(n * channels)
        }
        return chunks
    }
    suspend fun SequenceScope<ShortArray>.playKept(kept: Kept) {
        var used = 0
        for (r in kept.ranges) {
            val samples = ((r.until - r.from) * channels).toInt()
            if (r.play) {
                sonic.writeShortToStream(held.copyOfRange(used, used + samples), samples / channels)
                inSonic = true
            } else if (inSonic) { // Sonic rounds and holds back up to 31 ms: emptied here, inside a pause, the skip lands on an exact frame
                sonic.flushStream()
                inSonic = false
            }
            used += samples
            for (chunk in drain()) {
                yielded += chunk.size / channels
                yield(chunk)
            }
            if (!r.play) onSkip?.invoke(yielded, r.until)
        }
        held = held.copyOfRange(used, held.size)
        yield(NOTHING)
    }
    var left = if (inputSeconds.isInfinite()) Long.MAX_VALUE else (inputSeconds * sampleRate).toLong()
    while (left > 0) {
        var pcm = read() ?: break
        if (pcm.size / channels > left) pcm = pcm.copyOf((left * channels).toInt())
        left -= pcm.size / channels
        if (rule != null) {
            held += pcm
            playKept(rule.feed(pcm, pcm.size / channels))
        } else {
            sonic.writeShortToStream(pcm, pcm.size / channels)
            yieldAll(drain())
        }
    }
    if (rule != null) playKept(rule.finish())
    sonic.flushStream()
    yieldAll(drain())
}

private const val OUT_CHUNK = 4096 // stretched frames per yielded chunk
private val NOTHING = ShortArray(0)
