package com.markxailabs.markora.transcript

import kotlin.math.abs

/** An edit that is in force: [beforeText] was heard at this audio time and reads [afterText] now. All that one act wrote has one [hlc]. */
data class EditSpan(val startMs: Long, val endMs: Long, val beforeText: String, val afterText: String, val hlc: String) {
    /** The user took these words away and wrote nothing in their place. */
    internal val takesAway get() = afterText.isBlank()

    override fun toString() = "EditSpan(startMs=$startMs, endMs=$endMs, before=${beforeText.length}, after=${afterText.length}, hlc=$hlc)"
}

/** One changed run of words, not stored yet. */
data class EditDraft(val startMs: Long, val endMs: Long, val beforeText: String, val afterText: String) {
    override fun toString() = "EditDraft(startMs=$startMs, endMs=$endMs, before=${beforeText.length}, after=${afterText.length})"
}

/**
 * A line with its edits. Without any it is the machine's own [Line] object. [edits]: the places in the given list of all that
 * have to do with this line: whose text is here, whose words were here, and those that a later one covers.
 */
data class EditedLine(val line: Line, val edits: Set<Int>)

/** How far from its time the words of an edit are looked for where the run heard nothing at that time (D-12). */
private const val WINDOW_MS = 1_500L

/** So near to an edit's start, words are at its own time. No stored answer of a file differs from another one by more than 20 ms. */
private const val NEAR_MS = 150L

/** Above this many comparisons a pasted text replaces the whole line, instead of being compared word by word. */
private const val MAX_COMPARED = 1_000_000L

/**
 * The machine's lines with the [edits] in them, one result for each line (C-09, D-12). It starts from the machine's words every
 * time, never from edited text. Each edit takes the words at its time that read like its `beforeText`. If this run has heard
 * there what the user wrote, they stay as they are. Where it heard nothing, the words are looked for within [WINDOW_MS].
 * Otherwise the edit takes the words whose middle lies in its time, or it is put in at its time. Those that find their own words
 * go first, so an edit that only knows its time cannot take them away. One that only takes words away never takes other ones.
 *
 * Of two acts on the same words the one with the later stamp shows. Otherwise no text is dropped: an edit whose words are taken
 * goes to other ones, or between them. Text that crosses a border between lines stands in the line with more of its time.
 *
 * A run without any line gives each edit a line of its own, so the user's text is there although the machine heard nothing.
 * [joinsWithSpace]: [SttLanguages.joinsWithSpace] of the run's language.
 */
fun applyEdits(machine: List<Line>, edits: List<EditSpan>, joinsWithSpace: Boolean = true): List<EditedLine> =
    if (machine.isEmpty()) linesOfTheirOwn(edits) else Placement(machine, edits).lines(if (joinsWithSpace) " " else "")

/**
 * What the user changed in a line, one draft for each changed run of words (D-12). [before] is the machine's line. White space
 * is no change, and a line break is a space. An insertion takes a neighbour along, so that every edit covers some audio, and a
 * word that is taken away from a row of equal ones takes the whole row along: nobody can tell which of them it was. The drafts,
 * applied to [before], give the tidied [afterText].
 */
fun diffToEdits(before: Line, afterText: String): List<EditDraft> {
    val after = tidy(afterText)
    if (after == tidy(before.text)) return emptyList()
    val whole = listOf(EditDraft(before.words.firstOrNull()?.startMs ?: before.startMs, before.words.maxOfOrNull { it.endMs } ?: before.endMs, before.text, after))
    if (before.words.isEmpty()) return whole
    val drafts = changedRuns(before, after) ?: return whole
    val shown = applyEdits(listOf(before), drafts.map { EditSpan(it.startMs, it.endMs, it.beforeText, it.afterText, "") }).single()
    return if (shown.line.text == after) drafts else whole // two equal words at one time cannot be told apart
}

private data class Place(val line: Int, val word: Int)

