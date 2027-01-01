package com.markxailabs.markora.transcript

import java.text.Normalizer

/** A place in the stored text of line number [line]: UTF-16 offsets `[start, end)`. */
data class Match(val line: Int, val start: Int, val end: Int)

/**
 * Every place of [query] in [lines] (C-09, D-16), from the left and without overlaps, never across two lines. Case is ignored
 * and the two forms of one letter are the same, because both sides are compared in NFC; the places are those of the stored
 * text, which is never normalised. [wholeWords]: a letter, a digit, a mark or a joiner beside the match makes it a part of a
 * longer word, or a Hindi word would end before its last vowel sign.
 */
fun findAll(lines: List<String>, query: String, wholeWords: Boolean): List<Match> {
    val wanted = nfc(query)
    if (wanted.isEmpty()) return emptyList()
    return buildList {
        lines.forEachIndexed { number, text ->
            val copy = SearchCopy(text)
            var from = 0
            while (true) {
                val at = copy.text.indexOf(wanted, from, ignoreCase = true)
                if (at < 0) break
                val end = at + wanted.length
                val start = copy.stored(at)
                val stop = copy.stored(end)
                val found = start != null && stop != null && !(wholeWords && (isInside(copy.text, at) || isInside(copy.text, end)))
                if (found) add(Match(number, start, stop))
                from = if (found) end else at + 1
            }
        }
    }
}

/** [text] with [by] in the place of each of its [matches], which are in order and all in this line. */
fun replaceIn(text: String, matches: List<Match>, by: String): String = buildString {
    var at = 0
    for (match in matches) {
        append(text, at, match.start).append(by)
        at = match.end
    }
    append(text, at, text.length)
}

internal fun nfc(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFC)

/** [text] in NFC, and where its characters stand in the stored string. */
private class SearchCopy(stored: String) {
    /** For each character, and for the end: its stored offset, or -1 inside a letter that NFC writes in another way. Null: nothing moved. */
    private val offsets: IntArray?
    val text: String

    init {
        if (Normalizer.isNormalized(stored, Normalizer.Form.NFC)) {
            text = stored
            offsets = null
        } else {
            val copy = StringBuilder()
            val places = ArrayList<Int>(stored.length + 1)
            var at = 0
            while (at < stored.length) {
                var end = at + 1
                while (end < stored.length && joinsTheOneBefore(stored[end])) end++
                val letter = stored.substring(at, end)
                val normal = nfc(letter)
                copy.append(normal)
                for (i in normal.indices) places += if (normal == letter || i == 0) at + i else -1
                at = end
            }
            places += stored.length
            text = copy.toString()
            offsets = places.toIntArray()
        }
    }

    fun stored(at: Int): Int? = if (offsets == null) at else offsets[at].takeIf { it >= 0 }
}

/** What NFC may write together with the character before it: a mark, or the later letters of a Korean syllable. */
private fun joinsTheOneBefore(c: Char) = isMark(c.code) || c in '\u1160'..'\u11ff' || c.isLowSurrogate()

private fun isMark(codePoint: Int): Boolean = when (Character.getType(codePoint).toByte()) {
    Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> true
    else -> false
}

private fun isPartOfAWord(codePoint: Int) = Character.isLetterOrDigit(codePoint) || isMark(codePoint) || codePoint == 0x200c || codePoint == 0x200d

/** Whether a word goes on across this place. */
private fun isInside(text: String, at: Int): Boolean =
    at in 1..<text.length && isPartOfAWord(text.codePointBefore(at)) && isPartOfAWord(text.codePointAt(at))
