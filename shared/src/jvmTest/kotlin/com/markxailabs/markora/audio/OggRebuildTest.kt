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
import java.security.MessageDigest
import kotlin.io.path.createTempDirectory
import kotlin.math.abs
import kotlin.random.Random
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

    /** The numbers that [packet] wrote. A packet of one byte stands for missing audio (#c-04-spans) and has none. */
    private fun numbers(bytes: ByteArray): List<Int> = audioPackets(bytes).filter { it.size > 1 }.map { it[1].toInt() }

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

    /** A file whose page [p] holds [packets]`[p]` and says [granules]`[p]`. */
    private fun paged(packets: List<List<ByteArray>>, granules: List<Long>): Path = file(
        page(2, 0, 5, 0, head()), page(0, 0, 5, 1, tags),
        *Array(packets.size) { p -> page(if (p == packets.size - 1) 4 else 0, granules[p], 5, 2 + p, *packets[p].toTypedArray()) },
    )

    /** What lies where in an upload: its packets in words, "-20" for one of 20 ms that stands for missing audio, each run of them counted. */
    private fun layout(upload: ByteArray): List<String> = buildList {
        for (packet in audioPackets(upload).map { it.toByteArray() }) {
            val word = if (packet.size == 1) "-${OggOpusReader.opusPacketSamples(packet) / 48}" else "${packet[1]}"
            val (last, n) = lastOrNull()?.split(" x").orEmpty().let { it.firstOrNull() to (it.getOrNull(1)?.toInt() ?: 1) }
            if (packet.size == 1 && last == word) set(lastIndex, "$word x${n + 1}") else add(word)
        }
    }

    private fun lengthMs(upload: ByteArray): Long = rawPages(upload).last().granule / 48

    /**
     * MO-CR-01, #c-04-spans: one second is missing between the packets 4 and 5, as the granule of their page says. Deepgram gets that
     * second too, so its answer is as long as the plan, and every word after the gap stands where it is in the recording.
     */
    @Test
    fun missingAudioIsFilled() {
        val src = paged(
            listOf(listOf(packet(1), packet(2)), listOf(packet(3), packet(4)), listOf(packet(5), packet(6))),
            listOf(1_920, 1_920 + 48_000 + 1_920, 1_920 + 48_000 + 3_840),
        )
        val whole = rebuild(src, 0L to 1_120L)
        assertEquals(listOf("1", "2", "3", "4", "-20 x50", "5", "6"), layout(whole))
        assertEquals(1_120, lengthMs(whole))
        assertEquals(listOf<Byte>(0x78), audioPackets(whole)[4], "the first byte of the packet before, and nothing else")
        val scan = OggOpusReader.scanPages(file(whole))
        assertTrue(scan.intact)

        assertEquals(listOf("3", "4", "-20 x25"), layout(rebuild(src, 40L to 580L)), "it ends in the gap")
        assertEquals(listOf("-20 x25", "5", "6"), layout(rebuild(src, 580L to 1_120L)), "it begins in the gap")
        assertEquals(listOf("-20 x10"), layout(rebuild(src, 200L to 400L)), "it lies in the gap")
        val two = rebuild(src, 400L to 600L, 900L to 1_100L) // as an overlap and its core are
        assertEquals(listOf("-20 x19", "5"), layout(two))
        assertEquals(400, lengthMs(two))

        // The same with nothing after it: the last page says that the recording is a second longer than its packets.
        val end = paged(listOf(listOf(packet(1), packet(2))), listOf(1_920))
        assertEquals(listOf("1", "2"), layout(rebuild(end, 0L to 40L)), "control")
        val open = paged(listOf(listOf(packet(1), packet(2)), listOf(packet(3))), listOf(1_920, 2_880 + 48_000))
        assertEquals(listOf("1", "2", "3", "-20 x50"), layout(rebuild(open, 0L to 1_060L)))
    }

    /** One frame for each packet that is put in, whatever the packets of the file hold: codes 1, 2 and 3, mono and stereo. */
    @Test
    fun missingAudioBetweenPacketsOfManyFrames() {
        val code1 = 0x09 // two frames of 20 ms, equal
        val code2 = 0x86 // two frames of 2.5 ms, stereo
        val code3 = 0x1B // as many frames of 60 ms as its second byte says
        fun packet(toc: Int, n: Int, count: Int = 0) = if (toc and 3 == 3) byteArrayOf(toc.toByte(), count.toByte(), n.toByte(), 0) else byteArrayOf(toc.toByte(), n.toByte(), 0)
        for ((toc, count, packetMs, filler) in listOf(
            listOf(code1, 0, 40_0, 0x08), listOf(code2, 0, 5_0, 0x84), listOf(code3, 2, 120_0, 0x18), listOf(0x0B, 3, 60_0, 0x08),
        )) {
            val samples = packetMs * 48L / 10
            val src = paged(
                listOf(List(3) { packet(toc, it, count) }, List(3) { packet(toc, 3 + it, count) }, List(3) { packet(toc, 6 + it, count) }),
                listOf(3 * samples, 6 * samples + 14_400, 9 * samples + 14_400), // 300 ms are missing
            )
            val lengthMs = 9 * packetMs / 10 + 300L
            val upload = rebuild(src, 0L to lengthMs)
            val put = audioPackets(upload).filter { it.size == 1 }
            val frame = OggOpusReader.opusPacketSamples(byteArrayOf(filler.toByte()))
            assertEquals(List(14_400 / frame) { listOf(filler.toByte()) }, put, "first byte $toc")
            assertEquals(List(6) { false } + put.map { true } + List(3) { false }, audioPackets(upload).map { it.size == 1 }, "first byte $toc: where")
            assertEquals(lengthMs, lengthMs(upload), "first byte $toc")
        }
    }

    /** Granules that go back and then forward again miss nothing: what they skip is in the upload already. */
    @Test
    fun granulesThatGoBackBringNoFiller() {
        fun five(from: Int) = List(5) { packet(from + it) }
        val back = paged(listOf(five(0), five(5), five(10), five(15)), listOf(4_800, 9_600, 4_800, 19_200))
        assertEquals(List(20) { "$it" }, layout(rebuild(back, 0L to 400L)))
        // The same with a real gap of 300 ms behind it: that one is filled, and only that.
        val both = paged(listOf(five(0), five(5), five(10), five(15), five(20)), listOf(4_800, 9_600, 4_800, 19_200 + 14_400, 38_400))
        assertEquals(List(20) { "$it" } + "-20 x15" + List(5) { "${20 + it}" }, layout(rebuild(both, 0L to 800L)))
    }

    /**
     * Nor do granules that go far forward and then back: what the next pages take back was never missing. Filling it would send, and
     * charge, more than the spans say. A real gap behind it is still filled.
     */
    @Test
    fun granulesThatJumpAheadAndComeBackBringNoFiller() {
        fun five(from: Int) = List(5) { packet(from + it) }
        val all = List(25) { "$it" }
        for (absurd in listOf(100_000L, 48_000L * 3_600, 1L shl 60)) {
            val one = paged(List(5) { five(5 * it) }, listOf(4_800, absurd, 14_400, 19_200, 24_000))
            assertEquals(all, layout(rebuild(one, 0L to 500L)), "$absurd")
            // The packets 10 to 14 are said to lie past the end, so no span has them. Their time passes all the same, and no more than that.
            val two = paged(List(5) { five(5 * it) }, listOf(4_800, absurd, absurd + 4_800, 19_200, 24_000))
            assertEquals(all.take(10) + "-20 x5" + all.drop(15), layout(rebuild(two, 0L to 500L)), "$absurd, twice")
            val gap = paged(List(5) { five(5 * it) }, listOf(4_800, absurd, 14_400, 19_200 + 14_400, 24_000 + 14_400))
            assertEquals(all.take(20) + "-20 x15" + all.drop(20), layout(rebuild(gap, 0L to 800L)), "$absurd, then 300 ms are missing")
        }
    }

    /** What is missing is less than a frame: nothing fits into it. Three times so, and a frame does. */
    @Test
    fun lessThanAFrameIsCarriedOver() {
        val src = paged(List(5) { p -> List(2) { packet(2 * p + it) } }, listOf(1_920, 3_840 + 400, 5_760 + 800, 7_680 + 1_200, 9_600 + 1_200))
        assertEquals(listOf("0", "1", "2", "3", "4", "5", "6", "7", "-20", "8", "9"), layout(rebuild(src, 0L to 225L)))
    }

    /** Packets without sound, as some recorders write while nobody speaks: the time passes all the same, also where no sound came before. */
    @Test
    fun packetsWithoutSoundAreMissingAudio() {
        val src = paged(
            listOf(listOf(packet(1)), listOf(ByteArray(0), ByteArray(0)), listOf(ByteArray(0)), listOf(packet(2))),
            listOf(960, 48_000, 96_000, 96_960),
        )
        assertEquals(listOf("1", "-20 x99", "2"), layout(rebuild(src, 0L to 2_020L)))
        assertEquals(listOf("-20 x25"), layout(rebuild(src, 1_200L to 1_700L)))
    }

    /**
     * Any granules and any packets: each packet of the file is in exactly one part, and no part is shorter than its spans say by a
     * packet or more. Deepgram's answer is judged by that length, after it is paid for.
     */
    @Test
    fun noPartIsShorterThanItsSpans() {
        val tocs = listOf(0x08, 0x09, 0x0A, 0x0B, 0x78, 0x80, 0x81, 0x83, 0x18, 0x00, 0x8B)
        var filled = 0
        for (seed in 0 until 400) {
            val random = Random(seed)
            val steady = seed % 2 == 0 // the granules never go back
            var n = 0
            var at = 0L
            val granules = ArrayList<Long>()
            val packets = List(random.nextInt(2, 9)) {
                List(random.nextInt(1, 6)) {
                    val toc = tocs.random(random)
                    ByteBuffer.allocate(6).put(toc.toByte()).put(random.nextInt(1, 3).toByte()).putInt(n++).array()
                }.also { page ->
                    at += page.sumOf { OggOpusReader.opusPacketSamples(it) }
                    at += when (random.nextInt(4)) {
                        0 -> random.nextLong(1, 200_000)
                        1 -> if (steady) 0 else -random.nextLong(0, minOf(at, 60_000) + 1)
                        else -> 0
                    }
                    granules += at
                }
            }
            OggOpusReader(paged(packets, granules)).use { r ->
                val endMs = ((r.lastGranule - r.startGranule - r.preSkip + 47) / 48).coerceAtLeast(1)
                val cuts =(listOf(0L, endMs) + List(3) { random.nextLong(0, endMs + 1) }).distinct().sorted()
                val seen = ArrayList<Int>()
                for ((from, to) in cuts.zipWithNext()) {
                    val why = "seed $seed, $from to $to ms"
                    val upload = try {
                        OggOpusWriter(r).rebuild(core(from, to))
                    } catch (_: IOException) {
                        assertTrue(to - from < 120, "$why: refused")
                        continue
                    }
                    val all = audioPackets(upload)
                    filled += all.count { it.size == 1 }
                    seen += all.filter { it.size > 1 }.map { ByteBuffer.wrap(it.toByteArray()).getInt(2) }
                    assertTrue(lengthMs(upload) > to - from - 120, "$why: ${lengthMs(upload)} ms were built")
                    if (steady) assertTrue(lengthMs(upload) < to - from + 120, "$why: ${lengthMs(upload)} ms were built")
                }
                if (steady) assertEquals((0 until n).toList(), seen, "seed $seed: every packet once")
                assertEquals(seen.size, seen.distinct().size, "seed $seed: no packet twice")
            }
        }
        assertTrue(filled > 10_000, "control: $filled were put in")
    }

    /** A recording without a gap is built as it always was: its bytes were recorded before the writer learned to fill. */
    @Test
    fun withoutAGapTheBytesAreTheOldOnes() {
        fun of(paths: List<Path>): String {
            val all = MessageDigest.getInstance("SHA-256")
            for (path in paths) OggOpusReader(path).use { r ->
                val endMs = (r.lastGranule - r.startGranule - r.preSkip + 47) / 48
                val two = listOf(Span(SpanRole.OVERLAP, 500, 1_001), Span(SpanRole.CORE, 1_001, endMs))
                for (spans in listOf(core(0, endMs), core(0, 999), core(999, endMs), two)) all.update(OggOpusWriter(r).rebuild(spans))
            }
            return all.digest().toHexString().take(16)
        }
        assertEquals("b17642a433f7dc18", of(listOf("plaud-shape.ogg", "opus.ogg", "opus.opus").map(fixtures::resolve)), "the fixtures") // pragma: allowlist secret
        val made = SyntheticOgg.FRAMES.sorted().flatMap { frame -> listOf(0, 312).map { SyntheticOgg.write(dir, 6_001, frame = frame, preSkip = it) } }
        assertEquals("1c1c22ff50ec081e", of(made), "packets of every length, with and without a pre-skip") // pragma: allowlist secret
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
