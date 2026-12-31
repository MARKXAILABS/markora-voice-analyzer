package com.markxailabs.markora.transcript

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** D-08: whose voice goes along with the next part, and from where. The recording here has parts of ten minutes. */
class SampleChooserTest {
    private val core = 600_000L
    private val overlap = overlapBefore(1)

    private fun overlapBefore(idx: Int) = Span(SpanRole.OVERLAP, idx * core - OVERLAP_MS, idx * core)
    private fun sample(startMs: Long, endMs: Long) = Span(SpanRole.SAMPLE, startMs, endMs)

    private fun word(startMs: Long, endMs: Long, who: Int?) = Word(startMs, endMs, "w", who)

    /** [who] talks from [fromMs] to [toMs]: words of 400 ms, 100 ms apart. */
    private fun talk(fromMs: Long, toMs: Long, who: Int?) = (fromMs until toMs step 500).map { word(it, it + 400, who) }

    /** The answer to part [idx], which was sent with [samples]: what [said], in the time of the recording, has in its spans. */
    private fun part(said: List<Word>, idx: Int = 0, samples: List<Span> = emptyList()): PartWords {
        val spans = planNext(idx, idx * core, Long.MAX_VALUE / 2, core, samples)
        var at = 0L
        return PartWords(
            spans,
            spans.map { span ->
                val shift = at - span.srcStartMs
                at += span.srcEndMs - span.srcStartMs
                Utterance(
                    said.filter { (it.startMs + it.endMs) / 2 in span.srcStartMs until span.srcEndMs }.sortedBy { it.startMs }
                        .map { it.copy(startMs = it.startMs + shift, endMs = it.endMs + shift) },
                )
            },
        )
    }

    private fun choose(said: List<Word>) = chooseSamples(listOf(part(said)), overlap)

    @Test
    fun onlyWhoNeedsOne() {
        val before = talk(100_000, 120_000, 1) + talk(120_000, 140_000, 2) + talk(140_000, 160_000, 3) + talk(160_000, 180_000, 4)
        val inOverlap = listOf(
            word(480_000, 490_000, 1), // exactly 10 s
            word(490_000, 499_999, 2), // 1 ms less
            word(470_000, 485_000, 3), word(500_000, 505_000, 3), // 10 s, when only what lies in the overlap counts
            word(471_000, 484_999, 4), word(505_000, 510_000, 4),
        )
        assertEquals(listOf(sample(119_900, 134_900), sample(159_900, 174_900)), choose(before + inOverlap), "persons 2 and 4")
        assertEquals(4, choose(before).size, "control: with nobody in the overlap each of them needs one")
    }

    @Test
    fun aloneOnly() {
        // Somebody falls in after 8 s.
        val cutShort = talk(100_000, 120_000, 1) + word(108_050, 108_350, 0) + talk(480_000, 600_000, 0)
        assertEquals(listOf(sample(199_900, 214_900)), choose(cutShort + talk(121_000, 190_000, 0) + talk(200_000, 220_000, 1)))
        assertEquals(listOf(sample(108_400, 119_920)), choose(cutShort + talk(120_000, 480_000, 0)), "between the two others")
        // Whoever has no label is somebody, too.
        assertEquals(emptyList(), choose((0..20).flatMap { talk(100_000L + it * 5_000, 104_500L + it * 5_000, 1) + word(104_600L + it * 5_000, 104_900L + it * 5_000, null) }))

        val seed = System.nanoTime()
        val random = Random(seed)
        var chosen = 0
        repeat(300) {
            val said = List(4) { who ->
                var at = random.nextLong(30_000)
                buildList {
                    while (at < core) {
                        val end = at + random.nextLong(2_000, 30_000)
                        addAll(talk(at, minOf(end, core), who.takeIf { it < 3 }))
                        at = end + random.nextLong(20_000, 200_000)
                    }
                }
            }.flatten()
            for (span in choose(said)) {
                chosen++
                val heard = said.filter { it.endMs > span.srcStartMs && it.startMs < span.srcEndMs }.map { it.speaker }.distinct()
                assertEquals(1, heard.size, "seed $seed: $span has $heard")
                assertTrue(heard.single() != null && span.srcEndMs <= overlap.srcStartMs, "seed $seed: $span")
            }
        }
        assertTrue(chosen > 100, "control: $chosen chosen")
    }

