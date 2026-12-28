package com.markxailabs.markora.desktop.player

import com.markxailabs.markora.desktop.requireMacOs
import com.markxailabs.markora.player.PlayerError
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import java.nio.file.Paths
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.LineUnavailableException
import javax.sound.sampled.SourceDataLine
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val RATE = 8000

/** Mono 8 kHz whose sample value names its frame, so a lost, repeated or reordered chunk shows. [failAt]: read() throws from there on. */
private class RampDecoder(override val totalFrames: Long, private val failAt: Long = Long.MAX_VALUE) : PcmDecoder {
    val closed = CountDownLatch(1)
    private var at = 0L
    override val sampleRate = RATE
    override val channels = 1
    override fun read(): ShortArray? {
        if (at >= failAt) throw DecodeFailure()
        if (at >= totalFrames) return null
        val n = minOf(1000L, totalFrames - at).toInt()
        return ShortArray(n) { sampleAt(at + it) }.also { at += n }
    }
    override fun seekToFrame(frame: Long): Long = frame.coerceIn(0, totalFrames).also { at = it }
    override fun close() = closed.countDown()

    class DecodeFailure : Exception("planted")
}

private fun sampleAt(frame: Long): Short = (frame % 30_000).toInt().toShort()

private fun ramp(from: Int, until: Int) = ShortArray(until - from) { sampleAt((from + it).toLong()) }

/** An audio line with a bounded buffer that only [drain] empties: back-pressure and the queued tail happen on demand. */
private class BoundedOutput(private val capacity: Int) : AudioOutput {
    private val taken = ArrayList<Short>()
    private var queued = 0
    private var flushes = 0
    private var running = false
    private var closedCount = 0

    @Synchronized fun taken(): ShortArray = taken.toShortArray()
    @Synchronized fun flushes() = flushes
    @Synchronized fun running() = running
    @Synchronized fun closes() = closedCount

    /** Plays up to [frames] queued frames, as the device would; a stopped line plays nothing. */
    @Synchronized fun drain(frames: Int) { if (running) queued -= minOf(frames, queued) }

    override fun open(sampleRate: Int, channels: Int) = assertEquals(RATE to 1, sampleRate to channels)
    @Synchronized override fun write(pcm: ShortArray, offset: Int, frames: Int): Int {
        val n = minOf(frames, capacity - queued)
        for (i in 0 until n) taken += pcm[offset + i]
        queued += n
        return n
    }
    @Synchronized override fun queuedFrames() = queued
    @Synchronized override fun start() { running = true }
    @Synchronized override fun stop() { running = false }
    @Synchronized override fun flush() { queued = 0; flushes++ }
    @Synchronized override fun close() { closedCount++ }
}

/** P2-WR-07: the player's transitions against an output that fills up, and the real javax.sound line. */
class DesktopPlayerPlaybackTest {
    private val file = Paths.get(System.getProperty("markora.fixtures")).resolve("opus.ogg").toString() // must exist; the decoders are fakes

    private fun await(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (!condition()) {
            assertTrue(System.nanoTime() < end, "timed out waiting: $what")
            Thread.sleep(2)
        }
    }

    private suspend fun DesktopPlayer.reach(status: PlayerStatus): PlayerState = withTimeout(10_000) { state.first { it.status == status } }

    /** [block] on a loaded player over [out]; the decoder must be released afterwards, whatever happened. */
    private fun play(dec: RampDecoder, out: AudioOutput, block: suspend (DesktopPlayer) -> Unit) = runBlocking<Unit> {
        val p = DesktopPlayer(outputFactory = { out }, decoderFactory = { dec })
        p.use {
            it.load(file, null)
            block(it)
        }
        assertTrue(dec.closed.await(10, TimeUnit.SECONDS), "the decoder was never closed")
    }

    /** Back-pressure: a line that takes a part of each chunk, or nothing, still gets every sample once and in order. */
    @Test
    fun aFullLineGetsEverySampleOnceAndInOrder() {
        val out = BoundedOutput(capacity = 700) // smaller than one chunk
        play(RampDecoder(5_300), out) { p ->
            p.play()
            await("the first fill") { out.taken().size == 700 }
            Thread.sleep(50)
            assertEquals(700, out.taken().size, "a full line takes nothing more")
            assertEquals(PlayerStatus.PLAYING, p.state.value.status)
            await("the end") { out.drain(333); p.state.value.status == PlayerStatus.ENDED }
            assertContentEquals(ramp(0, 5_300), out.taken())
        }
        assertEquals(1, out.closes())
    }

