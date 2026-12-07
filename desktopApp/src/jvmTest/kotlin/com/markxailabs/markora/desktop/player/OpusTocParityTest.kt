package com.markxailabs.markora.desktop.player

import com.markxailabs.markora.audio.OggOpusReader
import org.concentus.OpusPacketInfo
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The jvmCommon TOC count (RFC 6716 §3.1) must equal Concentus for every header the count reads: all
 * 256 one-byte packets, and every TOC byte with every second byte for 2- and 3-byte packets.
 */
class OpusTocParityTest {
    private fun concentus(p: ByteArray) = OpusPacketInfo.getNumSamples(p, 0, p.size, 48000).coerceAtLeast(0)

    @Test
    fun everyHeaderMatchesConcentus() {
        var compared = 0
        for (toc in 0..255) {
            val one = byteArrayOf(toc.toByte())
            assertEquals(concentus(one), OggOpusReader.opusPacketSamples(one), "toc=$toc len=1")
            compared++
            for (second in 0..255) {
                for (len in 2..3) {
                    val p = ByteArray(len).also { it[0] = toc.toByte(); it[1] = second.toByte() }
                    assertEquals(concentus(p), OggOpusReader.opusPacketSamples(p), "toc=$toc b1=$second len=$len")
                    compared++
                }
            }
        }
        assertEquals(256 + 256 * 256 * 2, compared)
    }

    @Test
    fun emptyIsZero() {
        assertEquals(0, OggOpusReader.opusPacketSamples(ByteArray(0)))
        assertEquals(0, OggOpusReader.samplesIn(ByteArray(0)))
    }
}