    /** 15 s with the 100 ms in which the decoder warms up; those are no evidence. Always whole packets. */
    @Test
    fun fifteenSeconds() {
        val others = talk(480_000, 600_000, 0)
        assertEquals(listOf(sample(99_900, 114_900)), choose(talk(100_000, 160_000, 1) + others))
        assertEquals(listOf(sample(99_950, 114_950)), choose(word(90_000, 99_950, 0) + talk(100_000, 160_000, 1) + others), "never into another's words")
        assertEquals(listOf(sample(0, 15_000)), choose(talk(0, 60_000, 1) + others), "never before the recording")
        assertEquals(listOf(sample(99_900, 99_900 + 67 * 120)), choose(talk(100_000, 108_000, 1) + word(108_010, 109_000, 0) + others), "shorter, and whole packets")

        // Between two others there is no room for the warm-up before the first word.
        fun between(endMs: Long) = choose(listOf(word(90_000, 100_000, 0), word(100_000, endMs, 1), word(endMs, endMs + 9_000, 0)) + others)
        assertEquals(emptyList(), between(105_099), "5,099 ms of talk are 5,040 in whole packets and 4,940 without the warm-up")
        assertEquals(listOf(sample(100_000, 105_160)), between(105_160))
    }

    private operator fun Word.plus(more: List<Word>) = listOf(this) + more

    @Test
    fun atMostTwelve() {
        // Person p has the word for 16 to 29 s, the later ones longer.
        val people = (0..13).shuffled(Random(5))
        var at = 1_000L
        val from = HashMap<Int, Long>()
        val said = people.flatMap { p ->
            from[p] = at
            talk(at, at + 16_000 + p * 1_000, p).also { at += 20_000 + p * 1_000 }
        }
        val chosen = choose(said)
        assertEquals(12, MAX_SAMPLES)
        assertEquals((2..13).map { sample(from.getValue(it) - 100, from.getValue(it) + 14_900) }.sortedBy { it.srcStartMs }, chosen, "of those who talk most, in the order of the recording")
        assertEquals(180_000, chosen.sumOf { it.srcEndMs - it.srcStartMs })
    }

    /** What a later part chooses is what the first one that needed it did, whatever was said since; no state but the answers. */
    @Test
    fun sameChoiceEveryTime() {
        val a = talk(486_000, 600_000, 0) + talk(1_080_000, 1_200_000, 0)
        // Person 1 has only 8 s before the overlap; person 2 talks on for 6 s into it, so later there would be 15 s in that place;
        // person 3 does not need a clip yet. All three talk for longer in the next part.
        val early = talk(100_000, 108_000, 1) + talk(108_100, 200_000, 0) + talk(200_000, 208_000, 3) + talk(208_100, 300_000, 0) + talk(470_000, 486_000, 2)
        val late = talk(700_000, 720_000, 1) + talk(730_000, 750_000, 2) + talk(760_000, 780_000, 3)
        // Person 3 answers person 0 in the first overlap, 3 s at a time: enough to be known, never enough for a clip.
        val said = early + late + a.map { if (it.startMs in 490_000L until 520_000L && it.startMs / 3_000 % 2 == 1L) it.copy(speaker = 3) else it }

        fun first() = chooseSamples(listOf(part(said)), overlap)
        val chosen = first()
        val (one, two) = sample(99_900, 108_060) to sample(469_900, 479_980)
        assertEquals(listOf(one, two), chosen)
        assertEquals(chosen, first(), "a new process")

        // The next part renumbers everybody and hears the end of the first one again.
        val second = part(said.map { it.copy(speaker = 7 - it.speaker!!) }, 1, chosen)
        val again = chooseSamples(listOf(part(said), second), overlapBefore(2))
        assertEquals(listOf(one, sample(200_000, 208_040), two), again, "none replaced, and person 3's from the earliest answer")
    }

    @Test
    fun nobodyAloneGivesNone() {
        assertEquals(emptyList(), choose(emptyList()))
        assertEquals(emptyList(), choose(talk(100_000, 200_000, 0) + talk(100_200, 200_200, 1)), "always at once")
        assertEquals(emptyList(), choose(talk(100_000, 104_000, 0) + talk(150_000, 154_000, 0)), "never for 5 s")
        assertEquals(emptyList(), choose(talk(500_000, 509_000, 0)), "only in the overlap, which is sent anyway")
    }
}
