package com.markxailabs.markora.desktop.player

import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.player.SPEED_PRESETS
import kotlinx.coroutines.runBlocking
import sonic.Sonic
import java.nio.file.Paths
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val HZ = 8000
private const val PER_MS = HZ / 1000
private const val WITHIN = 150 * PER_MS // T-14

private fun loud(ms: Int) = true to ms
private fun quiet(ms: Int) = false to ms

/**
 * Stereo 8 kHz audio of loud and quiet stretches. The two channels of a frame together name its number, so a frame
 * that is lost, heard twice or out of place shows. Loud: right is at least 1000. Quiet: both stay within ±511.
 */
private class Script(vararg stretches: Pair<Boolean, Int>) {
    val loudAt: List<IntRange>
    val frames: Int

    init {
        var at = 0
        val loud = ArrayList<IntRange>()
        for ((isLoud, ms) in stretches) {
            if (isLoud) loud += at until at + ms * PER_MS
            at += ms * PER_MS
        }
        loudAt = loud
        frames = at
        check(frames <= 512 * 512) { "too long to number every frame" }
    }

    private val pcm = ShortArray(frames * 2).also { p ->
        for (f in 0 until frames) {
            p[2 * f] = (f % 512).toShort()
            p[2 * f + 1] = (-(f / 512)).toShort()
        }
        for (f in loudAt.flatten()) {
            p[2 * f] = (1000 + f % 20_000).toShort()
            p[2 * f + 1] = (1000 + f / 20_000).toShort()
        }
    }

    fun decoder(): PcmDecoder = object : PcmDecoder {
        private var at = 0L
        override val sampleRate = HZ
        override val channels = 2
        override val totalFrames = frames.toLong()
        override fun read(): ShortArray? {
            if (at >= totalFrames) return null
            val n = minOf(777L, totalFrames - at)
            return pcm.copyOfRange(2 * at.toInt(), 2 * (at + n).toInt()).also { at += n }
        }
        override fun seekToFrame(frame: Long): Long = frame.coerceIn(0, totalFrames).also { at = it }
        override fun close() = Unit
    }
}

/** One frame of what the line was given, as the pair of its samples. */
private data class Heard(val left: Short, val right: Short) {
    val loud get() = right > 512

    /** The frame number it carries; true only for audio that no speed change has mixed. */
    val source get() = if (loud) (right - 1000) * 20_000 + left - 1000 else -right * 512 + left
}

/** A fake audio line that plays only when the test says so. It makes no sound. */
private class TestLine(private val capacity: Int = 4_000) : AudioOutput {
    private val queue = ArrayDeque<Heard>()
    private val heard = ArrayList<Heard>()
    private var flushes = 0
    private var polls = 0

    /** Plays up to [frames] queued frames; returns the number of [polls] before that. */
    @Synchronized fun play(frames: Int): Int {
        repeat(minOf(frames, queue.size)) { heard += queue.removeFirst() }
        return polls
    }
    @Synchronized fun heard(): List<Heard> = heard.toList()
    @Synchronized fun flushes() = flushes
    @Synchronized fun full() = queue.size == capacity

    /** How often the player has asked for the queue, which it does once for each position it publishes. */
    @Synchronized fun polls() = polls

    override fun open(sampleRate: Int, channels: Int) = assertEquals(HZ to 2, sampleRate to channels)
    @Synchronized override fun write(pcm: ShortArray, offset: Int, frames: Int): Int {
        val n = minOf(frames, capacity - queue.size)
        for (i in offset until offset + n) queue += Heard(pcm[2 * i], pcm[2 * i + 1])
        return n
    }
    @Synchronized override fun queuedFrames(): Int = queue.size.also { polls++ }
    override fun start() = Unit
    override fun stop() = Unit
    @Synchronized override fun flush() { queue.clear(); flushes++ }
    override fun close() = Unit
}

/** T-14 on the Mac: long pauses are left out, no word is, and the shown position is where the sound is. */
class SkipSilenceTest {
    private val file = Paths.get(System.getProperty("markora.fixtures")).resolve("opus.ogg").toString() // must exist; the decoders are fakes

