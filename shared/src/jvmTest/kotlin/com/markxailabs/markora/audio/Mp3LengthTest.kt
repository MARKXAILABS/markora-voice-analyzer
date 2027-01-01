package com.markxailabs.markora.audio

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** [n] silent frames of the smallest kind there is: MPEG-2, 16 kHz, 8 kbit/s, so 36 bytes for 36 ms each. */
internal fun mp3Frames(n: Int): ByteArray = ByteArray(n * 36).also { b ->
    for (i in b.indices step 36) {
        b[i] = 0xFF.toByte()
        b[i + 1] = 0xF3.toByte()
        b[i + 2] = 0x18
        b[i + 3] = 0xC0.toByte()
    }
}

class Mp3LengthTest {
    private fun fixture(name: String): Path = Paths.get(System.getProperty("markora.fixtures")).resolve(name)

    private fun lengthOf(vararg pieces: ByteArray): Long? {
        val file = Files.createTempFile("mp3-length", ".mp3").also { it.toFile().deleteOnExit() }
        Files.write(file, pieces.reduce(ByteArray::plus))
        return mp3LengthMs(file)
    }

    private val id3v1 = "TAG".encodeToByteArray() + ByteArray(125)

    /** An ID3v2 tag of [size] bytes whose content looks like frames, as a picture in it can. */
    private fun id3v2(size: Int) = "ID3".encodeToByteArray() + byteArrayOf(3, 0, 0, 0, 0, (size shr 7).toByte(), (size and 0x7F).toByte()) + mp3Frames(size / 36 + 1).copyOf(size)

    @Test
    fun lengthFromFrameHeaders() {
        // What `ffprobe -count_packets` counts, in frames of 24 ms. The second one has a variable rate and an ID3 tag.
        for ((name, frames) in listOf("cbr.mp3" to 210, "vbr-id3.mp3" to 210, "truncated.mp3" to 84)) {
            val measured = assertNotNull(mp3LengthMs(fixture(name)), name)
            assertTrue(abs(measured - frames * 24) <= 24, "$name: $measured ms, not $frames frames")
        }
        assertEquals(36_000, lengthOf(mp3Frames(1_000)))
        assertEquals(36_000, lengthOf(id3v2(300), mp3Frames(1_000), id3v1), "tags before and after are no sound")
        val cbr = Files.readAllBytes(fixture("cbr.mp3"))
        assertEquals(mp3LengthMs(fixture("cbr.mp3")), lengthOf(id3v2(300), cbr, id3v1))

        for (name in listOf("text.mp3", "empty.mp3")) assertEquals(null, mp3LengthMs(fixture(name)), name)
        assertEquals(null, lengthOf(ByteArray(10_000)), "no frame")
        assertEquals(null, lengthOf(ByteArray(500), mp3Frames(1), ByteArray(500)), "one header by chance is no frame")
        assertEquals(null, lengthOf(id3v2(300)), "a tag and nothing after it")

        assertEquals(360, lengthOf(mp3Frames(11).copyOf(10 * 36 + 20)), "the last frame is cut off: it stops there")
    }

    /** Else a long recording with a few broken bytes early on would count as a short one, and go out. */
    @Test
    fun brokenBytesInTheMiddle() {
        assertEquals(36_720, lengthOf(mp3Frames(1_000), ByteArray(501), mp3Frames(20)))
    }
}
