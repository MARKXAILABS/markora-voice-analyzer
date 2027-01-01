package com.markxailabs.markora.transcript

/** One word as Deepgram gave it, in original audio time. [speaker] is null when the answer names none. */
data class Word(val startMs: Long, val endMs: Long, val text: String, val speaker: Int?) {
    override fun toString() = "Word(startMs=$startMs, endMs=$endMs, chars=${text.length}, speaker=$speaker)"
}

/** Words up to a pause, as Deepgram groups them. It may mix speakers: only a word's own [Word.speaker] counts. */
data class Utterance(val words: List<Word>) {
    override fun toString() = "Utterance(startMs=${words.firstOrNull()?.startMs}, words=${words.size})"
}

/** One line of the transcript: one speaker, at most [MAX_LINE_WORDS] words. [words] point into [text]. */
data class Line(val startMs: Long, val endMs: Long, val speaker: Int?, val text: String, val words: List<WordBorder>) {
    override fun toString() = "Line(startMs=$startMs, endMs=$endMs, speaker=$speaker, chars=${text.length}, words=${words.size})"
}

const val MAX_LINE_WORDS = 60

/**
 * Words to lines (C-09, D-11). A line ends where the utterance ends or the word's speaker changes (no label counts as
 * a speaker of its own). A run of more than [MAX_LINE_WORDS] is cut after the last sentence end within that many
 * words, or at that many if there is none. A word without text is left out; the raw answer keeps it.
 *
 * Deepgram's times are not clean, so line starts are a running maximum, and so are the word starts inside a line; no
 * end is before its start. Words are not moved behind an earlier line's words: two people may talk at once. The order
 * is Deepgram's, also between equal times. The text is joined with single spaces, or with nothing where the language has
 * none ([SttLanguages.joinsWithSpace]), and never normalised, so a border can never move.
 */
fun linesOf(utterances: List<Utterance>, joinsWithSpace: Boolean = true): List<Line> = linesOf(utterances.asSequence(), joinsWithSpace).toList()

/** The same, one line at a time: the words of a long recording are never all unpacked at once. */
fun linesOf(utterances: Sequence<Utterance>, joinsWithSpace: Boolean = true): Sequence<Line> = sequence {
    var latest = 0L
    for (utterance in utterances) {
        val words = utterance.words.filter { it.text.isNotBlank() }
        var from = 0
        while (from < words.size) {
            val limit = minOf(from + MAX_LINE_WORDS, words.size)
            var to = from + 1
            while (to < limit && words[to].speaker == words[from].speaker) to++
            val goesOn = to == limit && to < words.size && words[to].speaker == words[from].speaker
            if (goesOn) to = (limit downTo from + 1).firstOrNull { endsSentence(words[it - 1].text) } ?: limit
            val line = lineOf(words.subList(from, to), latest, if (joinsWithSpace) " " else "")
            yield(line)
            latest = line.startMs
            from = to
        }
    }
}

private fun lineOf(words: List<Word>, notBefore: Long, gap: String): Line {
    val text = StringBuilder()
    var start = notBefore
    val borders = words.map { word ->
        if (text.isNotEmpty()) text.append(gap)
        val at = text.length
        text.append(word.text)
        start = maxOf(start, word.startMs)
        WordBorder(at, text.length, start, maxOf(start, word.endMs))
    }
    return Line(borders.first().startMs, borders.maxOf { it.endMs }, words.first().speaker, text.toString(), borders)
}

private fun endsSentence(word: String): Boolean = word.trimEnd { it in CLOSERS }.lastOrNull()?.let { it in SENTENCE_ENDS } == true

/** Latin, Devanagari (danda and double danda), Arabic and Urdu, Chinese and Japanese. */
private const val SENTENCE_ENDS = ".?!…।॥؟۔。？！"
private const val CLOSERS = "\"'”’»)]}」』）"
