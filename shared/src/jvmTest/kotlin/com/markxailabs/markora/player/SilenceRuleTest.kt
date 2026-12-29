package com.markxailabs.markora.player

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val RATE = 16_000

/**
 * D-18 and T-14: a pause of 1,000 ms or more plays as its first 150 ms and its last 150 ms, everything else plays
 * whole. The numbers are written out here on purpose: a changed constant in the rule must turn a case red.
 */
class SilenceRuleTest {
    private fun ms(n: Int) = n * RATE / 1000

    /** [n] ms of sound far above the level. */
    private fun loud(n: Int) = ShortArray(ms(n)) { if (it % 2 == 0) 8_000 else -8_000 }

    /** [n] ms of room noise below the level. */
    private fun quiet(n: Int) = ShortArray(ms(n)) { (it % 400 - 200).toShort() }

    private fun rule(channels: Int = 1) = SilenceRule(RATE, channels)

    /** Feeds [pcm] in the block sizes [blocks] gives, and returns the ranges with neighbours of one kind joined. */
    private fun ranges(pcm: ShortArray, channels: Int = 1, blocks: () -> Int = { Int.MAX_VALUE }): List<FrameRange> {
        val r = rule(channels)
        val total = pcm.size / channels
        val out = ArrayList<FrameRange>()
        fun take(kept: Kept) {
            for (x in kept.ranges) {
                assertEquals(out.lastOrNull()?.until ?: 0L, x.from, "ranges leave a hole or overlap")
                assertTrue(x.until > x.from, "an empty range")
                val last = out.lastOrNull()
                if (last != null && last.play == x.play) out[out.size - 1] = FrameRange(last.from, x.until, x.play) else out += x
            }
        }
        var at = 0
        while (at < total) {
            val n = minOf(blocks(), total - at)
            take(r.feed(pcm.copyOfRange(at * channels, (at + n) * channels), n))
            at += n
            val held = at - (out.lastOrNull()?.until ?: 0L)
            assertTrue(held <= RATE, "holds back $held frames, more than 1,000 ms")
        }
        take(r.finish())
        assertEquals(total.toLong(), out.lastOrNull()?.until ?: 0L, "every frame is either played or dropped")
        return out
    }

    private fun List<FrameRange>.played() = filter { it.play }.sumOf { it.until - it.from }

    private fun play(from: Int, until: Int) = FrameRange(from.toLong(), until.toLong(), true)
    private fun drop(from: Int, until: Int) = FrameRange(from.toLong(), until.toLong(), false)

    @Test
    fun pauseOf999MsUntouched() {
        val pcm = loud(200) + quiet(999) + loud(200)
        assertEquals(listOf(play(0, pcm.size)), ranges(pcm))
    }

    /** The first and the last 150 ms stay, so neither neighbouring word is cut at its edge. */
    @Test
    fun pauseOf1000MsBecomes300() {
        val pcm = loud(200) + quiet(1_000) + loud(200)
        assertEquals(listOf(play(0, ms(350)), drop(ms(350), ms(1_050)), play(ms(1_050), pcm.size)), ranges(pcm))
        assertEquals(ms(200 + 300 + 200).toLong(), ranges(pcm).played())
    }

    @Test
    fun pauseOf10sBecomes300() {
        val pcm = loud(200) + quiet(10_000) + loud(200)
        assertEquals(listOf(play(0, ms(350)), drop(ms(350), ms(10_050)), play(ms(10_050), pcm.size)), ranges(pcm))
    }

    /** T-14: a word one step above the level, inside 5 s of silence, loses no frame; each side is a pause of its own. */
    @Test
    fun quietWordInsideLongPauseKept() {
        val word = ShortArray(ms(200)) { if (it % 40 < 20) 513 else -100 } // most real samples of a quiet word lie below its peak
        val pcm = loud(100) + quiet(2_500) + word + quiet(2_300) + loud(100)
        val wordAt = ms(2_600)
        val got = ranges(pcm) { 320 }
        assertEquals(
            listOf(
                play(0, ms(250)), drop(ms(250), wordAt - ms(150)),
                // the word ends on 20 samples below the level, which already count towards the second pause
                play(wordAt - ms(150), wordAt + ms(200) - 20 + ms(150)), drop(wordAt + ms(200) - 20 + ms(150), ms(5_100) - ms(150)),
                play(ms(5_100) - ms(150), pcm.size),
            ),
            got,
        )
        assertTrue(got.any { it.play && it.from <= wordAt && it.until >= wordAt + word.size }, "a frame of the quiet word is gone")
    }

