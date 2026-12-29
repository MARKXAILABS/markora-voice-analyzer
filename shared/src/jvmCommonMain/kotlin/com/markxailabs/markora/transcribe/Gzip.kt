package com.markxailabs.markora.transcribe

import kotlinx.io.Buffer
import kotlinx.io.readByteArray
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.DataFormatException
import java.util.zip.Deflater
import java.util.zip.Inflater

private const val HEADER_BYTES = 10
private const val TRAILER_BYTES = 8
private const val BLOCK_BYTES = 64 * 1024

/** ID1, ID2, deflate, no flags, no time, no extra flags, unknown system (RFC 1952). */
private val HEADER = byteArrayOf(0x1f, 0x8b.toByte(), 8, 0, 0, 0, 0, 0, 0, 0xff.toByte())

/** [bytes] as one gzip file (#c-05-ledger): how a raw answer is stored. */
fun gzip(bytes: ByteArray): ByteArray {
    val out = Buffer().apply { write(HEADER) }
    val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true)
    try {
        deflater.setInput(bytes)
        deflater.finish()
        val block = ByteArray(BLOCK_BYTES)
        while (!deflater.finished()) out.write(block, 0, deflater.deflate(block))
    } finally {
        deflater.end()
    }
    out.write(trailer(bytes))
    return out.readByteArray()
}

/** The content of a file made by [gzip]. An [IOException] says that it is not one, is damaged, or holds more than [maxBytes]. */
fun gunzip(bytes: ByteArray, maxBytes: Long): ByteArray {
    if (bytes.size < HEADER_BYTES + TRAILER_BYTES || !bytes.copyOf(HEADER_BYTES).contentEquals(HEADER)) throw IOException("not a stored answer")
    val out = Buffer()
    val inflater = Inflater(true)
    try {
        inflater.setInput(bytes, HEADER_BYTES, bytes.size - HEADER_BYTES - TRAILER_BYTES)
        val block = ByteArray(BLOCK_BYTES)
        while (!inflater.finished()) {
            val n = inflater.inflate(block)
            if (n == 0 && !inflater.finished()) throw IOException("stored answer is cut short")
            out.write(block, 0, n)
            if (out.size > maxBytes) throw IOException("stored answer is over $maxBytes bytes")
        }
    } catch (e: DataFormatException) {
        throw IOException("stored answer is damaged", e)
    } finally {
        inflater.end()
    }
    val content = out.readByteArray()
    if (!trailer(content).contentEquals(bytes.copyOfRange(bytes.size - TRAILER_BYTES, bytes.size))) throw IOException("stored answer is damaged")
    return content
}

/** CRC-32 and length of the content, little-endian. */
private fun trailer(content: ByteArray): ByteArray = ByteBuffer.allocate(TRAILER_BYTES).order(ByteOrder.LITTLE_ENDIAN)
    .putInt(CRC32().apply { update(content) }.value.toInt()).putInt(content.size).array()