/** Which words each edit has. Only the lines near an edit are looked at closely: a recording of 30 hours has 31,000. */
private class Placement(private val machine: List<Line>, private val edits: List<EditSpan>) {
    private val taken = HashMap<Place, Int>()
    private val held = arrayOfNulls<List<Place>>(edits.size)
    private val touched = List(edits.size) { HashSet<Int>() }

    /** Edits whose text this run has heard by itself: the words they have stay as they are. */
    private val heard = HashSet<Int>()

    /** Edits that stand between words, by line. */
    private val inserted = HashMap<Int, MutableList<Int>>()

    init {
        val order = edits.indices.sortedBy { edits[it].hlc }
        val away = order.filterNot { e -> ownWords(e)?.also { take(e, it) } != null }
        val lost = away.filterNot { e -> farWords(e)?.also { take(e, it) } != null }.toSet()
        // Two acts on the same words: also where the run has heard what one of them wrote, only the later one counts.
        val covered = covered(edits, order.filter { it in heard || it in lost })
        covered.keys.forEach(::release)
        for (e in lost - covered.keys) {
            val edit = edits[e]
            if (edit.takesAway) continue
            val free = places(edit.startMs, edit.endMs).filter { it !in taken && hasItsMiddleIn(edit, it) }
            if (free.isNotEmpty()) {
                take(e, free)
            } else {
                val nearest = machine.indices.minBy { maxOf(machine[it].startMs - edit.startMs, edit.startMs - machine[it].endMs, 0) }
                inserted.getOrPut(nearest) { ArrayList() } += e
                touched[e] += nearest
            }
        }
        for ((e, by) in covered) touched[e] += touched[by]
    }

    private fun word(p: Place) = machine[p.line].words[p.word]

    private fun textOf(p: Place) = word(p).let { machine[p.line].text.substring(it.charStart, it.charEnd) }

    /** The words of every line that is heard at some time between the two, both included. */
    private fun places(fromMs: Long, toMs: Long): List<Place> = machine.indices
        .filter { machine[it].startMs <= toMs && machine[it].endMs >= fromMs }
        .flatMap { line -> machine[line].words.indices.map { Place(line, it) } }

    private fun take(e: Int, words: List<Place>) {
        words.mapNotNullTo(LinkedHashSet()) { taken[it] }.forEach(::release)
        held[e] = words
        for (p in words) {
            taken[p] = e
            touched[e] += p.line
        }
    }

    private fun release(e: Int) {
        held[e]?.forEach(taken::remove)
        held[e] = null
    }

    private fun hasItsMiddleIn(edit: EditSpan, p: Place) = word(p).let { it.startMs + it.endMs >= 2 * edit.startMs && it.startMs + it.endMs < 2 * edit.endMs }

    private fun overlaps(edit: EditSpan, run: List<Place>) = word(run.first()).startMs < edit.endMs && run.maxOf { word(it).endMs } > edit.startMs

    private fun fromItsStart(edit: EditSpan, run: List<Place>) = abs(word(run.first()).startMs - edit.startMs)

    /**
     * Step 1, at the edit's own time: the words that read like its `beforeText`, over line borders too, or those in one line that
     * read like its `afterText` already. These are [heard] when there are no others, when they are the same words with what the
     * user added around them, or when they are nearer.
     */
    private fun ownWords(e: Int): List<Place>? {
        val edit = edits[e]
        fun nearest(text: String, fits: (List<Place>) -> Boolean) = nearest(edit, edit.startMs - WINDOW_MS, maxOf(edit.endMs, edit.startMs + NEAR_MS), text, fits)
        // In its own run a word can have no length, and then no middle before the end.
        if (edit.takesAway) return nearest(edit.beforeText) { run ->
            run.all { p -> hasItsMiddleIn(edit, p) || word(p).let { it.startMs >= edit.startMs && it.endMs <= edit.endMs } }
        }
        fun isThere(run: List<Place>) = overlaps(edit, run) || fromItsStart(edit, run) <= NEAR_MS
        val before = nearest(edit.beforeText, ::isThere)
        if (squash(edit.beforeText) == squash(edit.afterText)) return before // "today" and "to day": heard is only what was there before
        val after = nearest(edit.afterText) { isThere(it) && it.first().line == it.last().line } ?: return before
        if (before != null && fromItsStart(edit, after) >= fromItsStart(edit, before) && !after.containsAll(before)) return before
        heard += e
        return after
    }

