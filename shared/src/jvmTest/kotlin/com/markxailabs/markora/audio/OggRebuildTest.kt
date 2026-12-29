package com.markxailabs.markora.audio

import com.markxailabs.markora.transcript.Span
import com.markxailabs.markora.transcript.SpanRole
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.createTempDirectory
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * D-03: what Deepgram receives is the recording's own packets in a fresh single-stream Ogg file. The pages are read
 * here by hand, so the writer is not judged by the reader alone. Odd input is built in this file; no audio is committed.
 */
class OggRebuildTest {
    private val fixtures: Path = Paths.get(System.getProperty("markora.fixtures"))
    private val dir: Path = createTempDirectory("oggrebuild")

    private class RawPage(val type: Int, val granule: Long, val serial: Int, val seq: Int, val lacing: List<Int>, val body: ByteArray) {
        /** The packets that end on this page; every page the writer makes holds whole packets only. */
        fun packets(): List<List<Byte>> {
            val out = ArrayList<List<Byte>>()
            var from = 0
            var size = 0
            for (l in lacing) {
                size += l
                if (l < 255) {
                    out += body.copyOfRange(from, from + size).toList()
                    from += size
                    size = 0
                }
            }
            return out
        }
    }

    private fun rawPages(bytes: ByteArray): List<RawPage> {
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val out = ArrayList<RawPage>()
        var pos = 0
        while (pos < bytes.size) {
            assertTrue(bytes.size - pos >= 27 && String(bytes, pos, 4, Charsets.US_ASCII) == "OggS", "no page at byte $pos of ${bytes.size}")
            val n = bytes[pos + 26].toInt() and 0xff
            val lacing = (0 until n).map { bytes[pos + 27 + it].toInt() and 0xff }
            val body = bytes.copyOfRange(pos + 27 + n, pos + 27 + n + lacing.sum())
            out += RawPage(bytes[pos + 5].toInt(), b.getLong(pos + 6), b.getInt(pos + 14), b.getInt(pos + 18), lacing, body)
            pos += 27 + n + body.size
        }
        return out
    }

    /** One page with a right checksum. */
    private fun page(type: Int, granule: Long, serial: Int, seq: Int, lacing: List<Int>, body: ByteArray): ByteArray {
        val b = ByteBuffer.allocate(27 + lacing.size + body.size).order(ByteOrder.LITTLE_ENDIAN)
        b.put("OggS".toByteArray()).put(0).put(type.toByte()).putLong(granule).putInt(serial).putInt(seq).putInt(0).put(lacing.size.toByte())
        lacing.forEach { b.put(it.toByte()) }
        b.put(body)
        return b.putInt(22, OggOpusReader.crc(0, b.array())).array()
    }

    private fun lace(size: Int): List<Int> = List(size / 255) { 255 } + (size % 255)

    private fun page(type: Int, granule: Long, serial: Int, seq: Int, vararg packets: ByteArray): ByteArray =
        page(type, granule, serial, seq, packets.flatMap { lace(it.size) }, packets.fold(ByteArray(0), ByteArray::plus))

    private fun head(preSkip: Int = 0, channels: Int = 1, rate: Int = 16_000, gain: Int = 0): ByteArray =
        ByteBuffer.allocate(19).order(ByteOrder.LITTLE_ENDIAN).put("OpusHead".toByteArray()).put(1).put(channels.toByte())
            .putShort(preSkip.toShort()).putInt(rate).putShort(gain.toShort()).put(0).array()

    private val tags: ByteArray = "OpusTags".toByteArray() + ByteArray(8)

    /** A 20 ms packet (960 samples) that carries its number. */
    private fun packet(n: Int, size: Int = 8): ByteArray = ByteArray(size).also { it[0] = 0x78; it[1] = n.toByte() }

    private fun file(vararg pages: ByteArray): Path =
        Files.createTempFile(dir, "in", ".ogg").also { Files.write(it, pages.fold(ByteArray(0), ByteArray::plus)) }

    private fun rebuild(src: Path, vararg spans: Pair<Long, Long>): ByteArray = OggOpusReader(src).use { r ->
        OggOpusWriter(r).rebuild(spans.map { (from, to) -> Span(SpanRole.CORE, from, to) })
    }

