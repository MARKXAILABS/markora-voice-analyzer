package com.markxailabs.markora.transcript

import com.markxailabs.markora.privacy.ALL_SENTINELS
import com.markxailabs.markora.privacy.SENTINEL_EDIT
import com.markxailabs.markora.privacy.SENTINEL_TEXT
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** C-09, D-12, D-16: what an edit means. It always starts from the machine's words, and the user's text is never lost. */
class EditsTest {
    /** Words of [wordMs] each, one right after the other. [glue] is what stands between two of them. */
    private fun line(startMs: Long, text: String, glue: String = " ", wordMs: Long = 100): Line {
        var at = 0
        val borders = text.split(' ').mapIndexed { i, word ->
            WordBorder(at, at + word.length, startMs + i * wordMs, startMs + (i + 1) * wordMs).also { at += word.length + glue.length }
        }
        return Line(startMs, borders.last().endMs, 0, text.replace(" ", glue), borders)
    }

    private fun edit(startMs: Long, endMs: Long, before: String, after: String, hlc: String = "1") = EditSpan(startMs, endMs, before, after, hlc)

    private fun List<EditDraft>.by(hlc: String) = map { EditSpan(it.startMs, it.endMs, it.beforeText, it.afterText, hlc) }

    private fun texts(machine: List<Line>, vararg edits: EditSpan) = applyEdits(machine, edits.toList()).map { it.line.text }

    private fun words(line: Line) = line.words.map { line.text.substring(it.charStart, it.charEnd) }

    private fun assertWordsPointIntoTheText(line: Line) {
        var at = 0
        for (w in line.words) {
            assertTrue(w.charStart >= at && w.charEnd > w.charStart && w.charEnd <= line.text.length, "$w in ${line.text.length}")
            assertTrue(line.text.substring(at, w.charStart).isBlank(), "nothing stands outside the words")
            at = w.charEnd
        }
        assertTrue(line.text.substring(at).isBlank())
        assertEquals(line.words.map { it.startMs }.sorted(), line.words.map { it.startMs }, "starts never go back")
        assertTrue(line.words.all { it.endMs >= it.startMs })
    }

    @Test
    fun threeSteps() {
        val machine = listOf(line(10_000, "I met Ana today"), line(20_000, "She was late"))

        // 1: the words themselves, up to 1,500 ms away on either side.
        for (shift in listOf(0L, 150L, -150L, 1_500L, -1_500L)) {
            assertEquals("I met Anna today", texts(machine, edit(10_200 + shift, 10_300 + shift, "Ana", "Anna"))[0], "shift $shift")
        }
        for (shift in listOf(1_501L, -1_501L)) {
            assertTrue("Ana" in texts(machine, edit(10_200 + shift, 10_300 + shift, "Ana", "Anna"))[0].split(' '), "shift $shift is too far")
        }
        val twice = listOf(line(10_000, "Ana and then Ana again"))
        assertEquals("Ana and then Anna again", texts(twice, edit(10_250, 10_350, "Ana", "Anna")).single(), "the nearest one")

        // 2: this run heard something else there. A word belongs to the edit when its middle does: [start, end).
        assertEquals("I met Anna today", texts(machine, edit(10_200, 10_300, "Hannah", "Anna"))[0])
        assertEquals("I met Anna today", texts(machine, edit(10_250, 10_260, "Hannah", "Anna"))[0], "the middle itself is in")
        assertEquals("I Anna Ana today", texts(machine, edit(10_150, 10_250, "Hannah", "Anna"))[0], "the end is not")

        // 3: it heard nothing there.
        assertEquals(listOf("I met Ana today", "Hm. She was late"), texts(machine, edit(19_000, 19_200, "Mm", "Hm.")), "the nearest line")
        assertEquals(listOf("I met Ana today Hm.", "She was late"), texts(machine, edit(11_900, 12_000, "Mm", "Hm.")))
        val gap = listOf(Line(0, 9_000, 0, "before after", listOf(WordBorder(0, 6, 0, 100), WordBorder(7, 12, 8_900, 9_000))))
        val inserted = applyEdits(gap, listOf(edit(4_000, 4_400, "x", "two words"))).single().line
        assertEquals("before two words after", inserted.text)
        assertEquals(listOf(0L to 100L, 4_000L to 4_200L, 4_200L to 4_400L, 8_900L to 9_000L), inserted.words.map { it.startMs to it.endMs })
    }

