package com.markxailabs.markora.desktop.player

import com.markxailabs.markora.desktop.requireAudioOutput
import com.markxailabs.markora.desktop.requireMacOs
import com.markxailabs.markora.player.PlayerError
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.player.SKIP_MS
import com.markxailabs.markora.player.SPEED_PRESETS
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.AssumptionViolatedException
import java.nio.file.Path
import java.nio.file.Paths
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Headless output: takes everything at once and counts frames, so a 5 s file plays to the end in milliseconds. */
class CountingOutput : AudioOutput {
    @Volatile var frames = 0L
    override fun open(sampleRate: Int, channels: Int) = Unit
    override fun write(pcm: ShortArray, offset: Int, frames: Int): Int = frames.also { this.frames += it }
    override fun queuedFrames(): Int = 0
    override fun start() = Unit
    override fun stop() = Unit
    override fun flush() = Unit
    override fun close() = Unit
}

/** Records who closes it and any use after that; [inRead] / [release] hold a read open, as a slow ExtAudioFileRead would. */
private class TrackedDecoder(private val blockReads: Boolean, override val totalFrames: Long = 8000L * 60) : PcmDecoder {
    val inRead = CountDownLatch(1)
    val release = CountDownLatch(1)
    val closed = CountDownLatch(1)
    val closers = CopyOnWriteArrayList<String>()
    val usesAfterClose = AtomicInteger()
    override val sampleRate = 8000
    override val channels = 1

    private fun touch() { if (closers.isNotEmpty()) usesAfterClose.incrementAndGet() }

    override fun read(): ShortArray {
        touch()
        inRead.countDown()
        if (blockReads) release.await(20, TimeUnit.SECONDS)
        touch() // the native call is still using the handle when it returns
        return ShortArray(4096)
    }

    override fun seekToFrame(frame: Long): Long = frame.also { touch() }

    override fun close() {
        closers += Thread.currentThread().name
        closed.countDown()
    }
}

/** An hour of a voice-like tone at 16 kHz, its pitch going up and down between 90 and 250 Hz. [onRead] gets the frames read before. */
private class HourOfVoice(private val onRead: (Long) -> Unit) : PcmDecoder {
    private var at = 0L
    override val sampleRate = 16_000
    override val channels = 1
    override val totalFrames = 3_600L * sampleRate
    private val minute = ShortArray(60 * sampleRate).also { pcm ->
        var phase = 0.0
        for (i in pcm.indices) {
            phase += 2 * PI * (170 + 80 * sin(2 * PI * i / (7.0 * sampleRate))) / sampleRate
            pcm[i] = (9_000 * sin(phase) + 4_000 * sin(2 * phase)).toInt().toShort()
        }
    }

    override fun read(): ShortArray? {
        onRead(at)
        if (at == totalFrames) return null
        val from = (at % minute.size).toInt()
        return minute.copyOfRange(from, from + 1_600).also { at += 1_600 }
    }

    override fun seekToFrame(frame: Long): Long = frame.also { at = it }
    override fun close() = Unit
}

/**
 * The DesktopPlayer state machine over the Concentus path (runs on every OS): C-10 statuses, ±15 s clamping,
 * the 0.75×–2× speed range, errors, and the Ogg codec routing (02-CHECKER-ISSUES Opus/Vorbis warning).
 */
class DesktopPlayerTest {
    private fun fx(name: String): Path = Paths.get(System.getProperty("markora.fixtures")).resolve(name)

    private fun player(out: CountingOutput = CountingOutput()) = DesktopPlayer(outputFactory = { out })

    @Test
    fun loadIsReadyWithDuration() = runBlocking<Unit> {
        player().use { p ->
            p.load(fx("opus.ogg").toString(), null)
            val s = p.state.value
            assertEquals(PlayerStatus.READY, s.status)
            assertEquals(5000L, s.durationMs)
            assertEquals(0L, s.positionMs)
            assertEquals(null, s.error)
        }
    }

    @Test
    fun playIsPlayingThenEndedAtTheEnd() = runBlocking<Unit> {
        val out = CountingOutput()
        player(out).use { p ->
            p.load(fx("opus.ogg").toString(), null)
            p.play()
            assertEquals(PlayerStatus.PLAYING, p.state.value.status)
            val end = withTimeout(10_000) { p.state.first { it.status == PlayerStatus.ENDED } }
            assertEquals(5000L, end.positionMs)
            assertTrue(abs(out.frames - 240_000L) <= 480, "1.0x output ${out.frames} frames, want 240000")
            p.play() // from ENDED: starts again at 0
            assertEquals(PlayerStatus.PLAYING, p.state.value.status)
            withTimeout(10_000) { p.state.first { it.status == PlayerStatus.ENDED } }
        }
    }