    /** Still step 1: where this run heard nothing at the edit's time, the nearest words that read like its `beforeText`. */
    private fun farWords(e: Int): List<Place>? {
        val edit = edits[e]
        if (edit.takesAway || places(edit.startMs, edit.endMs).any { overlaps(edit, listOf(it)) }) return null
        return nearest(edit, edit.startMs - WINDOW_MS, edit.startMs + WINDOW_MS, edit.beforeText) { fromItsStart(edit, it) <= WINDOW_MS }
    }

    /** Of the runs of words that begin in a line between the two times and read like [text], the one that starts nearest to the edit. */
    private fun nearest(edit: EditSpan, fromMs: Long, toMs: Long, text: String, fits: (List<Place>) -> Boolean): List<Place>? {
        val wanted = squash(text)
        if (wanted.isEmpty()) return null
        return places(fromMs, toMs)
            .mapNotNull { runFrom(it, wanted) }
            .filter { run -> fits(run) && run.all { p -> taken[p]?.let { mayCover(edit, edits[it]) } ?: true } }
            .minWithOrNull(
                compareBy(
                    { run -> fromItsStart(edit, run) },
                    { run -> abs(run.maxOf { word(it).endMs } - edit.endMs) },
                    { run -> run.count { it in taken } },
                ),
            )
    }

    private fun mayCover(later: EditSpan, earlier: EditSpan) =
        later.hlc != earlier.hlc && (later.startMs < earlier.endMs && earlier.startMs < later.endMs || later.startMs == earlier.startMs)

    private fun runFrom(first: Place, wanted: String): List<Place>? {
        val run = ArrayList<Place>()
        var line = first.line
        var index = first.word
        var at = 0
        while (at < wanted.length) {
            while (index > machine[line].words.lastIndex) {
                if (++line > machine.lastIndex) return null
                index = 0
            }
            val place = Place(line, index++)
            val said = squash(textOf(place))
            if (!wanted.startsWith(said, at)) return null
            at += said.length
            run += place
        }
        return run
    }

    fun lines(gap: String): List<EditedLine> {
        val home = held.map { words -> words?.groupBy { it.line }?.maxBy { (_, part) -> part.sumOf { word(it).run { endMs - startMs } } }?.value?.first() }
        val here = HashMap<Int, HashSet<Int>>()
        touched.forEachIndexed { e, lines -> for (l in lines) here.getOrPut(l) { HashSet() } += e }
        return machine.mapIndexed { l, line -> here[l]?.let { EditedLine(written(l, gap, home), it) } ?: EditedLine(line, emptySet()) }
    }

    /** The edit whose text stands for this word; null: the word stays as it was heard. */
    private fun replacing(p: Place): Int? = taken[p]?.takeIf { it !in heard }

    /** [home]: where the text of each edit stands. The machine's own gaps stay; [gap] is for where it has none. */
    private fun written(l: Int, gap: String, home: List<Place?>): Line {
        val line = machine[l]
        val glued = isGlued(line)
        val out = Writer(line.startMs)
        val between = inserted[l].orEmpty().groupBy { e -> line.words.indexOfFirst { it.startMs >= edits[e].startMs }.takeIf { it >= 0 } ?: line.words.size }
        for (w in 0..line.words.size) {
            for (e in between[w].orEmpty()) {
                val edit = edits[e]
                out.put(gap, edit.afterText, newWords(edit.afterText, emptyList(), glued, edit.startMs, edit.endMs))
            }
            if (w == line.words.size) break
            val border = line.words[w]
            val ownGap = if (w == 0) gap else line.text.substring(line.words[w - 1].charEnd, border.charStart)
            val place = Place(l, w)
            val e = replacing(place)
            if (e == null) {
                out.put(ownGap, textOf(place), listOf(WordBorder(0, border.charEnd - border.charStart, border.startMs, border.endMs)))
            } else if (home[e] == place) {
                val next = (w..line.words.lastIndex).firstOrNull { replacing(Place(l, it)) == null }
                val replaced = held[e]!!.map { textOf(it) to word(it) }
                out.put(ownGap, edits[e].afterText, newWords(edits[e].afterText, replaced, glued, out.endMs, next?.let { line.words[it].startMs } ?: line.endMs))
            }
        }
        return line.copy(text = out.text.toString(), words = out.words)
    }
}