    @Test
    fun perWordRun() {
        val before = line(0, "we met ana at the old barn")
        fun drafts(after: String) = diffToEdits(before, after).map { listOf(it.beforeText, it.afterText, it.startMs, it.endMs) }

        assertEquals(listOf(listOf("ana", "Anna", 200L, 300L), listOf("old barn", "new bar", 500L, 700L)), drafts("we met Anna at the new bar"))
        assertEquals(listOf(listOf("met", "met with", 100L, 200L)), drafts("we met with ana at the old barn"), "an insertion takes its neighbour along")
        assertEquals(listOf(listOf("we", "Today we", 0L, 100L)), drafts("Today we met ana at the old barn"), "at the start, the one after it")
        assertEquals(listOf(listOf("we", "Today we all", 0L, 100L)), drafts("Today we all met ana at the old barn"), "both sides of one word are one edit")
        assertEquals(listOf(listOf("barn", "barn door", 600L, 700L)), drafts("we met ana at the old barn door"))
        assertEquals(listOf(listOf("old", "", 500L, 600L)), drafts("we met ana at the barn"), "a removed word")
        assertEquals(listOf(listOf("we", "We", 0L, 100L), listOf("barn", "barn.", 600L, 700L)), drafts("We met ana at the old barn."), "case and punctuation alone")
        assertEquals(emptyList(), drafts("we met ana at the old barn"))
        assertEquals(emptyList(), drafts("  we met\nana at the  old barn "), "white space alone is no change")
        assertEquals(listOf(listOf("ana", "Anna B.", 200L, 300L)), drafts("we met Anna\r\nB. at the old barn"), "a line break is a space")
        assertEquals(listOf(listOf("we met ana at the old barn", "", 0L, 700L)), drafts(" "))
    }

    /** A text that is saved is the text that is shown, whatever was changed, with and without spaces between the words. */
    @Test
    fun whatIsSavedIsShown() {
        val random = Random(17)
        val pool = "a b c d a a b क कि यह é e\u0301 好 世".split(' ')
        for (glue in listOf(" ", "")) {
            repeat(3_000) { round ->
                val machine = List(3) { line(it * 1_000L, List(random.nextInt(1, 7)) { pool.random(random) }.joinToString(" "), glue) }
                val target = random.nextInt(3)
                val wanted = List(random.nextInt(0, 8)) { pool.random(random) }.joinToString(glue)
                val drafts = diffToEdits(machine[target], wanted)
                val got = applyEdits(machine, drafts.by("1"))
                val what = "round $round, '${machine[target].text}' to '$wanted'"
                assertEquals(machine.mapIndexed { i, l -> if (i == target) wanted else l.text }, got.map { it.line.text }, what)
                assertWordsPointIntoTheText(got[target].line)
                assertEquals(machine[target].startMs to machine[target].endMs, got[target].line.let { it.startMs to it.endMs })
                for (i in machine.indices - target) assertSame(machine[i], got[i].line, "a line without an edit is the machine's own")
                assertEquals(drafts.indices.toSet(), got[target].edits, what)
            }
        }
        // No word can be told from its twin here: the same word twice at one time.
        val twins = Line(0, 100, 0, "ha ha ha", listOf(WordBorder(0, 2, 0, 50), WordBorder(3, 5, 0, 50), WordBorder(6, 8, 0, 50)))
        for (wanted in listOf("ha he ha", "ha ha he", "he ha ha", "ha ha", "ha ha ha ha")) {
            assertEquals(wanted, applyEdits(listOf(twins), diffToEdits(twins, wanted).by("1")).single().line.text)
        }
        val long = "w ".repeat(400_000).trim()
        assertEquals(long, applyEdits(listOf(twins), diffToEdits(twins, long).by("1")).single().line.text, "a whole book pasted into a line")
    }

