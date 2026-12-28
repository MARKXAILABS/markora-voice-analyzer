package com.markxailabs.markora.desktop.player

import java.nio.file.Paths
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.system.exitProcess

/**
 * `:desktopApp:audioCheck -Pfile=<path>`, also run inside the packaged runtime (D-21 spike gate, D-32).
 * Prints one line, numbers and enum words only, never the file name (T-12):
 * `AUDIOCHECK ext=<ext> path=<CONCENTUS_OPUS|AUDIOTOOLBOX|n/a> durationMs=<n> decodedMs=<n> seeks=<n> maxSeekErrMs=<n> maxSeekMs=<n> ok=<true|false>`.
 * No external tool is called: the reference for each seek is this decoder's own full decode.
 */
fun main(args: Array<String>) {
    require(args.size == 1) { "usage: AudioCheck <file>" }
    val path = Paths.get(args[0])
    // Only a known extension is printed: in "Call with Dr. Example" the text after the dot is part of the name.
    val ext = path.fileName.toString().substringAfterLast('.', "").lowercase().takeIf { it in DesktopPlayer.SUPPORTED_EXTS } ?: "other"
    val r = runCatching { AudioCheck.run(path) }.getOrElse {
        val route = runCatching { decodePathFor(path).name }.getOrDefault("n/a") // reads an Ogg file: it can be what failed
        println("AUDIOCHECK ext=$ext path=$route durationMs=n/a decodedMs=n/a seeks=0 maxSeekErrMs=n/a maxSeekMs=n/a ok=false")
        System.err.println("decode failed: ${it.javaClass.simpleName} ${(it as? DecodeException)?.message ?: ""}")
        exitProcess(1)
    }
    val err = r.maxSeekErrMs?.let { "%.3f".format(Locale.ROOT, it) } ?: "n/a"
    println(
        "AUDIOCHECK ext=$ext path=${r.path} durationMs=${r.durationMs} decodedMs=${r.decodedMs} seeks=${r.seekErrMs.count { it != null }} " +
            "maxSeekErrMs=$err maxSeekMs=${"%.3f".format(Locale.ROOT, r.maxSeekMs)} ok=${r.ok}",
    )
    if (!r.ok) exitProcess(1)
}

/**
 * Decode to the end, then seek to 0/25/50/75/95 % and place each seek's first 100 ms in the full decode by
 * normalised cross-correlation (mono mix). A seek is unmeasured (null) when the match is weak or ambiguous
 * (silence, a pure tone). Shared by the CLI and AudioToolboxPlayerTest.
 */
object AudioCheck {
    val FRACTIONS = listOf(0.0, 0.25, 0.5, 0.75, 0.95)

    /** D-25 bars: a seek lands within 60 ms, decode length agrees with the header within 60 ms. */
    const val MAX_ERR_MS = 60.0

    /** The best lag must beat every lag more than 1 ms away by this much, or the seek is unmeasured. */
    private const val MARGIN = 0.005

    data class Report(
        val path: DecodePath,
        val sampleRate: Int,
        val channels: Int,
        val totalFrames: Long,
        val decodedFrames: Long,
        val targets: List<Long>,
        val seekErrFrames: List<Long?>,
        val maxSeekMs: Double,
    ) {
        val durationMs: Long get() = totalFrames * 1000 / sampleRate
        val decodedMs: Long get() = decodedFrames * 1000 / sampleRate
        val seekErrMs: List<Double?> get() = seekErrFrames.map { it?.let { f -> f * 1000.0 / sampleRate } }
        val maxSeekErrMs: Double? get() = if (seekErrMs.any { it == null }) null else seekErrMs.maxOfOrNull { it!! }
        val ok: Boolean
            get() = decodedFrames > 0 && abs(decodedMs - durationMs) <= MAX_ERR_MS &&
                maxSeekErrMs.let { it != null && it <= MAX_ERR_MS }
    }