    /** ENDED waits for the queued tail to be heard, and the position keeps moving while it plays out. */
    @Test
    fun endedOnlyAfterTheQueuedTailIsPlayed() {
        val out = BoundedOutput(capacity = 100_000)
        play(RampDecoder(4_000), out) { p -> // 500 ms, all of it queued at once
            p.play()
            await("everything queued") { out.taken().size == 4_000 }
            Thread.sleep(50)
            assertEquals(PlayerStatus.PLAYING, p.state.value.status, "ended with the whole file still queued")
            assertEquals(0L, p.state.value.positionMs, "nothing has been heard yet")
            out.drain(2_000)
            await("the position follows what was heard") { p.state.value.positionMs == 250L }
            assertEquals(PlayerStatus.PLAYING, p.state.value.status)
            out.drain(2_000)
            assertEquals(500L, p.reach(PlayerStatus.ENDED).positionMs)
        }
    }

    @Test
    fun pauseStopsTheLineAndResumeContinuesWithoutALostSample() {
        val out = BoundedOutput(capacity = 700)
        play(RampDecoder(5_000), out) { p ->
            p.play()
            await("the first fill") { out.taken().size == 700 }
            out.drain(700)
            await("the second fill") { out.taken().size == 1_400 }
            p.pause()
            assertEquals(PlayerStatus.PAUSED, p.state.value.status)
            await("the line stopped") { !out.running() }
            val heard = out.taken().size
            val at = p.state.value.positionMs
            out.drain(700) // a stopped line plays nothing
            Thread.sleep(50)
            assertEquals(heard, out.taken().size, "a paused player kept writing")
            assertEquals(at, p.state.value.positionMs)
            p.pause() // again: no change
            assertEquals(PlayerStatus.PAUSED, p.state.value.status)
            p.play()
            await("the line started again") { out.running() }
            await("the end") { out.drain(700); p.state.value.status == PlayerStatus.ENDED }
            assertContentEquals(ramp(0, 5_000), out.taken())
            assertEquals(0, out.flushes(), "a flush on pause or resume drops queued audio")
        }
    }

    @Test
    fun aSeekDuringPlaybackDropsTheQueueAndContinuesFromTheTarget() {
        val out = BoundedOutput(capacity = 800)
        play(RampDecoder(16_000), out) { p ->
            p.play()
            await("the first fill") { out.taken().size == 800 }
            p.seekTo(1_500) // frame 12000
            assertEquals(1_500L, p.state.value.positionMs)
            await("audio from the target") { out.taken().size == 1_600 }
            assertEquals(PlayerStatus.PLAYING, p.state.value.status)
            assertEquals(1_500L, p.state.value.positionMs, "nothing after the target has been heard yet")
            assertContentEquals(ramp(0, 800) + ramp(12_000, 12_800), out.taken())
            await("the end") { out.drain(800); p.state.value.status == PlayerStatus.ENDED }
            assertContentEquals(ramp(0, 800) + ramp(12_000, 16_000), out.taken())
        }
    }

    /** A speed change restarts the stream where the listener is, not where the decoder had read to. */
    @Test
    fun aSpeedChangeDuringPlaybackKeepsThePosition() {
        val out = BoundedOutput(capacity = 4_000)
        play(RampDecoder(40_000), out) { p -> // 5 s
            p.play()
            await("the first fill") { out.taken().size == 4_000 }
            out.drain(2_000) // 250 ms heard, 250 ms queued
            await("the refill") { out.taken().size == 6_000 }
            assertEquals(250L, p.state.value.positionMs)
            p.setSpeed(2.0f)
            await("the queue at the old speed is dropped") { out.flushes() == 1 }
            await("the new stream fills the line") { out.queuedFrames() == 4_000 }
            assertEquals(250L, p.state.value.positionMs)
            out.drain(1_000) // 125 ms of output is 250 ms of the recording at 2x
            await("2x moves twice as far") { p.state.value.positionMs == 500L }
        }
    }