    @Test
    fun timesOfEditedLine() {
        val machine = line(1_000, "we met ana at noon")
        fun times(after: String): List<Triple<String, Long, Long>> {
            val got = applyEdits(listOf(machine), diffToEdits(machine, after).by("1")).single().line
            assertWordsPointIntoTheText(got)
            return words(got).zip(got.words) { text, w -> Triple(text, w.startMs, w.endMs) }
        }
        val we = Triple("we", 1_000L, 1_100L)
        val met = Triple("met", 1_100L, 1_200L)
        val at = Triple("at", 1_300L, 1_400L)
        val noon = Triple("noon", 1_400L, 1_500L)
        assertEquals(listOf(we, met, Triple("Anna", 1_200L, 1_300L), at, noon), times("we met Anna at noon"))
        assertEquals(listOf(we, met, Triple("Anna", 1_200L, 1_250L), Triple("B.", 1_250L, 1_300L), at, noon), times("we met Anna B. at noon"))
        assertEquals(listOf(we, met, at, noon), times("we met at noon"))

        // An insertion shares the pause between its neighbours, and the neighbour it was widened to keeps its time.
        val pause = Line(0, 1_000, 0, "one two", listOf(WordBorder(0, 3, 0, 100), WordBorder(4, 7, 900, 1_000)))
        val got = applyEdits(listOf(pause), diffToEdits(pause, "one and a two").by("1")).single().line
        assertEquals(listOf(0L to 100L, 100L to 500L, 500L to 900L, 900L to 1_000L), got.words.map { it.startMs to it.endMs })

        // Words that Deepgram has on top of each other leave no room: no time goes back, none is negative.
        val over = Line(0, 900, 0, "one two", listOf(WordBorder(0, 3, 0, 900), WordBorder(4, 7, 100, 200)))
        assertWordsPointIntoTheText(applyEdits(listOf(over), diffToEdits(over, "one and a two").by("1")).single().line)
    }

    @Test
    fun hlcOrderDecides() {
        val machine = listOf(line(0, "we met ana today"))
        val first = edit(200, 300, "ana", "Anna", hlc = "1")
        val second = edit(200, 300, "ana", "Hannah", hlc = "2")
        assertEquals(listOf("we met Hannah today"), texts(machine, first, second))
        assertEquals(listOf("we met Anna today"), texts(machine, edit(200, 300, "ana", "Hannah", hlc = "0"), first))
        val wider = edit(100, 300, "met ana", "saw Anna", hlc = "3")
        assertEquals(listOf("we saw Anna today"), texts(machine, first, second, wider))
        assertEquals(setOf(0, 1, 2), applyEdits(machine, listOf(first, second, wider)).single().edits, "the ones it covers belong to the line too")
        assertEquals(listOf("we met ANA today"), texts(machine, first, wider, edit(200, 300, "ana", "ANA", hlc = "4")))

        // One act never covers its own edits, and two edits of other places are no rivals: each finds a word of its own.
        val twice = listOf(line(0, "ana ana and ana"))
        assertEquals(listOf("Anna Anna and Anna"), texts(twice, edit(0, 100, "ana", "Anna"), edit(100, 200, "ana", "Anna"), edit(300, 400, "ana", "Anna")))
        assertEquals(listOf("A B and C"), texts(twice, edit(0, 100, "ana", "A", "1"), edit(100, 200, "ana", "B", "2"), edit(300, 400, "ana", "C", "3")))
    }