/** Puts a line together. No word starts before the one in front of it. */
private class Writer(private var latest: Long) {
    val text = StringBuilder()
    val words = ArrayList<WordBorder>()
    val endMs get() = words.lastOrNull()?.endMs ?: latest

    fun put(gap: String, part: String, borders: List<WordBorder>) {
        if (part.isEmpty()) return
        if (text.isNotEmpty()) text.append(gap)
        val at = text.length
        text.append(part)
        for (b in borders) {
            latest = maxOf(latest, b.startMs)
            words += WordBorder(at + b.charStart, at + b.charEnd, latest, maxOf(latest, b.endMs))
        }
    }
}

/**
 * The words of an edit's [text]. Those at its two ends that were there before keep their times. The others share the time of the
 * words they replace; when they replace none, the time between their neighbours ([fromMs] and [toMs] are those outside the edit).
 */
private fun newWords(text: String, replaced: List<Pair<String, WordBorder>>, glued: Boolean, fromMs: Long, toMs: Long): List<WordBorder> {
    val head = ArrayList<WordBorder>()
    var at = 0
    for ((word, old) in replaced) {
        val end = at + word.length
        if (!text.startsWith(word, at) || !(glued || end == text.length || text[end].isWhitespace())) break
        head += WordBorder(at, end, old.startMs, old.endMs)
        at = end
        while (at < text.length && text[at].isWhitespace()) at++
    }
    val tail = ArrayDeque<WordBorder>()
    var end = text.length
    for ((word, old) in replaced.drop(head.size).asReversed()) {
        val start = end - word.length
        if (start < at || !text.startsWith(word, start) || !(glued || start == 0 || text[start - 1].isWhitespace())) break
        tail.addFirst(WordBorder(start, end, old.startMs, old.endMs))
        end = start
        while (end > at && text[end - 1].isWhitespace()) end--
    }
    val gone = replaced.subList(head.size, replaced.size - tail.size).map { it.second }
    val until = gone.maxOfOrNull { it.endMs } ?: tail.firstOrNull()?.startMs ?: toMs
    val from = minOf(gone.firstOrNull()?.startMs ?: head.lastOrNull()?.endMs ?: fromMs, until)
    val new = tokens(text.substring(at, end))
    return head + new.mapIndexed { i, t ->
        WordBorder(at + t.first, at + t.last + 1, from + (until - from) * i / new.size, from + (until - from) * (i + 1) / new.size)
    } + tail
}

private fun linesOfTheirOwn(edits: List<EditSpan>): List<EditedLine> {
    val covered = covered(edits, edits.indices.sortedBy { edits[it].hlc })
    return (edits.indices - covered.keys).filter { edits[it].afterText.isNotBlank() }.sortedBy { edits[it].startMs }.map { e ->
        val edit = edits[e]
        val line = Line(edit.startMs, edit.endMs, null, edit.afterText, newWords(edit.afterText, emptyList(), false, edit.startMs, edit.endMs))
        EditedLine(line, covered.filterValues { it == e }.keys + e)
    }
}

/** Two devices corrected the same words. An edit of [among] → the one of a later act that shows in its place. [among] is in order of the stamps. */
private fun covered(edits: List<EditSpan>, among: List<Int>): Map<Int, Int> {
    fun key(e: Int) = edits[e].run { Triple(startMs, endMs, squash(beforeText)) }
    val last = among.associateBy(::key)
    return among.associateWith { last.getValue(key(it)) }.filter { (e, by) -> edits[e].hlc != edits[by].hlc }
}

