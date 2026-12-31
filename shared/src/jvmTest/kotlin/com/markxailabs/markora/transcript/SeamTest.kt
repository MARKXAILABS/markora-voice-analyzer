package com.markxailabs.markora.transcript

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * D-07, T-07: where two answers that heard the same two minutes are joined. Every made-up word has a text of its own, so a
 * lost or a doubled one is seen; the rule itself never looks at it. "Prev" is the earlier part, "next" the later one.
 */
class SeamTest {
    private val overlap = Span(SpanRole.OVERLAP, START, END)

    private fun word(startMs: Long, endMs: Long, text: String = "$startMs") = Word(startMs, endMs, text, 0)

    /** What is shown of the two parts. */
    private fun shown(prev: List<Word>, next: List<Word>, seam: Seam = chooseSeam(prev, next, overlap)): List<String> =
        (prev.take(seam.prevEnd) + next.drop(seam.nextStart)).map { it.text }

    /** Speech without a pause: words of 150 to 450 ms, pauses under 120 ms. */
    private fun speech(random: Random, fromMs: Long, toMs: Long, name: String = "w"): List<Word> = buildList {
        var at = fromMs + random.nextLong(120)
        while (true) {
            val end = at + random.nextLong(150, 451)
            if (end > toMs) break
            add(word(at, end, "$name$size"))
            at = end + random.nextLong(120)
        }
    }

    /** One part's reading of [said]: all moved by [shiftMs], every border by up to 40 ms more, and the starts stay in order. */
    private fun reading(said: List<Word>, random: Random, shiftMs: Long): List<Word> {
        var latest = 0L
        return said.map { w ->
            val start = maxOf(latest, w.startMs + shiftMs + random.nextLong(-40, 41))
            latest = start
            w.copy(startMs = start, endMs = maxOf(start, w.endMs + shiftMs + random.nextLong(-40, 41)))
        }
    }

    /** The longest stretch of the middle minute without a word in either part, worked out here on its own. */
    private fun freeMs(words: List<Word>): Long {
        var at = MIDDLE - 30_000
        var longest = 0L
        for (w in words.sortedBy { it.startMs }.filter { it.endMs > MIDDLE - 30_000 && it.startMs < MIDDLE + 30_000 }) {
            longest = maxOf(longest, w.startMs - at)
            at = maxOf(at, w.endMs)
        }
        return maxOf(longest, MIDDLE + 30_000 - at)
    }

    /** [parts] of a recording in cores of [coreMs], as the app plans them, each with what it heard of [said]. */
    private fun part(idx: Int, coreMs: Long, said: List<Word>, silent: (Word) -> Boolean = { false }): PartWords =
        partOf(planNext(idx, idx * coreMs, Long.MAX_VALUE / 2, coreMs, emptyList()), said, silent)

    /** A part hears a word when the word's middle is in one of its spans. Its times are those of the upload. */
    private fun partOf(spans: List<Span>, said: List<Word>, silent: (Word) -> Boolean = { false }): PartWords {
        var at = 0L
        val heard = spans.flatMap { span ->
            val shift = at - span.srcStartMs
            at += span.srcEndMs - span.srcStartMs
            said.filter { !silent(it) && (it.startMs + it.endMs) / 2 in span.srcStartMs until span.srcEndMs }
                .map { it.copy(startMs = maxOf(0, it.startMs + shift), endMs = it.endMs + shift) }
        }
        return PartWords(spans, listOf(Utterance(heard)))
    }

    private fun JoinedWords.texts(): List<String> = utterances.flatMap { it.words }.map { it.text }.toList()