    @Test
    fun applyingTwiceIsTheSame() {
        val machine = listOf(line(0, "ana met ana"), line(1_000, "and ana left"))
        // The new text holds the old one: an edit applied to edited text would grow.
        val edits = diffToEdits(machine[0], "ana ana met ana ana").by("1") + diffToEdits(machine[1], "and ana ana left").by("2")
        val once = applyEdits(machine, edits)
        assertEquals(listOf("ana ana met ana ana", "and ana ana left"), once.map { it.line.text })
        assertEquals(once, applyEdits(machine, edits))
        assertEquals(machine, applyEdits(machine, emptyList()).map { it.line })
    }

    @Test
    fun removedTextLeavesTheLine() {
        val machine = listOf(line(0, "uh huh"), line(1_000, "Go on"))
        val got = applyEdits(machine, diffToEdits(machine[0], "").by("1"))
        assertEquals(listOf("", "Go on"), got.map { it.line.text })
        assertEquals(emptyList(), got[0].line.words)
        assertEquals(0L to 200L, got[0].line.let { it.startMs to it.endMs })
        assertEquals(setOf(0), got[0].edits, "it can still be taken back")
        assertEquals("on", texts(machine, edit(1_000, 1_100, "Go", ""))[1], "no space is left over")
        assertEquals("Go", texts(machine, edit(1_100, 1_200, "on", ""))[1])
    }

    /** Another run has other words, other borders and times that are a little off. Every correction is there, once. */
    @Test
    fun everyEditIsInTheNextRun() {
        val edits = listOf(edit(200, 300, "ana", "Anna"), edit(300, 500, "old barn", "new bar"), edit(1_100, 1_200, "bob", "Rob", "2"), edit(5_000, 5_100, "hm", "Right.", "3"))
        for (shift in listOf(-150L, 0L, 150L)) {
            val other = listOf(line(maxOf(0, shift), "we met"), line(200 + shift, "ana old"), line(400 + shift, "barn now"), line(1_000 + shift, "and bob left"))
            assertEquals("we met Anna new bar now and Rob left Right.", texts(other, *edits.toTypedArray()).joinToString(" "), "shift $shift")
        }
        val misheard = listOf(line(0, "we met anna"), line(300, "gold barn now and"), line(1_000, "hand bop left"))
        assertEquals("we met Anna new bar now and hand Rob left Right.", texts(misheard, *edits.toTypedArray()).joinToString(" "))
        // The text that crosses a border stands in the line that has more of it, and the other line says it was touched.
        val split = listOf(line(0, "see the old"), line(300, "barn yard now"))
        val crossing = applyEdits(split, listOf(edit(200, 500, "old barn yard", "new bar")))
        assertEquals(listOf("see the", "new bar now"), crossing.map { it.line.text })
        assertEquals(listOf(setOf(0), setOf(0)), crossing.map { it.edits })

        // Both forms of a letter are the same letter.
        assertEquals(listOf("the Café now"), texts(listOf(line(0, "the caf\u00e9 now")), edit(100, 200, "cafe\u0301", "Café")))
        // A run that heard nothing at all still shows what the user wrote.
        val alone = applyEdits(emptyList(), edits + edit(9_000, 9_100, "gone", ""))
        assertEquals(listOf("Anna", "new bar", "Rob", "Right."), alone.map { it.line.text })
        assertEquals(listOf(200L, 300L, 1_100L, 5_000L), alone.map { it.line.startMs })
        alone.forEach { assertWordsPointIntoTheText(it.line) }
    }