    private fun audioPackets(bytes: ByteArray): List<List<Byte>> = rawPages(bytes).drop(2).flatMap { it.packets() }

    /** The numbers that [packet] wrote. */
    private fun numbers(bytes: ByteArray): List<Int> = audioPackets(bytes).map { it[1].toInt() }

    @Test
    fun wholeFilePacketsIdentical() {
        // opus.ogg starts with a pre-skip of 312 samples, so its first packet begins before the recording's zero.
        for (name in listOf("plaud-shape.ogg", "opus.ogg")) {
            OggOpusReader(fixtures.resolve(name)).use { src ->
                val samples = src.lastGranule - src.startGranule - src.preSkip
                val whole = Span(SpanRole.CORE, 0, (samples + 47) / 48)
                val bytes = OggOpusWriter(src).rebuild(listOf(whole))

                val want = src.packets().map { it.data.toList() }.toList()
                assertEquals(want, audioPackets(bytes), "$name: the packets")
                assertEquals(1, rawPages(bytes).map { it.serial }.distinct().size, "$name: one stream")
                val out = file(bytes)
                val scan = OggOpusReader.scanPages(out)
                assertTrue(scan.intact, "$name: every checksum and the end of stream")
                assertEquals(rawPages(bytes).size, scan.pages, name)
                OggOpusReader(out).use { back ->
                    assertFalse(back.truncated, name)
                    assertEquals(want, back.packets().map { it.data.toList() }.toList(), "$name: read back")
                    assertTrue(abs(back.lastGranule - back.startGranule - back.preSkip - samples) <= 960, "$name: length")
                }
            }
        }
    }

    @Test
    fun groupedOggUsesFirstOpusStream() {
        val note = 7
        val first = -1 // 0xFFFFFFFF is a legal serial number
        val second = 9
        val src = file(
            page(2, 0, note, 0, "PLAUD.AI".toByteArray() + ByteArray(292)),
            page(2, 0, first, 0, head()),
            page(2, 0, second, 0, head(channels = 2)),
            page(0, 0, first, 1, tags),
            page(0, 0, second, 1, tags),
            page(0, 960, note, 1, ByteArray(23)),
            page(0, 1920, first, 2, packet(1), packet(2)),
            page(0, 1920, second, 2, packet(101), packet(102)),
            page(4, 2880, first, 3, packet(3)),
            page(4, 2880, second, 3, packet(103)),
        )
        val bytes = assertRebuilds(src, 0L to 60L)
        assertEquals(listOf(1, 2, 3), numbers(bytes))
        assertEquals(1, rawPages(bytes).map { it.serial }.distinct().size)
        assertEquals(1, rawPages(bytes)[0].body[9].toInt(), "channels of the first Opus stream")
    }

    /** A reader that refuses legal input fails the case as a failed expectation, not as an error. */
    private fun assertRebuilds(src: Path, vararg spans: Pair<Long, Long>): ByteArray {
        val result = runCatching { rebuild(src, *spans) }
        assertTrue(result.isSuccess, "legal input refused: ${result.exceptionOrNull()?.message}")
        return result.getOrThrow()
    }

    @Test
    fun nonZeroStartGranule() {
        val from = 480_000L // the stream was cut out of a longer one: its first packet starts at 10 s
        val src = file(
            page(2, 0, 5, 0, head()),
            page(0, 0, 5, 1, tags),
            page(0, from + 2880, 5, 2, packet(1), packet(2), packet(3)),
            page(4, from + 5760, 5, 3, packet(4), packet(5), packet(6)),
        )
        val whole = rebuild(src, 0L to 120L)
        assertEquals(listOf(1, 2, 3, 4, 5, 6), numbers(whole))
        assertEquals(5760L, rawPages(whole).last().granule, "the new file counts from 0")
        assertEquals(listOf(4, 5, 6), numbers(rebuild(src, 60L to 120L)))
    }

    @Test
    fun twoRunsSameBytes() {
        val src = fixtures.resolve("plaud-shape.ogg")
        val a = rebuild(src, 0L to 2003L)
        assertContentEquals(a, rebuild(src, 0L to 2003L))
        assertTrue(a.isNotEmpty())
    }