    @Test
    fun levelIsInclusive() {
        fun square(level: Int) = ShortArray(ms(2_000)) { (if (it % 2 == 0) level else -level).toShort() }
        assertEquals(ms(300).toLong(), ranges(square(512)).played(), "512 is silence")
        assertEquals(ms(2_000).toLong(), ranges(square(513)).played(), "513 is sound")
        assertEquals(ms(300).toLong(), ranges(ShortArray(ms(2_000)) { -512 }).played(), "-512 is silence")
        assertEquals(ms(2_000).toLong(), ranges(ShortArray(ms(2_000)) { -513 }).played(), "-513 is sound")
        assertEquals(ms(2_000).toLong(), ranges(ShortArray(ms(2_000)) { Short.MIN_VALUE }).played(), "the loudest sample there is")
    }

    /** Also T-03-04-1: [ranges] refuses more than 1,000 ms held back after any block. */
    @Test
    fun splitFeedingEqualsWhole() {
        val random = Random(20261229)
        var dropped = 0
        repeat(40) {
            val parts = List(random.nextInt(1, 9)) { i -> if (i % 2 == 0) quiet(random.nextInt(0, 2_600)) else loud(random.nextInt(1, 300)) }
            val pcm = parts.fold(ShortArray(0)) { a, b -> a + b }
            val whole = ranges(pcm)
            assertEquals(byDefinition(pcm), whole, "the whole block")
            assertEquals(whole, ranges(pcm) { random.nextInt(1, 5_000) }, "random blocks")
            dropped += whole.count { !it.play }
        }
        val pause = loud(20) + quiet(1_200) + loud(20)
        assertEquals(byDefinition(pause), ranges(pause) { 1 }, "one frame at a time")
        assertTrue(dropped > 20, "the material holds $dropped long pauses only")
    }

    /** The rule read literally, with the whole file at hand. */
    private fun byDefinition(pcm: ShortArray): List<FrameRange> {
        val keep = BooleanArray(pcm.size) { true }
        var i = 0
        while (i < pcm.size) {
            var end = i
            while (end < pcm.size && pcm[end] in -512..512) end++
            if (end - i >= ms(1_000)) keep.fill(false, i + ms(150), end - ms(150))
            i = end + 1
        }
        val out = ArrayList<FrameRange>()
        var from = 0
        for (f in 1..pcm.size) if (f == pcm.size || keep[f] != keep[from]) {
            out += FrameRange(from.toLong(), f.toLong(), keep[from])
            from = f
        }
        return out
    }

    @Test
    fun stereoNeedsBothChannelsQuiet() {
        fun stereo(left: ShortArray, right: ShortArray) = ShortArray(left.size * 2) { if (it % 2 == 0) left[it / 2] else right[it / 2] }
        val still = quiet(2_000)
        val sound = loud(2_000)
        assertEquals(ms(2_000).toLong(), ranges(stereo(sound, still), channels = 2).played(), "the left channel speaks")
        assertEquals(ms(2_000).toLong(), ranges(stereo(still, sound), channels = 2).played(), "the right channel speaks")
        assertEquals(ms(300).toLong(), ranges(stereo(still, still), channels = 2).played())
    }

    @Test
    fun startAndEndPauses() {
        val pcm = quiet(3_000) + loud(500) + quiet(2_000)
        assertEquals(
            listOf(
                play(0, ms(150)), drop(ms(150), ms(2_850)), play(ms(2_850), ms(3_650)),
                drop(ms(3_650), ms(5_350)), play(ms(5_350), ms(5_500)),
            ),
            ranges(pcm) { 320 },
        )
        val short = quiet(900) + loud(500) + quiet(999)
        assertEquals(listOf(play(0, short.size)), ranges(short) { 320 })
        assertEquals(ms(300).toLong(), ranges(quiet(60_000)) { 320 }.played(), "a file of silence only")
        assertEquals(emptyList(), ranges(ShortArray(0)), "an empty file")
    }
}
