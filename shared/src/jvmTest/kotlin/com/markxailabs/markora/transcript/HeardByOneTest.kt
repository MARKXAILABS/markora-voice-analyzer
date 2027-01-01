package com.markxailabs.markora.transcript

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * D-07, D-09: the words that only one of two overlapping parts heard, where the other one has a pause they fit into (step 3 of
 * #c-09-pure). Times count from the start of the overlap. Every made-up word has a text of its own, unless a case gives two the same.
 */
class HeardByOneTest {
    private val overlap = Span(SpanRole.OVERLAP, START, END)

    private fun word(from: Long, to: Long, text: String, speaker: Int? = 0) = Word(START + from, START + to, text, speaker)

    /** Speech without a break, of no fixed beat: the first word starts at [from] and the last one ends at [to]. */
    private fun talk(from: Long, to: Long, name: String = "t$from-", speaker: Int? = 0): List<Word> = buildList {
        val random = Random(from)
        var at = from
        while (true) {
            val end = at + random.nextLong(150, 451)
            val next = end + random.nextLong(120)
            if (to - next < 150) break
            add(word(at, end, "$name$size", speaker))
            at = next
        }
        add(word(at, to, "$name$size", speaker))
    }

    /** What both parts heard around a pause of 8 s that begins at [PAUSE]. With an earlier [until] there is room for a word right before it. */
    private fun around(until: Long = PAUSE) = talk(0, until) + talk(PAUSE + 8_000, LENGTH)

    private fun inOrder(words: List<Word>) = words.sortedBy { it.startMs }

    /** An upload of [spans], each with the words of it, in recording time. */
    private fun part(vararg spans: Pair<Span, List<List<Word>>>): PartWords {
        var at = 0L
        return PartWords(
            spans.map { it.first },
            spans.flatMap { (span, utterances) ->
                val shift = at - span.srcStartMs
                at += span.srcEndMs - span.srcStartMs
                utterances.map { u -> Utterance(u.map { it.copy(startMs = it.startMs + shift, endMs = it.endMs + shift) }) }
            },
        )
    }

    private fun earlier(utterances: List<List<Word>>) = part(Span(SpanRole.CORE, 0, END) to utterances)

    /** The words of the core stand with those of the overlap: in the upload the one goes on into the other. */
    private fun later(utterances: List<List<Word>>) = part(overlap to utterances, Span(SpanRole.CORE, END, 2 * END) to emptyList())

    private fun joined(prev: List<Word>, next: List<Word>): JoinedWords = joinParts(listOf(earlier(listOf(inOrder(prev))), later(listOf(inOrder(next)))))

    private fun JoinedWords.words(): List<Word> = utterances.flatMap { it.words }.toList()

    private fun List<Word>.texts() = map { it.text }

    private fun List<Also>.words(of: List<Word>) = flatMap { of.subList(it.from, it.until) }

    private fun heard(prev: List<Word>, next: List<Word>, overlap: Span = this.overlap) = alsoHeard(prev, next, overlap, chooseSeam(prev, next, overlap))

    /** How often each of [texts] is shown. */
    private fun shown(prev: List<Word>, next: List<Word>, vararg texts: String): List<Int> = joined(prev, next).words().let { all -> texts.map { t -> all.count { it.text == t } } }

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

    @Test
    fun theListsNameThePlace() {
        val inThePause = List(12) { word(PAUSE + 100 + it * 430, PAUSE + 400 + it * 430, "x$it") }
        val first = around().count { it.startMs < START + PAUSE }
        val cut = chooseSeam(around(), inOrder(around() + inThePause), overlap)
        assertEquals(cut.copy(alsoNext = listOf(Also(before = first, from = first, until = first + 12))), alsoHeard(around(), inOrder(around() + inThePause), overlap, cut))

        // The same behind the cut: the later part has the pause, and the earlier one the words.
        val behind = talk(0, 95_000) + talk(101_000, LENGTH)
        val late = List(12) { word(95_100L + it * 430, 95_400L + it * 430, "y$it") }
        val at = behind.count { it.startMs < START + 95_000 }
        val seam = heard(inOrder(behind + late), behind)
        assertEquals(emptyList<Also>() to listOf(Also(before = at, from = at, until = at + 12)), seam.alsoNext to seam.alsoPrev)
    }

    @Test
    fun pauseOf999IsNotFilled() {
        for ((ms, times) in listOf(999L to 0, 1_000L to 1)) {
            val both = talk(0, PAUSE) + talk(PAUSE + ms, LENGTH)
            assertEquals(listOf(times), shown(both, both + word(PAUSE + 300, PAUSE + 600, "x"), "x"), "a pause of $ms ms in the earlier part")
            val late = talk(0, 95_000) + talk(95_000 + ms, LENGTH)
            assertEquals(listOf(times), shown(late + word(95_300, 95_600, "x"), late, "x"), "a pause of $ms ms in the later part")
        }
    }

    /** Two people at once: Deepgram gives one utterance after the other, so a word can stand behind one that starts later. */
    @Test
    fun aPauseOfOnePersonIsNoneWhileTheOtherTalks() {
        val one = talk(0, PAUSE) + talk(PAUSE + 2_900, PAUSE + 5_000)
        val rest = talk(PAUSE + 5_100, LENGTH)
        val x = word(PAUSE + 1_200, PAUSE + 1_500, "x")
        val between = word(PAUSE + 950, PAUSE + 2_000, "y", speaker = 1)
        assertEquals(listOf(x), inOrder(one + x + rest).let { next -> heard(one + rest, next).alsoNext.words(next) }, "control")
        assertEquals(emptyList(), heard(one + between + rest, inOrder(one + x + rest)).alsoNext)
    }

    @Test
    fun aWordThatDoesNotFitStaysHidden() {
        val both = talk(0, PAUSE) + talk(PAUSE + 3_000, LENGTH)
        for ((out, times) in listOf(100L to 1, 101L to 0)) {
            assertEquals(listOf(times), shown(both, both + word(PAUSE - out, PAUSE + 300, "x"), "x"), "$out ms before the pause")
            assertEquals(listOf(times), shown(both, both + word(PAUSE + 2_700, PAUSE + 3_000 + out, "x"), "x"), "$out ms behind the pause")
        }
    }

    @Test
    fun sameWordAtOtherTimesIsNotShownTwice() {
        val first = around(PAUSE - 250)
        val at = PAUSE - 200
        val prev = first + word(at, PAUSE, "w")
        assertEquals(listOf(1), shown(prev, first + word(at + 700, at + 900, "w"), "w"))

        // With real words around it, one of them in front.
        val real = listOf(word(at + 400, at + 600, "x1"), word(at + 2_500, at + 2_700, "x2"), word(at + 3_000, at + 3_200, "x3"))
        val next = inOrder(first + word(at + 900, at + 1_100, "w") + real)
        assertEquals(listOf(1, 1, 1, 1), shown(prev, next, "w", "x1", "x2", "x3"))
        assertEquals(listOf(1, 2), heard(inOrder(prev), next).alsoNext.map { it.until - it.from }, "the word that is held back splits them")

        // Said twice: the first is a pair, so the second is another word.
        assertEquals(listOf(2), shown(prev, first + word(at, PAUSE, "w") + word(at + 700, at + 900, "w"), "w"), "a true repetition")
    }

    @Test
    fun aPairIsOneWordHoweverSpelled() {
        val first = around(PAUSE - 250)
        val at = PAUSE - 200
        assertEquals(listOf(1, 0), shown(first + word(at, PAUSE, "five"), first + word(at + 110, at + 500, "5"), "five", "5"))
    }

    @Test
    fun aWordStretchedOverAPauseStaysOut() {
        val first = around(PAUSE - 350)
        val at = PAUSE - 300
        assertEquals(listOf(1), shown(first + word(at, PAUSE, "w"), first + word(at + 50, at + 4_500, "w"), "w"))
    }

    @Test
    fun howFarTheLettersReach() {
        val first = around(PAUSE - 250)
        for ((apart, times) in listOf(2_000L to 1, 2_001L to 2)) {
            assertEquals(listOf(times), shown(first + word(PAUSE - 200, PAUSE, "w"), first + word(PAUSE - 200 + apart, PAUSE + apart, "w"), "w"), "$apart ms apart")
        }
    }

    @Test
    fun aWrongPartnerDoesNotFreeAWord() {
        val first = around(PAUSE - 250)
        val at = PAUSE - 200
        assertEquals(listOf(1, 0), shown(first + word(at, PAUSE, "w"), first + word(at, PAUSE, "v") + word(at + 700, at + 900, "w"), "w", "v"))
    }

    @Test
    fun aWordThatBothReadingsHideComesBackOnce() {
        val both = talk(0, 58_650) + talk(61_350, LENGTH)
        val prev = inOrder(both + word(60_450, 60_750, "w"))
        val next = inOrder(both + word(59_150, 59_450, "w"))
        val cut = chooseSeam(prev, next, overlap)
        assertEquals(START + 59_950, cut.atMs, "control")
        assertEquals(0, (prev.take(cut.prevEnd) + next.drop(cut.nextStart)).count { it.text == "w" }, "control: the cut hides both")
        assertEquals(listOf(1), shown(prev, next, "w"))
    }

    @Test
    fun lettersHoldBackOnlyTheSameWord() {
        val one = "\u0958" // qa, one sign; NFC writes it as two
        val two = "\u0915\u093C"
        val same = listOf("Stop." to "stop", "है।" to "है", one to two)
        val other = listOf("की" to "का", "5" to "five")
        for ((a, b) in same) assertEquals(lettersOf(a), lettersOf(b), "$a and $b")
        for ((a, b) in other) assertNotEquals(lettersOf(a), lettersOf(b), "$a and $b")
        assertEquals(listOf("stop", "है", "5"), listOf("Stop.", "है।", "5").map(::lettersOf))

        val first = around(PAUSE - 250)
        fun both(a: String, b: String) = shown(first + word(PAUSE - 200, PAUSE, a), first + word(PAUSE + 500, PAUSE + 700, b), a, b).sum()
        for ((a, b) in same) assertEquals(1, both(a, b), "$a and $b are one word")
        for ((a, b) in other) assertEquals(2, both(a, b), "$a and $b are two words")
    }

    @Test
    fun aShownWordOutsideTheOverlapCounts() {
        val begin = talk(-9_000, -600) + talk(5_000, LENGTH)
        val inside = begin.filter { it.startMs >= START }
        assertEquals(
            listOf(1, 1),
            shown(begin + word(-400, -200, "w"), inside + word(400, 600, "w") + word(2_000, 2_200, "x"), "w", "x"),
            "at the start of the overlap; x is the control",
        )
        val end = talk(0, 115_000)
        assertEquals(
            listOf(1, 1),
            shown(end + word(117_000, 117_200, "x") + word(119_400, 119_600, "w"), end + word(LENGTH + 200, LENGTH + 400, "w"), "w", "x"),
            "at its end",
        )
    }

    @Test
    fun shiftCounts() {
        for ((part, at) in listOf("earlier" to 20_000L, "later" to 95_000L)) for (shift in listOf(-200L, 200L)) {
            // The times of the part with the pause. The other one has them all later by [shift].
            val both = talk(1_000, at) + talk(at + 5_000, LENGTH - 1_000)
            val inside = List(9) { word(at + 400 + it * 430, at + 700 + it * 430, "x$it") }
            val onlyMoved = if (shift > 0) word(at + 4_700, at + 5_100, "fits once moved") else word(at - 100, at + 200, "fits once moved")
            val onlyAsItStands = if (shift > 0) word(at - 200, at + 400, "fits as it stands") else word(at + 4_500, at + 5_200, "fits as it stands")
            fun moved(w: Word) = w.copy(startMs = w.startMs + shift, endMs = w.endMs + shift)
            fun sticksOut(w: Word) = maxOf(START + at - w.startMs, w.endMs - (START + at + 5_000)) > 100
            assertEquals(listOf(false, true, true, false), listOf(onlyMoved, moved(onlyMoved), onlyAsItStands, moved(onlyAsItStands)).map(::sticksOut), "control")

            val other = inOrder(both + inside + onlyMoved + onlyAsItStands).map(::moved)
            val got = (if (part == "earlier") joined(both, other) else joined(other, both)).words()
            val why = "a pause in the $part part, the other one $shift ms later"
            assertEquals(inOrder(both + inside + onlyMoved).texts(), got.texts(), why)
            val added = inside + onlyMoved
            assertEquals(added.map(::moved).toSet(), got.filter { w -> added.any { it.text == w.text } }.toSet(), "$why: the times are its own")
        }
    }

    @Test
    fun oneStrayWordHidesNothing() {
        val talker = talk(0, 30_000) + talk(32_000, 55_000) + talk(58_000, 70_000) + talk(70_500, 90_000) + talk(97_000, LENGTH)
        for (at in listOf(10_000L, 45_000L, 62_000L, 100_000L)) {
            val stray = listOf(talker.first { it.startMs >= START + at })
            assertEquals(talker.texts(), joined(stray, talker).words().texts(), "the earlier part heard one word, at $at")
            assertEquals(talker.texts(), joined(talker, stray).words().texts(), "the later part heard one word, at $at")
        }
        val tally = simulate(300, strict = false) { random ->
            val said = speech(random, -10_000, LENGTH + 10_000).without(holes(random))
            val word = said.filter { it.startMs >= START && it.endMs < END }.random(random)
            val silent = random.nextBoolean()
            val shift = random.nextLong(-300, 301)
            Heard(
                said,
                reading(if (silent) listOf(word) else said.filter(::earlierHears), random, 0),
                reading(if (silent) said.filter(::laterHears) else listOf(word), random, shift),
            )
        }
        println("oneStrayWordHidesNothing: $tally")
        assertTrue(tally.before > 10_000, "control: $tally")
        assertTrue(tally.after * 1_000 <= tally.before * 20, "$tally")
    }

    @Test
    fun simulatedHoles() {
        for (parts in 1..2) {
            val tally = simulate(2_000) { random -> twoReadings(random, speech(random, -10_000, LENGTH + 10_000), parts) }
            println("simulatedHoles, in $parts: $tally")
            assertTrue(tally.before > 10_000, "control: $tally")
            assertTrue(tally.after * 100 < tally.alone * 2, "$tally")
        }
    }

    @Test
    fun simulatedRetimedWords() {
        val tally = simulate(1_000, strict = false) { random -> retimed(random) }
        println("simulatedRetimedWords: $tally")
        assertTrue(tally.added > 10_000, "control: $tally")
    }

    @Test
    fun simulatedHolesTwoPeople() {
        val tally = simulate(1_000) { random -> twoReadings(random, twoPeople(random), 2) }
        println("simulatedHolesTwoPeople: $tally")
        assertTrue(tally.before > 10_000, "control: $tally")
        assertTrue(tally.after * 100 < tally.alone * 5, "$tally")
    }

    /** What it asks is asked of every simulated overlap, in [simulate]. Here are those without a pause too. */
    @Test
    fun theCutStands() {
        val none = simulate(200) { random -> twoReadings(random, speech(random, -10_000, LENGTH + 10_000), 0) }
        assertEquals(200, none.withoutPause, "$none")
        for (make in listOf<(Random) -> Heard>({ twoReadings(it, speech(it, -10_000, LENGTH + 10_000), 2) }, { twoReadings(it, twoPeople(it), 1) })) {
            assertTrue(simulate(200, make = make).added > 0, "control")
        }
        assertTrue(simulate(200, strict = false) { retimed(it) }.added > 0, "control")
    }

    @Test
    fun bordersOfTheOverlap() {
        // An overlap of 1,600 ms; its middle half is 400 to 1,200. The cut goes into the pause that both leave, and x is hidden by it.
        val short = Span(SpanRole.OVERLAP, START, START + 1_600)
        for ((ms, times) in listOf(999L to 0, 1_000L to 1)) {
            val end = 1_600 - ms
            val prev = talk(-5_000, 0) + talk(0, end) + word(1_900, 2_100, "behind the end of its sound")
            val next = talk(0, end) + word(620, 700, "x") + talk(1_010, 9_000)
            assertEquals(times, heard(prev, next, short).alsoNext.words(next).count { it.text == "x" }, "$ms ms to the end of the overlap")

            val later = listOf(word(-400, -300, "before the start of its sound")) + talk(ms, 9_000)
            val earlier = talk(-5_000, 590) + word(900, 980, "x") + later.filter { it.startMs >= START && it.endMs < START + 1_600 }
            assertEquals(times, heard(earlier, later, short).alsoPrev.words(earlier).count { it.text == "x" }, "$ms ms from the start of the overlap")
        }

        // No word of theirs is near: the stretch begins or ends with their one word and goes to the border.
        val talker = talk(0, 30_000) + talk(32_000, 55_000) + talk(58_000, LENGTH)
        val one = listOf(talker.first { it.startMs >= START + 40_000 })
        assertEquals(talker.texts(), joined(one, talker).words().texts())
        assertEquals(talker.texts(), joined(talker, one).words().texts())

        // The midpoint is in the overlap, or the word is not added.
        for ((from, times) in listOf(-101L to 0, -100L to 1)) {
            val prev = talk(-9_000, -1_000) + talk(1_500, LENGTH)
            val next = listOf(word(from, 100, "x")) + talk(1_500, LENGTH)
            assertEquals(times, heard(prev, next).alsoNext.words(next).size, "it starts at $from")
        }
        for ((from, times) in listOf(119_900L to 0, 119_899L to 1)) {
            val prev = talk(0, 119_000) + word(from, 120_100, "x")
            val next = talk(0, 119_000) + talk(121_500, 130_000)
            assertEquals(times, heard(prev, next).alsoPrev.words(prev).size, "it starts at $from")
        }

        // One pause of both goes on across the cut, and each heard something else in it.
        val both = talk(0, 58_650) + talk(61_350, LENGTH)
        val prev = inOrder(both + word(60_450, 60_750, "u"))
        val next = inOrder(both + word(59_150, 59_450, "v"))
        val seam = heard(prev, next)
        assertEquals(listOf("v") to listOf("u"), seam.alsoNext.words(next).texts() to seam.alsoPrev.words(prev).texts())
        assertTrue(seam.alsoNext.all { it.before <= seam.prevEnd } && seam.alsoPrev.all { it.before >= seam.nextStart }, "$seam")
        assertEquals(inOrder(both + word(60_450, 60_750, "u") + word(59_150, 59_450, "v")), joined(prev, next).words())
    }

    @Test
    fun aThirdPartOverTheSameTime() {
        val said = speech(Random(3), -START, 720_000 - START)
        for ((length, filled) in listOf(60_000L to false, 119_000L to false, 120_000L to true)) {
            val silent = listOf(200_000L..205_000L, 285_000L..290_000L, LongRange.EMPTY)
            val parts = listOf(0L to 300_000L, 300_000L to length, 300_000L + length to 300_000L).mapIndexed { i, (from, ms) ->
                val spans = planNext(i, from, Long.MAX_VALUE / 2, ms, emptyList())
                part(*spans.map { s -> s to listOf(said.filter { w -> (w.startMs + w.endMs) / 2 in s.srcStartMs until s.srcEndMs && (w.startMs + w.endMs) / 2 !in silent[i] }) }.toTypedArray())
            }
            val joined = joinParts(parts)
            val seams = joined.stitches.mapNotNull { it.seam }
            if (filled) {
                assertTrue(seams.first().alsoNext.isNotEmpty(), "control: $length")
                continue
            }
            assertEquals(emptyList(), seams.flatMap { it.alsoNext + it.alsoPrev }, "a part of $length ms")
            val today = parts.indices.flatMap { i ->
                val from = if (i == 0) 0 else seams[i - 1].nextStart
                parts[i].words().subList(from, maxOf(from, seams.getOrNull(i)?.prevEnd ?: parts[i].words().size))
            }
            assertEquals(today.texts(), joined.words().texts(), "a part of $length ms")
            assertTrue(said.any { it.text !in today.texts() }, "control: something is hidden")
        }
    }

    @Test
    fun speakerComesFromItsOwnPart() {
        for ((part, at) in listOf("earlier" to 20_000L, "later" to 95_000L)) {
            fun said(a: Int, b: Int) = List(12) { talk(it * 10_000L, it * 10_000L + if (it * 10_000L < at && at < (it + 1) * 10_000L) 5_000L else 9_500L, speaker = if (it % 2 == 0) a else b) }.flatten()
                .filter { it.startMs !in START + at until START + at + 6_000 }
            fun inThePause(a: Int, b: Int) = List(12) { word(at + 300 + it * 400, at + 600 + it * 400, "x$it", if (it < 6) b else a) }
            val hole = said(0, 1)
            val full = inOrder(said(0, 1) + inThePause(0, 1))
            val joined = if (part == "earlier") joined(hole, inOrder(said(1, 0) + inThePause(1, 0))) else joined(full, said(1, 0))
            assertEquals(full.map { it.text to it.speaker }, joined.words().map { it.text to it.speaker }, "a pause in the $part part")
            fun shared(person: Int) = hole.filter { it.speaker == person }.sumOf { it.endMs - it.startMs }
            assertEquals(mapOf(1 to mapOf(0 to shared(0)), 0 to mapOf(1 to shared(1))), joined.stitches[1].voices.associate { it.label to it.evidenceMs }, "a pause in the $part part")
        }
    }

    @Test
    fun aSentenceGoesOnIntoThePause() {
        val first = talk(0, 9_000)
        val before = talk(10_000, PAUSE)
        val inside = List(5) { word(PAUSE + 300 + it * 430, PAUSE + 600 + it * 430, "x$it") }
        val after = talk(PAUSE + 3_000, 30_000)
        val rest = talk(31_000, LENGTH)
        fun utterances(prev: List<List<Word>>, next: List<List<Word>>) = joinParts(listOf(earlier(listOf(first) + prev + listOf(rest)), later(listOf(first) + next + listOf(rest)))).utterances.map { it.words }.toList()
        val whole = listOf(before + inside + after)
        val apart = listOf(before, inside, after)
        fun expected(middle: List<List<Word>>) = listOf(first) + middle + listOf(rest)
        assertEquals(expected(whole), utterances(listOf(before, after), whole), "the other part heard one sentence")
        assertEquals(expected(apart), utterances(listOf(before, after), apart), "both heard it end")
        assertEquals(expected(whole), utterances(listOf(before + after), apart), "the part with the pause heard one sentence")
        assertEquals(expected(listOf(before + inside, after)), utterances(listOf(before, after), listOf(before + inside, after)), "it goes on into the pause only")
        assertEquals(expected(listOf(before, inside + after)), utterances(listOf(before, after), listOf(before, inside + after)), "it goes on out of the pause only")
    }

    @Test
    fun sampleWordsAreNeverAdded() {
        val sample = Span(SpanRole.SAMPLE, START + 15_000, START + 30_000)
        fun sampled(name: String) = List(5) { word(PAUSE + 150 + it * 600, PAUSE + 400 + it * 600, "$name$it") }
        val both = talk(0, PAUSE) + talk(PAUSE + 5_000, 95_000) + talk(100_000, LENGTH)
        val early = List(6) { word(PAUSE + 300 + it * 430, PAUSE + 600 + it * 430, "x$it") }
        val late = List(6) { word(95_300L + it * 430, 95_600L + it * 430, "y$it") }
        val prev = part(sample to listOf(sampled("r")), Span(SpanRole.CORE, 0, END) to listOf(inOrder(both + late)))
        val next = part(sample to listOf(sampled("s")), overlap to listOf(inOrder(both + early)), Span(SpanRole.CORE, END, 2 * END) to emptyList())
        assertEquals(5 to 5, prev.sampleWords to next.sampleWords, "control")
        val joined = joinParts(listOf(prev, next))
        assertEquals(inOrder(both + early + late), joined.words())
        val seam = checkNotNull(joined.stitches[1].seam)
        assertEquals(early to late, seam.alsoNext.words(next.words()) to seam.alsoPrev.words(prev.words()))
        assertEquals(START + PAUSE + 5_000, prev.words()[seam.alsoNext.single().before].startMs)
        assertEquals(START + 100_000, next.words()[seam.alsoPrev.single().before].startMs)
    }

    // Simulated overlaps

    private class Heard(val said: List<Word>, val prev: List<Word>, val next: List<Word>)

    /** [alone]: words in the overlap that one part heard; [before], [after]: words that are not shown, without step 3 and with it. */
    private class Tally(var alone: Int = 0, var before: Int = 0, var after: Int = 0, var added: Int = 0, var withoutPause: Int = 0) {
        override fun toString() = "$alone words heard by one part alone, $before hidden by the cut, $after in the end; $added added"
    }

    private fun speech(random: Random, from: Long, to: Long, name: String = "w"): List<Word> = buildList {
        var at = from + random.nextLong(120)
        while (true) {
            val end = at + random.nextLong(150, 451)
            if (end > to) break
            add(word(at, end, "$name$size"))
            at = end + random.nextLong(120)
        }
    }

    private fun twoPeople(random: Random) = inOrder(listOf("a", "b").flatMap { speech(random, -10_000, LENGTH + 10_000, it) })

    private fun holes(random: Random) = List(3) { random.nextLong(LENGTH).let { START + it..START + it + random.nextLong(500, 12_001) } }

    private fun List<Word>.without(holes: List<LongRange>) = filter { w -> holes.none { (w.startMs + w.endMs) / 2 in it } }

    private fun earlierHears(w: Word) = w.startMs + w.endMs < 2 * END

    private fun laterHears(w: Word) = w.startMs + w.endMs >= 2 * START

    /** As in `SeamTest`: every border is off by up to 40 ms, and the starts stay in order. */
    private fun reading(said: List<Word>, random: Random, shift: Long): List<Word> {
        var latest = 0L
        return said.map { w ->
            val start = maxOf(latest, w.startMs + shift + random.nextLong(-40, 41))
            latest = start
            w.copy(startMs = start, endMs = maxOf(start, w.endMs + shift + random.nextLong(-40, 41)))
        }
    }

    /** [parts] of the two, 0 to 2, hear nothing in three pauses of 0.5 to 12 s. */
    private fun twoReadings(random: Random, said: List<Word>, parts: Int): Heard {
        val first = random.nextInt(2)
        val (prev, next) = List(2) { if (parts == 2 || parts == 1 && it == first) holes(random) else emptyList() }
        return Heard(said, reading(said.filter(::earlierHears).without(prev), random, 0), reading(said.filter(::laterHears).without(next), random, random.nextLong(-300, 301)))
    }

    /** Pauses in both, and the second answer has 2% of its words up to 0.9 s elsewhere. */
    private fun retimed(random: Random): Heard {
        val heard = twoReadings(random, speech(random, -10_000, LENGTH + 10_000), 2)
        return Heard(
            heard.said, heard.prev,
            inOrder(heard.next.map { w -> if (random.nextInt(50) > 0) w else random.nextLong(-900, 901).let { w.copy(startMs = w.startMs + it, endMs = w.endMs + it) } }),
        )
    }

    /** The shown words as the lists say it, put together here on its own. */
    private fun read(prev: List<Word>, next: List<Word>, seam: Seam): List<String> = buildList {
        fun side(own: List<Word>, other: List<Word>, range: IntRange, also: List<Also>) {
            val at = also.groupBy { it.before }
            for (i in range.first..range.last + 1) {
                at[i].orEmpty().forEach { addAll(other.subList(it.from, it.until).texts()) }
                if (i in range) add(own[i].text)
            }
        }
        side(prev, next, 0 until seam.prevEnd, seam.alsoNext)
        side(next, prev, seam.nextStart until next.size, seam.alsoPrev)
    }

    /** The longest stretch without a word, from the start of the overlap on. The earlier part's ends with it. */
    private fun longestPause(words: List<Word>, from: Long, to: Long): Long {
        var at = from
        var longest = 0L
        for (w in inOrder(words)) {
            longest = maxOf(longest, minOf(to, w.startMs) - at)
            at = maxOf(at, w.endMs)
        }
        return maxOf(longest, if (to < Long.MAX_VALUE) to - at else 0)
    }

    /** Checks of [n] overlaps what holds for all. [strict]: nothing is shown twice, and nothing that both heard is lost. */
    private fun simulate(n: Int, strict: Boolean = true, make: (Random) -> Heard): Tally {
        val tally = Tally()
        repeat(n) { case ->
            val heard = make(Random(case))
            val (prev, next) = heard.prev to heard.next
            val cut = chooseSeam(prev, next, overlap)
            val seam = alsoHeard(prev, next, overlap, cut)
            val got = read(prev, next, seam)
            val times = got.groupingBy { it }.eachCount()
            val added = seam.alsoNext.words(next).texts() + seam.alsoPrev.words(prev).texts()
            assertEquals(emptyList(), added.filter { times[it] != 1 }, "case $case: added, and shown twice")
            assertEquals(cut, seam.copy(alsoNext = emptyList(), alsoPrev = emptyList()), "case $case: the cut")
            if (longestPause(prev, START, END) < 1_000 && longestPause(next, START, Long.MAX_VALUE) < 1_000) {
                tally.withoutPause++
                assertEquals(cut, seam, "case $case: no part has a pause")
            }

            // Text only holds back: where no word is written as in the other answer, the same words come in, and maybe more.
            val spelled = next.map { it.copy(text = "other${it.text}") }
            assertEquals(cut, chooseSeam(prev, spelled, overlap), "case $case: text and the cut")
            val free = alsoHeard(prev, spelled, overlap, cut)
            assertTrue(free.alsoNext.words(next).containsAll(seam.alsoNext.words(next)) && free.alsoPrev.words(prev).containsAll(seam.alsoPrev.words(prev)), "case $case: text brought a word in")

            val inPrev = prev.texts().toSet()
            val inNext = next.texts().toSet()
            if (strict) {
                assertEquals(times.size, got.size, "case $case: a word twice")
                assertEquals(emptyList(), heard.said.texts().filter { it in inPrev && it in inNext && it !in times }, "case $case: lost, though both heard it")
            }
            val today = read(prev, next, cut).toSet()
            val all = inPrev + inNext
            tally.alone += heard.said.count { earlierHears(it) && laterHears(it) && (it.text in inPrev) != (it.text in inNext) }
            tally.before += all.count { it !in today }
            tally.after += all.count { it !in times }
            tally.added += added.size
            assertTrue(times.keys.containsAll(today), "case $case: a word that is shown today is gone")
        }
        return tally
    }

    private companion object {
        const val LENGTH = OVERLAP_MS
        const val END = 600_000L
        const val START = END - LENGTH

        /** In front of the middle minute, so that the earlier part is the one that is shown here. */
        const val PAUSE = 20_000L
    }
}
