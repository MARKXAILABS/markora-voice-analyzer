package com.markxailabs.markora.desktop.player

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Path
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * D-25 player GO measurements, shared by OpusPlayerTest and the `:desktopApp:opusCheck` CLI.
 * Seek accuracy is judged against ffmpeg's own decode of the same file (an independent decoder), not
 * against the position the player reports about itself.
 */
object OpusCheck {
    private const val RATE = OpusPlayer.RATE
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
     * the target; null when the match is too weak to tell (silence, or the samples are not there).
     */
    fun measureSeek(player: OpusPlayer, file: Path, target: Double): SeekResult {
        val t0 = System.nanoTime()
        val got = player.seekTo(target)
        val ours = readMono(player, WINDOW)
        val took = (System.nanoTime() - t0) / 1e6
        val refStart = maxOf(0.0, got - SEARCH_S)
        val ref = ffmpegMono(file, refStart, SEARCH_S * 2 + WINDOW / RATE.toDouble())
        val (lag, corr) = bestLag(ours, ref)
        val err = if (ours.size >= WINDOW / 2 && corr >= 0.5) abs(refStart + lag / RATE.toDouble() - target) * 1000 else null
        return SeekResult(target, got, err, took)
    }

    /** Stretches up to [inputSeconds] from the start at [speed]; counts, times and pitch-checks the output. */
    fun measureSpeed(player: OpusPlayer, speed: Float, inputSeconds: Double = Double.POSITIVE_INFINITY): SpeedResult {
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
     * Frequency of a steady tone by rising zero crossings in four windows over the middle half; null
     * when the windows disagree by more than 1% (not a tone, e.g. speech).
     */
    fun toneFreq(x: ShortArray): Double? {
        if (x.size < RATE) return null
        val quarter = x.size / 4
        val w = quarter / 2
        val f = (0 until 4).map { k ->
            val from = quarter + k * w / 2
            var n = 0
            for (i in from + 1 until from + w) if (x[i - 1] < 0 && x[i] >= 0) n++
            n * RATE.toDouble() / w
        }
        val mean = f.average()
        return if (mean > 0 && f.all { abs(it - mean) / mean <= 0.01 }) mean else null
    }

    private fun readMono(player: OpusPlayer, n: Int): ShortArray {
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

    /** Lag into [ref] where [x] matches best, and the normalised correlation there. */
    private fun bestLag(x: ShortArray, ref: ShortArray): Pair<Int, Double> {
        if (x.isEmpty() || ref.size < x.size) return 0 to 0.0
        var ex = 0.0
        for (v in x) ex += v.toDouble() * v
        var er = 0.0
        for (i in x.indices) er += ref[i].toDouble() * ref[i]
        var best = 0
        var bestC = -1.0
        for (lag in 0..ref.size - x.size) {
            if (lag > 0) {
                val a = ref[lag - 1].toDouble(); val b = ref[lag + x.size - 1].toDouble()
                er += b * b - a * a
            }
            var dot = 0.0
            for (i in x.indices) dot += x[i].toDouble() * ref[lag + i]
            val c = if (ex > 0 && er > 0) dot / sqrt(ex * er) else 0.0
            if (c > bestC) { bestC = c; best = lag }
        }
        return best to bestC
    }
}
