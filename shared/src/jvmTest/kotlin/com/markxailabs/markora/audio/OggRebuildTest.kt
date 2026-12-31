package com.markxailabs.markora.audio

import com.markxailabs.markora.fakes.SyntheticOgg
import com.markxailabs.markora.transcript.CORE_MS
import com.markxailabs.markora.transcript.SAMPLE_MS
import com.markxailabs.markora.transcript.Span
import com.markxailabs.markora.transcript.SpanRole
import com.markxailabs.markora.transcript.planNext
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

    /** Every part of a recording as the job plans it. */
    private fun parts(durationMs: Long): List<List<Span>> = buildList {
        var at = 0L
        while (at < durationMs) {
            add(planNext(size, at, durationMs, CORE_MS, emptyList()))
            at = last().last().srcEndMs
        }
    }

    /** The packets of an upload, read back from a file. */
    private fun <T> readBack(upload: ByteArray, use: (OggOpusReader) -> T): T {
        val out = Files.createTempFile(dir, "part", ".ogg")
        Files.write(out, upload)
        return OggOpusReader(out).use(use).also { Files.delete(out) }
    }

    /** The numbers of the packets that [spans] take from a synthetic file, each of them byte for byte the file's own. */
    private fun syntheticNumbers(reader: OggOpusReader, spans: List<Span>, bytes: Int = 10, frame: Int = 960): List<Int> =
        readBack(OggOpusWriter(reader).rebuild(spans)) { back ->
            back.packets().map { p ->
                SyntheticOgg.numberOf(p.data).also { assertContentEquals(SyntheticOgg.packet(it, bytes = bytes, frame = frame), p.data, "packet $it") }
            }.toList()
        }

    private fun core(from: Long, to: Long) = listOf(Span(SpanRole.CORE, from, to))

    /** T-03-11-3: three hours, all parts, and what is new in each of them put together again. */
    @Test
    fun corePacketsExactlyOnce() {
        val duration = 3 * 3_600_000L + 7 // the last packet is cut short
        var next = 0
        OggOpusReader(SyntheticOgg.write(dir, duration)).use { src ->
            val parts = parts(duration)
            assertTrue(parts.size > 2, "control: ${parts.size} parts")
            for (part in parts) {
                val overlap = part.dropLast(1).sumOf { it.srcEndMs - it.srcStartMs } / 20
                val numbers = syntheticNumbers(src, part)
                assertEquals((next - overlap until next).map { it.toInt() }, numbers.take(overlap.toInt()), "the end of the part before")
                for (n in numbers.drop(overlap.toInt())) assertEquals(next++, n, "the core of the part at ${part.last().srcStartMs} ms")
            }
        }
        assertEquals(3 * 180_000 + 1, next, "every packet of the recording")
    }

    @Test
    fun packetsAcrossPages() {
        // 600 bytes are three lacing values: on pages of four every packet but the first of three runs over an edge.
        OggOpusReader(SyntheticOgg.write(dir, 2_000, bytes = 600, segments = 4)).use { src ->
            val cuts = (0L..2_000L step 20L) + listOf(1L, 19L, 21L, 1_999L)
            for (cut in cuts.filter { it in 1..1_980 }) {
                val before = syntheticNumbers(src, core(0, cut), bytes = 600)
                val after = syntheticNumbers(src, core(cut, 2_000), bytes = 600)
                assertEquals((0 until 100).toList(), before + after, "cut at $cut ms")
                assertEquals(((cut + 19) / 20).toInt(), after.first(), "cut at $cut ms")
            }
        }
    }

    @Test
    fun continuedPackets() {
        // Longer than a page: most pages end no packet, and their granule says so (-1).
        OggOpusReader(SyntheticOgg.write(dir, 2_000, bytes = 1_100, segments = 2)).use { src ->
            assertTrue(src.pages.count { it.granule < 0 } > src.pages.size / 3, "control")
            for (n in 0 until 100) assertEquals(listOf(n), syntheticNumbers(src, core(n * 20L, n * 20L + 20), bytes = 1_100), "the packet at ${n * 20} ms alone")
        }
    }

    @Test
    fun oddFrameSizes() {
        assertEquals(setOf(120, 240, 480, 960, 1_920, 2_880), SyntheticOgg.FRAMES)
        for (frame in SyntheticOgg.FRAMES) for (preSkip in listOf(0, 312)) {
            val all = ((6_000 * 48 + preSkip + frame - 1) / frame)
            OggOpusReader(SyntheticOgg.write(dir, 6_000, frame = frame, preSkip = preSkip)).use { src ->
                val whole = syntheticNumbers(src, core(0, 6_000), frame = frame)
                assertEquals((all - whole.size until all).toList(), whole, "$frame samples, pre-skip $preSkip: only what lies inside the pre-skip is left out")
                assertEquals(preSkip / frame, all - whole.size, "$frame samples, pre-skip $preSkip")
                for (cut in listOf(1L, 2L, 3L, 999L, 1_000L, 1_001L, 3_500L, 5_900L)) {
                    val cutInTwo = syntheticNumbers(src, core(0, cut), frame = frame) + syntheticNumbers(src, core(cut, 6_000), frame = frame)
                    assertEquals(whole, cutInTwo, "$frame samples, pre-skip $preSkip, cut at $cut ms")
                }
            }
        }
    }

    /** Granules that go backwards or fall behind the packets are wrong but real: such a file loses and doubles nothing either. */
    @Test
    fun oddGranulesLoseNothing() {
        fun source(vararg granules: Long) = file(
            page(2, 0, 5, 0, head()), page(0, 0, 5, 1, tags),
            *Array(granules.size) { p -> page(if (p == granules.size - 1) 4 else 0, granules[p], 5, 2 + p, *Array(5) { packet(p * 5 + it) }) },
        )
        for (granules in listOf(longArrayOf(4_800, 6_720, 14_400), longArrayOf(4_800, 14_400, 9_600, 19_200))) {
            val src = source(*granules)
            for (cut in 1L..granules.max() / 48) {
                val both = listOf(0L to cut, cut to 400L).flatMap { span -> runCatching { numbers(rebuild(src, span)) }.getOrDefault(emptyList()) }
                assertEquals((0 until granules.size * 5).toList(), both.sorted(), "granules ${granules.toList()}, cut at $cut ms")
            }
        }
    }

    /** T-03-11-1: a part from the end of thirty hours costs what the part holds, not what lies before it. */
    @Test
    fun firstPageFoundBySearch() {
        val hour = 3_600_000L
        OggOpusReader(SyntheticOgg.write(dir, 30 * hour)).use { src ->
            assertEquals(108_000, src.pages.size, "control: a page is a second")
            val before = src.pagesRead
            val from = 29 * hour
            val spans = listOf(Span(SpanRole.OVERLAP, from - 5_000, from), Span(SpanRole.CORE, from, from + 60_000))
            assertEquals((((from - 5_000) / 20).toInt() until ((from + 60_000) / 20).toInt()).toList(), syntheticNumbers(src, spans))
            val read = src.pagesRead - before
            assertTrue(read in 130..145, "$read pages were read for 65 seconds that are written in two passes")
        }
    }

    /** "To the end, wherever it is": the number of samples up to there does not fit a Long. */
    @Test
    fun aSpanWithoutAnEndTakesTheRest() {
        OggOpusReader(SyntheticOgg.write(dir, 10_000)).use { src ->
            assertEquals((0 until 500).toList(), syntheticNumbers(src, core(0, Long.MAX_VALUE)))
            assertEquals((400 until 500).toList(), syntheticNumbers(src, core(8_000, Long.MAX_VALUE)))
        }
    }

    @Test
    fun rebuiltLengthMatchesPlan() {
        val duration = 2 * CORE_MS + CORE_MS / 2 + 3
        OggOpusReader(SyntheticOgg.write(dir, duration, preSkip = 312)).use { src ->
            val sample = Span(SpanRole.SAMPLE, 60_011, 60_011 + SAMPLE_MS)
            for (part in parts(duration).flatMap { listOf(it, listOf(sample) + it) }) {
                val planned = part.sumOf { it.srcEndMs - it.srcStartMs }
                val built = readBack(OggOpusWriter(src).rebuild(part)) { it.lastGranule - it.startGranule - it.preSkip } / 48
                assertTrue(abs(built - planned) <= 20L * part.size, "$built ms were built, $planned were planned: $part")
            }
        }
    }

    @Test
    fun noAudioPacketRefused() {
        OggOpusReader(SyntheticOgg.write(dir, 10_000)).use { src ->
            for (spans in listOf(core(10_000, 20_000), core(3_600_000, 7_200_000), core(5_001, 5_002), core(1, 20) + core(21, 40), emptyList())) {
                assertFailsWith<IOException>("$spans") { OggOpusWriter(src).rebuild(spans) }
            }
        }
    }

    /** T-03-11-1: in a process of its own, whose whole heap is 64 MB. The upload alone is 15 of them. */
    @Test
    fun hourFitsInMemory() {
        val src = SyntheticOgg.write(dir, 2 * 3_600_000L, bytes = 80)
        val process = ProcessBuilder(
            Paths.get(System.getProperty("java.home"), "bin", "java").toString(), "-Xmx64m", "-Djava.awt.headless=true",
            "-cp", System.getProperty("java.class.path"), HourRebuild::class.java.name, src.toString(),
        ).redirectErrorStream(true).start()
        val said = process.inputStream.bufferedReader().readText()
        assertEquals(0, process.waitFor(), said)
        val headers = 27 + 1 + 19 + 27 + 1 + 20
        assertTrue("built ${headers + 3_600 * 27 + 180_000 * 81} bytes" in said, said)
    }
}

/** The process of `hourFitsInMemory`: the second hour of a file. */
internal object HourRebuild {
    @JvmStatic
    fun main(args: Array<String>) = OggOpusReader(Paths.get(args[0])).use { src ->
        println("built ${OggOpusWriter(src).rebuild(listOf(Span(SpanRole.CORE, 3_600_000, 7_200_000))).size} bytes")
    }
}
