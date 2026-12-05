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
        if (head.ascii(0, "OggS")) return ogg(head)
        if (head.ascii(0, "ID3")) return id3(head, size, at)
        if (mpegFrame(head, 0)) return MP3
        return null
    }

    /** Ogg page 0 (RFC 3533): 27-byte header, `segments` lacing bytes, then the first packet. */
    private fun ogg(head: ByteArray): Sniffed? {
        if (head.size < 27) return null
        val packet = 27 + (head[26].toInt() and 0xff)
        return when {
            head.ascii(packet, "OpusHead") -> OGG
            head.size > packet && head[packet].toInt() == 1 && head.ascii(packet + 1, "vorbis") -> OGG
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

    private fun ByteArray.slice(off: Long, n: Int): ByteArray? =
        if (off < 0 || off + n > size) null else copyOfRange(off.toInt(), off.toInt() + n)

    private fun read(ch: FileChannel, off: Long, n: Int): ByteArray {
        val buf = ByteBuffer.allocate(n)
        while (buf.hasRemaining() && ch.read(buf, off + buf.position()) >= 0) Unit
        return buf.array().copyOf(buf.position())
    }

    private val OGG = Sniffed.Audio("ogg", "audio/ogg")
    private val MP3 = Sniffed.Audio("mp3", "audio/mpeg")
}