/** The runs of words that are not in [after] any more, each with what stands there now. Null: too much to compare. */
private fun changedRuns(before: Line, after: String): List<EditDraft>? {
    // Without spaces there is nothing to split the user's text at, so it is compared letter by letter. A changed word is changed whole.
    val glued = isGlued(before)
    fun split(text: String) = if (glued) text.indices.map { it..it } else tokens(text)
    val old = before.words.map { w -> tidy(before.text.substring(w.charStart, w.charEnd)).let { word -> split(word).map(word::substring) } }
    val at = split(after)
    val new = at.map(after::substring)
    if (old.size.toLong() * new.size > MAX_COMPARED) return null

    fun same(i: Int, j: Int) = j + old[i].size <= new.size && old[i].indices.all { new[j + it] == old[i][it] }
    val best = Array(old.size + 1) { IntArray(new.size + 1) }
    for (i in old.indices.reversed()) {
        for (j in new.indices.reversed()) {
            best[i][j] = maxOf(best[i + 1][j], best[i][j + 1], if (same(i, j)) old[i].size + best[i + 1][j + old[i].size] else 0)
        }
    }

    class Run(val i0: Int, var i1: Int, val j0: Int, var j1: Int)
    val runs = ArrayList<Run>()
    var kept: Pair<Int, Int>? = null // the word in front of the open run, and where it is now
    var row = 0 // how many words in front of the open run were kept one after the other
    var i0 = 0
    var j0 = 0
    fun close(i: Int, j: Int, keeps: Boolean) {
        // "no no" became "no", or "I was I was" became "I was": nobody can tell which one is gone, so the change is all of them.
        val again = if (i == i0 || j != j0) null else (1..row).firstOrNull { n -> (i - i0) % n == 0 && (i0 until i).all { old[it] == old[it - n] } }
        var from = i0
        if (again != null) while (i0 - from + again <= row && (from until from + again).all { old[it] == old[it - again] }) from -= again
        var run: Run? = Run(from, i, j0 - old.subList(from, i0).sumOf { it.size }, j)
        if (i == i0) {
            val front = kept
            run = when {
                j == j0 -> null
                front != null -> Run(front.first, i, front.second, j)
                else -> Run(i, i + 1, j0, j + old[i].size)
            }
        }
        if (run != null) {
            val last = runs.lastOrNull()
            if (last != null && run.i0 < last.i1) {
                last.i1 = run.i1
                last.j1 = run.j1
            } else {
                runs += run
            }
        }
        if (keeps) {
            kept = i to j
            row = if (i == i0 && j == j0) row + 1 else 1
            i0 = i + 1
            j0 = j + old[i].size
        }
    }
    var i = 0
    var j = 0
    while (i < old.size && j < new.size) {
        when {
            same(i, j) && best[i][j] == old[i].size + best[i + 1][j + old[i].size] -> {
                close(i, j, keeps = true)
                i = i0
                j = j0
            }
            best[i][j] == best[i + 1][j] -> i++
            else -> j++
        }
    }
    close(old.size, new.size, keeps = false)
    return runs.map { r ->
        val words = before.words.subList(r.i0, r.i1)
        EditDraft(
            words.first().startMs, words.maxOf { it.endMs }, before.text.substring(words.first().charStart, words.last().charEnd),
            if (r.j0 == r.j1) "" else after.substring(at[r.j0].first, at[r.j1 - 1].last + 1),
        )
    }
}

/** The runs of characters between white space. */
private fun tokens(text: String): List<IntRange> = buildList {
    var start = -1
    for (i in 0..text.length) {
        val inWord = i < text.length && !text[i].isWhitespace()
        if (inWord && start < 0) start = i
        if (!inWord && start >= 0) {
            add(start..<i)
            start = -1
        }
    }
}

/** One space for any white space, line breaks included, and none at the ends. */
internal fun tidy(text: String) = tokens(text).joinToString(" ", transform = text::substring)

/** For comparing words: without white space, and the two forms of a letter are the same. */
private fun squash(text: String) = nfc(text.filterNot { it.isWhitespace() })

private fun isGlued(line: Line) = line.words.zipWithNext().any { (a, b) -> a.charEnd == b.charStart }
