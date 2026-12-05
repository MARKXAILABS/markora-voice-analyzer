package com.markxailabs.markora.desktop.player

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
 * every other file (Vorbis included) goes to AudioToolbox. 02-11's decode check reuses this choice.
 */
fun decodePathFor(path: Path): DecodePath {
    val ext = path.fileName.toString().substringAfterLast('.', "").lowercase()
    return if ((ext == "ogg" || ext == "opus") && firstPacketIsOpusHead(path)) DecodePath.CONCENTUS_OPUS
    else DecodePath.AUDIOTOOLBOX
}

fun openDecoder(path: Path): PcmDecoder = when (decodePathFor(path)) {
    DecodePath.CONCENTUS_OPUS -> OpusPlayer(path)
    DecodePath.AUDIOTOOLBOX -> AudioToolboxDecoder(path)
}

/** True when the file starts with an Ogg page whose first packet begins with `OpusHead` (RFC 7845 §5.1). */
private fun firstPacketIsOpusHead(path: Path): Boolean = RandomAccessFile(path.toFile(), "r").use { f ->
    val head = ByteArray(minOf(f.length(), 27L + 255 + 8).toInt())
    f.readFully(head)
    if (head.size < 27 || String(head, 0, 4, Charsets.ISO_8859_1) != "OggS") return false
    val start = 27 + (head[26].toInt() and 0xff)
    head.size >= start + 8 && String(head, start, 8, Charsets.ISO_8859_1) == "OpusHead"
}
