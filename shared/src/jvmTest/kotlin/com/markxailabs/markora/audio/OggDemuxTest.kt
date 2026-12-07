package com.markxailabs.markora.audio

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 02-12: Plaud's Ogg files group a second, non-audio logical stream with the Opus one (RFC 3533 §4), and
 * Android's Ogg readers ignore the serial number. [OggDemux.opusOnly] copies the Opus stream's pages verbatim
 * and leaves every other file alone. `plaud-shape.ogg` is the synthetic fixture with Plaud's layout
 * (tools/make-plaud-shape-fixture.sh).
 */
class OggDemuxTest {
    private val fixtures: Path = Paths.get(System.getProperty("markora.fixtures"))
    private val dir: Path = createTempDirectory("oggdemux")

    /** (serial, page bytes) for every page, in file order. */
    private fun pages(bytes: ByteArray): List<Pair<Int, ByteArray>> {
        val out = ArrayList<Pair<Int, ByteArray>>()
        var pos = 0
        while (pos < bytes.size) {
            val n = bytes[pos + 26].toInt() and 0xff
            val body = (0 until n).sumOf { bytes[pos + 27 + it].toInt() and 0xff }
            val serial = (0..3).sumOf { (bytes[pos + 14 + it].toInt() and 0xff) shl (8 * it) }
            out += serial to bytes.copyOfRange(pos, pos + 27 + n + body)
            pos += 27 + n + body
        }
        return out
    }

    @Test
    fun aGroupedPlaudShapedFileKeepsOnlyTheOpusStreamsPagesVerbatim() {
        val src = fixtures.resolve("plaud-shape.ogg")
        val input = pages(Files.readAllBytes(src))
        assertEquals(setOf(1001, 1002), input.map { it.first }.toSet(), "fixture shape")
        val dst = dir.resolve("out.ogg")

        assertTrue(OggDemux.opusOnly(src, dst))

        val want = input.filter { it.first == 1001 }.map { it.second }.reduce(ByteArray::plus)
        assertContentEquals(want, Files.readAllBytes(dst))
        OggOpusReader(dst).use { out ->
            OggOpusReader(src).use { whole ->
                assertFalse(out.truncated)
                assertEquals(whole.lastGranule, out.lastGranule)
                assertEquals(whole.pages.size, out.pages.size)
            }
        }
    }

    @Test
    fun theOpusStreamIsChosenByItsHeaderNotByComingFirst() {
        val input = pages(Files.readAllBytes(fixtures.resolve("plaud-shape.ogg")))
        val swapped = dir.resolve("data-first.ogg")
        Files.write(swapped, (listOf(input[1], input[0]) + input.drop(2)).map { it.second }.reduce(ByteArray::plus))
        val dst = dir.resolve("out.ogg")

        assertTrue(OggDemux.opusOnly(swapped, dst))

        assertEquals(setOf(1001), pages(Files.readAllBytes(dst)).map { it.first }.toSet())
    }

    @Test
    fun aSingleStreamFileOrNonOggIsLeftAlone() {
        for (name in listOf("opus.ogg", "opus.opus", "vorbis.ogg", "cbr.mp3", "text.mp3", "empty.mp3")) {
            val dst = dir.resolve("out-$name")
            assertFalse(OggDemux.opusOnly(fixtures.resolve(name), dst), name)
            assertFalse(Files.exists(dst), "$name: nothing written")
        }
    }
}