    /** What a second run is for: it heard the words that the user had to correct. They are there once, and no other word is changed. */
    @Test
    fun aRunThatHeardItRightStaysAsItIs() {
        val rows = listOf( // the first run, the user's text, the second run, what it shows
            listOf("we have to go now", "we have not to go now", "we have not to go now", "we have not to go now"),
            listOf("go now", "please go now", "please go now", "please go now"),
            listOf("take two pills at two", "take ten pills at two", "take ten pills at two", "take ten pills at two"),
            listOf("I saw the cat and the dog", "I saw a cat and the dog", "I saw a cat and the dog", "I saw a cat and the dog"),
            listOf("us ne ka ghar ka kaam", "us ne uska ghar ka kaam", "us ne uska ghar ka kaam", "us ne uska ghar ka kaam"),
            listOf("take two pills at two", "take ten pills at two", "take tin pills at two", "take ten pills at two"),
        )
        for (wordMs in listOf(100L, 300L)) for (shift in listOf(0L, 20L, -20L)) {
            val shown = rows.map { (one, user, two) ->
                applyEdits(listOf(line(1_000 + shift, two, wordMs = wordMs)), diffToEdits(line(1_000, one, wordMs = wordMs), user).by("1")).single().line.text
            }
            assertEquals(rows.map { it[3] }, shown, "words of $wordMs ms, $shift ms later")
        }
    }

    /** Words that the user took away are looked for at their own time and nowhere else: a run that did not hear them loses none for it. */
    @Test
    fun aWordTakenAwayTakesNoOtherOne() {
        for (wordMs in listOf(100L, 300L)) for (shift in listOf(0L, 20L, -20L)) {
            fun shown(one: String, user: String, two: String, later: Long = 0) =
                texts(listOf(line(1_000 + shift + later, two, wordMs = wordMs)), *diffToEdits(line(1_000, one, wordMs = wordMs), user).by("1").toTypedArray()).single()
            val what = "words of $wordMs ms, $shift ms later"
            assertEquals("so I can't", shown("so no I can't", "so I can't", "so no I can't"), what)
            assertEquals("so yes no", shown("so no yes", "so yes", "so yes no"), what)
            assertEquals("so go I can't", shown("so no I can't", "so I can't", "so go I can't"), what)
            assertEquals("no I can't", shown("so no I can't", "so I can't", "no I can't", later = 1_000), what)
        }
        // A word without any length is its own run's all the same.
        val still = Line(0, 200, 0, "a uh", listOf(WordBorder(0, 1, 0, 200), WordBorder(2, 4, 200, 200)))
        assertEquals("a", texts(listOf(still), *diffToEdits(still, "a").by("1").toTypedArray()).single())
    }

    /** "no no I can't", and the user takes one "no" away. Another run hears one: wherever it puts it, that one is right and stays. */
    @Test
    fun ofTwoEqualWordsOneIsTakenAway() {
        fun heard(vararg words: Triple<String, Long, Long>): Line {
            val text = words.joinToString(" ") { it.first }
            var at = 0
            return Line(words.first().second, words.last().third, 0, text, words.map { (word, from, until) -> WordBorder(at, at + word.length, from, until).also { at += word.length + 1 } })
        }
        val one = heard(Triple("no", 1_000, 1_300), Triple("no", 1_300, 1_600), Triple("I", 1_600, 1_900), Triple("can't", 1_900, 2_200))
        val edits = diffToEdits(one, "no I can't").by("1").toTypedArray()
        val rest = arrayOf(Triple("I", 1_600L, 1_900L), Triple("can't", 1_900L, 2_200L))
        for (place in listOf(1_000L to 1_300L, 1_300L to 1_600L, 1_000L to 1_600L)) {
            assertEquals("no I can't", texts(listOf(heard(Triple("no", place.first, place.second), *rest)), *edits).single(), "heard once, at $place")
        }
        assertEquals("no I can't", texts(listOf(one), *edits).single(), "heard twice again")
        assertEquals("no I can't", texts(listOf(heard(*rest)), *edits).single(), "not heard")

        val twice = line(1_000, "I was I was going", wordMs = 300)
        val once = diffToEdits(twice, "I was going").by("1").toTypedArray()
        for (from in listOf(1_000L, 1_600L)) {
            val run = heard(Triple("I", from, from + 300), Triple("was", from + 300, from + 600), Triple("going", 2_200, 2_500))
            assertEquals("I was going", texts(listOf(run), *once).single(), "from $from")
        }
        val three = diffToEdits(line(1_000, "no no no yes", wordMs = 300), "no no yes").by("1").toTypedArray()
        for (shift in listOf(0L, 150L, 300L)) assertEquals("no no yes", texts(listOf(line(1_000 + shift, "no no yes", wordMs = 300)), *three).single(), "two of three, $shift ms later")
        val many = line(0, "no no no yes")
        for (wanted in listOf("no no yes", "no yes", "yes", "no no no", "no no")) {
            assertEquals(wanted, texts(listOf(many), *diffToEdits(many, wanted).by("1").toTypedArray()).single())
        }
    }

