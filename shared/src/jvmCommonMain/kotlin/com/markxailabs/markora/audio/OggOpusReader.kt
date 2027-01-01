package com.markxailabs.markora.audio

import java.io.Closeable
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.Path

/**
 * Minimal Ogg (RFC 3533) demuxer for one Opus logical stream (RFC 7845).
 *
 * The constructor makes one pass over the file: it parses OpusHead and OpusTags and builds a page
 * index (byte offset, granule) without decoding audio. Every page's CRC is verified. A page that is
 * cut short or fails its CRC ends the index and sets [truncated]; it never throws for that (T-08-02).
 * Granule positions are in 48 kHz samples and include the pre-skip.
 */
class OggOpusReader(path: Path) : Closeable {
    /** [samples] is the audio in the packets that begin on it. */
    class Page(val offset: Long, val granule: Long, val headerType: Int, val lacing: IntArray, val dataOffset: Long, internal val samples: Int)

    /** A sound Ogg file that holds something else, Vorbis for example. Every other [IOException] is about a damaged or odd Opus file. */
    class NotOpus : IOException("no stream starts with OpusHead")

    /** One Opus packet and the index (into [pages]) of the page it completes on. */
    class Packet(val data: ByteArray, val pageIndex: Int)

    private val file = RandomAccessFile(path.toFile(), "r")

    val channels: Int
    val preSkip: Int

    /** Sample rate of the sound before it was encoded, as OpusHead says. Informative: Opus always counts in 48 kHz. */
    val inputRate: Int

    /** OpusHead's output gain in 1/256 dB, signed. A decoder applies it, so a rebuilt file must carry it. */
    val outputGain: Int

    /** Audio pages of the Opus stream, in file order (header pages excluded). */
    val pages: List<Page>

    /** True when the stream ends without an end-of-stream page, or a page is cut short or fails its CRC. */
    val truncated: Boolean

    /** Granule of the first audio sample (normally 0): first granule page minus the samples completed on it. */
    val startGranule: Long

    /** Granule at the end of the last page that completes a packet, or [startGranule] if there is none. */
    val lastGranule: Long

    init {
        try {
            val all = ArrayList<Page>()
            var serial: Int? = null // no number can stand for "none": all 32 bits are legal
            var cut = false
            var eos = false
            var pos = 0L
            val len = file.length()
            while (pos < len) {
                val page = readPage(pos, len)
                if (page == null) { cut = true; break }
                val (p, pageSerial, pageEnd) = page
                // Grouped streams all begin before any other page (RFC 3533 §4): take the first that is Opus.
                if (serial == null) {
                    if (isOpusHead(pageData(p))) serial = pageSerial
                    else if (p.headerType and 0x02 == 0) throw NotOpus()
                }
                if (pageSerial == serial) {
                    all += p
                    if (p.headerType and 0x04 != 0) { eos = true; pos = pageEnd; break }
                }
                pos = pageEnd
            }
            if (all.size < 2) throw IOException("not an Ogg Opus file: missing OpusHead/OpusTags pages")
            val head = pageData(all[0])
            if (head.size < 19) throw IOException("OpusHead is cut short")
            channels = head[9].toInt() and 0xff
            preSkip = (head[10].toInt() and 0xff) or ((head[11].toInt() and 0xff) shl 8)
            inputRate = le32(head, 12)
            outputGain = (head[16].toInt() and 0xff) or (head[17].toInt() shl 8)
            val mapping = head[18].toInt() and 0xff
            if (channels !in 1..2 || mapping != 0) throw IOException("unsupported channel layout: $channels channels, mapping family $mapping")
            // OpusTags may span pages: audio starts on the page after the one where the tags packet ends.
            var firstAudio = 1
            while (firstAudio < all.size && (all[firstAudio].lacing.isEmpty() || all[firstAudio].lacing.last() == 255)) firstAudio++
            firstAudio++
            pages = all.subList(minOf(firstAudio, all.size), all.size).toList()
            truncated = cut || !eos
            startGranule = computeStartGranule()
            lastGranule = pages.lastOrNull { it.granule >= 0 }?.granule ?: startGranule
        } catch (e: Throwable) {
            file.close()
            throw e
        }
    }