    /** One pause of every length from 1,000 to 3,750 ms, with a click of 100 ms after each. */
    private val clicks = Script(quiet(400), *(0 until 12).flatMap { listOf(loud(100), quiet(1_000 + 250 * it)) }.toTypedArray(), loud(100), quiet(500))

    private fun await(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (!condition()) {
            assertTrue(System.nanoTime() < end, "timed out waiting: $what")
            Thread.sleep(1)
        }
    }

    /** The line plays [frames] frames and the player has published a position since. */
    private fun DesktopPlayer.hear(line: TestLine, frames: Int) {
        val before = line.play(frames)
        await("a position after the sound") { line.polls() >= before + 4 || state.value.status == PlayerStatus.ENDED }
    }

    private fun DesktopPlayer.hearAll(line: TestLine, step: Int, each: () -> Unit = {}) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(60)
        while (state.value.status != PlayerStatus.ENDED) {
            assertTrue(System.nanoTime() < end, "the file never ends: ${state.value}")
            hear(line, step)
            each()
        }
    }

    /** Runs [act], which must make the player start its stream again, and waits until the old queue is gone. */
    private fun DesktopPlayer.restarting(line: TestLine, act: () -> Unit) {
        val before = line.flushes()
        act()
        await("the stream to start again") { line.flushes() == before + 1 }
        hear(line, 0)
    }

    private fun withPlayer(line: () -> AudioOutput, decoder: () -> PcmDecoder, block: suspend (DesktopPlayer) -> Unit) = runBlocking<Unit> {
        DesktopPlayer(outputFactory = line, decoderFactory = { decoder() }).use { block(it) }
    }

    private fun DesktopPlayer.positionFrame() = state.value.positionMs.toInt() * PER_MS

    /** While a click is heard, the position is within 150 ms of the place in the recording that is heard. */
    private fun positionHolds(speed: Float) {
        val line = TestLine()
        withPlayer({ line }, clicks::decoder) { p ->
            p.setSkipSilence(true)
            p.setSpeed(speed)
            p.load(file, null)
            p.play()
            val checked = HashSet<Int>()
            p.hearAll(line, step = 320) {
                val heard = line.heard()
                if (p.state.value.status == PlayerStatus.PLAYING && heard.lastOrNull()?.loud == true) {
                    val starts = clickStarts(heard)
                    val here = clicks.loudAt[starts.size - 1].first + ((heard.size - starts.last()) * speed).toInt()
                    val off = abs(p.positionFrame() - here)
                    assertTrue(off <= WITHIN, "${speed}x, click ${starts.size}: the position is ${off / PER_MS} ms off")
                    checked += starts.size
                }
            }
            assertEquals(clicks.loudAt.size, clickStarts(line.heard()).size, "${speed}x: a click is missing")
            assertEquals(clicks.loudAt.size, checked.size, "${speed}x: a click was never checked")
            val want = (400 + 12 * 300 + 13 * 100 + 500) * PER_MS / speed
            assertTrue(abs(line.heard().size - want) <= want / 50, "${speed}x: ${line.heard().size} frames heard, want about $want")
        }
    }

    /** Where in [heard] each click begins: after 50 ms without one, because a slowed-down click can show a short dent at its edge. */
    private fun clickStarts(heard: List<Heard>): List<Int> {
        val loud = heard.indices.filter { heard[it].loud }
        return loud.filterIndexed { i, at -> i == 0 || at - loud[i - 1] > 50 * PER_MS }
    }

    @Test
    fun positionAfterSkipsAt1x() = positionHolds(1.0f)

    @Test
    fun positionAfterSkipsAt2x() = positionHolds(2.0f)

    /** The other speeds of the player bar; at 1.75x the speed change itself rounds, which must not add up over skips. */
    @Test
    fun positionAfterSkipsAtTheOtherSpeeds() = (SPEED_PRESETS - 1.0f - 2.0f).forEach(::positionHolds)

    @Test
    fun positionNeverGoesBack() {
        for (speed in listOf(1.0f, 1.75f, 2.0f)) {
            val line = TestLine()
            withPlayer({ line }, clicks::decoder) { p ->
                p.setSkipSilence(true)
                p.setSpeed(speed)
                p.load(file, null)
                p.play()
                val shown = arrayListOf(0L)
                p.hearAll(line, step = 160) { shown += p.state.value.positionMs }
                assertEquals(shown.sorted(), shown, "${speed}x")
                assertEquals(clicks.frames / PER_MS.toLong(), shown.last(), "${speed}x")
                assertTrue(line.heard().size * speed < clicks.frames / 2, "${speed}x: no pause was left out")
            }
        }
    }

    /**
     * What was heard at 1x, frame by frame. [shown] holds pairs of (frames heard, position frame then): each position
     * lies between the last frame heard and the next one, and within 150 ms of a loud one.
     */
    private fun assertTrue1x(heard: List<Heard>, shown: List<Pair<Int, Int>>) {
        for ((n, at) in shown) {
            if (n == 0 || n >= heard.size) continue
            val last = heard[n - 1].source
            assertTrue(at > last - PER_MS && at <= heard[n].source, "position $at after frame $last, before frame ${heard[n].source}")
            if (heard[n - 1].loud) assertTrue(at - last <= WITHIN, "position $at while frame $last is heard")
        }
    }

    private fun assertInOrder(heard: List<Heard>) {
        for (i in 1 until heard.size) assertTrue(heard[i].source > heard[i - 1].source, "frame ${heard[i].source} heard after ${heard[i - 1].source}")
    }

    @Test
    fun toggleWhilePlaying() {
        val line = TestLine()
        withPlayer({ line }, clicks::decoder) { p ->
            p.load(file, null)
            p.play()
            val shown = ArrayList<Pair<Int, Int>>()
            var on = false
            var steps = 0
            p.hearAll(line, step = 160) {
                shown += line.heard().size to p.positionFrame()
                if (p.state.value.status == PlayerStatus.PLAYING && ++steps % 37 == 0) { // every 740 ms: inside clicks, at both ends of pauses, in the middle
                    on = !on
                    p.restarting(line) { p.setSkipSilence(on) }
                    shown += line.heard().size to p.positionFrame()
                }
            }
            val heard = line.heard()
            assertInOrder(heard)
            assertEquals(clicks.loudAt.flatten(), heard.filter { it.loud }.map { it.source }, "every loud frame once")
            assertTrue1x(heard, shown)
            val jumps = (1 until heard.size).count { heard[it].source - heard[it - 1].source > 1 }
            assertTrue(jumps >= 3, "on: only $jumps pauses were shortened")
            var run = 0
            val longest = heard.maxOf { h -> run = if (h.loud) 0 else run + 1; run }
            assertTrue(longest > 1_000 * PER_MS, "off: no pause was heard in full")
        }
    }

    // loud 0-500, pause 500-4500, loud 4500-5000, pause 5000-8000, loud 8000-8500
    private val talk = Script(loud(500), quiet(4_000), loud(500), quiet(3_000), loud(500))

    /** Plays [talk] for 300 ms, seeks to [toMs] and plays to the end; returns what was heard after the seek. */
    private fun hearFrom(toMs: Int): List<Heard> {
        val line = TestLine()
        val shown = ArrayList<Pair<Int, Int>>()
        var before = 0
        withPlayer({ line }, talk::decoder) { p ->
            p.setSkipSilence(true)
            p.load(file, null)
            p.play()
            await("the first sound") { line.full() }
            repeat(15) { p.hear(line, 160) }
            // 500 ms are queued, so the first pause is already left out behind the sound: that must not reach the new place
            await("the queue behind the first pause") { line.full() }
            before = line.heard().size
            assertEquals(300, p.state.value.positionMs.toInt())
            p.restarting(line) { p.seekTo(toMs.toLong()) }
            assertEquals(toMs, p.state.value.positionMs.toInt(), "the position after the seek")
            p.hearAll(line, step = 160) { shown += line.heard().size - before to p.positionFrame() }
        }
        val heard = line.heard().drop(before)
        assertEquals(toMs * PER_MS, heard.first().source, "the first frame after the seek")
        assertInOrder(heard)
        assertTrue1x(heard, shown)
        assertEquals(talk.loudAt.flatten().filter { it >= toMs * PER_MS }, heard.filter { it.loud }.map { it.source }, "every loud frame once")
        return heard
    }

    @Test
    fun seekIntoAPause() {
        // 2000 ms of the first pause are left, so it is a long one still
        assertEquals((300 + 500 + 300 + 500) * PER_MS, hearFrom(2_500).size)
        // 500 ms are left: too short to shorten
        assertEquals((500 + 500 + 300 + 500) * PER_MS, hearFrom(4_000).size)
    }

    @Test
    fun seekPastAPause() = assertEquals((300 + 300 + 500) * PER_MS, hearFrom(4_700).size)

    /** [PcmDecoder.stream] as it was before skip silence, line by line. */
    private fun streamBefore(dec: PcmDecoder, speed: Float): List<Heard> {
        val sonic = Sonic(dec.sampleRate, dec.channels).apply { setSpeed(speed); setPitch(1.0f) }
        val out = ShortArray(4096 * dec.channels)
        val all = ArrayList<Heard>()
        fun drain() {
            while (sonic.samplesAvailable() > 0) {
                val n = sonic.readShortFromStream(out, 4096)
                for (i in 0 until n) all += Heard(out[2 * i], out[2 * i + 1])
            }
        }
        while (true) {
            val pcm = dec.read() ?: break
            sonic.writeShortToStream(pcm, pcm.size / dec.channels)
            drain()
        }
        sonic.flushStream()
        drain()
        return all
    }

    private suspend fun DesktopPlayer.hearFile(line: TestLine): List<Heard> {
        val before = line.heard().size
        load(file, null)
        play()
        hearAll(line, step = 4_000)
        return line.heard().drop(before)
    }

    @Test
    fun offIsBitIdentical() {
        for (speed in listOf(1.0f, 1.75f, 2.0f)) {
            val line = TestLine()
            withPlayer({ line }, clicks::decoder) { p ->
                val today = streamBefore(clicks.decoder(), speed)
                p.setSpeed(speed)
                assertEquals(today, p.hearFile(line), "${speed}x, never switched on")
                p.setSkipSilence(true)
                assertTrue(p.hearFile(line).size < today.size / 2, "${speed}x: switched on, and nothing is left out")
                p.setSkipSilence(false)
                assertEquals(today, p.hearFile(line), "${speed}x, switched off again")
            }
        }
    }

    @Test
    fun toggleSurvivesLoad() {
        val line = TestLine()
        withPlayer({ line }, talk::decoder) { p ->
            p.setSkipSilence(true)
            val want = (500 + 300 + 500 + 300 + 500) * PER_MS
            assertEquals(want, p.hearFile(line).size, "the first file")
            assertEquals(want, p.hearFile(line).size, "the next file")
        }
    }

    /** [total] frames of silence that cost nothing to make. */
    private class Silence(override val totalFrames: Long) : PcmDecoder {
        val closed = CountDownLatch(1)
        private val block = ShortArray(2 * 1000)
        private var at = 0L
        override val sampleRate = HZ
        override val channels = 2
        override fun read(): ShortArray? = if (at >= totalFrames) null else block.also { at += 1000 }
        override fun seekToFrame(frame: Long): Long = frame.also { at = it }
        override fun close() = closed.countDown()
    }

    /** An hour of silence is passed at once, and while a longer one is passed the player still answers. */
    @Test
    fun aLongSilenceNeverHoldsThePlayer() {
        val hour = TestLine()
        withPlayer({ hour }, { Silence(3_600L * HZ) }) { p ->
            p.setSkipSilence(true)
            p.load(file, null)
            p.play()
            await("the end of an hour of silence") { hour.play(100); p.state.value.status == PlayerStatus.ENDED }
            assertEquals(300 * PER_MS, hour.heard().size)
        }
        val line = TestLine()
        val endless = Silence(100_000L * 3_600 * HZ)
        withPlayer({ line }, { endless }) { p ->
            p.setSkipSilence(true)
            p.load(file, null)
            p.play()
            await("the position inside the silence") { line.play(100); p.state.value.positionMs > 60_000 } // the line plays only what is queued by then
            p.restarting(line) { p.seekTo(10_000) }
            p.pause()
            assertEquals(PlayerStatus.PAUSED, p.state.value.status)
            p.close()
            assertTrue(endless.closed.await(1, TimeUnit.SECONDS), "the player read on after it was closed")
        }
    }
}