    @Test
    fun anOutputThatCannotOpenIsAnErrorAndTheNextLoadRecovers() = runBlocking<Unit> {
        val dec = listOf(RampDecoder(800), RampDecoder(800))
        val loads = AtomicInteger()
        val opens = AtomicInteger()
        val broken = object : AudioOutput by CountingOutput() {
            override fun open(sampleRate: Int, channels: Int) = throw LineUnavailableException("planted")
        }
        val p = DesktopPlayer(
            outputFactory = { if (opens.getAndIncrement() == 0) broken else CountingOutput() },
            decoderFactory = { dec[loads.getAndIncrement()] },
        )
        p.load(file, null)
        p.play()
        assertEquals(PlayerError.OUTPUT_UNAVAILABLE, p.reach(PlayerStatus.ERROR).error)
        assertTrue(dec[0].closed.await(10, TimeUnit.SECONDS), "the decoder outlived the failed output")
        p.play() // not playable until loaded again
        assertEquals(PlayerStatus.ERROR, p.state.value.status)
        p.load(file, null) // "Retry playback"
        assertEquals(null, p.state.value.error)
        p.play()
        p.reach(PlayerStatus.ENDED)
        p.close()
        assertTrue(dec[1].closed.await(10, TimeUnit.SECONDS))
    }

    @Test
    fun aDecodeFailureDuringPlaybackIsAnErrorAndClosesTheLine() {
        val out = BoundedOutput(capacity = 100_000)
        play(RampDecoder(8_000, failAt = 2_000), out) { p ->
            p.play()
            assertEquals(PlayerError.DECODE_FAILED, p.reach(PlayerStatus.ERROR).error)
            await("the line is closed") { out.closes() == 1 }
        }
    }

    /** The real line with silence: it opens, takes PCM without blocking, plays in real time, pauses, drains and ends. */
    @Test
    fun theRealAudioLinePlaysPausesAndEnds() {
        requireMacOs()
        val rate = 48_000
        val info = DataLine.Info(SourceDataLine::class.java, AudioFormat(rate.toFloat(), 16, 1, true, false))
        assumeTrue("no audio output device on this machine", AudioSystem.isLineSupported(info))
        val silence = object : PcmDecoder {
            private var at = 0L
            override val sampleRate = rate
            override val channels = 1
            override val totalFrames = rate * 6L / 5 // 1.2 s
            override fun read(): ShortArray? = if (at >= totalFrames) null else ShortArray(minOf(4_800L, totalFrames - at).toInt()).also { at += it.size }
            override fun seekToFrame(frame: Long): Long = frame.also { at = it }
            override fun close() = Unit
        }
        runBlocking {
            DesktopPlayer(decoderFactory = { silence }).use { p ->
                p.load(file, null)
                p.play()
                await("the position moves with the line") { p.state.value.positionMs in 200L..900L }
                p.pause()
                Thread.sleep(300)
                val at = p.state.value.positionMs
                Thread.sleep(300)
                assertEquals(at, p.state.value.positionMs, "a paused line moved on")
                val resumed = System.nanoTime()
                p.play()
                p.reach(PlayerStatus.ENDED)
                val ms = (System.nanoTime() - resumed) / 1_000_000
                assertTrue(abs(ms - (1_200 - at)) <= 400, "played ${1_200 - at} ms of audio in $ms ms")
            }
        }
    }

    /** The real line's own arithmetic: it never blocks, never takes more than its half-second buffer, and drops it on flush. */
    @Test
    fun theRealAudioLineReportsItsQueue() {
        requireMacOs()
        assumeTrue(
            "no audio output device on this machine",
            AudioSystem.isLineSupported(DataLine.Info(SourceDataLine::class.java, AudioFormat(48_000f, 16, 2, true, false))),
        )
        SourceDataLineOutput().use { o ->
            o.open(48_000, 2)
            assertEquals(0, o.queuedFrames())
            val pcm = ShortArray(2 * 48_000) // one second of silence
            val n = o.write(pcm, 0, 48_000)
            assertTrue(n in 1..24_000, "took $n frames of a 24000-frame buffer")
            assertEquals(n, o.queuedFrames())
            assertEquals(0, o.write(pcm, n, 48_000 - n), "a full line takes nothing")
            o.flush()
            assertEquals(0, o.queuedFrames())
        }
    }
}
