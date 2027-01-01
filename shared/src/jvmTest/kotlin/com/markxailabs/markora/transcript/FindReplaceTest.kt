package com.markxailabs.markora.transcript

import com.markxailabs.markora.fakes.SeededTranscript
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** C-09, D-16: find is done on a search copy, and every place it gives is a place in the stored text. */
class FindReplaceTest {
    private fun find(text: String, query: String, whole: Boolean = false): List<String> =
        findAll(listOf(text), query, whole).map { text.substring(it.start, it.end) }

    private fun places(text: String, query: String, whole: Boolean = false): List<Pair<Int, Int>> = findAll(listOf(text), query, whole).map { it.start to it.end }

    private fun replaced(text: String, query: String, by: String, whole: Boolean = false) = replaceIn(text, findAll(listOf(text), query, whole), by)

    @Test
    fun findCases() {
        // English, in any case; at the first and the last character.
        assertEquals(listOf(0 to 3, 8 to 11), places("Ana and ana", "ANA"))
        assertEquals(listOf(0 to 3), places("ana", "ana"))
        assertEquals(emptyList(), find("", "ana"))
        assertEquals(emptyList(), find("Ana and ana", ""), "an empty query finds nothing")
        assertEquals(emptyList(), find("Ana", "Anab"))

        // Whole words: a letter, a digit or a mark beside it makes it a part of a longer word.
        assertEquals(listOf(0 to 2, 16 to 18), places("an anna can 2an an,", "an", whole = true))
        assertEquals(5, places("an anna can 2an an,", "an").size)
        assertEquals(listOf("an", "an", "an"), find("'an' (an) an-other", "an", whole = true))
        assertEquals(listOf("."), find("The end.", ".", whole = true), "a sign has no word to be a part of")

        // Hindi. A vowel sign belongs to the word, also when it follows the last letter.
        assertEquals(listOf("यह", "यह"), find("यह और यहाँ और यह।", "यह", whole = true))
        assertEquals(3, find("यह और यहाँ और यह।", "यह").size)
        assertEquals(emptyList(), find("कि", "क", whole = true))
        assertEquals(listOf("हिंदी"), find("मुझे हिंदी आती है", "हिंदी", whole = true))
        assertEquals(emptyList(), find("क्\u200dष", "क्", whole = true), "a joiner does not end a word")

        // Both in one line.
        assertEquals(listOf("meeting"), find("कल की meeting रद्द है", "Meeting", whole = true))
        assertEquals(listOf(11 to 14), places("meeting की बात", "बात"))

        // One letter in two forms, each way round. The place is that of the stored characters.
        val composed = "the caf\u00e9 is open"
        val decomposed = "the cafe\u0301 is open"
        assertEquals(listOf(4 to 8), places(composed, "cafe\u0301"))
        assertEquals(listOf(4 to 9), places(decomposed, "caf\u00e9"))
        assertEquals(listOf("open"), find(decomposed, "open"), "and what stands after it is not moved")
        assertEquals(emptyList(), find(decomposed, "cafe"), "e is another letter than é, in both forms")
        assertEquals(emptyList(), find(composed, "cafe"))
        assertEquals(listOf("\u0958लम"), find("यह \u0958लम है", "\u0915\u093cलम"), "क़ as one character, which NFC takes apart")
        assertEquals(listOf("\u1112\u1161\u11ab"), find("\u1112\u1161\u11ab\u1100\u1173\u11af", "\ud55c"), "Korean written letter by letter")

        // Never across two lines, and the line is told.
        assertEquals(emptyList(), findAll(listOf("we met", "Anna"), "met Anna", false))
        assertEquals(listOf(Match(1, 0, 4), Match(3, 3, 7)), findAll(listOf("we", "Anna", "", "to Anna"), "anna", false))

        // Overlapping candidates are counted once, from the left.
        assertEquals(listOf(0 to 2, 2 to 4), places("aaaaa", "aa"))
        assertEquals(listOf(0 to 7), places("ana ana ana", "ana ana"))

        // A sign of a regular expression is a sign, and a letter outside the first plane is a letter.
        assertEquals(listOf(1 to 4), places("a(.)b", "(.)"))
        assertEquals(emptyList(), find("\ud801\udc00an", "an", whole = true))
    }

    @Test
    fun replacedInTheStoredText() {
        assertEquals("Anna and Anna", replaced("Ana and ana", "ana", "Anna"))
        assertEquals("the bar is ope\u0301n", replaced("the cafe\u0301 is ope\u0301n", "café", "bar"), "the rest is not normalised")
        assertEquals("and", replaced("ana and", "ana ", ""))
        assertEquals("as it is", replaced("as it is", "x", "y"))
        assertEquals("यह भारत", replaced("यह हिंद", "हिंद", "भारत"))
    }

    /** 30 hours, D-16: fast enough to search while typing. The bound is wide, for a busy machine: it holds against a second search per letter. */
    @Test
    fun thirtyHoursOfLines() {
        val lines = SeededTranscript.lines().map { it.text }
        findAll(lines, "warm up", false)
        val start = System.nanoTime()
        val found = findAll(lines, "week", false).size
        val ms = (System.nanoTime() - start) / 1_000_000
        println("find over ${lines.size} lines: $found matches in $ms ms")
        assertEquals(lines.sumOf { it.split("week").size - 1 }, found)
        assertTrue(ms < 2_000, "$ms ms")
    }
}
