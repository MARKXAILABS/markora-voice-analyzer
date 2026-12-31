package com.markxailabs.markora.transcript

import kotlin.test.Test
import kotlin.test.assertEquals

/** D-08: who is who across parts and runs, by the time in which a new label and a known person talk at once. In doubt: a new person. */
class MatchSpeakersTest {
    private fun one(vararg evidence: Pair<String, Long>): String? = matchSpeakers(mapOf(0 to mapOf(*evidence))).getValue(0)

    @Test
    fun evidenceBorders() {
        assertEquals("a", one("a" to 5_000))
        assertEquals(null, one("a" to 4_999))
        assertEquals("a", one("a" to 6_000, "b" to 4_000), "exactly 60%")
        assertEquals(null, one("a" to 5_999, "b" to 4_001))
        assertEquals(null, one("a" to 59_900, "b" to 40_100), "59.9%")
        assertEquals("a", one("a" to 3_000, "b" to 2_000), "exactly 5 s in all, 60% of it")
        assertEquals(null, one("a" to 2_999, "b" to 2_001), "exactly 5 s, one unit under 60%")
        assertEquals(null, one("a" to 3_000, "b" to 1_999), "1 ms under 5 s in all")
        assertEquals(null, one("a" to 5_000, "b" to 2_000, "c" to 2_000), "the share is of all evidence, not of the next best")
    }

    @Test
    fun severalLabelsOneSpeaker() {
        assertEquals(
            mapOf(0 to "a", 1 to "b", 2 to "a"),
            matchSpeakers(mapOf(0 to mapOf("a" to 9_000L), 1 to mapOf("b" to 9_000L), 2 to mapOf("a" to 5_000L, "b" to 100L))),
        )
    }

    @Test
    fun tieIsNew() {
        assertEquals(null, one("a" to 9_000, "b" to 9_000))
        assertEquals(null, one("b" to 9_000, "a" to 9_000))
    }

    @Test
    fun labelOrderDoesNotMatter() {
        val evidence = mapOf(
            0 to mapOf("a" to 9_000L, "b" to 5_000L), 1 to mapOf("b" to 9_000L), 2 to emptyMap(),
            3 to mapOf("c" to 5_000L, "a" to 5_000L), 7 to mapOf("a" to 6_000L, "c" to 4_000L),
        )
        val expected = mapOf(0 to "a", 1 to "b", 2 to null, 3 to null, 7 to "a")
        for (labels in listOf(evidence.keys.toList(), evidence.keys.reversed(), listOf(3, 0, 7, 2, 1))) {
            for (people in listOf<(Map<String, Long>) -> Map<String, Long>>({ it }, { it.entries.reversed().associate { e -> e.toPair() } })) {
                assertEquals(expected, matchSpeakers(labels.associateWith { people(evidence.getValue(it)) }))
            }
        }
    }

    @Test
    fun noEvidenceIsNew() {
        assertEquals(mapOf(4 to null, 2 to null), matchSpeakers(mapOf(4 to emptyMap(), 2 to mapOf("a" to 0L))))
        assertEquals(emptyMap(), matchSpeakers(emptyMap()))
    }

    // The parts of a recording, 10 s to a turn. Person 0, 1, … is what the test knows; a label is what one answer calls them.

    private val core = 300_000L

    private fun turns(count: Int, who: (Int) -> Int?): List<Pair<LongRange, Int?>> = List(count) { it * 10_000L..it * 10_000L + 9_500L to who(it) }

    /** Part [idx] as an answer that calls person p `labels(p)`. */
    private fun part(idx: Int, turns: List<Pair<LongRange, Int?>>, samples: List<Span> = emptyList(), labels: (Int) -> Int): PartWords {
        val spans = planNext(idx, idx * core, Long.MAX_VALUE / 2, core, samples)
        var at = 0L
        return PartWords(
            spans,
            spans.flatMap { span ->
                val shift = at - span.srcStartMs
                at += span.srcEndMs - span.srcStartMs
                turns.filter { it.second != null && it.first.first in span.srcStartMs until span.srcEndMs }
                    .map { (time, who) -> Utterance(listOf(Word(time.first + shift, time.last + shift, "$time", labels(who!!)))) }
            },
        )
    }

    /** For each person of the test, the people of the transcript that got their words. */
    private fun JoinedWords.whoIsWho(turns: List<Pair<LongRange, Int?>>): Map<Int?, Set<Int?>> =
        utterances.flatMap { it.words }.groupBy({ w -> turns.single { "${it.first}" == w.text }.second }, { it.speaker }).mapValues { it.value.toSet() }

    @Test
    fun partsKeepTheirPeople() {
        val turns = turns(90) { it % 3 }
        val joined = joinParts(List(3) { i -> part(i, turns) { (it + i) % 3 + 5 * i } })
        assertEquals(mapOf<Int?, Set<Int?>>(0 to setOf(0), 1 to setOf(1), 2 to setOf(2)), joined.whoIsWho(turns))
        val second = joined.stitches[1]
        assertEquals(mapOf(0 to 6, 1 to 7, 2 to 5), second.voices.associate { it.person to it.label })
        assertEquals(List(3) { 4 * 9_500L }, second.voices.map { it.evidenceMs.getValue(it.person) }, "four turns of each in the overlap")
    }

    /** Two parts, the third person silent in the overlap; the sample of them decides, and without it they are somebody new. */
    @Test
    fun samplesAreEvidence() {
        val turns = turns(60) { t -> if (t in 18 until 32) t % 2 else t % 3 }
        val sample = Span(SpanRole.SAMPLE, 80_000, 95_000) // turn 8 is theirs, and turn 9 begins inside it
        assertEquals(mapOf<Int?, Set<Int?>>(0 to setOf(0), 1 to setOf(1), 2 to setOf(2)), joinParts(List(2) { i -> part(i, turns, listOf(sample).filter { i > 0 }) { 2 - it } }).whoIsWho(turns))
        assertEquals(mapOf<Int?, Set<Int?>>(0 to setOf(0), 1 to setOf(1), 2 to setOf(2, 3)), joinParts(List(2) { i -> part(i, turns) { 2 - it } }).whoIsWho(turns))
    }

    /** A part without a word passes no evidence on: whoever talks after it is new, and nobody gets another's place. */
    @Test
    fun emptyPartGivesNoEvidence() {
        val turns = turns(90) { t -> if (t in 18 until 60) null else t % 2 }
        assertEquals(mapOf<Int?, Set<Int?>>(0 to setOf(0, 2), 1 to setOf(1, 3)), joinParts(List(3) { i -> part(i, turns) { it } }).whoIsWho(turns).mapValues { it.value })
        assertEquals(emptyList(), joinParts(List(3) { i -> part(i, turns(90) { null }) { it } }).utterances.toList())
    }

    @Test
    fun wordsWithoutALabelStayWithoutOne() {
        val spans = listOf(Span(SpanRole.CORE, 0, 10_000))
        val joined = joinParts(listOf(PartWords(spans, listOf(Utterance(listOf(Word(0, 100, "a", null), Word(100, 200, "b", 9)))))))
        assertEquals(listOf(null, 0), joined.utterances.single().words.map { it.speaker })
    }
}
