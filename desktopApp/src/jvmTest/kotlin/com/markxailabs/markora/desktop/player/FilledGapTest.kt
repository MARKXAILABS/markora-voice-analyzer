package com.markxailabs.markora.desktop.player

import com.markxailabs.markora.audio.OggOpusReader
import com.markxailabs.markora.audio.OggOpusWriter
import com.markxailabs.markora.transcript.Span
import com.markxailabs.markora.transcript.SpanRole
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertTrue

/** MO-CR-01, #c-04-spans: what the writer puts in the place of missing audio is heard by two decoders as time that passes, and nothing around it changes. */
class FilledGapTest {
    private val dir: Path = createTempDirectory("filled-gap").also { it.toFile().deleteOnExit() }

    /** 12 s of noise that swells four times a second, so that no stretch sounds like another. */
    private fun encode(name: String, vararg how: String): Path = dir.resolve(name).also {
        Tools.run(
            "ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "anoisesrc=d=12:c=pink:r=48000:a=0.3:seed=11,tremolo=f=4:d=0.8", "-ac", "1",
            "-c:a", "libopus", *how, "$it",
        )
    }

    /** [ogg], in which [gapMs] are missing after its page [after]: the pages behind it say that much more. Returns where the gap begins, in ms. */
    private fun withGap(ogg: Path, out: Path, after: Int, gapMs: Long): Long = OggOpusReader(ogg).use { r ->
        val bytes = Files.readAllBytes(ogg)
        val all = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        for (page in r.pages.drop(after)) {
            val at = page.offset.toInt()
            val end = (page.dataOffset + page.lacing.sum()).toInt()
            all.putLong(at + 6, page.granule + gapMs * 48).putInt(at + 22, 0)
            all.putInt(at + 22, OggOpusReader.crc(0, bytes.copyOfRange(at, end)))
        }
        Files.write(out, bytes)
        (r.pages[after].granule - r.startGranule - r.preSkip) / 48
    }

    private fun built(ogg: Path, out: Path): Long = OggOpusReader(ogg).use { r ->
        val ms = (r.lastGranule - r.startGranule - r.preSkip + 47) / 48
        Files.write(out, OggOpusWriter(r).rebuild(listOf(Span(SpanRole.CORE, 0, ms))))
        ms
    }

    private fun concentus(ogg: Path): ShortArray = OpusDecoder(ogg).use { d ->
        generateSequence { d.read() }.fold(ArrayList<ShortArray>()) { all, chunk -> all.apply { add(chunk) } }.flatMap { it.asList() }.toShortArray()
    }

    private fun ffmpeg(ogg: Path): ShortArray {
        val pcm = Tools.runBytes("ffmpeg", "-v", "error", "-i", "$ogg", "-f", "s16le", "-ac", "1", "-ar", "48000", "-")
        return ShortArray(pcm.size / 2).also { ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }
    }

    /** 1 = the same sound. */
    private fun likeness(a: List<Short>, b: List<Short>): Double {
        var ab = 0.0
        var aa = 0.0
        var bb = 0.0
        for (i in a.indices) {
            ab += a[i].toDouble() * b[i]
            aa += a[i].toDouble() * a[i]
            bb += b[i].toDouble() * b[i]
        }
        return ab / sqrt(aa * bb)
    }

    @Test
    fun timePassesAndTheRestSoundsTheSame() {
        val gapMs = 3_000L
        for ((name, how) in mapOf(
            "speech" to arrayOf("-application", "voip", "-b:a", "12k"), "both" to arrayOf("-application", "voip", "-b:a", "24k"),
            "music" to arrayOf("-application", "audio", "-b:a", "48k"), "60 ms" to arrayOf("-frame_duration", "60", "-b:a", "16k"),
        )) {
            val sound = encode("$name.ogg", *how)
            val plain = dir.resolve("$name-plain.ogg").also { built(sound, it) }
            val broken = dir.resolve("$name-broken.ogg")
            val fromMs = withGap(sound, broken, after = 5, gapMs)
            val filled = dir.resolve("$name-filled.ogg")
            val spansMs = built(broken, filled)
            for ((decoder, decode) in mapOf<String, (Path) -> ShortArray>("Concentus" to ::concentus, "ffmpeg" to ::ffmpeg)) {
                val want = decode(plain).asList()
                val got = decode(filled).asList()
                val why = "$name, $decoder"
                assertTrue(abs(got.size / 48.0 - spansMs) <= 60, "$why: ${got.size / 48} ms of sound, the spans say $spansMs")
                val gap = got.size - want.size // whole frames, and never more than is missing
                assertTrue(gapMs * 48 - gap in 0 until 60 * 48, "$why: ${gap / 48} ms were put in")
                val from = (fromMs * 48).toInt() // the page that the gap follows ends here, a few ms of pre-skip aside
                assertContentEquals(want.subList(0, from), got.subList(0, from), "$why: before the gap")
                val later = from + 48_000 // a decoder needs a moment to find back
                val like = likeness(want.subList(later, want.size - 4_800), got.subList(later + gap, got.size - 4_800))
                assertTrue(like > 0.99, "$why: after the gap $like")
            }
            val seconds = Tools.ffprobeDuration(filled)
            assertTrue(abs(seconds * 1_000 - spansMs) <= 60, "$name: ffprobe says $seconds s, the spans say $spansMs ms")
            println("FilledGapTest $name: spans $spansMs ms, ffprobe ${(seconds * 1_000).toLong()} ms, without the gap ${Tools.ffprobeDuration(plain)} s")
        }
    }
}
