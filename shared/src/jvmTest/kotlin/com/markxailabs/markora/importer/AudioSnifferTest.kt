package com.markxailabs.markora.importer

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.concurrent.thread
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeBytes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** C-11 / C-15 / D-16: the format of record comes from the bytes alone, for every committed fixture. */
class AudioSnifferTest {
    private val fixtures: Path = Paths.get(System.getProperty("markora.fixtures"))
    private val dir: Path = createTempDirectory("sniff")

    /** Head-based and file-based sniffs must agree; the head is capped at HEAD_BYTES like the importer's. */
    private fun sniff(name: String): Sniffed? {
        val p = fixtures.resolve(name)
        val bytes = Files.readAllBytes(p)
        val byHead = AudioSniffer.sniff(bytes.copyOf(minOf(bytes.size, AudioSniffer.HEAD_BYTES)), bytes.size.toLong())
        assertEquals(byHead, AudioSniffer.sniff(p), "head and file sniff disagree for $name")
        return byHead
    }

    private fun audio(name: String, ext: String) {
        val s = sniff(name)
        assertEquals(ext, (s as? Sniffed.Audio)?.ext, "$name sniffed as $s")
        assertEquals(s, Sniffed.Audio(ext, MIME.getValue(ext)))
        assertTrue(ext in AudioSniffer.STORED_EXTS)
    }

    private fun unsupported(name: String, kind: UnsupportedKind) = assertEquals(Sniffed.Unsupported(kind), sniff(name))

    @Test fun pos_aac_m4a() = audio("aac.m4a", "m4a")
    @Test fun pos_alac_m4a() = audio("alac.m4a", "m4a")
    @Test fun pos_cbr_mp3() = audio("cbr.mp3", "mp3")
    @Test fun pos_vbr_id3_mp3() = audio("vbr-id3.mp3", "mp3")
    @Test fun pos_s16_wav() = audio("s16.wav", "wav")
    @Test fun pos_f32_wav() = audio("f32.wav", "wav")
    @Test fun pos_opus_ogg() = audio("opus.ogg", "ogg")

    /** An Opus file named `.opus` is stored as `.ogg`: the name is never consulted (C-11). */
    @Test fun pos_opus_opus() = audio("opus.opus", "ogg")
    @Test fun pos_vorbis_ogg() = audio("vorbis.ogg", "ogg")

    @Test fun neg_mp3_in_wav() = unsupported("mp3-in.wav", UnsupportedKind.WAV_CODEC)
    @Test fun neg_adts_aac() = unsupported("adts.aac", UnsupportedKind.ADTS)
    @Test fun neg_native_flac() = unsupported("native.flac", UnsupportedKind.FLAC)
    @Test fun neg_text_mp3() = assertNull(sniff("text.mp3"))
    @Test fun neg_empty_mp3() = assertNull(sniff("empty.mp3"))

    /** The first 40% of cbr.mp3 still has valid frame headers: it sniffs mp3 and the decode check refuses it. */
    @Test fun trunc_sniffs_mp3() = audio("truncated.mp3", "mp3")

    @Test
    fun mimeAndNameIgnored() {
        val text = dir.resolve("x.wav").also { it.writeBytes(Files.readAllBytes(fixtures.resolve("text.mp3"))) }
        assertNull(AudioSniffer.sniff(text))
        val ogg = dir.resolve("x.mp3").also { it.writeBytes(Files.readAllBytes(fixtures.resolve("opus.ogg"))) }
        assertEquals(Sniffed.Audio("ogg", "audio/ogg"), AudioSniffer.sniff(ogg))
        val flac = dir.resolve("x.m4a").also { it.writeBytes(Files.readAllBytes(fixtures.resolve("native.flac"))) }
        assertEquals(Sniffed.Unsupported(UnsupportedKind.FLAC), AudioSniffer.sniff(flac))
    }

    /** An ID3 tag bigger than the 64 KiB head (cover art): the file sniff reads the frame at the tag's end. */
    @Test
    fun id3BeyondHeadReadFromFile() {
        val mp3 = Files.readAllBytes(fixtures.resolve("cbr.mp3"))
        val tagBody = 100_000
        val synchsafe = ByteArray(4) { i -> ((tagBody shr (7 * (3 - i))) and 0x7f).toByte() }
        val bytes = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0) + synchsafe + ByteArray(tagBody) + mp3
        val p = dir.resolve("art.bin").also { it.writeBytes(bytes) }
        assertEquals(Sniffed.Audio("mp3", "audio/mpeg"), AudioSniffer.sniff(p))
        assertNull(AudioSniffer.sniff(bytes.copyOf(AudioSniffer.HEAD_BYTES), bytes.size.toLong()), "the head alone cannot see the frame")
        val noFrame = dir.resolve("tag-only.bin").also { it.writeBytes(bytes.copyOf(10 + tagBody) + "not audio".toByteArray()) }
        assertNull(AudioSniffer.sniff(noFrame), "an ID3 tag with no MPEG frame after it is not audio")
    }

    /** WAVE_FORMAT_EXTENSIBLE (0xFFFE) is judged by its SubFormat: PCM stored, anything else unsupported. */
    @Test
    fun wavExtensible() {
        fun wav(subFormat: Int): ByteArray {
            val b = ByteBuffer.allocate(12 + 8 + 40 + 8).order(ByteOrder.LITTLE_ENDIAN)
            b.put("RIFF".toByteArray()).putInt(b.capacity() - 8).put("WAVE".toByteArray())
            b.put("fmt ".toByteArray()).putInt(40).putShort(0xfffe.toShort()).putShort(1).putInt(48_000).putInt(96_000)
            b.putShort(2).putShort(16).putShort(22).putShort(16).putInt(4).putShort(subFormat.toShort()).put(ByteArray(14))
            b.put("data".toByteArray()).putInt(0)
            return b.array()
        }
        assertEquals(Sniffed.Audio("wav", "audio/wav"), AudioSniffer.sniff(wav(1), 68))
        assertEquals(Sniffed.Unsupported(UnsupportedKind.WAV_CODEC), AudioSniffer.sniff(wav(0x55), 68))
    }

    /** P3-CR-01: a chunk length that is negative as an Int must end the walk, not stall it at the same offset. */
    @Test
    fun wavHugeChunkLengthEnds() {
        for (len in listOf(0xFFFFFFF8L, 0xFFFFFFF0L, 0xFFFFFFFFL, 0x7FFFFFFFL)) {
            val b = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN)
            b.put("RIFF".toByteArray()).putInt(56).put("WAVE".toByteArray()).put("JUNK".toByteArray()).putInt(len.toInt())
            var result: Result<Sniffed?>? = null
            val t = thread(isDaemon = true) { result = runCatching { AudioSniffer.sniff(b.array(), 64) } }
            t.join(2_000)
            assertFalse(t.isAlive, "sniff still looping for chunk length 0x${len.toString(16)}")
            assertNull(result!!.getOrThrow(), "chunk length 0x${len.toString(16)}")
        }
    }

    private companion object {
        val MIME = mapOf("ogg" to "audio/ogg", "mp3" to "audio/mpeg", "m4a" to "audio/mp4", "wav" to "audio/wav")
    }
}
