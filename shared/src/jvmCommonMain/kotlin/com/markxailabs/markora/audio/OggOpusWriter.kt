package com.markxailabs.markora.audio

import com.markxailabs.markora.transcript.Span
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Builds the Ogg/Opus file (RFC 7845) that goes to Deepgram: one logical stream with the recording's own packets,
 * copied and never decoded (D-03). The same recording and spans give the same bytes on every run.
 *
 * Pre-skip is 0 and granules count from 0, so the file's second 0.0 is the first sample of its first packet. A
 * packet's source time follows the granules of the pages, as the Mac player's does: zero is
 * `startGranule + preSkip`. A packet that begins inside the pre-skip and reaches past it counts as starting at 0;
 * one that lies wholly inside it, or holds no audio ([OggOpusReader.opusPacketSamples] is 0), is left out.
 */
class OggOpusWriter(private val reader: OggOpusReader) {
    /**
     * The file for [spans], in their order. An [IOException] says that there is no audio in them, or that a packet
     * is too large for one page (over 65,024 bytes; Opus itself ends near 61,300, so such a packet is corrupt).
     */
    fun rebuild(spans: List<Span>): ByteArray {
        val size = write(spans, null) // the first pass only counts, so the length is known and nothing grows
        val out = ByteBuffer.allocate(Math.toIntExact(size)).order(ByteOrder.LITTLE_ENDIAN)
        write(spans, out)
        check(!out.hasRemaining()) { "the two passes differ" }
        return out.array()
    }

    /** Writes the whole file to [out], or only counts when it is null. Returns the file's length. */
    private fun write(spans: List<Span>, out: ByteBuffer?): Long {
        var seq = 0
        var granule = 0L
        var size = page(out, BOS, granule, seq++, listOf(opusHead())) + page(out, 0, granule, seq++, listOf(OPUS_TAGS)).toLong()
        val held = ArrayList<ByteArray>(MAX_PAGE_PACKETS)
        var lacing = 0
        for (packet in spans.asSequence().flatMap(::packetsOf)) {
            val values = lacingValues(packet)
            if (values > MAX_PAGE_LACING) throw IOException("Opus packet of ${packet.size} bytes does not fit on a page")
            if (held.size == MAX_PAGE_PACKETS || lacing + values > MAX_PAGE_LACING) {
                size += page(out, 0, granule, seq++, held)
                held.clear()
                lacing = 0
            }
            held += packet
            lacing += values
            granule += OggOpusReader.opusPacketSamples(packet)
        }
        if (held.isEmpty()) throw IOException("no audio packet in the spans")
        return size + page(out, EOS, granule, seq, held)
    }

    /** Reads the pages of the span and one or two around them, wherever in the file they lie. */
    private fun packetsOf(span: Span): Sequence<ByteArray> = sequence {
        val zero = reader.startGranule + reader.preSkip
        val before = reader.lastPageEndingBy(zero + span.srcStartMs * SAMPLES_PER_MS)
        var at = -reader.preSkip.toLong() // source time of the next packet, in samples
        var page = maxOf(before, 0)
        for (packet in reader.packets(page)) {
            if (packet.pageIndex == before) continue // it ends before the span begins
            if (packet.pageIndex != page) {
                // The granule of the page just finished is the truth; counting alone would drift after lost audio.
                if (reader.pages[page].granule >= 0) at = reader.pages[page].granule - zero
                if (reader.inOrder && (at - OggOpusReader.MAX_PACKET_SAMPLES) / SAMPLES_PER_MS >= span.srcEndMs) return@sequence
                page = packet.pageIndex
            }
            val samples = OggOpusReader.opusPacketSamples(packet.data)
            // No packet begins later than the end of its page allows. This matters only when a page says less than it holds:
            // without it a packet could lie past `before` by counting and on it by its page, and no span would take it.
            val granule = reader.pages[page].granule
            val begins = if (granule < 0) at else minOf(at, granule - zero - samples)
            val audible = samples > 0 && begins + samples > 0
            if (audible && maxOf(begins, 0L) / SAMPLES_PER_MS in span.srcStartMs until span.srcEndMs) yield(packet.data)
            at += samples
        }
    }

    /** The recording's own header values with a pre-skip of 0. The gain is kept: a decoder applies it. */
    private fun opusHead(): ByteArray = ByteBuffer.allocate(19).order(ByteOrder.LITTLE_ENDIAN)
        .put("OpusHead".toByteArray(Charsets.US_ASCII)).put(1).put(reader.channels.toByte())
        .putShort(0).putInt(reader.inputRate).putShort(reader.outputGain.toShort()).put(0).array()

    /** One page of whole [packets]. Returns its length. */
    private fun page(out: ByteBuffer?, type: Int, granule: Long, seq: Int, packets: List<ByteArray>): Int {
        val lacing = packets.sumOf(::lacingValues)
        val size = 27 + lacing + packets.sumOf { it.size }
        if (out == null) return size
        val start = out.position()
        out.put("OggS".toByteArray(Charsets.US_ASCII)).put(0).put(type.toByte()).putLong(granule).putInt(SERIAL).putInt(seq)
        out.putInt(0).put(lacing.toByte()) // checksum: 0 until the page is whole
        for (p in packets) {
            repeat(p.size / 255) { out.put(-1) } // 255
            out.put((p.size % 255).toByte())
        }
        for (p in packets) out.put(p)
        out.putInt(start + 22, OggOpusReader.crc(0, out.array().copyOfRange(start, start + size)))
        return size
    }

    private companion object {
        const val BOS = 0x02
        const val EOS = 0x04
        const val SERIAL = 1
        const val SAMPLES_PER_MS = 48
        const val MAX_PAGE_PACKETS = 50 // one second of 20 ms packets
        const val MAX_PAGE_LACING = 255

        /** Vendor string "copy", no comments. The app's name stays out, or a rename would change the bytes. */
        val OPUS_TAGS: ByteArray = "OpusTags".toByteArray(Charsets.US_ASCII) + byteArrayOf(4, 0, 0, 0) +
            "copy".toByteArray(Charsets.US_ASCII) + ByteArray(4)

        fun lacingValues(packet: ByteArray): Int = packet.size / 255 + 1
    }
}