    /** Only the spaces differ, so the run seems to have heard the user's text already. It has not. */
    @Test
    fun spacesAloneAreAChange() {
        for ((heard, wanted) in listOf("see you today then" to "see you to day then", "see you to day then" to "see you today then", "today" to "to day")) {
            assertEquals(wanted, texts(listOf(line(0, heard)), *diffToEdits(line(0, heard), wanted).by("1").toTypedArray()).single())
        }
    }

    /** Two devices corrected the same words, and this run has heard what one of them wrote: the later act shows, once. */
    @Test
    fun theLaterActWinsAlsoWhereOneWasHeard() {
        val run = listOf(line(1_000, "take ten pills"))
        fun both(first: String, second: String) = texts(run, edit(1_100, 1_200, "two", first, "1"), edit(1_100, 1_200, "two", second, "2")).single()
        assertEquals("take twelve pills", both("ten", "twelve"))
        assertEquals("take ten pills", both("twelve", "ten"))
        assertEquals("take ten pills", both("ten", ""))
    }

    /** An edit whose own place is empty takes no word away that is another edit's own. */
    @Test
    fun theOwnPlaceGoesBeforeAFarOne() {
        val run = listOf(line(1_000, "take"), line(2_000, "two more"))
        assertEquals(listOf("take ten", "six more"), texts(run, edit(1_200, 1_300, "two", "ten", "1"), edit(2_000, 2_100, "two", "six", "2")))
    }

    /** Two people talk at once: the long line's edit has no place of its own in this run, and the aside in its middle has one. */
    @Test
    fun anEditThatIsFoundKeepsItsWords() {
        val run = listOf(line(0, "a b c"), line(100, "aside"))
        val got = texts(run, edit(0, 300, "x y z", "All of it", "1"), edit(100, 200, "aside", "An aside", "2"))
        assertEquals(listOf("All of it", "An aside"), got)
        assertEquals(got, texts(run, edit(100, 200, "aside", "An aside", "1"), edit(0, 300, "x y z", "All of it", "2")))
    }

    @Test
    fun linesWithoutSpaces() {
        val machine = listOf(line(0, "今天 天气 好", glue = ""))
        val drafts = diffToEdits(machine[0], "今天空气好")
        assertEquals(listOf(listOf("天气", "空气", 100L, 200L)), drafts.map { listOf(it.beforeText, it.afterText, it.startMs, it.endMs) })
        assertEquals("今天空气好", applyEdits(machine, drafts.by("1"), joinsWithSpace = false).single().line.text)
        assertEquals("今天天气好嗯", applyEdits(machine, listOf(edit(2_500, 2_600, "x", "嗯")), joinsWithSpace = false).single().line.text)
        assertEquals("今天 ok 好", applyEdits(machine, diffToEdits(machine[0], "今天 ok 好").by("1")).single().line.text, "the user's own spaces stay")
    }

    @Test
    fun noTypeOfAnEditPrintsItsText() {
        val line = Line(0, 1, 0, SENTINEL_TEXT, listOf(WordBorder(0, 4, 0, 1)))
        for (v in listOf(EditSpan(0, 1, SENTINEL_TEXT, SENTINEL_EDIT, "1"), EditDraft(0, 1, SENTINEL_TEXT, SENTINEL_EDIT), EditedLine(line, setOf(0)))) {
            assertTrue(ALL_SENTINELS.none { it in v.toString() }, "${v::class.simpleName} prints what it holds")
        }
    }
}
