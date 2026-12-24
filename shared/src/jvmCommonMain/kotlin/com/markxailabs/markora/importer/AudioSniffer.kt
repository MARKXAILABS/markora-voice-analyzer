package com.markxailabs.markora.importer

import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption

/** What the bytes are (C-11). Never derived from a MIME type or a file name (D-16). */
sealed interface Sniffed {
    /** A format the vault stores; [ext] is one of [AudioSniffer.STORED_EXTS]. */
    data class Audio(val ext: String, val mime: String) : Sniffed

    /** Recognised audio the app does not store: refused as UNSUPPORTED_FORMAT, not NOT_AUDIO. */
    data class Unsupported(val kind: UnsupportedKind) : Sniffed
}

enum class UnsupportedKind { FLAC, ADTS, WAV_CODEC, OGG_CODEC }

/**
 * The format of record by magic bytes (C-11, D-16). Reads at most the first [HEAD_BYTES]; the one exception is
 * an ID3 tag larger than that (cover art), whose end is read with one bounded 4-byte read in [sniff] (Path).
 */
object AudioSniffer {
    const val HEAD_BYTES = 64 * 1024

    /** The vault's extensions (C-04): the single list. desktopApp's `DesktopPlayer.SUPPORTED_EXTS` copies it plus `opus`. */
    val STORED_EXTS: Set<String> = setOf("ogg", "mp3", "m4a", "wav")

    /** [head] = the first bytes of the file (up to [HEAD_BYTES]); [size] = the whole length. */
    fun sniff(head: ByteArray, size: Long): Sniffed? = sniff(head, size) { off -> head.slice(off, 4) }

    /** Reads the head of [file] (and, for an oversized ID3 tag, 4 bytes at the tag's end). */
    fun sniff(file: Path): Sniffed? {
        val size = Files.size(file)
        FileChannel.open(file, StandardOpenOption.READ).use { ch ->
            val head = read(ch, 0, minOf(size, HEAD_BYTES.toLong()).toInt())
            return sniff(head, size) { off -> if (off + 4 <= size) read(ch, off, 4) else null }
        }
    }

    private fun sniff(head: ByteArray, size: Long, at: (Long) -> ByteArray?): Sniffed? {
        if (size == 0L || head.isEmpty()) return null
        return when {
            head.ascii(0, "OggS") -> ogg(head)
            head.ascii(0, "ID3") -> id3(head, size, at)
            head.ascii(0, "fLaC") -> Sniffed.Unsupported(UnsupportedKind.FLAC)
            adts(head) -> Sniffed.Unsupported(UnsupportedKind.ADTS)
            mpegFrame(head, 0) -> MP3
            head.ascii(4, "ftyp") -> mp4(head)
            (head.ascii(0, "RIFF") || head.ascii(0, "RF64")) && head.ascii(8, "WAVE") -> wav(head)
            else -> null
        }
    }

    /** ADTS AAC: the same 12 sync bits as MPEG audio but layer bits `00` (reserved in MPEG audio). */
    private fun adts(b: ByteArray): Boolean =
        b.size >= 2 && b[0].toInt() and 0xff == 0xff && b[1].toInt() and 0xf6 == 0xf0

    /** ISO BMFF: an `ftyp` box whose major or a compatible brand is audio-capable (C-11). */
    private fun mp4(head: ByteArray): Sniffed? {
        val boxSize = minOf(head.u32be(0), head.size.toLong()).toInt()
        if (boxSize < 16) return null
        val brands = (listOf(8) + (16 until boxSize - 3 step 4)).map { String(head, it, 4, Charsets.ISO_8859_1) }
        return if (brands.any { it in MP4_AUDIO_BRANDS }) M4A else null
    }

    /** RIFF/RF64 WAVE: walk the chunks to `fmt `; PCM (1), IEEE float (3), or EXTENSIBLE wrapping either. */
    private fun wav(head: ByteArray): Sniffed? {
        var off = 12
        while (off + 8 <= head.size) {
            val len = head.u32le(off + 4)
            if (head.ascii(off, "fmt ")) {
                if (len < 16 || off + 10 > head.size) return null
                var tag = head.u16le(off + 8)
                if (tag == 0xfffe) {
                    if (len < 40 || off + 34 > head.size) return null
                    tag = head.u16le(off + 32) // SubFormat GUID's first two bytes
                }
                return if (tag == 1 || tag == 3) WAV else Sniffed.Unsupported(UnsupportedKind.WAV_CODEC)
            }
            val next = off + 8L + len + (len and 1) // Long: a u32 length wraps an Int and would stall the walk
            if (next > head.size) return null
            off = next.toInt()
        }
        return null
    }

