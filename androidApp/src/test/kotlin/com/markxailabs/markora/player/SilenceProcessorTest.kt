package com.markxailabs.markora.player

import android.os.Build
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessingPipeline
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.StreamMetadata
import com.google.common.collect.ImmutableList
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Field
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.random.Random

/** D-18 on Android: Media3's own processing pipeline drives the chain the player's sink gets, on a plain JVM. */
class SilenceProcessorTest {
    init {
        // Media3's Util asks whether this is an emulator when it loads; Build.DEVICE is null here (see PlayerAudioRulesTest).
        val type = Class.forName("sun.misc.Unsafe")
        val unsafe = type.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
        fun call(name: String, vararg args: Pair<Class<*>, Any?>): Any? =
            type.getMethod(name, *args.map { it.first }.toTypedArray()).invoke(unsafe, *args.map { it.second }.toTypedArray())
        val device = Field::class.java to Build::class.java.getDeclaredField("DEVICE")
        call("putObject", Any::class.java to call("staticFieldBase", device), Long::class.java to call("staticFieldOffset", device), Any::class.java to "jvm")
    }

    private val chain = SkipSilenceChain()
    private val pipeline = AudioProcessingPipeline(ImmutableList.copyOf(chain.audioProcessors))

    private fun flush() = pipeline.flush(StreamMetadata.DEFAULT)

    private fun start(format: AudioFormat, skip: Boolean = true) {
        chain.applySkipSilenceEnabled(skip)
        pipeline.configure(format)
        flush()
    }

    private fun pcm16(rate: Int, channels: Int) = AudioFormat(rate, channels, C.ENCODING_PCM_16BIT)

    private fun ShortArray.bytes(): ByteBuffer =
        ByteBuffer.allocateDirect(size * 2).order(ByteOrder.nativeOrder()).also { it.asShortBuffer().put(this) }

    /** What the sink takes, read [step] bytes at a time as an audio line that is nearly full does. */
    private fun MutableList<Short>.take(step: Int = Int.MAX_VALUE) {
        while (true) {
            val out = pipeline.output
            if (!out.hasRemaining()) return
            repeat(minOf(step, out.remaining()) / 2) { add(out.short) }
        }
    }

    private fun MutableList<Short>.queue(pcm: ShortArray) {
        assertTrue("nothing works on the sound", pipeline.isOperational) // else its queueInput takes nothing, for ever
        val input = pcm.bytes()
        while (input.hasRemaining()) {
            pipeline.queueInput(input)
            take()
        }
    }

    private fun MutableList<Short>.end() {
        pipeline.queueEndOfStream()
        take()
        assertTrue(pipeline.isEnded)
    }

    private fun tone(frames: Int, channels: Int = 1) = ShortArray(frames * channels) { if (it / channels % 2 == 0) 9_000 else -9_000 }

    /** Speech-like: loud and quiet stretches of random length, some of them pauses that the rule shortens. */
    private fun recording(rate: Int, channels: Int, random: Random): ShortArray {
        var out = ShortArray(0)
        repeat(12) { n ->
            val frames = if (n % 4 == 1) random.nextInt(rate, rate * 3) else random.nextInt(rate / 100, rate)
            val peak = if (n % 2 == 0) 12_000 else SilenceRule.LEVEL
            out += ShortArray(frames * channels) { random.nextInt(-peak, peak + 1).toShort() }
        }
        return out
    }

    private fun kept(pcm: ShortArray, rate: Int, channels: Int): ShortArray {
        val rule = SilenceRule(rate, channels)
        val ranges = rule.feed(pcm, pcm.size / channels).ranges + rule.finish().ranges
        return ranges.filter { it.play }
            .map { pcm.copyOfRange((it.from * channels).toInt(), (it.until * channels).toInt()) }
            .fold(ShortArray(0)) { all, part -> all + part }
    }

    @Test
    fun samePcmAsTheRule() {
        for ((rate, channels) in listOf(16_000 to 1, 48_000 to 1, 48_000 to 2)) {
            val random = Random(rate + channels)
            val pcm = recording(rate, channels, random)
            val expected = kept(pcm, rate, channels)
            assertTrue("the recording has pauses to shorten", expected.size < pcm.size)
            start(pcm16(rate, channels))
            val heard = buildList {
                var at = 0
                while (at < pcm.size) {
                    val until = minOf(pcm.size, at + channels * random.nextInt(1, rate / 10))
                    queue(pcm.copyOfRange(at, until))
                    at = until
                }
                end()
            }
            assertArrayEquals("$rate Hz, $channels ch", expected, heard.toShortArray())
        }
    }

