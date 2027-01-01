package com.markxailabs.markora.transcript

import kotlin.math.abs

/** A pause that both parts leave free is a place to cut when it lasts this long. */
const val MIN_COMMON_GAP_MS = 300L

/** How far the times of two answers for the same word may lie apart. */
const val MAX_SHIFT_MS = 600L

/** What it costs to leave a word without its other reading, in ms of difference. */
const val UNPAIRED_COST_MS = 300L

private const val SHIFT_BIN_MS = 20L
private const val HALF_MINUTE_MS = 30_000L

/**
 * Where two parts are joined: the earlier one keeps its words before [prevEnd], the later one those from [nextStart]. Both count
 * all words of their part, those of voice samples too. [atMs] is where the cut lies in the recording. [alsoNext] are words of the
 * later part that stand among those of the earlier one, [alsoPrev] the other way round ([alsoHeard]).
 */
data class Seam(val prevEnd: Int, val nextStart: Int, val atMs: Long, val alsoNext: List<Also> = emptyList(), val alsoPrev: List<Also> = emptyList())

/** The words [from] until [until] of the one part stand before the word [before] of the other. */
data class Also(val before: Int, val from: Int, val until: Int)

fun alsoHeard(prev: List<Word>, next: List<Word>, overlap: Span, seam: Seam): Seam = seam

internal fun lettersOf(text: String): String = text

/**
 * Where to go over from [prev] to [next], which both heard [overlap] (#c-09-pure, D-07). Times decide, never text. It looks only at
 * words whose midpoint lies in the overlap; a part always keeps its other words.
 *
 * The cut goes into the longest pause of the middle minute that both leave free. In speech without one, the two readings of a
 * word can have their midpoints on different sides of the middle, so they are paired first and the pair goes to one side. What is
 * accepted: a word that only the other side's part heard is not shown, and the stored answer keeps it.
 */
fun chooseSeam(prev: List<Word>, next: List<Word>, overlap: Span): Seam {
    val a = prev.withIndex().filter { overlap.has(it.value) }
    val b = next.withIndex().filter { overlap.has(it.value) }
    val heard = a.map { it.value }
    val heardNext = b.map { it.value }
    val gap = commonGap(heard, heardNext, overlap)
    val (first, second) = if (gap == null) cutBetweenPairs(heard, heardNext, overlap.srcStartMs + overlap.srcEndMs)
    else heard.countUntil(gap) to heardNext.countUntil(gap)
    // Two people at once: a word from outside the overlap can stand among those of the inside. It stays with its part.
    val outside = prev.indexOfLast { it.middle2 < 2 * overlap.srcStartMs } + 1
    val outsideNext = next.indexOfFirst { it.middle2 >= 2 * overlap.srcEndMs }.takeIf { it >= 0 } ?: next.size
    return Seam(
        prevEnd = maxOf(a.getOrNull(first)?.index ?: prev.size, outside),
        nextStart = minOf(b.getOrNull(second)?.index ?: next.size, outsideNext),
        atMs = gap ?: ((overlap.srcStartMs + overlap.srcEndMs) / 2),
    )
}

/** Twice the midpoint, so that no half ms is lost. */
private val Word.middle2: Long get() = startMs + endMs

private fun Span.has(word: Word): Boolean = word.middle2 >= 2 * srcStartMs && word.middle2 < 2 * srcEndMs

/** The words before the first one whose midpoint is at [atMs] or later. */
private fun List<Word>.countUntil(atMs: Long): Int = indexOfFirst { it.middle2 >= 2 * atMs }.let { if (it < 0) size else it }

/**
 * The middle of the longest stretch without a word in either part, in the middle minute (in the middle half of an overlap shorter
 * than two minutes). Null when it is too short, and when only one of them has a word there: a pause of the one voice is no common
 * gap, and a cut in it would hide what that part alone heard.
 */
private fun commonGap(prev: List<Word>, next: List<Word>, overlap: Span): Long? {
    val middle = (overlap.srcStartMs + overlap.srcEndMs) / 2
    val half = minOf(HALF_MINUTE_MS, (overlap.srcEndMs - overlap.srcStartMs) / 4)
    val near = listOf(prev, next).map { part -> part.filter { it.endMs > middle - half && it.startMs < middle + half } }
    if (near[0].isEmpty() != near[1].isEmpty()) return null
    var from = middle - half
    var best = 0L
    var at = 0L
    for (busy in near.flatten().sortedBy { it.startMs } + Word(middle + half, middle + half, "", null)) {
        if (busy.startMs - from > best) {
            best = busy.startMs - from
            at = from + best / 2
        }
        from = maxOf(from, busy.endMs)
    }
    return at.takeIf { best >= MIN_COMMON_GAP_MS }
}