    @Test
    fun skipClampsToZeroAndDuration() = runBlocking<Unit> {
        player().use { p ->
            p.load(fx("opus.ogg").toString(), null)
            assertEquals(15_000L, SKIP_MS)
            p.skipBy(SKIP_MS)
            assertEquals(5000L, p.state.value.positionMs)
            p.skipBy(-SKIP_MS)
            assertEquals(0L, p.state.value.positionMs)
            p.seekTo(2500)
            assertEquals(2500L, p.state.value.positionMs)
            p.skipBy(-1000)
            assertEquals(1500L, p.state.value.positionMs)
            assertEquals(PlayerStatus.READY, p.state.value.status)
        }
    }

    @Test
    fun speedRangeIsEnforced() = runBlocking<Unit> {
        player().use { p ->
            p.load(fx("opus.ogg").toString(), null)
            for (s in SPEED_PRESETS) {
                p.setSpeed(s)
                assertEquals(s, p.state.value.speed)
            }
            assertFailsWith<IllegalArgumentException> { p.setSpeed(2.5f) }
            assertFailsWith<IllegalArgumentException> { p.setSpeed(0.5f) }
            assertEquals(2.0f, p.state.value.speed)
        }
    }

    @Test
    fun speed2xHalvesTheOutput() = runBlocking<Unit> {
        val out = CountingOutput()
        player(out).use { p ->
            p.load(fx("opus.ogg").toString(), null)
            p.setSpeed(2.0f)
            p.play()
            withTimeout(10_000) { p.state.first { it.status == PlayerStatus.ENDED } }
            assertTrue(abs(out.frames - 120_000L) <= 1200, "2x output ${out.frames} frames, want 120000 within 1%")
        }
    }

    /**
     * D-15, D-18: the marked line is the one that is heard, also after an hour without a seek or a pause. The line plays at once, so
     * whenever the player reads on, everything read before is heard but the 31 ms that the speed change may hold back.
     */
    private fun positionHoldsForAnHour(speed: Float, skipSilence: Boolean) = runBlocking<Unit> {
        var worst = 0L
        var last = 0L
        var back = 0L
        var readMs = 0L
        lateinit var p: DesktopPlayer
        val voice = HourOfVoice { read ->
            val shown = p.state.value.positionMs
            readMs = read / 16
            worst = maxOf(worst, abs(readMs - shown))
            back = maxOf(back, last - shown)
            last = shown
        }
        p = DesktopPlayer(outputFactory = ::CountingOutput, decoderFactory = { voice })
        p.use {
            p.setSpeed(speed)
            p.setSkipSilence(skipSilence)
            p.load(fx("opus.ogg").toString(), null)
            p.play()
            withTimeout(60_000) { p.state.first { it.status == PlayerStatus.ENDED } }
        }
        assertEquals(3_600_000, readMs, "control: it was looked at until the end")
        assertTrue(worst <= 150, "${speed}x, skip silence $skipSilence: the position was $worst ms off")
        assertEquals(0, back, "${speed}x, skip silence $skipSilence: the position went back")
    }

    @Test
    fun positionHoldsForAnHourAt1_75x() = positionHoldsForAnHour(1.75f, skipSilence = false)

    /** Nobody pauses in this hour, so no skip puts the position right either. */
    @Test
    fun positionHoldsForAnHourOfTalkWithSkipSilence() = positionHoldsForAnHour(1.75f, skipSilence = true)

    @Test
    fun positionHoldsForAnHourAtTheOtherSpeeds() = (SPEED_PRESETS - 1.75f).forEach { positionHoldsForAnHour(it, skipSilence = false) }

    private fun assertReleasedByPlaybackThread(dec: TrackedDecoder) {
        assertTrue(dec.closed.await(10, TimeUnit.SECONDS), "the decoder was never closed")
        assertEquals(listOf("desktop-player"), dec.closers.toList(), "closed once, by the thread that reads it")
        assertEquals(0, dec.usesAfterClose.get(), "the decoder was used after close (a freed native handle)")
    }

    /** P2-CR-01 route 1: a second stop, while the first waits for the thread, must not free what the thread is reading. */
    @Test
    fun concurrentStopsNeverCloseTheDecoderMidRead() = runBlocking<Unit> {
        val dec = TrackedDecoder(blockReads = true)
        val p = DesktopPlayer(outputFactory = ::CountingOutput, decoderFactory = { dec })
        p.load(fx("opus.ogg").toString(), null)
        p.play()
        assertTrue(dec.inRead.await(10, TimeUnit.SECONDS))
        val first = thread { p.close() }
        while (first.state != Thread.State.TIMED_WAITING && first.isAlive) Thread.sleep(1) // it has taken the worker and joins it
        p.close()
        assertEquals(emptyList(), dec.closers.toList(), "closed while the playback thread was inside read()")
        dec.release.countDown()
        first.join()
        p.close() // a later stop is a no-op
        assertReleasedByPlaybackThread(dec)
    }