    @Test
    fun longestCommonGapWins() {
        // Pauses of 400 ms at 1:00:40, of 900 ms at 1:00:50 and of 700 ms at 1:01:10; the one of 5 s lies outside the middle minute.
        val pauses = mapOf(START + 10_000 to 5_000L, START + 40_000 to 400L, START + 50_000 to 900L, START + 70_000 to 700L)
        val said = buildList {
            var at = START
            while (at < END - 400) {
                add(word(at, at + 300))
                at += 300
                pauses.entries.firstOrNull { at in it.key until it.key + 300 }?.let { at += it.value }
            }
        }
        val seam = chooseSeam(said, said, overlap)
        val gap = said.zipWithNext().first { (a, b) -> b.startMs - a.endMs == 900L }
        assertEquals((gap.first.endMs + gap.second.startMs) / 2, seam.atMs)
        assertEquals(said.indexOf(gap.second) to said.indexOf(gap.second), seam.prevEnd to seam.nextStart)
        assertEquals(said.map { it.text }, shown(said, said, seam))
        // A pause that only one of them has is none: the other one heard a word in it.
        val filled = (said + word(gap.first.endMs + 200, gap.first.endMs + 700, "only prev")).sortedBy { it.startMs }
        val other = said.zipWithNext().first { (a, b) -> b.startMs - a.endMs == 700L }
        assertEquals((other.first.endMs + other.second.startMs) / 2, chooseSeam(filled, said, overlap).atMs)
    }

    @Test
    fun gapOf299IsNotUsed() {
        fun withPause(ms: Long): List<Word> {
            val at = MIDDLE - 9_900
            return (START until at step 300).map { word(it, it + 300) } + (at + ms until END - 300 step 300).map { word(it, it + 300) }
        }
        assertEquals(MIDDLE, withPause(299).let { chooseSeam(it, it, overlap).atMs }, "the exact middle")
        assertEquals(MIDDLE - 9_900 + 150, withPause(300).let { chooseSeam(it, it, overlap).atMs })
        for (ms in listOf(299L, 300L)) assertEquals(withPause(ms).map { it.text }, withPause(ms).let { shown(it, it) })
    }

    @Test
    fun silentOverlap() {
        val before = listOf(word(START - 500, START - 100), word(START - 100, START - 10))
        val after = listOf(word(END + 10, END + 300), word(END + 400, END + 600))
        val seam = chooseSeam(before, after, overlap)
        assertEquals(Seam(prevEnd = 2, nextStart = 0, atMs = MIDDLE), seam)
        assertEquals((before + after).map { it.text }, shown(before, after, seam))
        assertEquals(Seam(0, 0, MIDDLE), chooseSeam(emptyList(), emptyList(), overlap))

        val joined = joinParts(listOf(part(0, END, before + after), part(1, END, before + after)))
        assertEquals((before + after).map { it.text }, joined.texts())
        assertEquals(listOf(null, seam), joined.stitches.map { it.seam })
    }

    @Test
    fun onePartSilentInTheOverlap() {
        for (pause in listOf(0L, 500L)) {
            // Word on word, none across a border of the overlap; one pause in the middle minute.
            val before = List(300) { word(START - 120_000 + it * 400L, START - 120_000 + it * 400L + 350, "before$it") }
            val inside = List(290) { i -> (START + i * 400L + if (i >= 150) pause else 0).let { word(it, it + 350, "inside$i") } }
            val after = List(300) { word(END + it * 400L, END + it * 400L + 350, "after$it") }
            val said = before + inside + after
            for (silent in 0..1) {
                val parts = List(2) { i -> part(i, END, said) { w -> i == silent && w.text.startsWith("inside") } }
                assertEquals(listOf(300, 300).mapIndexed { i, n -> if (i == silent) n else n + 290 }, parts.map { it.words().size }, "control")
                assertEquals(said.map { it.text }, joinParts(parts).texts(), "part $silent heard nothing, pause of $pause ms")
            }
        }
    }

    @Test
    fun midpointDecides() {
        // Two long words with the longest gap, 1000 ms, between them: it is the cut, and each word goes to the side of its midpoint.
        val prev = listOf(word(START, MIDDLE - 500, "a"), word(MIDDLE + 500, END - 1, "b"))
        val next = listOf(word(START, MIDDLE - 600, "a"), word(MIDDLE + 600, END - 1, "b"))
        assertEquals(Seam(prevEnd = 1, nextStart = 1, atMs = MIDDLE), chooseSeam(prev, next, overlap))

        // Without a gap: the pair whose midpoints average to exactly the middle belongs to the later part, 1 ms less to the earlier.
        fun around(shift: Long) = List(200) { word(MIDDLE - 40_100 + shift + it * 400, MIDDLE - 39_900 + shift + it * 400 + 199, "$it") }
        val exact = around(0).indexOfFirst { it.startMs + it.endMs >= 2 * MIDDLE }
        val moved = 2 * MIDDLE - around(0)[exact].let { it.startMs + it.endMs }
        val onIt = around(0).map { it.copy(endMs = it.endMs + moved) } // now one midpoint is the middle, to the half ms
        assertEquals(2 * MIDDLE, onIt[exact].let { it.startMs + it.endMs }, "control")
        assertEquals(Seam(exact, exact, MIDDLE), chooseSeam(onIt, onIt, overlap))
        val under = onIt.map { it.copy(endMs = it.endMs - 1) }
        assertEquals(Seam(exact + 1, exact + 1, MIDDLE), chooseSeam(under, under, overlap))
    }