/** How many words of each list belong to the earlier part. [middle2] is twice the middle of the overlap. */
private fun cutBetweenPairs(prev: List<Word>, next: List<Word>, middle2: Long): Pair<Int, Int> {
    val pairs = pairsOf(prev, next, shiftBetween(prev, next))
    val after = pairs.indexOfFirst { (i, j) -> prev[i].middle2 + next[j].middle2 >= 2 * middle2 }.let { if (it < 0) pairs.size else it }
    val (toPrev, toNext) = pairs.getOrNull(after) ?: (prev.size to next.size)
    val (fromPrev, fromNext) = pairs.getOrNull(after - 1)?.let { (i, j) -> i + 1 to j + 1 } ?: (0 to 0)
    // Between the two pairs lie words without a partner: they come from the part that heard more of them.
    return if (toPrev - fromPrev >= toNext - fromNext) toPrev to toNext else fromPrev to fromNext
}

/** By how much the times of [next] run behind those of [prev]: the distance that most words agree on. 0 when nothing says. */
private fun shiftBetween(prev: List<Word>, next: List<Word>): Long {
    val farthest = (MAX_SHIFT_MS / SHIFT_BIN_MS).toInt() + 1
    val bins = IntArray(2 * farthest + 1)
    fun count(distance: Long) {
        if (abs(distance) > MAX_SHIFT_MS) return
        val bin = (distance + SHIFT_BIN_MS / 2).floorDiv(SHIFT_BIN_MS).toInt() + farthest
        bins[bin - 1]++
        bins[bin] += 2
        bins[bin + 1]++
    }
    for (a in prev) for (b in next) {
        count(b.startMs - a.startMs)
        count(b.endMs - a.endMs)
    }
    val fullest = bins.indices.maxWith(compareBy({ bins[it] }, { -abs(it - farthest) }))
    return (fullest - farthest) * SHIFT_BIN_MS
}

/**
 * The readings that are the same word, by their indexes: of all pairings that keep both orders, the one with the least difference in
 * time. The table has a cell for each two words, some 300,000 for two minutes of talk.
 */
private fun pairsOf(prev: List<Word>, next: List<Word>, shift: Long): List<Pair<Int, Int>> {
    val width = next.size + 1
    val cost = LongArray((prev.size + 1) * width)
    fun difference(i: Int, j: Int) = abs(next[j].startMs - prev[i].startMs - shift) + abs(next[j].endMs - prev[i].endMs - shift)
    for (i in 0..prev.size) for (j in 0..next.size) {
        cost[i * width + j] = if (i == 0 || j == 0) (i + j) * UNPAIRED_COST_MS else minOf(
            cost[(i - 1) * width + j] + UNPAIRED_COST_MS,
            cost[i * width + j - 1] + UNPAIRED_COST_MS,
            cost[(i - 1) * width + j - 1] + difference(i - 1, j - 1),
        )
    }
    val pairs = ArrayList<Pair<Int, Int>>()
    var i = prev.size
    var j = next.size
    while (i > 0 && j > 0) when (cost[i * width + j]) {
        cost[(i - 1) * width + j - 1] + difference(i - 1, j - 1) -> pairs += --i to --j
        cost[(i - 1) * width + j] + UNPAIRED_COST_MS -> i--
        else -> j--
    }
    return pairs.reversed()
}

/**
 * The words of one answer in original audio time, packed: a recording of 30 hours has some 300,000, and all of them are held until
 * the last part is read. [utterances] have the times of the upload that [spans] describe.
 *
 * A word goes where its midpoint goes, whole. So one that lies across the end of a voice sample does not reach into the
 * stretch, minutes away in the recording, that follows it in the upload.
 */
class PartWords(val spans: List<Span>, utterances: List<Utterance>) {
    private val text: String
    private val borders: ByteArray
    private val speakers: List<Int?>
    private val begins: BooleanArray

    /** How many words, at the start, belong to voice samples: they are never shown. */
    val sampleWords: Int

    init {
        val map = TimeMap(spans)
        val all = utterances.flatMap { it.words }
        val joined = StringBuilder()
        var samples = 0
        borders = PackedWords.encode(
            all.mapIndexed { i, word ->
                val start = word.startMs.coerceAtLeast(0)
                val end = maxOf(start, word.endMs)
                require(end <= Int.MAX_VALUE) { "$end ms fits no recording" } // before the map, which takes every late time for the end
                val middle = (start + end) / 2
                if (map.roleAt(middle) == SpanRole.SAMPLE) samples = i + 1
                val moved = map.toSourceMs(middle) - middle
                val at = joined.length
                joined.append(word.text)
                WordBorder(at, joined.length, (start + moved).coerceAtLeast(0), (end + moved).coerceAtLeast(0))
            },
        )
        text = joined.toString()
        speakers = all.map { it.speaker }
        begins = BooleanArray(all.size)
        utterances.filter { it.words.isNotEmpty() }.runningFold(0) { at, u -> at + u.words.size }.dropLast(1).forEach { begins[it] = true }
        sampleWords = samples
    }

    /** All words of the answer, those of samples too, in its order. Unpacked for each call. */
    fun words(): List<Word> = PackedWords.decode(borders).mapIndexed { i, b -> Word(b.startMs, b.endMs, text.substring(b.charStart, b.charEnd), speakers[i]) }

    /** Whether an utterance starts with the word [index]. */
    fun beginsUtterance(index: Int): Boolean = begins[index]
}