    /** P2-CR-01 route 2: an output that opens slower than stop() waits; the handle outlives the wait and the line never starts. */
    @Test
    fun stopDuringASlowOutputOpenLeavesTheDecoderToItsThread() = runBlocking<Unit> {
        val dec = TrackedDecoder(blockReads = false)
        val opening = CountDownLatch(1)
        val open = CountDownLatch(1)
        val started = AtomicInteger()
        val out = object : AudioOutput by CountingOutput() {
            override fun open(sampleRate: Int, channels: Int) {
                opening.countDown()
                open.await(20, TimeUnit.SECONDS)
            }
            override fun start() { started.incrementAndGet() }
        }
        val p = DesktopPlayer(outputFactory = { out }, decoderFactory = { dec })
        p.load(fx("opus.ogg").toString(), null)
        p.play()
        assertTrue(opening.await(10, TimeUnit.SECONDS))
        p.close() // returns when its wait for the thread runs out
        assertEquals(emptyList(), dec.closers.toList(), "closed while the playback thread was still alive")
        open.countDown()
        assertReleasedByPlaybackThread(dec)
        assertEquals(0, started.get(), "a stopped player started the audio line")
    }

    /** A decoder factory whose open for [heldFile] waits for [release], as a long Ogg scan does. */
    private class HeldOpen(private val heldFile: String, private val held: () -> PcmDecoder, private val other: () -> PcmDecoder) {
        val opening = CountDownLatch(1)
        val release = CountDownLatch(1)
        fun open(path: Path): PcmDecoder {
            if (path.fileName.toString() != heldFile) return other()
            opening.countDown()
            assertTrue(release.await(20, TimeUnit.SECONDS))
            return held()
        }
    }

    private fun CoroutineScope.loadAndPlay(p: DesktopPlayer, name: String): Job = launch(Dispatchers.Default) {
        p.load(fx(name).toString(), null)
        p.play() // as LibraryController.play does
    }

    /** P2-WR-01: close() while the file is still being opened wins: nothing is installed, nothing plays, the handle is released. */
    @Test
    fun closeDuringALoadInstallsNothing() = runBlocking<Unit> {
        val dec = TrackedDecoder(blockReads = false)
        val held = HeldOpen("opus.ogg", { dec }, { error("one file only") })
        val outputs = AtomicInteger()
        val p = DesktopPlayer(outputFactory = { outputs.incrementAndGet(); CountingOutput() }, decoderFactory = held::open)
        val load = loadAndPlay(p, "opus.ogg")
        assertTrue(held.opening.await(10, TimeUnit.SECONDS))
        p.close()
        held.release.countDown()
        load.join()
        val after = p.state.value
        p.close()
        assertEquals(PlayerStatus.IDLE, after.status, "a closed player came back to life")
        assertTrue(dec.closed.await(10, TimeUnit.SECONDS), "the opened decoder was never closed")
        assertEquals(1, dec.closers.size)
        assertEquals(0, outputs.get(), "a closed player opened the audio line")
    }

    /** P2-WR-01: the same race when the open fails: the error belongs to a load nobody waits for. */
    @Test
    fun closeDuringALoadThatFailsStaysIdle() = runBlocking<Unit> {
        val held = HeldOpen("opus.ogg", { throw java.io.IOException("malformed") }, { error("one file only") })
        val p = DesktopPlayer(outputFactory = ::CountingOutput, decoderFactory = held::open)
        val load = loadAndPlay(p, "opus.ogg")
        assertTrue(held.opening.await(10, TimeUnit.SECONDS))
        p.close()
        held.release.countDown()
        load.join()
        assertEquals(PlayerStatus.IDLE, p.state.value.status)
        assertEquals(null, p.state.value.error)
    }

    /** P2-WR-01: the newer of two overlapping loads owns the player, whichever file opens first. */
    @Test
    fun anOlderLoadNeverReplacesANewerOne() = runBlocking<Unit> {
        val old = TrackedDecoder(blockReads = false, totalFrames = 8000L * 10)
        val new = TrackedDecoder(blockReads = true, totalFrames = 8000L * 20)
        val held = HeldOpen("opus.ogg", { old }, { new })
        val outputs = AtomicInteger()
        val p = DesktopPlayer(outputFactory = { outputs.incrementAndGet(); CountingOutput() }, decoderFactory = held::open)
        val first = loadAndPlay(p, "opus.ogg")
        assertTrue(held.opening.await(10, TimeUnit.SECONDS))
        p.load(fx("opus.opus").toString(), null)
        held.release.countDown()
        first.join()
        val after = p.state.value
        assertTrue(new.inRead.await(10, TimeUnit.SECONDS))
        assertEquals(20_000L, after.durationMs, "the older file replaced the newer one")
        assertTrue(old.closed.await(10, TimeUnit.SECONDS), "the superseded decoder was never closed")
        assertEquals(emptyList(), new.closers.toList(), "the current decoder must stay open")
        p.close()
        new.release.countDown()
        assertReleasedByPlaybackThread(new)
        assertTrue(outputs.get() <= 1, "two recordings opened an audio line")
    }

