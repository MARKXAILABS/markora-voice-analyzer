package com.markxailabs.markora.transcript

/** Where one word stands: UTF-16 offsets `[charStart, charEnd)` in its line's stored text, and original audio time. */
data class WordBorder(val charStart: Int, val charEnd: Int, val startMs: Long, val endMs: Long)

/**
 * The only encoder and decoder of `transcript_segment.words` and `machineWords` (C-02): character start, character
 * end, start ms and end ms of each word, as four little-endian Int32.
 */
object PackedWords {
    private const val BYTES_PER_WORD = 16

    fun encode(words: List<WordBorder>): ByteArray {
        val out = ByteArray(words.size * BYTES_PER_WORD)
        words.forEachIndexed { i, w ->
            put(out, i * BYTES_PER_WORD, w.charStart)
            put(out, i * BYTES_PER_WORD + 4, w.charEnd)
            put(out, i * BYTES_PER_WORD + 8, int32(w.startMs))
            put(out, i * BYTES_PER_WORD + 12, int32(w.endMs))
        }
        return out
    }

    fun decode(bytes: ByteArray): List<WordBorder> {
        require(bytes.size % BYTES_PER_WORD == 0) { "${bytes.size} bytes are not whole words" }
        return List(bytes.size / BYTES_PER_WORD) { i ->
            val at = i * BYTES_PER_WORD
            WordBorder(get(bytes, at), get(bytes, at + 4), get(bytes, at + 8).toLong(), get(bytes, at + 12).toLong())
        }
    }

    /** 24 days fit; a time beyond that is a broken answer and must not wrap round into a plausible one. */
    private fun int32(ms: Long): Int {
        require(ms in 0..Int.MAX_VALUE) { "$ms ms does not fit" }
        return ms.toInt()
    }

    private fun put(out: ByteArray, at: Int, value: Int) = repeat(4) { out[at + it] = (value ushr (8 * it)).toByte() }

    private fun get(bytes: ByteArray, at: Int): Int = (0..3).sumOf { (bytes[at + it].toInt() and 0xff) shl (8 * it) }
}
