package com.markxailabs.markora.desktop.transcribe

import com.markxailabs.markora.transcribe.PartGate
import com.markxailabs.markora.transcript.SttPrice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.math.BigDecimal
import java.math.RoundingMode
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.READ
import java.nio.file.StandardOpenOption.WRITE

/** The runaway stop of all proof runs together (D-10). Raising it is this one constant, recorded in evidence. */
internal const val RUNAWAY_STOP_USD = 60L

private const val MICRO = 1_000_000L

/** [microUsd] as a plain number of US$, exact. */
internal fun usd(microUsd: Long): String = BigDecimal.valueOf(microUsd, 6).toPlainString()

/**
 * What the proof runs may have spent (#c-13-runner): one JSON line per request, on the disk before the request is allowed, so
 * a run that is killed has counted what it may have sent. Money is counted in whole micro-US$. A file that cannot be read to its
 * last line allows nothing. One file serves every run, so the check and the line are one step under one lock.
 */
internal class SpendLedger(private val file: Path) {
    /** Asked by the lane before each part. It does not name the language, so the dearer rate counts. */
    fun gate(run: String) = PartGate { uploadMs -> withContext(Dispatchers.IO) { reserve(run, uploadMs) } }

    /** True, and one more line, when [microUsd] still fits under the stop. Otherwise false, and the file is as it was. */
    fun reserve(run: String, uploadMs: Long, microUsd: Long = SttPrice.microUsd(uploadMs, "multi")): Boolean {
        if (!RUN_NAME.matches(run) || uploadMs < 0 || microUsd < 0) return false
        return try {
            Files.createDirectories(file.parent)
            locked { ch ->
                val spent = total(ch)
                val fits = spent != null && microUsd <= RUNAWAY_STOP_USD * MICRO - spent
                if (fits) {
                    val minutes = BigDecimal.valueOf(uploadMs).divide(BigDecimal(60_000), 3, RoundingMode.HALF_UP)
                    val line = ByteBuffer.wrap("{\"run\":\"$run\",\"minutes\":$minutes,\"expected_usd\":${usd(microUsd)}}\n".encodeToByteArray())
                    ch.position(ch.size())
                    while (line.hasRemaining()) ch.write(line)
                    ch.force(true)
                }
                fits
            }
        } catch (_: IOException) {
            false // what cannot be counted is not sent
        }
    }

    /** Everything the lines name, or null when one of them cannot be read. No file means nothing was spent. */
    fun spentMicroUsd(): Long? = if (Files.notExists(file)) 0 else try { locked(::total) } catch (_: IOException) { null }

    /**
     * The only way to the file. A thread of this program waits at [JVM_LOCK], because a second `lock()` in one JVM throws. And
     * the system drops the file's lock as soon as this program closes any other handle on it, so there is never another one.
     */
    private fun <T> locked(act: (FileChannel) -> T): T = synchronized(JVM_LOCK) {
        FileChannel.open(file, CREATE, READ, WRITE).use { ch -> ch.lock().use { act(ch) } }
    }

    private fun total(ch: FileChannel): Long? {
        val bytes = ByteBuffer.allocate(Math.toIntExact(ch.size()))
        while (bytes.hasRemaining() && ch.read(bytes, bytes.position().toLong()) >= 0) { /* a read may give a part only */ }
        val lines = bytes.array().decodeToString().split('\n')
        if (lines.last().isNotEmpty()) return null // cut before its end
        return lines.dropLast(1).sumOf {
            val (whole, micro) = (LINE.matchEntire(it) ?: return null).destructured
            whole.toLong() * MICRO + micro.toLong()
        }
    }

    private companion object {
        val JVM_LOCK = Any()

        /** At most 9 digits of whole US$, so that no line can overflow the sum. */
        val LINE = Regex("""\{"run":"[A-Za-z0-9_-]+","minutes":\d+\.\d{3},"expected_usd":(\d{1,9})\.(\d{6})\}""")
    }
}