    @Test
    fun pairIsDecidedOnce() {
        // Words of no fixed beat, as in real talk: with one, a shift of half a beat could go either way, and times could not tell.
        val said = speech(Random(7), START, MIDDLE - 140) + word(MIDDLE - 140, MIDDLE + 140, "across") + speech(Random(8), MIDDLE + 200, END - 300, "v")
        for (shift in listOf(-150L, 150L)) {
            val prev = said.map { it.copy(startMs = it.startMs - shift / 2, endMs = it.endMs - shift / 2) }
            val next = said.map { it.copy(startMs = it.startMs + shift / 2, endMs = it.endMs + shift / 2) }
            val sides = said.indices.count { i -> (prev[i].startMs + prev[i].endMs < 2 * MIDDLE) != (next[i].startMs + next[i].endMs < 2 * MIDDLE) }
            assertEquals(1, sides, "control: the two readings of one word lie on different sides")
            assertEquals(said.map { it.text }, shown(prev, next))
        }
    }

    /** [n] overlaps of dense speech; [say] gives what was said in one, [miss] is the share of words that a part does not hear. */
    private fun simulate(n: Int, miss: Double, say: (Random) -> List<Word>): Int {
        var withoutGap = 0
        repeat(n) { case ->
            val random = Random(case)
            val said = say(random)
            val shift = random.nextLong(-300, 301)
            val (prev, next) = listOf(0L to said.filter { it.startMs + it.endMs < 2 * END }, shift to said.filter { it.startMs + it.endMs >= 2 * START })
                .map { (ms, heard) -> reading(heard.filter { random.nextDouble() >= miss }, random, ms) }
            if (freeMs(prev + next) < 300) withoutGap++
            val got = shown(prev, next)
            assertEquals(got.distinct(), got, "case $case, shift $shift: a word twice")
            val both = prev.map { it.text }.toSet() intersect next.map { it.text }.toSet()
            val outside = said.filter { it.startMs + it.endMs < 2 * START || it.startMs + it.endMs >= 2 * END }.map { it.text }
            val needed = if (miss == 0.0) said.map { it.text } else said.map { it.text }.filter { it in both || (it in outside && it in got) }
            assertEquals(needed, got.filter { it in needed.toSet() }, "case $case, shift $shift: a word lost, or out of order")
        }
        return withoutGap
    }

    @Test
    fun noLossNoRepeat() {
        val withoutGap = simulate(CASES, miss = 0.0) { speech(it, START - 10_000, END + 10_000) }
        println("noLossNoRepeat: $CASES overlaps, $withoutGap without a common gap")
        assertTrue(withoutGap >= 4_000, "only $withoutGap overlaps had no common gap")
    }

    @Test
    fun missedWordsDoNotSpread() {
        val withoutGap = simulate(CASES, miss = 0.05) { speech(it, START - 10_000, END + 10_000) }
        println("missedWordsDoNotSpread: $CASES overlaps, $withoutGap without a common gap")
    }

    @Test
    fun twoPeopleAtOnce() {
        val withoutGap = simulate(CASES / 5, miss = 0.0) { random ->
            listOf("a", "b").flatMap { speech(random, START - 10_000, END + 10_000, it) }.sortedBy { it.startMs }
        }
        println("twoPeopleAtOnce: ${CASES / 5} overlaps, $withoutGap without a common gap")
    }

    @Test
    fun repeatedWordSurvives() {
        val no = (0..2).map { word(MIDDLE - 500 + it * 350L, MIDDLE - 250 + it * 350L, "no") }
        assertEquals(listOf("no", "no", "no"), shown(no, no.map { it.copy(startMs = it.startMs + 90, endMs = it.endMs + 90) }))
        val around = speech(Random(9), START + 200, END - 300).map { it.copy(text = "no") }
        assertEquals(around.size, shown(around, around.map { it.copy(startMs = it.startMs - 200, endMs = it.endMs - 200) }).size)
    }

