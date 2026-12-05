package com.markxailabs.markora.desktop.player

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Path
import kotlin.math.abs
import kotlin.math.sqrt

// Test-only since 02-05 (D-32): these measures use ffmpeg as the independent reference, and no shipping
// class shells out to ffmpeg. Moved unchanged from jvmMain OpusCheck.kt; AudioCheck.kt is the CLI now.

/**
 * D-25 player GO measurements used by OpusPlayerTest.
 * Seek accuracy is judged against ffmpeg's own decode of the same file (an independent decoder), not
 * against the position the player reports about itself.
 */
object OpusCheck {
    private const val RATE = OpusDecoder.RATE
    private const val WINDOW = 4800 // 100 ms compared per seek
    private const val SEARCH_S = 0.1 // reference starts this far before the reported position

    data class SeekResult(val target: Double, val got: Double, val errMs: Double?, val tookMs: Double)
    data class SpeedResult(val inSamples: Long, val outSamples: Long, val freqHz: Double?, val wallS: Double) {
        val ratio: Double get() = outSamples.toDouble() / inSamples
        val xRealtime: Double get() = inSamples / RATE.toDouble() / wallS
    }

    /**
     * Seeks to [target], reads the first 100 ms, and times both. The error is where ffmpeg places those
     * samples (best normalised cross-correlation against its decode around the reported position) minus
     * the target. Null when the match cannot tell: too weak (silence, samples missing) or ambiguous
     * (another lag more than 1 ms away matches almost as well, as with a pure tone's repeating periods).
     */
    fun measureSeek(player: OpusDecoder, file: Path, target: Double): SeekResult {
        val t0 = System.nanoTime()
        val got = player.seekTo(target)
        val ours = readMono(player, WINDOW)
        val took = (System.nanoTime() - t0) / 1e6
        val refStart = maxOf(0.0, got - SEARCH_S)
        val ref = ffmpegMono(file, refStart, SEARCH_S * 2 + WINDOW / RATE.toDouble())
        val m = bestLag(ours, ref)
        val sure = ours.size >= WINDOW / 2 && m.corr >= 0.5 && m.corr - m.runnerUp >= 0.02
        val err = if (sure) abs(refStart + m.lag / RATE.toDouble() - target) * 1000 else null
        return SeekResult(target, got, err, took)
    }

    /** Stretches up to [inputSeconds] from the start at [speed]; counts, times and pitch-checks the output. */
    fun measureSpeed(player: OpusDecoder, speed: Float, inputSeconds: Double = Double.POSITIVE_INFINITY): SpeedResult {
        val t0 = System.nanoTime()
        player.seekTo(0.0)
        val out = ArrayList<ShortArray>()
        var outSamples = 0L
        for (chunk in player.stream(speed, inputSeconds)) {
            out += chunk
            outSamples += chunk.size / player.channels
        }
        val wall = (System.nanoTime() - t0) / 1e9
        val inSamples = minOf(player.totalSamples, if (inputSeconds.isInfinite()) Long.MAX_VALUE else (inputSeconds * RATE).toLong())
        return SpeedResult(inSamples, outSamples, toneFreq(mono(out, player.channels)), wall)
    }

    /**
     * Frequency of a steady tone from the periods between rising zero crossings over the middle half.
     * Null unless at least 90% of periods sit within 5% of the median (noise and speech have a steady
     * crossing *rate* but irregular periods; the 10% slack absorbs Sonic's splice points).
     */
    fun toneFreq(x: ShortArray): Double? {
        if (x.size < RATE) return null
        val periods = ArrayList<Int>()
        var last = -1
        for (i in x.size / 4 + 1 until x.size * 3 / 4) if (x[i - 1] < 0 && x[i] >= 0) {
            if (last >= 0) periods += i - last
            last = i
        }
        if (periods.size < 100) return null
        val median = periods.sorted()[periods.size / 2].toDouble()
        val steady = periods.filter { abs(it - median) <= 0.05 * median }
        return if (steady.size >= 0.9 * periods.size) RATE / steady.average() else null
    }

    private fun readMono(player: OpusDecoder, n: Int): ShortArray {
        val chunks = ArrayList<ShortArray>()
        var got = 0
        while (got < n) {
            val c = player.read() ?: break
            chunks += c
            got += c.size / player.channels
        }
        return mono(chunks, player.channels).let { if (it.size > n) it.copyOf(n) else it }
    }

    private fun mono(chunks: List<ShortArray>, channels: Int): ShortArray {
        val out = ShortArray(chunks.sumOf { it.size } / channels)
        var o = 0
        for (c in chunks) for (i in 0 until c.size / channels) {
            var s = 0
            for (ch in 0 until channels) s += c[i * channels + ch]
            out[o++] = (s / channels).toShort()
        }
        return out
    }

    /** ffmpeg's decode (libopus) of [durS] seconds from [startS], mono 48 kHz. */
    private fun ffmpegMono(file: Path, startS: Double, durS: Double): ShortArray {
        val b = Tools.runBytes("ffmpeg", "-v", "error", "-ss", "%.6f".format(java.util.Locale.ROOT, startS), "-i", file.toString(),
            "-t", "%.6f".format(java.util.Locale.ROOT, durS), "-f", "s16le", "-ac", "1", "-ar", "$RATE", "-")
        val out = ShortArray(b.size / 2)
        ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(out)
        return out
    }

    private class Match(val lag: Int, val corr: Double, val runnerUp: Double)

    /** Lag into [ref] where [x] matches best, its normalised correlation, and the best one more than 1 ms away. */
    private fun bestLag(x: ShortArray, ref: ShortArray): Match {
        if (x.isEmpty() || ref.size < x.size) return Match(0, 0.0, 0.0)
        var ex = 0.0
        for (v in x) ex += v.toDouble() * v
        var er = 0.0
        for (i in x.indices) er += ref[i].toDouble() * ref[i]
        val c = DoubleArray(ref.size - x.size + 1)
        for (lag in c.indices) {
            if (lag > 0) {
                val a = ref[lag - 1].toDouble(); val b = ref[lag + x.size - 1].toDouble()
                er += b * b - a * a
            }
            var dot = 0.0
            for (i in x.indices) dot += x[i].toDouble() * ref[lag + i]
            c[lag] = if (ex > 0 && er > 0) dot / sqrt(ex * er) else 0.0
        }
        val best = c.indices.maxBy { c[it] }
        val runnerUp = c.indices.filter { abs(it - best) > RATE / 1000 }.maxOfOrNull { c[it] } ?: 0.0
        return Match(best, c[best], runnerUp)
    }
}