    /** Parses the page at [pos]; null when the page is cut short or its CRC does not match. */
    private fun readPage(pos: Long, len: Long): Triple<Page, Int, Long>? {
        if (len - pos < 27) return null
        val header = ByteArray(27)
        file.seek(pos)
        file.readFully(header)
        if (header[0] != 'O'.code.toByte() || header[1] != 'g'.code.toByte() ||
            header[2] != 'g'.code.toByte() || header[3] != 'S'.code.toByte()
        ) return null
        val nSeg = header[26].toInt() and 0xff
        if (len - pos < 27L + nSeg) return null
        val segTable = ByteArray(nSeg)
        file.readFully(segTable)
        val lacing = IntArray(nSeg) { segTable[it].toInt() and 0xff }
        val dataLen = lacing.sum()
        if (len - pos < 27L + nSeg + dataLen) return null
        val data = ByteArray(dataLen)
        file.readFully(data)
        val stored = le32(header, 22)
        header[22] = 0; header[23] = 0; header[24] = 0; header[25] = 0
        var crc = crc(0, header)
        crc = crc(crc, segTable)
        crc = crc(crc, data)
        if (crc != stored) return null
        var samples = 0
        var off = 0
        var begins = header[5].toInt() and 0x01 == 0
        for (l in lacing) {
            if (begins) samples += opusPacketSamples(data.copyOfRange(off, off + minOf(l, 2))) // it looks at no more than two bytes
            begins = l < 255
            off += l
        }
        val page = Page(pos, le64(header, 6), header[5].toInt() and 0xff, lacing, pos + 27 + nSeg, samples)
        return Triple(page, le32(header, 14), pos + 27 + nSeg + dataLen)
    }

    private fun isOpusHead(data: ByteArray): Boolean = data.size >= 8 && String(data, 0, 8, Charsets.US_ASCII) == "OpusHead"

    /** Pages read so far, for the test that counts them. The index of the constructor is not in it. */
    internal var pagesRead = 0
        private set

    private fun pageData(p: Page): ByteArray {
        pagesRead++
        val data = ByteArray(p.lacing.sum())
        file.seek(p.dataOffset)
        file.readFully(data)
        return data
    }

    /**
     * Packets starting at [fromPage]. A packet continued from an earlier page is dropped (its start
     * is not in range). A packet whose page is missing (truncation) is never yielded.
     */
    fun packets(fromPage: Int = 0): Sequence<Packet> = sequence {
        var buf = ByteArray(0)
        var size = 0
        var skipping = fromPage < pages.size && pages[fromPage].headerType and 0x01 != 0
        for (i in fromPage until pages.size) {
            val p = pages[i]
            val data = pageData(p)
            var off = 0
            for (l in p.lacing) {
                if (!skipping) {
                    if (size + l > MAX_PACKET) throw IOException("Opus packet larger than $MAX_PACKET bytes")
                    if (size + l > buf.size) buf = buf.copyOf(maxOf(size + l, buf.size * 2))
                    System.arraycopy(data, off, buf, size, l)
                    size += l
                }
                off += l
                if (l < 255) {
                    if (!skipping) yield(Packet(buf.copyOf(size), i))
                    skipping = false
                    size = 0
                }
            }
        }
    }

    /** The pages that a packet ends on; only their granules say a time (RFC 3533 §6). */
    private val timed: IntArray = pages.indices.filter { i -> pages[i].granule >= 0 && pages[i].lacing.any { it < 255 } }.toIntArray()

    /** The audio that the packets hold. Less than the granules say when some of it is missing. */
    val heldSamples: Long = pages.sumOf { it.samples.toLong() }

    /** False when the granules go backwards somewhere: then nothing can be found by search. */
    val inOrder: Boolean = (1 until timed.size).all { pages[timed[it - 1]].granule <= pages[timed[it]].granule }