    @Test
    fun headerPages() {
        // 60 packets of 1,500 bytes (6 lacing values each) meet the limit of 255 values; 120 small ones the limit of 50 packets.
        val big = Array(60) { packet(it, 1500) }
        val small = Array(120) { packet(it) }
        val src = file(
            page(2, 0, 5, 0, head(preSkip = 960, channels = 2, rate = 44_100, gain = -300)),
            page(0, 0, 5, 1, tags),
            page(0, 30 * 960, 5, 2, *big.copyOfRange(0, 30)),
            page(0, 60 * 960, 5, 3, *big.copyOfRange(30, 60)),
            page(4, 180 * 960, 5, 4, *small),
        )
        val out = rawPages(rebuild(src, 0L to 3580L))

        assertEquals(2, out[0].type, "beginning of stream")
        assertEquals(0L, out[0].granule)
        assertEquals(listOf(head(preSkip = 0, channels = 2, rate = 44_100, gain = -300).toList()), out[0].packets(), "OpusHead alone")
        assertEquals(0, out[1].type)
        assertEquals(0L, out[1].granule)
        val tagsPage = out[1].packets().single()
        assertEquals("OpusTags", String(tagsPage.toByteArray(), 0, 8, Charsets.US_ASCII))
        assertTrue(out[1].lacing.last() < 255, "the tags finish their page")

        val audio = out.drop(2)
        var granule = 0L
        for (p in audio) {
            val packets = p.packets()
            granule += packets.size * 960L
            assertEquals(granule, p.granule, "granule at the end of page ${p.seq}")
            assertTrue(packets.size in 1..50, "${packets.size} packets on page ${p.seq}")
            assertTrue(p.lacing.size <= 255)
            assertTrue(p.lacing.last() < 255, "page ${p.seq} ends with a whole packet")
            assertEquals(if (p === audio.last()) 4 else 0, p.type, "end of stream on the last page only")
        }
        assertEquals(179 * 960L, granule, "all but the packet that lies inside the pre-skip")
        assertEquals(42, audio.first().packets().size, "42 packets of 6 values fill 255")
        assertEquals(50, audio.maxOf { it.packets().size })
        assertEquals(out.indices.toList(), out.map { it.seq })
    }

    @Test
    fun touchingSpansShareNoPacketAndLoseNone() {
        val src = file(
            page(2, 0, 5, 0, head()),
            page(0, 0, 5, 1, tags),
            page(4, 5760, 5, 2, packet(1), packet(2), packet(3), packet(4), packet(5), packet(6)),
        )
        // Packets start at 0, 20, 40, 60, 80 and 100 ms.
        assertEquals(listOf(1, 2, 3), numbers(rebuild(src, 0L to 41L)))
        assertEquals(listOf(4, 5, 6), numbers(rebuild(src, 41L to 120L)))
        assertEquals(listOf(1, 2), numbers(rebuild(src, 0L to 40L)), "an end is not part of its span")
        assertEquals(listOf(5, 6, 1), numbers(rebuild(src, 80L to 120L, 0L to 20L)), "spans in the order they are given")
        assertFailsWith<IOException>("a file without audio is never built") { rebuild(src, 120L to 200L) }
    }

    @Test
    fun timesFollowThePagesGranules() {
        // One second is missing between the pages 2 and 3, as the granule of page 3 says.
        val src = file(
            page(2, 0, 5, 0, head()),
            page(0, 0, 5, 1, tags),
            page(0, 1920, 5, 2, packet(1), packet(2)),
            page(0, 1920 + 48_000 + 1920, 5, 3, packet(3), packet(4)),
            page(4, 1920 + 48_000 + 3840, 5, 4, packet(5), packet(6)),
        )
        assertEquals(listOf(5, 6), numbers(rebuild(src, 1080L to 1120L)))
    }

    @Test
    fun aPacketTooLargeForOnePageIsRefused() {
        val size = 255 * 255
        fun source(last: Int): Path {
            val body = packet(1, size + last)
            return file(
                page(2, 0, 5, 0, head()),
                page(0, 0, 5, 1, tags),
                page(0, -1, 5, 2, List(255) { 255 }, body.copyOf(size)),
                page(5, 960, 5, 3, listOf(last), body.copyOfRange(size, size + last)),
            )
        }
        assertFailsWith<IOException> { rebuild(source(0), 0L to 20L) }
        assertFailsWith<IOException> { rebuild(source(9), 0L to 20L) }
    }
}
