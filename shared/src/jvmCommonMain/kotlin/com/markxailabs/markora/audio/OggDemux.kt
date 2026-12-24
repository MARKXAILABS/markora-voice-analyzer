package com.markxailabs.markora.audio

import java.io.DataInputStream
import java.io.EOFException
import java.nio.file.Files
import java.nio.file.Path

/**
 * Grouped Ogg (RFC 3533 §4): several logical streams interleaved page by page, all their BOS pages first.
 * Plaud's recordings group a non-audio stream (first packet "PLAUD.AI") with the Opus one. Android's Ogg
 * readers (Media3's OggExtractor and the platform's) never read a page's serial number, so they hand that
 * stream's packets to the Opus decoder, which fails (02-12). [OggOpusReader] keeps one serial itself, which
 * is why the Mac never needed this.
 */
object OggDemux {
    /**
     * When [src] is a grouped Ogg file with an Opus stream, writes that stream's pages to [dst] byte for byte
     * (headers, granules, sequence numbers and CRCs unchanged) and returns true. Any other file (one stream,
     * not Ogg, no Opus stream) returns false and writes nothing. Reading stops at the first byte that is not a
     * whole page; the vault has already verified every page of a stored file.
     */
    fun opusOnly(src: Path, dst: Path): Boolean =
        DataInputStream(Files.newInputStream(src).buffered()).use { input ->
            val bos = ArrayList<ByteArray>()
            var page = readPage(input)
            while (page != null && page[5].toInt() and 0x02 != 0) {
                bos += page
                page = readPage(input)
            }
            if (bos.size < 2) return false
            val head = bos.firstOrNull { startsWith(it, OPUS_HEAD) } ?: return false
            val serial = serial(head)
            Files.newOutputStream(dst).buffered().use { out -> // no-delete-allow: demux-copy-write
                out.write(head)
                while (page != null) {
                    if (serial(page) == serial) out.write(page)
                    page = readPage(input)
                }
            }
            true
        }

    private val OPUS_HEAD = "OpusHead".toByteArray(Charsets.US_ASCII)

    /** One whole page (header, lacing table, body), or null at the end of the file or on bytes that are not a page. */
    private fun readPage(input: DataInputStream): ByteArray? = try {
        val header = ByteArray(27)
        input.readFully(header)
        if (header[0] != 'O'.code.toByte() || header[1] != 'g'.code.toByte() || header[2] != 'g'.code.toByte() || header[3] != 'S'.code.toByte()) {
            null
        } else {
            val lacing = ByteArray(header[26].toInt() and 0xff)
            input.readFully(lacing)
            val body = ByteArray(lacing.sumOf { it.toInt() and 0xff })
            input.readFully(body)
            header + lacing + body
        }
    } catch (_: EOFException) {
        null
    }

    private fun serial(page: ByteArray): Int = (0..3).sumOf { (page[14 + it].toInt() and 0xff) shl (8 * it) }

    private fun startsWith(page: ByteArray, magic: ByteArray): Boolean {
        val body = 27 + (page[26].toInt() and 0xff)
        return page.size >= body + magic.size && magic.indices.all { page[body + it] == magic[it] }
    }
}