    @Test
    fun sampleWordsDropped() {
        val said = List(100) { word(it * 2_000L, it * 2_000L + 400, "$it") } // 200 s
        val core = 150_000L
        // One sample from long before, one from inside the overlap: its times alone would not tell it from the overlap's words.
        val samples = listOf(Span(SpanRole.SAMPLE, 10_000, 25_000), Span(SpanRole.SAMPLE, 60_000, 75_000))
        val second = partOf(planNext(1, core, 200_000, core, samples), said)
        assertEquals(said.count { it.startMs >= core - OVERLAP_MS } + 16, second.words().size, "control: the part heard its samples")
        val joined = joinParts(listOf(part(0, core, said), second))
        assertEquals(said.map { it.text }, joined.texts())
        assertEquals(said.map { it.startMs to it.endMs }, joined.utterances.flatMap { it.words }.map { it.startMs to it.endMs }.toList())
        val seam = checkNotNull(joined.stitches[1].seam)
        assertEquals("${seam.prevEnd}", second.words()[seam.nextStart].text, "the index counts the words of the samples too")
    }

    /** 03-11: a part can be shorter than the overlap after it, which then reaches back past it and past the seam before. */
    @Test
    fun overlapPastThePartBefore() {
        // Without a pause, and with one of 400 ms after each 12 words: which of them is the longest is then another one for each two parts.
        for (length in listOf(1_200L, 30_000L, 75_000L, 100_000L)) for (seed in 0..14) for (pause in listOf(0L, 400L)) {
            val random = Random(seed)
            val said = speech(random, 0, 600_000).mapIndexed { i, w -> w.copy(startMs = w.startMs + i / 12 * pause, endMs = w.endMs + i / 12 * pause) }
            var at = 0L
            val parts = listOf(300_000L, length, length, 300_000L - length).mapIndexed { i, ms ->
                partOf(planNext(i, at, Long.MAX_VALUE / 2, ms, emptyList()), reading(said, random, random.nextLong(-60, 61)).map { w -> w.copy(startMs = maxOf(0, w.startMs)) })
                    .also { at += ms }
            }
            val joined = joinParts(parts)
            val got = joined.texts()
            assertEquals(got.distinct(), got, "parts of $length ms, seed $seed: a word twice")
            val seams = joined.stitches.mapNotNull { it.seam?.atMs }
            assertEquals(seams.sorted(), seams, "the seams keep the order of the parts")
            assertEquals(said.map { it.text }.filter { w -> parts.any { p -> p.words().any { it.text == w } } }, got, "parts of $length ms, seed $seed")
        }
    }

    /** A sentence that goes on across the seam is one utterance; where both parts heard a pause of their own, it is two. */
    @Test
    fun utteranceGoesOnAcrossTheSeam() {
        val said = (START - 3_000 until END + 3_000 step 300).map { word(it, it + 300) }
        fun utterances(cutAt: Long?): List<Int> = List(2) { i ->
            val spans = planNext(i, i * END, Long.MAX_VALUE / 2, END, emptyList())
            val heard = said.filter { (it.startMs + it.endMs) / 2 in spans.first().srcStartMs until spans.last().srcEndMs }
                .map { it.copy(startMs = it.startMs - spans.first().srcStartMs, endMs = it.endMs - spans.first().srcStartMs) }
            val cut = cutAt?.minus(spans.first().srcStartMs)
            PartWords(spans, heard.groupBy { cut != null && it.startMs >= cut }.values.map(::Utterance))
        }.let { joinParts(it) }.utterances.map { it.words.size }.toList()
        assertEquals(listOf(said.size), utterances(null))
        val middle = said.first { it.startMs + it.endMs >= 2 * MIDDLE }
        assertEquals(said.indexOf(middle).let { listOf(it, said.size - it) }, utterances(middle.startMs))
    }

    private companion object {
        /** The overlap of the second part of a recording: the last two minutes of 1:02:00. */
        const val END = 3_720_000L
        const val START = END - OVERLAP_MS
        const val MIDDLE = (START + END) / 2
        const val CASES = 5_000
    }
}
