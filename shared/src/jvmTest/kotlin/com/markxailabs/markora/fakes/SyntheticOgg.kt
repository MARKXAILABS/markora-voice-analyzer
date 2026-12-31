package com.markxailabs.markora.fakes

import com.markxailabs.markora.audio.OggOpusReader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path

/**
 * Ogg/Opus files of any length in the shape of Plaud's: one mono Opus stream grouped with a "PLAUD.AI" stream. Every
 * packet carries its number, so a lost, doubled or misplaced one is seen. The file is written page by page and goes
 * when the test JVM ends; nothing of it is ever committed.
 */
object SyntheticOgg {
    private const val NOTE_SERIAL = 7
    private const val OPUS_SERIAL = 9
    private const val SAMPLES_PER_MS = 48

    /** The first byte of a one-frame packet of so many samples (RFC 6716 §3.1): 2.5, 5, 10, 20, 40 and 60 ms. */
    private val TOC = mapOf(120 to 0x80, 240 to 0x88, 480 to 0x00, 960 to 0x08, 1_920 to 0x10, 2_880 to 0x18)
    val FRAMES: Set<Int> get() = TOC.keys

    /** Packet [n]; another [seed] is another recording. */
    fun packet(n: Int, seed: Int = 1, bytes: Int = 10, frame: Int = 960): ByteArray =
        ByteBuffer.allocate(bytes).put(TOC.getValue(frame).toByte()).putInt(n).put(seed.toByte()).array()

    fun numberOf(packet: ByteArray): Int = ByteBuffer.wrap(packet).getInt(1)

    /** The samples of a [packet], by its first byte. */
    fun frameOf(packet: ByteArray): Int = TOC.entries.single { it.value == packet[0].toInt() and 0xFF }.key

    /** [ogg], which begins with its `OpusHead` page, as surround sound: whole, sound and Opus, but with more channels than the reader knows. */
    fun unreadable(ogg: ByteArray): ByteArray {
        val head = ogg.copyOf(27 + 1 + 19)
        head[27 + 1 + 9] = 6 // channels
        head[27 + 1 + 18] = 1 // mapping family
        ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN).putInt(22, 0).putInt(22, OggOpusReader.crc(0, head))
        return head + ogg.drop(head.size)
    }

    /**
     * Writes [durationMs] of audio to a new file in [dir]. [frame] is the samples per packet at 48 kHz, [bytes] the size of
     * one. A page holds [segments] lacing values: with packets of 255 bytes and more they run over from page to page. The
     * last page says where the audio ends, also inside a packet.
     */
    fun write(dir: Path, durationMs: Long, seed: Int = 1, bytes: Int = 10, frame: Int = 960, segments: Int = 50, preSkip: Int = 0): Path {
        val file = Files.createTempFile(dir, "synthetic", ".ogg").also { it.toFile().deleteOnExit() }
        val end = durationMs * SAMPLES_PER_MS + preSkip
        val packets = Math.toIntExact((end + frame - 1) / frame)
        Files.newOutputStream(file).buffered(1 shl 16).use { out ->
            var seq = 0
            val lacing = ByteBuffer.allocate(255)
            val body = ByteBuffer.allocate(255 * 255)
            var continued = false
            var granule = -1L // no packet ends on the page
            fun page(type: Int, serial: Int, at: Long, seq: Int) {
                val page = ByteBuffer.allocate(27 + lacing.position() + body.position()).order(ByteOrder.LITTLE_ENDIAN)
                    .put("OggS".encodeToByteArray()).put(0).put(type.toByte()).putLong(at).putInt(serial).putInt(seq).putInt(0)
                    .put(lacing.position().toByte()).put(lacing.flip()).put(body.flip())
                out.write(page.putInt(22, OggOpusReader.crc(0, page.array())).array())
                lacing.clear()
                body.clear()
            }
            fun header(type: Int, serial: Int, seq: Int, packet: ByteArray) {
                repeat(packet.size / 255) { lacing.put(-1) }
                lacing.put((packet.size % 255).toByte())
                body.put(packet)
                page(type, serial, 0, seq)
            }
            val head = ByteBuffer.allocate(19).order(ByteOrder.LITTLE_ENDIAN)
                .put("OpusHead".encodeToByteArray()).put(1).put(1).putShort(preSkip.toShort()).putInt(16_000).putShort(0).put(0)
            header(2, OPUS_SERIAL, seq++, head.array())
            header(2, NOTE_SERIAL, 0, "PLAUD.AI".encodeToByteArray() + ByteArray(292))
            header(0, OPUS_SERIAL, seq++, "OpusTags".encodeToByteArray() + ByteArray(8))
            for (n in 0 until packets) {
                val packet = packet(n, seed, bytes, frame)
                var off = 0
                do {
                    if (lacing.position() == segments) {
                        page(if (continued) 1 else 0, OPUS_SERIAL, granule, seq++)
                        continued = off > 0
                        granule = -1
                    }
                    val piece = minOf(255, bytes - off)
                    lacing.put(piece.toByte())
                    body.put(packet, off, piece)
                    off += 255
                } while (piece == 255)
                granule = (n + 1L) * frame
            }
            page(if (continued) 5 else 4, OPUS_SERIAL, end, seq)
        }
        return file
    }
}
