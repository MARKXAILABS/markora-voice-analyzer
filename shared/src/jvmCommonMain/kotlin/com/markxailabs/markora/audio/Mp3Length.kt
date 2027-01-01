package com.markxailabs.markora.audio

import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Path

/**
 * How long the MP3 at [path] plays, from its frame headers alone: 4 bytes are read per frame and nothing is decoded. Null
 * when there is no frame. It ends with the last whole frame.
 *
 * Bytes that are no frame are passed over. A walk that ended at the first of them would take a long recording with a few
 * broken bytes for a short one, and the limit would let it through.
 *
 * ponytail: the file is mapped as one piece, so it must be smaller than 2 GiB; a larger one is refused before anyone asks.
 */
internal fun mp3LengthMs(path: Path): Long? {
    val file = FileChannel.open(path).use { it.map(FileChannel.MapMode.READ_ONLY, 0, it.size()) }
    var at = afterId3(file)
    var inStep = false // the bytes before [at] were a frame, so this one needs no other proof than its header
    var ns = 0L
    while (at <= file.limit() - 4) {
        val frame = frameAt(file, at)
        if (frame == null) {
            inStep = false
            at++
            continue
        }
        val end = at + frame.bytes
        if (end > file.limit()) {
            if (inStep) break
            at++
            continue
        }
        if (inStep || end == file.limit() || frameAt(file, end) != null) {
            ns += frame.ns
            at = end
            inStep = true
        } else {
            at++ // four bytes that look like a header by chance
        }
    }
    return if (ns == 0L) null else ns / 1_000_000
}

private class Frame(val bytes: Int, val ns: Long)

/** In kbit/s by index, Layer III. Index 0 (a rate of its own) and 15 (forbidden) give no size. */
private val MPEG1_KBPS = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0)
private val MPEG2_KBPS = intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, 0)
private val MPEG1_HZ = intArrayOf(44_100, 48_000, 32_000, 0)

/** The Layer III frame whose header is at [at], or null. */
private fun frameAt(file: ByteBuffer, at: Int): Frame? {
    if (at > file.limit() - 4) return null
    val h = file.getInt(at)
    val version = h ushr 19 and 3 // 3 = MPEG-1, 2 = MPEG-2, 0 = MPEG-2.5
    if (h ushr 21 != 0x7FF || version == 1 || h ushr 17 and 3 != 1) return null
    val kbps = (if (version == 3) MPEG1_KBPS else MPEG2_KBPS)[h ushr 12 and 15]
    val hz = MPEG1_HZ[h ushr 10 and 3] shr (if (version == 3) 0 else if (version == 2) 1 else 2)
    if (kbps == 0 || hz == 0) return null
    val samples = if (version == 3) 1_152 else 576
    return Frame(samples / 8 * kbps * 1_000 / hz + (h ushr 9 and 1), samples * 1_000_000_000L / hz)
}

/** Where the sound may start: a picture in the tag before it can hold bytes that look like frames. */
private fun afterId3(file: ByteBuffer): Int {
    if (file.limit() < 10 || file.getInt(0) ushr 8 != 0x494433) return 0 // "ID3"
    val size = (6..9).fold(0) { sum, i -> sum shl 7 or (file.get(i).toInt() and 0x7F) }
    val footer = if (file.get(5).toInt() and 0x10 != 0) 10 else 0
    return 10 + size + footer
}