    /** The sink ends the stream while the line still holds part of the last buffer: that part must stay as it is. */
    @Test
    fun endOfStreamLeavesTheSoundBeforeIt() {
        start(pcm16(1_000, 1))
        val pcm = ShortArray(400) { 9_000 } + ShortArray(500)
        val heard = buildList {
            pipeline.queueInput(pcm.bytes())
            repeat(100) { add(pipeline.output.short) }
            pipeline.queueEndOfStream()
            take(step = 64)
        }
        assertTrue(pipeline.isEnded)
        assertArrayEquals(pcm, heard.toShortArray())
    }

    /** As the sink asks: first the time heard, then the count. [heardMs] is on the clock of the wall, not of the audio. */
    private fun skippedAt(heardMs: Long): Long {
        chain.getMediaDuration(heardMs * 1_000)
        return chain.skippedOutputFrameCount
    }

    /** One sound of 2 s, a pause of 2 s, a sound of 1 s, at 1,000 frames a second: 1,700 frames are dropped. */
    private fun queueOnePause() = buildList {
        queue(tone(2_000))
        queue(ShortArray(2_000))
        queue(tone(1_000))
    }

    @Test
    fun skippedFramesCounted() {
        val format = pcm16(1_000, 1)
        start(format)
        queueOnePause()
        // Media3 decodes ahead of the ear: a pause counts from the moment its gap is heard, 150 ms into it.
        assertEquals(0L, skippedAt(0))
        assertEquals(0L, skippedAt(2_149))
        assertEquals(1_700L, skippedAt(2_151))

        // A toggle or a new speed while playing: the count stands while the old stream is still heard, and never falls.
        // A gap that does not raise it above its highest value is never told to the screen, which then runs on.
        flush()
        assertEquals(1_700L, chain.skippedOutputFrameCount)
        buildList {
            queueOnePause()
            end()
        }
        assertEquals(1_700L, chain.skippedOutputFrameCount)
        assertEquals(1_700L, skippedAt(0))
        assertEquals("at the end of the stream", 3_400L, skippedAt(3_300))

        // Two toggles before the first is heard: the old count is not added to a stream it does not belong to.
        flush()
        flush()
        assertEquals(0L, chain.skippedOutputFrameCount)
        assertEquals(3_400L, skippedAt(0))
    }

    /** The sum the sink makes for the shown position, from the last toggle on. The frames are milliseconds here. */
    private fun positionAt(heardMs: Long): Long = chain.getMediaDuration(heardMs * 1_000) / 1_000 + chain.skippedOutputFrameCount

    @Test
    fun positionStartsAgainAtAToggle() {
        start(pcm16(1_000, 1))
        repeat(3) { toggles ->
            queueOnePause()
            assertEquals("after $toggles toggles", 0L, positionAt(0))
            assertEquals("after $toggles toggles", 2_149L, positionAt(2_149))
            assertEquals("after $toggles toggles", 3_851L, positionAt(2_151))
            flush()
        }
    }

    /** The count follows the audio, not the clock: at 2x the gap comes after half the time. */
    @Test
    fun skippedFramesCountedAtDoubleSpeed() {
        chain.applyPlaybackParameters(PlaybackParameters(2f))
        start(pcm16(16_000, 1))
        buildList {
            queue(tone(32_000))
            queue(ShortArray(32_000))
            queue(tone(16_000))
            end()
        }
        assertEquals(0L, skippedAt(1_025))
        assertEquals(27_200L, skippedAt(1_125))
    }

    @Test
    fun offPassesThrough() {
        val pcm = recording(16_000, 1, Random(3))
        start(pcm16(16_000, 1), skip = false)
        val heard = if (pipeline.isOperational) buildList { queue(pcm); end() }.toShortArray() else pcm
        assertArrayEquals(pcm, heard)
        assertEquals(0L, skippedAt(60_000))
        assertFalse("nothing touches the samples", chain.audioProcessors.any { it.isActive })
    }

    @Test
    fun flushForgetsHeldFrames() {
        start(pcm16(1_000, 1))
        buildList { queue(tone(100) + ShortArray(800)) } // the last 650 quiet frames are held back
        flush()
        val after = tone(500)
        assertArrayEquals(after, buildList { queue(after); end() }.toShortArray())
    }

    @Test
    fun otherFormatsRefused() {
        // Alone: the speed changer after it throws at 24 bits, which the sink turns into 16 before either sees them.
        chain.applySkipSilenceEnabled(true)
        val silence = chain.audioProcessors.first()
        for (encoding in listOf(C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_24BIT)) {
            assertEquals(AudioFormat.NOT_SET, silence.configure(AudioFormat(48_000, 2, encoding)))
            assertFalse(silence.isActive)
            silence.flush(StreamMetadata.DEFAULT)
        }
        assertEquals(pcm16(48_000, 2), silence.configure(pcm16(48_000, 2)))
        assertTrue(silence.isActive)
    }
}
