package com.markxailabs.markora.desktop.player

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.system.exitProcess

private fun f3(x: Double) = "%.3f".format(Locale.ROOT, x)

/**
 * `:desktopApp:opusCheck -Pfile=<path> [-Pspeed=1.5] [-Pplay=true] [-Pseconds=30]` (01-15 runs it on a
 * real Plaud file). Prints hashes and numbers only, never the file name (T-08-04).
 * Args: <file> <speed> <play> <seconds>. `samples_ratio` is output/input samples (expect 1/speed);
 * speed and throughput are measured on the first 60 s; `freq_hz` is n/a unless the audio is a steady tone.
 */
fun main(args: Array<String>) {
    require(args.size == 4) { "usage: OpusCheck <file> <speed> <play> <seconds>" }
    val file = Paths.get(args[0])
    val speed = args[1].toFloat()
    val play = args[2].toBooleanStrict()
    val seconds = args[3].toDouble()

    val md = MessageDigest.getInstance("SHA-256")
    Files.newInputStream(file).use { DigestInputStream(it, md).use { d -> d.transferTo(java.io.OutputStream.nullOutputStream()) } }
    val sha = md.digest().joinToString("") { "%02x".format(it) }
    val ffprobe = runCatching { Tools.ffprobeDuration(file) }.getOrNull()
    val ffprobeS = ffprobe?.let(::f3) ?: "n/a"

    val player = runCatching { OpusPlayer(file) }.getOrElse {
        println("OPUS-CHECK file_sha256=$sha codec_ok=false decoded_s=n/a ffprobe_s=$ffprobeS delta_s=n/a")
        System.err.println("open failed: ${it.javaClass.simpleName}")
        exitProcess(1)
    }
    player.use { p ->
        val stats = runCatching { p.decodeAll() }
        val decoded = stats.getOrNull()?.seconds
        val ok = stats.getOrNull()?.truncated == false
        val delta = if (decoded != null && ffprobe != null) f3(decoded - ffprobe) else "n/a"
        println("OPUS-CHECK file_sha256=$sha codec_ok=$ok decoded_s=${decoded?.let(::f3) ?: "n/a"} ffprobe_s=$ffprobeS delta_s=$delta")
        if (stats.isFailure) exitProcess(1)

        val d = p.durationSeconds
        val targets = listOf(
            0.0, 1.5, d * 0.1 + 0.013, d * 0.25 + 0.37, d * 0.333, d * 0.5 + 0.021,
            d * 0.66 + 0.5, d * 0.9 + 0.777, d - 2.0, d - 1.0,
        ).map { it.coerceIn(0.0, maxOf(0.0, d - 0.2)) }
        for (t in targets) {
            val r = OpusCheck.measureSeek(p, file, t)
            println("OPUS-SEEK target=${f3(r.target)} got=${f3(r.got)} err_ms=${r.errMs?.let(::f3) ?: "n/a"} took_ms=${f3(r.tookMs)}")
        }

        val s = OpusCheck.measureSpeed(p, speed, inputSeconds = 60.0)
        println("OPUS-SPEED speed=$speed freq_hz=${s.freqHz?.let(::f3) ?: "n/a"} samples_ratio=${"%.4f".format(Locale.ROOT, s.ratio)}")
        println("OPUS-THROUGHPUT x_realtime=${f3(s.xRealtime)}")

        if (play) {
            p.seekTo(0.0)
            val ps = p.play(speed, seconds).get()
            println("OPUS-PLAY seconds=${f3(ps.seconds)} wall_s=${f3(ps.wallS)} underruns=${ps.underruns}")
        }
    }
}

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
     * the target. Null when the match cannot tell: too weak (silence, samples missing) or ambiguous
     * (another lag more than 1 ms away matches almost as well, as with a pure tone's repeating periods).
     */
    fun measureSeek(player: OpusPlayer, file: Path, target: Double): SeekResult {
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