    /** The last page whose packets all end by [granule], found by binary search; -1 if none does, or not [inOrder]. */
    fun lastPageEndingBy(granule: Long): Int {
        if (!inOrder) return -1
        var low = 0
        var high = timed.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (pages[timed[mid]].granule <= granule) low = mid + 1 else high = mid
        }
        return if (low == 0) -1 else timed[low - 1]
    }

    private fun computeStartGranule(): Long {
        val first = pages.indexOfFirst { it.granule >= 0 }
        if (first < 0) return 0
        var samples = 0L
        for (pk in packets(0)) {
            if (pk.pageIndex > first) break
            if (pk.pageIndex == first) samples += samplesIn(pk.data)
        }
        return maxOf(0L, pages[first].granule - samples)
    }

    override fun close() = file.close()

    /**
     * Result of [scanPages]: [pages] whose CRC passed, [crcFailures] pages that failed their CRC or were cut
     * short (plus 1 for bytes after the last good page that are not a page), whether the last page carries
     * end-of-stream, and the first packet's magic (`OpusHead`, `\u0001vorbis`, …, up to 8 bytes as Latin-1).
     */
    data class OggPageScan(val pages: Int, val crcFailures: Int, val lastPageEos: Boolean, val firstPacketMagic: String?) {
        val intact: Boolean get() = pages > 0 && crcFailures == 0 && lastPageEos
    }

    companion object {
        /**
         * Codec-agnostic Ogg page walk (C-04, D-13): checks every page's CRC and whether the stream ends with an
         * EOS page; reads no codec header, so Vorbis (or any other Ogg codec) is checked like Opus. A page that
         * fails its CRC is counted and skipped by its declared length; a cut page or non-page bytes end the walk.
         */
        fun scanPages(path: Path): OggPageScan = RandomAccessFile(path.toFile(), "r").use { f ->
            val len = f.length()
            var pos = 0L
            var pages = 0
            var failures = 0
            var lastEos = false
            var magic: String? = null
            val header = ByteArray(27)
            while (pos < len) {
                if (len - pos < 27) { failures++; lastEos = false; break }
                f.seek(pos)
                f.readFully(header)
                if (header[0] != 'O'.code.toByte() || header[1] != 'g'.code.toByte() ||
                    header[2] != 'g'.code.toByte() || header[3] != 'S'.code.toByte()
                ) { failures++; lastEos = false; break }
                val nSeg = header[26].toInt() and 0xff
                if (len - pos < 27L + nSeg) { failures++; lastEos = false; break }
                val segTable = ByteArray(nSeg)
                f.readFully(segTable)
                val dataLen = segTable.sumOf { it.toInt() and 0xff }
                if (len - pos < 27L + nSeg + dataLen) { failures++; lastEos = false; break }
                val data = ByteArray(dataLen)
                f.readFully(data)
                val stored = le32(header, 22)
                header[22] = 0; header[23] = 0; header[24] = 0; header[25] = 0
                val ok = crc(crc(crc(0, header), segTable), data) == stored
                if (ok) pages++ else failures++
                if (pages + failures == 1 && ok) magic = String(data, 0, minOf(8, data.size), Charsets.ISO_8859_1) // first page only
                lastEos = ok && (header[5].toInt() and 0x04) != 0
                pos += 27L + nSeg + dataLen
            }
            OggPageScan(pages, failures, lastEos, magic)
        }

        /** Opus caps a packet at 120 ms of 1275-byte frames; anything past this is corrupt input. */
        private const val MAX_PACKET = 1 shl 17

        /**
         * Samples per channel at 48 kHz that [packet] puts on the timeline. 0 for an empty packet and for
         * an invalid one (a short code-3 packet, zero frames, or over 120 ms): such packets are skipped
         * everywhere, so seek arithmetic and decoding agree (WR-06).
         */
        fun samplesIn(packet: ByteArray): Int = opusPacketSamples(packet)

        /**
         * RFC 6716 §3.1 TOC count, so jvmCommon references no decoder engine (C-02; Concentus stays in
         * desktopApp, and OpusTocParityTest proves equality with its `OpusPacketInfo.getNumSamples` for
         * every header). Frame length: SILK configs 0-11 = 10/20/40/60 ms by `config % 4`, Hybrid 12-15 =
         * 10/20 ms by `config % 2`, CELT 16-31 = 2.5/5/10/20 ms by `config % 4`; 48 samples per ms.
         * Frame count: code 0 → 1, codes 1 and 2 → 2, code 3 → `packet[1] and 0x3F`.
         */
        fun opusPacketSamples(packet: ByteArray): Int {
            if (packet.isEmpty()) return 0
            val toc = packet[0].toInt() and 0xff
            val config = toc ushr 3
            val frameSamples = when {
                config < 12 -> intArrayOf(480, 960, 1920, 2880)[config % 4]
                config < 16 -> intArrayOf(480, 960)[config % 2]
                else -> intArrayOf(120, 240, 480, 960)[config % 4]
            }
            val frames = when (toc and 0x03) {
                0 -> 1
                1, 2 -> 2
                else -> if (packet.size < 2) return 0 else packet[1].toInt() and 0x3f
            }
            val total = frames * frameSamples
            return if (frames == 0 || total > MAX_PACKET_SAMPLES) 0 else total
        }

        /** 120 ms at 48 kHz: the most audio one Opus packet may carry. */
        internal const val MAX_PACKET_SAMPLES = 5760

        private val CRC_TABLE = IntArray(256) { i ->
            var r = i shl 24
            repeat(8) { r = if (r and 0x80000000.toInt() != 0) (r shl 1) xor 0x04c11db7 else r shl 1 }
            r
        }

        /** Ogg CRC-32: polynomial 0x04c11db7, initial 0, no reflection, no final xor. */
        fun crc(start: Int, bytes: ByteArray): Int {
            var c = start
            for (b in bytes) c = (c shl 8) xor CRC_TABLE[((c ushr 24) xor (b.toInt() and 0xff)) and 0xff]
            return c
        }

        private fun le32(b: ByteArray, o: Int): Int =
            (b[o].toInt() and 0xff) or ((b[o + 1].toInt() and 0xff) shl 8) or
                ((b[o + 2].toInt() and 0xff) shl 16) or ((b[o + 3].toInt() and 0xff) shl 24)

        private fun le64(b: ByteArray, o: Int): Long =
            (le32(b, o).toLong() and 0xffffffffL) or (le32(b, o + 4).toLong() shl 32)
    }
}