    fun run(file: java.nio.file.Path): Report {
        val path = decodePathFor(file)
        openDecoder(file).use { d ->
            val rate = d.sampleRate
            val targets = FRACTIONS.map { (d.totalFrames * it).toLong() }
            // Per target (all shrink near the end so skip + run + search fit before it): drop the first 50 ms after
            // the seek (an MP3 bit reservoir or the Opus pre-roll may still be refilling: a sound glitch, not a
            // position error), search ±100 ms, and compare up to 500 ms. A slow sweep is nearly periodic over
            // 100 ms, so a one-period shift would match almost as well; over 500 ms the true lag stands alone.
            val skip = targets.map { minOf(rate / 20L, (d.totalFrames - it) / 4) }
            val search = targets.map { minOf(rate / 10L, (d.totalFrames - it) / 4) }
            val window = targets.mapIndexed { i, t -> minOf(rate / 2L, d.totalFrames - t - skip[i] - search[i]).toInt() }
            // Keep only the reference windows around each target, so a 1-hour file never sits in memory.
            val refStart = targets.mapIndexed { i, t -> maxOf(0L, t + skip[i] - search[i]) }
            val refs = targets.map { ShortArrayBuilder() }
            var pos = 0L
            while (true) {
                val c = d.read() ?: break
                val mono = mono(c, d.channels)
                for (i in targets.indices) {
                    val from = refStart[i]
                    val to = targets[i] + skip[i] + window[i] + search[i]
                    val a = maxOf(from, pos)
                    val b = minOf(to, pos + mono.size)
                    if (b > a) refs[i].add(mono, (a - pos).toInt(), (b - pos).toInt())
                }
                pos += mono.size
            }
            var maxSeekMs = 0.0
            val errs = targets.mapIndexed { i, t ->
                val t0 = System.nanoTime()
                d.seekToFrame(t)
                val ours = readMono(d, (skip[i] + window[i]).toInt()).let { it.copyOfRange(minOf(it.size, skip[i].toInt()), it.size) }
                maxSeekMs = maxOf(maxSeekMs, (System.nanoTime() - t0) / 1e6)
                val m = bestLag(ours, refs[i].build(), rate)
                val sure = ours.size == window[i] && ours.isNotEmpty() && m.corr >= 0.9 && m.corr - m.runnerUp >= MARGIN
                if (sure) abs(refStart[i] + m.lag - skip[i] - t) else null
            }
            return Report(path, rate, d.channels, d.totalFrames, pos, targets, errs, maxSeekMs)
        }
    }

    private class ShortArrayBuilder {
        private var a = ShortArray(0)
        private var n = 0
        fun add(src: ShortArray, from: Int, to: Int) {
            if (n + to - from > a.size) a = a.copyOf(maxOf(2 * a.size, n + to - from))
            src.copyInto(a, n, from, to)
            n += to - from
        }
        fun build(): ShortArray = a.copyOf(n)
    }

    private fun readMono(d: PcmDecoder, n: Int): ShortArray {
        val out = ShortArrayBuilder()
        var got = 0
        while (got < n) {
            val m = mono(d.read() ?: break, d.channels)
            val take = minOf(m.size, n - got)
            out.add(m, 0, take)
            got += take
        }
        return out.build()
    }

    private fun mono(c: ShortArray, channels: Int): ShortArray {
        if (channels == 1) return c
        return ShortArray(c.size / channels) { i ->
            var s = 0
            for (ch in 0 until channels) s += c[i * channels + ch]
            (s / channels).toShort()
        }
    }

    private class Match(val lag: Int, val corr: Double, val runnerUp: Double)

    /** Lag into [ref] where [x] matches best, its normalised correlation, and the best one more than 1 ms away. */
    private fun bestLag(x: ShortArray, ref: ShortArray, rate: Int): Match {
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
        val runnerUp = c.indices.filter { abs(it - best) > rate / 1000 }.maxOfOrNull { c[it] } ?: 0.0
        return Match(best, c[best], runnerUp)
    }
}