/** Who a [label] of one answer is: [person] counts the people of the joined transcript from 0. [evidenceMs] says why, by person. */
class Voice(val label: Int, val person: Int, val evidenceMs: Map<Int, Long>)

/** How a part was joined to the ones before it; the first one has no [seam]. */
class Stitch(val seam: Seam?, val voices: List<Voice>)

/** One transcript. The speaker of a word is a [Voice.person]. [utterances] are unpacked while they are read, so read them one by one. */
class JoinedWords(val utterances: Sequence<Utterance>, val stitches: List<Stitch>)

/**
 * One timeline and one list of people from the answers of all [parts], in their order (#c-09-pure). Where both parts give a word
 * the same time, the earlier part's comes first. A sentence that goes on across a seam is one utterance.
 */
fun joinParts(parts: List<PartWords>): JoinedWords {
    val from = IntArray(parts.size) { parts[it].sampleWords }
    val to = IntArray(parts.size)
    val goesOn = BooleanArray(parts.size)
    val people = ArrayList<Map<Int, Int>>() // by part: label to person
    val stitches = ArrayList<Stitch>()
    var count = 0
    var prev = emptyList<Word>()
    for ((i, part) in parts.withIndex()) {
        val words = part.words()
        val talk = words.mapNotNull { it.speaker }.distinct().associateWith { HashMap<Int, Long>() }
        var seam: Seam? = null
        if (i > 0) {
            val before = parts[i - 1]
            val overlap = part.spans.first { it.role == SpanRole.OVERLAP }
            seam = seamBetween(before, prev, part, words, overlap, stitches[i - 1].seam)
            to[i - 1] = maxOf(from[i - 1], seam.prevEnd)
            from[i] = seam.nextStart
            // Either of them heard the sentence go on where it is cut.
            goesOn[i] = from[i - 1] < to[i - 1] && seam.nextStart < words.size && (
                (seam.prevEnd < prev.size && !before.beginsUtterance(seam.prevEnd)) ||
                    (seam.nextStart > part.sampleWords && !part.beginsUtterance(seam.nextStart))
                )
            share(prev.drop(before.sampleWords).within(overlap), people[i - 1], words.drop(part.sampleWords).within(overlap), talk)
            for (sample in part.spans.filter { it.role == SpanRole.SAMPLE }) {
                val heard = words.take(part.sampleWords).within(sample)
                for (j in 0 until i) if (parts[j].spans.any { it.srcStartMs < sample.srcEndMs && it.srcEndMs > sample.srcStartMs }) {
                    share(parts[j].words().subList(from[j], to[j]).within(sample), people[j], heard, talk)
                }
            }
        }
        to[i] = words.size
        val known = matchSpeakers(talk.mapValues { (_, shared) -> shared.mapKeys { "${it.key}" } })
        people += talk.keys.associateWith { known[it]?.toInt() ?: count++ }
        stitches += Stitch(seam, people[i].map { (label, person) -> Voice(label, person, talk.getValue(label)) })
        prev = words
    }
    val utterances = sequence {
        var open = ArrayList<Word>()
        for ((i, part) in parts.withIndex()) {
            val words = part.words()
            for (w in from[i] until to[i]) {
                if (open.isNotEmpty() && if (w == from[i]) !goesOn[i] else part.beginsUtterance(w)) {
                    yield(Utterance(open))
                    open = ArrayList()
                }
                open += words[w].let { word -> word.copy(speaker = word.speaker?.let(people[i]::getValue)) }
            }
        }
        if (open.isNotEmpty()) yield(Utterance(open))
    }
    return JoinedWords(utterances, stitches)
}

/**
 * [chooseSeam] without the words of the samples, whose times can lie in the overlap. Of an overlap that reaches back past a short
 * part, only the stretch after the seam before counts ([last]): the seams must keep the order of the parts.
 */
private fun seamBetween(before: PartWords, prev: List<Word>, part: PartWords, words: List<Word>, overlap: Span, last: Seam?): Seam {
    val open = overlap.copy(srcStartMs = maxOf(overlap.srcStartMs, last?.atMs ?: 0))
    val seam = chooseSeam(prev.drop(before.sampleWords), words.drop(part.sampleWords), open)
    return seam.copy(prevEnd = seam.prevEnd + before.sampleWords, nextStart = seam.nextStart + part.sampleWords)
}

private fun List<Word>.within(span: Span): List<Word> = filter { it.endMs > span.srcStartMs && it.startMs < span.srcEndMs }

/** Adds the time in which a person and a label talk at once. */
private fun share(known: List<Word>, people: Map<Int, Int>, heard: List<Word>, talk: Map<Int, HashMap<Int, Long>>) {
    for (a in known) {
        val person = a.speaker?.let(people::getValue) ?: continue
        for (b in heard) {
            val ms = minOf(a.endMs, b.endMs) - maxOf(a.startMs, b.startMs)
            if (ms > 0) b.speaker?.let { label -> talk.getValue(label).let { it[person] = (it[person] ?: 0) + ms } }
        }
    }
}