    /** P2-WR-01: a load cancelled while the file opens still closes what it opened (AudioToolbox has no cleaner). */
    @Test
    fun aCancelledLoadClosesItsDecoder() = runBlocking<Unit> {
        val dec = TrackedDecoder(blockReads = false)
        val held = HeldOpen("opus.ogg", { dec }, { error("one file only") })
        val p = DesktopPlayer(outputFactory = ::CountingOutput, decoderFactory = held::open)
        val load = loadAndPlay(p, "opus.ogg")
        assertTrue(held.opening.await(10, TimeUnit.SECONDS))
        load.cancel()
        held.release.countDown()
        load.join()
        assertTrue(dec.closed.await(2, TimeUnit.SECONDS), "the opened decoder leaked")
        assertEquals(1, dec.closers.size)
        p.close()
    }

    @Test
    fun missingFileIsFileMissing() = runBlocking<Unit> {
        player().use { p ->
            p.load(fx("no-such-file.ogg").toString(), 1234)
            assertEquals(PlayerStatus.ERROR, p.state.value.status)
            assertEquals(PlayerError.FILE_MISSING, p.state.value.error)
        }
    }

    @Test
    fun unstoredFormatIsUnsupported() = runBlocking<Unit> {
        player().use { p ->
            p.load(fx("native.flac").toString(), null)
            assertEquals(PlayerStatus.ERROR, p.state.value.status)
            assertEquals(PlayerError.UNSUPPORTED_FORMAT, p.state.value.error)
        }
    }

    /** 02-CHECKER-ISSUES Opus/Vorbis warning, Opus half: Ogg/Opus (.ogg and .opus) takes Concentus and decodes every sample. */
    @Test
    fun oggOpusRoutesToConcentusAndDecodesEverySample() = runBlocking<Unit> {
        for (name in listOf("opus.ogg", "opus.opus")) {
            val f = fx(name)
            assertEquals(DecodePath.CONCENTUS_OPUS, decodePathFor(f), name)
            openDecoder(f).use { d ->
                assertIs<OpusDecoder>(d, name)
                assertEquals(1, d.channels, name)
                assertEquals(48000, d.sampleRate, name)
                assertEquals(240_000L, d.totalFrames, name)
                var n = 0L
                while (true) n += (d.read() ?: break).size / d.channels
                assertEquals(240_000L, n, "$name decoded frames")
            }
            player().use { p ->
                p.load(f.toString(), null)
                assertEquals(DecodePath.CONCENTUS_OPUS, p.decodePath, name)
            }
        }
    }

    /** Every positive fixture's route, without decoding (so it runs off macOS too): only OpusHead goes to Concentus. */
    @Test
    fun routingIsByCodecInsideOgg() {
        val want = mapOf(
            "opus.ogg" to DecodePath.CONCENTUS_OPUS, "opus.opus" to DecodePath.CONCENTUS_OPUS,
            "vorbis.ogg" to DecodePath.AUDIOTOOLBOX, "aac.m4a" to DecodePath.AUDIOTOOLBOX,
            "alac.m4a" to DecodePath.AUDIOTOOLBOX, "cbr.mp3" to DecodePath.AUDIOTOOLBOX,
            "vbr-id3.mp3" to DecodePath.AUDIOTOOLBOX, "s16.wav" to DecodePath.AUDIOTOOLBOX,
            "f32.wav" to DecodePath.AUDIOTOOLBOX,
        )
        for ((name, path) in want) assertEquals(path, decodePathFor(fx(name)), name)
    }

    @Test
    fun macOnlyGuardFailsUnderRequireAndSkipsOtherwise() {
        assertFailsWith<AssertionError> { requireMacOs(osName = "Linux", required = true) }
        assertFailsWith<AssumptionViolatedException> { requireMacOs(osName = "Linux", required = false) }
        requireMacOs(osName = "Mac OS X", required = true) // returns
    }

    @Test
    fun audioOutputGuardFailsUnderRequireAndSkipsOtherwise() {
        assertFailsWith<AssertionError> { requireAudioOutput(available = false, required = true) }
        assertFailsWith<AssumptionViolatedException> { requireAudioOutput(available = false, required = false) }
        requireAudioOutput(available = true, required = true) // returns
    }
}