    /** Ogg page 0 (RFC 3533): 27-byte header, `segments` lacing bytes, then the first packet. */
    private fun ogg(head: ByteArray): Sniffed? {
        if (head.size < 27) return null
        val packet = 27 + (head[26].toInt() and 0xff)
        return when {
            head.ascii(packet, "OpusHead") -> OGG
            head.size > packet && head[packet].toInt() == 1 && head.ascii(packet + 1, "vorbis") -> OGG
            head.size > packet -> Sniffed.Unsupported(UnsupportedKind.OGG_CODEC) // Ogg FLAC, Speex, ...
            else -> null
        }
    }

    /** ID3v2: 10-byte header, synchsafe size, +10 for a footer; an MPEG audio frame must follow. */
    private fun id3(head: ByteArray, size: Long, at: (Long) -> ByteArray?): Sniffed? {
        if (head.size < 10) return null
        val synchsafe = (6..9).fold(0L) { acc, i ->
            val b = head[i].toInt() and 0xff
            if (b and 0x80 != 0) return null
            (acc shl 7) or b.toLong()
        }
        val footer = if (head[5].toInt() and 0x10 != 0) 10 else 0
        val frame = 10 + synchsafe + footer
        if (frame + 4 > size) return null
        val bytes = at(frame) ?: return null
        return if (mpegFrame(bytes, 0)) MP3 else null
    }

    /** MPEG audio frame header: 11 sync bits, version not reserved, Layer III, bitrate not 0/15, rate not 3. */
    private fun mpegFrame(b: ByteArray, off: Int): Boolean {
        if (b.size < off + 4) return false
        val b1 = b[off + 1].toInt() and 0xff
        val b2 = b[off + 2].toInt() and 0xff
        if (b[off].toInt() and 0xff != 0xff || b1 and 0xe0 != 0xe0) return false
        val version = (b1 shr 3) and 3
        val layer = (b1 shr 1) and 3
        val bitrate = (b2 shr 4) and 0xf
        val rate = (b2 shr 2) and 3
        return version != 1 && layer == 1 && bitrate != 0 && bitrate != 15 && rate != 3
    }

    private fun ByteArray.ascii(off: Int, s: String): Boolean =
        off >= 0 && size >= off + s.length && s.indices.all { this[off + it] == s[it].code.toByte() }

    private fun ByteArray.u16le(off: Int): Int = (this[off].toInt() and 0xff) or ((this[off + 1].toInt() and 0xff) shl 8)

    private fun ByteArray.u32le(off: Int): Long = (0..3).fold(0L) { acc, i -> acc or ((this[off + i].toLong() and 0xff) shl (8 * i)) }

    private fun ByteArray.u32be(off: Int): Long =
        if (size < off + 4) 0 else (0..3).fold(0L) { acc, i -> (acc shl 8) or (this[off + i].toLong() and 0xff) }

    private fun ByteArray.slice(off: Long, n: Int): ByteArray? =
        if (off < 0 || off + n > size) null else copyOfRange(off.toInt(), off.toInt() + n)

    private fun read(ch: FileChannel, off: Long, n: Int): ByteArray {
        val buf = ByteBuffer.allocate(n)
        while (buf.hasRemaining() && ch.read(buf, off + buf.position()) >= 0) Unit
        return buf.array().copyOf(buf.position())
    }

    private val OGG = Sniffed.Audio("ogg", "audio/ogg")
    private val MP3 = Sniffed.Audio("mp3", "audio/mpeg")
    private val M4A = Sniffed.Audio("m4a", "audio/mp4")
    private val WAV = Sniffed.Audio("wav", "audio/wav")
    private val MP4_AUDIO_BRANDS = setOf("M4A ", "M4B ", "mp42", "mp41", "isom")
}
