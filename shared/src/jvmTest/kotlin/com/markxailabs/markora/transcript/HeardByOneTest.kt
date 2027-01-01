package com.markxailabs.markora.transcript

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * D-07, D-09: the words that only one of two overlapping parts heard, where the other one has a pause they fit into (step 3 of
 * #c-09-pure). Times count from the start of the overlap. Every made-up word has a text of its own, unless a case gives two the same.
 */
class HeardByOneTest {
    private fun word(from: Long, to: Long, text: String, speaker: Int? = 0) = Word(START + from, START + to, text, speaker)

    /** Speech without a break, of no fixed beat: the first word starts at [from] and the last one ends at [to]. */
    private fun talk(from: Long, to: Long, name: String): List<Word> = buildList {
        val random = Random(from)
        var at = from
        while (true) {
            val end = at + random.nextLong(150, 451)
            val next = end + random.nextLong(120)
            if (to - next < 150) break
            add(word(at, end, "$name$size"))
            at = next
        }
        add(word(at, to, "$name$size"))
    }

    /** The two parts as the app has them: times of the upload, the second one beginning with the overlap. */
    private fun joined(prev: List<Word>, next: List<Word>): JoinedWords = joinParts(
        listOf(
            PartWords(listOf(Span(SpanRole.CORE, 0, END)), listOf(Utterance(prev))),
            PartWords(
                listOf(Span(SpanRole.OVERLAP, START, END), Span(SpanRole.CORE, END, 2 * END)),
                listOf(Utterance(next.map { it.copy(startMs = it.startMs - START, endMs = it.endMs - START) })),
            ),
        ),
    )

    private fun JoinedWords.words(): List<Word> = utterances.flatMap { it.words }.toList()

    @Test
    fun wordsInAPauseOfTheOtherAreShown() {
        for ((part, at) in listOf("earlier" to 20_000L, "later" to 95_000L)) {
            val inThePause = List(12) { word(at + 100 + it * 430, at + 400 + it * 430, "$part$it") }
            val before = talk(-10_000, at, "before")
            val after = talk(at + 5_280, LENGTH + 10_000, "after")
            val said = before + inThePause + after
            val hole = before + after
            val inPrev = { w: Word -> w.startMs + w.endMs < 2 * END }
            val inNext = { w: Word -> w.startMs >= START }
            val got = if (part == "earlier") joined(hole.filter(inPrev), said.filter(inNext)).words() else joined(said.filter(inPrev), hole.filter(inNext)).words()
            val missing = inThePause.filter { it !in got }.map { it.text }
            assertEquals(emptyList(), missing, "${missing.size} words that were heard in a pause of the $part part are not shown")
            assertEquals(said, got, "each word once, in the order of time and with its own times")
        }
    }

    private companion object {
        const val LENGTH = OVERLAP_MS
        const val END = 600_000L
        const val START = END - LENGTH
    }
}
