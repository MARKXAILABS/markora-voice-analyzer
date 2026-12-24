package com.markxailabs.markora.desktop.player

import com.markxailabs.markora.audio.OggOpusReader
import com.markxailabs.markora.importer.DecodeCheckResult
import com.markxailabs.markora.player.PlayerStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.concentus.OpusDecoder as ConcentusDecoder
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * P2-WR-02: a SILK packet the vendored Concentus answers with `AssertionError` (an `Error`, not an
 * `OpusException`), inside an Ogg file whose pages are all valid. The packet was found by fuzzing the decoder.
 */
class MalformedOpusTest {
    private val asserting = byteArrayOf(0x50, 0xea.toByte(), 0xdc.toByte()) // one 40 ms SILK frame

    /** The committed 5 s fixture's packets with [asserting] as the first and the middle one, one packet per page. */
    private val file: Path by lazy {
        val fixture = Paths.get(System.getProperty("markora.fixtures")).resolve("opus.ogg")
        val good = OggOpusReader(fixture).use { r -> r.packets(0).map { it.data }.toList() }
        val packets = listOf(asserting) + good.take(good.size / 2) + asserting + good.drop(good.size / 2)
        val out = ByteArrayOutputStream()
        out.write(page(0, 0x02, 0, "OpusHead".toByteArray() + byteArrayOf(1, 1, 0, 0, 0x80.toByte(), 0xbb.toByte(), 0, 0, 0, 0, 0)))
        out.write(page(1, 0, 0, "OpusTags".toByteArray() + ByteArray(8)))
        var granule = 0L
        packets.forEachIndexed { i, p ->
            granule += OggOpusReader.samplesIn(p)
            out.write(page(i + 2, if (i == packets.lastIndex) 0x04 else 0, granule, p))
        }
        samples = granule
        Files.createTempFile("asserting", ".ogg").also { it.toFile().deleteOnExit(); Files.write(it, out.toByteArray()) }
    }
    private var samples = 0L

    private fun page(seq: Int, type: Int, granule: Long, packet: ByteArray): ByteArray {
        val seg = ByteArray(packet.size / 255 + 1) { if (it < packet.size / 255) 255.toByte() else (packet.size % 255).toByte() }
        val h = ByteArray(27)
        "OggS".toByteArray().copyInto(h)
        h[5] = type.toByte()
        for (i in 0..7) h[6 + i] = (granule ushr (8 * i)).toByte()
        h[14] = 1 // serial
        for (i in 0..3) h[18 + i] = (seq ushr (8 * i)).toByte()
        h[26] = seg.size.toByte()
        val crc = OggOpusReader.crc(OggOpusReader.crc(OggOpusReader.crc(0, h), seg), packet)
        for (i in 0..3) h[22 + i] = (crc ushr (8 * i)).toByte()
        return h + seg + packet
    }

    @Test
    fun control_thePacketReallyTripsTheVendoredAssert() {
        val n = OggOpusReader.samplesIn(asserting)
        assertFailsWith<AssertionError> {
            ConcentusDecoder(OpusDecoder.RATE, 1).decode(asserting, 0, asserting.size, ShortArray(n), 0, n, false)
        }
    }

    @Test
    fun decoderConcealsItAndKeepsTheTimeline() {
        val f = file
        OpusDecoder(f).use { assertEquals(samples, it.decodeAll().samples) }
    }

    @Test
    fun importCheckAnswersInsteadOfThrowing() = runBlocking<Unit> {
        val f = file
        assertEquals(DecodeCheckResult.Playable(samples * 1000 / OpusDecoder.RATE), DesktopDecodeCheck().check(f.toString(), "ogg"))
    }

    @Test
    fun playerPlaysThroughToTheEnd() = runBlocking<Unit> {
        DesktopPlayer(outputFactory = { CountingOutput() }).use { p ->
            p.load(file.toString(), null)
            p.play()
            withTimeout(10_000) { p.state.first { it.status == PlayerStatus.ENDED } }
        }
    }
}
