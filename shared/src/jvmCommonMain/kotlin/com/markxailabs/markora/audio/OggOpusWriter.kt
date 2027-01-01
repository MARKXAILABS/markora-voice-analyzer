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
 *
 * Where the granules say that audio is missing, packets of one byte stand for it, one for each frame: a decoder fills them in (RFC 6716
 * §3.2.1). So the file is as long as its spans, and a word behind a gap keeps its time (#c-04-spans). They only make up for what
 * the upload is behind, so granules that go back and then forward again bring none.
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
        fun add(packet: ByteArray) {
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
        var begins = 0L // where the span begins in the upload, in samples
        for (span in spans) {
            read(span, ::add) { until, filler ->
                val behind = begins + until - granule // also what a packet that begins after its span leaves open
                for (i in 1..behind / OggOpusReader.opusPacketSamples(filler)) add(filler)
            }
            begins += (span.srcEndMs - span.srcStartMs) * SAMPLES_PER_MS
        }
        if (held.isEmpty()) throw IOException("no audio packet in the spans")
        return size + page(out, EOS, granule, seq, held)
    }

    /**
     * Gives each packet of the [span] to [add], in the order of the file, and calls [fill] where audio is missing, with the end of what
     * is missing, in samples from the span's start, and with the packet that stands for one frame of it. Reads the pages of the span and
     * one or two around them, wherever in the file they lie.
     */
    private fun read(span: Span, add: (ByteArray) -> Unit, fill: (until: Long, filler: ByteArray) -> Unit) {
        val zero = reader.startGranule + reader.preSkip
        val before = reader.lastPageEndingBy(zero + span.srcStartMs * SAMPLES_PER_MS)
        var at = -reader.preSkip.toLong() // source time of the next packet, in samples
        var page = maxOf(before, 0)
        var last: ByteArray? = null // the last packet with audio

        /** The pages up to [page] end, and the file says at [said]; by counting its packets they end at [at]. */
        fun endOfPage(said: Long) {
            val from = at
            at = said
            // Where granules go back, counting from page to page shows no gap. What the upload is behind does.
            if (reader.inOrder && (said <= from || from / SAMPLES_PER_MS >= span.srcEndMs)) return
            val next = if (reader.inOrder) said else minOf(said, beginsBehind[page] - zero)
            if (next <= span.srcStartMs * SAMPLES_PER_MS) return
            val packet = last ?: reader.packets().map { it.data }.firstOrNull { OggOpusReader.opusPacketSamples(it) > 0 } ?: return
            // Not srcEndMs * 48 before it is known to be the smaller one: a span may end at Long.MAX_VALUE.
            val until = if (next / SAMPLES_PER_MS < span.srcEndMs) next else span.srcEndMs * SAMPLES_PER_MS
            fill(until - span.srcStartMs * SAMPLES_PER_MS, byteArrayOf((packet[0].toInt() and 0xFC).toByte()))
        }
        for (packet in reader.packets(page)) {
            val samples = OggOpusReader.opusPacketSamples(packet.data)
            if (packet.pageIndex == before) { // it ends before the span begins
                if (samples > 0) last = packet.data
                continue
            }
            if (packet.pageIndex != page) {
                // The granule of the page just finished is the truth; counting alone would drift after lost audio.
                if (reader.pages[page].granule >= 0) endOfPage(reader.pages[page].granule - zero)
                if (reader.inOrder && (at - OggOpusReader.MAX_PACKET_SAMPLES) / SAMPLES_PER_MS >= span.srcEndMs) return
                page = packet.pageIndex
            }
            if (samples > 0) last = packet.data
            // No packet begins later than the end of its page allows. This matters only when a page says less than it holds:
            // without it a packet could lie past `before` by counting and on it by its page, and no span would take it.
            val granule = reader.pages[page].granule
            val begins = if (granule < 0) at else minOf(at, granule - zero - samples)
            val audible = samples > 0 && begins + samples > 0
            if (audible && maxOf(begins, 0L) / SAMPLES_PER_MS in span.srcStartMs until span.srcEndMs) add(packet.data)
            at += samples
        }
        endOfPage(reader.lastGranule - zero)
    }

    /** For each page the earliest granule at which one behind it begins: where granules go back, nothing is missing up to a later one. */
    private val beginsBehind: LongArray by lazy {
        val begins = LongArray(reader.pages.size)
        reader.pages.foldRightIndexed(Long.MAX_VALUE) { i, page, earliest ->
            begins[i] = earliest
            if (page.granule < 0) earliest else minOf(earliest, page.granule - page.samples)
        }
        begins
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
