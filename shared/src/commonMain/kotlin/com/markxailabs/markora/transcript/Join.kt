package com.markxailabs.markora.transcript

import kotlin.math.abs

/** A pause that both parts leave free is a place to cut when it lasts this long. */
const val MIN_COMMON_GAP_MS = 300L

/** How far the times of two answers for the same word may lie apart. */
const val MAX_SHIFT_MS = 600L

/** What it costs to leave a word without its other reading, in ms of difference. */
const val UNPAIRED_COST_MS = 300L

/** A pause of the part that is shown takes words of the other one when it lasts this long. */
const val MIN_ALONE_MS = 1_000L

/** How far such a word may reach out of the pause, on either side. Further, it lies on a shown word: the same sound, read in another way. */
const val FIT_MS = 100L

/** How far apart in time two readings of one word are looked for by their letters. */
const val TWICE_MS = 2_000L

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

/**
 * Where to go over from [prev] to [next], which both heard [overlap] (#c-09-pure, D-07). Times decide, never text. It looks only at
 * words whose midpoint lies in the overlap; a part always keeps its other words.
 *
 * The cut goes into the longest pause of the middle minute that both leave free. In speech without one, the two readings of a
 * word can have their midpoints on different sides of the middle, so they are paired first and the pair goes to one side. What only
 * the other side's part heard is the matter of [alsoHeard].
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
 * [seam] with the words that only one part heard, where the part that is shown there has a pause of [MIN_ALONE_MS] they fit into
 * (step 3 of #c-09-pure, D-07). The cut stands, and no shown word goes. Shift and pairs are those of a cut without a common gap.
 *
 * Times say which words come in and where. Text has one use, to hold a word back: Deepgram can give a word other times in its
 * second answer, and then only its letters tell that it is the shown one beside it ([mayRepeat]).
 *
 * The limits, each with its number in #c-09-pure; the stored answers keep every word:
 * - What one part heard alone in a shorter pause, or on top of other words, stays hidden: 96 of 116 such words in the stored runs.
 * - A word that the second answer both moves and spells in another way ("5" and "five"), or moves by more than [TWICE_MS], can stand
 *   there twice: 10 in 4,000 simulated overlaps. So can, more rarely, one that is all a part heard of the overlap.
 * - A repetition that only one part heard ("no, no") can be held back: 25 of 38,813 simulated words.
 */
fun alsoHeard(prev: List<Word>, next: List<Word>, overlap: Span, seam: Seam): Seam {
    val inPrev = pausesOf(prev, 0, overlap.srcEndMs)
    val inNext = pausesOf(next, overlap.srcStartMs, NO_END_MS)
    if (inPrev.isEmpty() && inNext.isEmpty()) return seam
    val a = prev.indices.filter { overlap.has(prev[it]) }
    val b = next.indices.filter { overlap.has(next[it]) }
    val heard = a.map(prev::get)
    val heardNext = b.map(next::get)
    val shift = shiftBetween(heard, heardNext)
    val fitsPrev = fitting(next, b.filter { it < seam.nextStart }, -shift, inPrev)
    val fitsNext = fitting(prev, a.filter { it >= seam.prevEnd }, shift, inNext)
    if (fitsPrev.isEmpty() && fitsNext.isEmpty()) return seam // most seams end here, before the table of the pairs

    val pairs = pairsOf(heard, heardNext, shift).map { (i, j) -> a[i] to b[j] }
    val partnerInNext = pairs.toMap()
    val partnerInPrev = pairs.associate { (i, j) -> j to i }
    fun shownPrev(i: Int) = prev[i] to partnerInNext[i]?.let(next::get)
    fun shownNext(j: Int) = next[j] to partnerInPrev[j]?.let(prev::get)
    val fromNext = fitsPrev.filter { it.index !in partnerInPrev && !mayRepeat(it.word, (0 until seam.prevEnd).asSequence().map(::shownPrev)) }
    // What came in on the earlier side is shown now: a word that both readings hide, each on its side of the cut, comes back once.
    val shown = fromNext.map { it.index } + (seam.nextStart until next.size)
    val fromPrev = fitsNext.filter { it.index !in partnerInNext && !mayRepeat(it.word, shown.asSequence().map(::shownNext)) }
    return seam.copy(
        alsoNext = entries(fromNext) { minOf(it, seam.prevEnd) },
        alsoPrev = entries(fromPrev) { maxOf(it, seam.nextStart) },
    )
}

/** Later than every word, and far enough from the end of a Long to count on. */
private const val NO_END_MS = Long.MAX_VALUE / 4

/** A stretch without a word of one part. [before] is the index of the word that ends it, or the number of words. */
private class Pause(val fromMs: Long, val toMs: Long, val before: Int)

/** The pauses of [words] between [fromMs] and [toMs] that are long enough, in the order of time: two people's words can stand in another one. */
private fun pausesOf(words: List<Word>, fromMs: Long, toMs: Long): List<Pause> = buildList {
    var from = fromMs
    for (i in words.indices.sortedBy { words[it].startMs } + words.size) {
        val to = minOf(toMs, words.getOrNull(i)?.startMs ?: toMs)
        if (to - from >= MIN_ALONE_MS) add(Pause(from, to, i))
        from = maxOf(from, words.getOrNull(i)?.endMs ?: from)
    }
}

/** A hidden word of one part that fits into a pause of the other. [word] has the times of that other part, [index] is its place in its own. */
private class Fitting(val index: Int, val word: Word, val before: Int)

private fun fitting(words: List<Word>, hidden: List<Int>, moveMs: Long, pauses: List<Pause>): List<Fitting> = hidden.mapNotNull { i ->
    val word = words[i].copy(startMs = words[i].startMs + moveMs, endMs = words[i].endMs + moveMs)
    pauses.find { word.middle2 >= 2 * it.fromMs && word.middle2 < 2 * it.toMs }
        ?.takeIf { word.startMs >= it.fromMs - FIT_MS && word.endMs <= it.toMs + FIT_MS }
        ?.let { Fitting(i, word, it.before) }
}

/**
 * Whether [word] may be a second reading of a shown one: the same letters near it, and no partner that explains them. [shown] are
 * the words of the other part that are read, each with its partner. The one place where the joining looks at text.
 */
private fun mayRepeat(word: Word, shown: Sequence<Pair<Word, Word?>>): Boolean = shown
    .filter { (near, _) -> abs(near.middle2 - word.middle2) <= 2 * TWICE_MS }
    .any { (near, partner) -> lettersOf(word.text).let { it == lettersOf(near.text) && it != partner?.let { p -> lettersOf(p.text) } } }

/** What of a word is compared: its letters, digits and marks. Without the marks, which are the vowels, two Hindi words can be one. */
internal fun lettersOf(text: String): String = nfc(text).lowercase().replace(NO_LETTERS, "")

private val NO_LETTERS = Regex("[^\\p{L}\\p{M}\\p{Nd}]+")

/** One entry for each run of words without a gap in front of the same word. [onItsSide] keeps the place on its side of the cut. */
private fun entries(words: List<Fitting>, onItsSide: (Int) -> Int): List<Also> = buildList<Also> {
    for (word in words) {
        val before = onItsSide(word.before)
        val last = lastOrNull()
        if (last?.before == before && last.until == word.index) set(lastIndex, last.copy(until = word.index + 1))
        else add(Also(before, word.index, word.index + 1))
    }
}.sortedBy { it.before }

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

    /** How many words there are, those of samples too. */
    val size: Int get() = begins.size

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
    val overlaps = parts.map { part -> part.spans.firstOrNull { it.role == SpanRole.OVERLAP } }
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
            val overlap = checkNotNull(overlaps[i])
            val third = listOfNotNull(overlaps[i - 1], overlaps.getOrNull(i + 1)).any { it.srcStartMs < overlap.srcEndMs && it.srcEndMs > overlap.srcStartMs }
            seam = seamBetween(before, prev, part, words, overlap, stitches[i - 1].seam, heardByThree = third)
            to[i - 1] = maxOf(from[i - 1], seam.prevEnd)
            from[i] = seam.nextStart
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
        var last: Shown? = null // the piece whose last word was the latest one
        for (i in parts.indices) {
            val unpacked = HashMap<Int, List<Word>>() // a neighbour too, when it has words to add here
            for (piece in piecesOf(i, from[i], to[i], stitches[i].seam?.alsoPrev.orEmpty(), stitches.getOrNull(i + 1)?.seam?.alsoNext.orEmpty())) {
                val words = unpacked.getOrPut(piece.part) { parts[piece.part].words() }
                for (w in piece.from until piece.until) {
                    if (open.isNotEmpty() && if (w == piece.from) !goesOn(parts, checkNotNull(last), piece) else parts[piece.part].beginsUtterance(w)) {
                        yield(Utterance(open))
                        open = ArrayList()
                    }
                    open += words[w].let { word -> word.copy(speaker = word.speaker?.let(people[piece.part]::getValue)) }
                }
                last = piece
            }
        }
        if (open.isNotEmpty()) yield(Utterance(open))
    }
    return JoinedWords(utterances, stitches)
}

/** The words [from] until [until] of part number [part], at least one, shown one after the other. */
private class Shown(val part: Int, val from: Int, val until: Int)

/** Part [i] with its words [from] until [to], and between them what its neighbours heard in its pauses. */
private fun piecesOf(i: Int, from: Int, to: Int, ofPrev: List<Also>, ofNext: List<Also>): List<Shown> = buildList {
    var at = from
    val also = ofPrev.map { it.before to Shown(i - 1, it.from, it.until) } + ofNext.map { it.before to Shown(i + 1, it.from, it.until) }
    for ((before, piece) in also.map { (before, piece) -> before.coerceIn(from, to) to piece }.sortedBy { it.first }) {
        if (at < before) add(Shown(i, at, before))
        add(piece)
        at = before
    }
    if (at < to) add(Shown(i, at, to))
}

/**
 * Whether the sentence of [last] goes on in [next]. From one part to the other, at the cut and on both sides of an addition, it does
 * when either of the two heard it go on there.
 */
private fun goesOn(parts: List<PartWords>, last: Shown, next: Shown): Boolean {
    val before = parts[last.part]
    val part = parts[next.part]
    if (last.part == next.part && last.until <= next.from) return (last.until..next.from).none(part::beginsUtterance)
    return abs(last.part - next.part) <= 1 &&
        (last.until < before.size && !before.beginsUtterance(last.until) || next.from > part.sampleWords && !part.beginsUtterance(next.from))
}

/**
 * [chooseSeam] and [alsoHeard] without the words of the samples, whose times can lie in the overlap. Of an overlap that reaches back
 * past a short part, only the stretch after the seam before counts ([last]): the seams must keep the order of the parts. Such an
 * overlap is [heardByThree], and nothing is added at it.
 */
private fun seamBetween(before: PartWords, prev: List<Word>, part: PartWords, words: List<Word>, overlap: Span, last: Seam?, heardByThree: Boolean): Seam {
    val open = overlap.copy(srcStartMs = maxOf(overlap.srcStartMs, last?.atMs ?: 0))
    val talk = prev.drop(before.sampleWords)
    val talkNext = words.drop(part.sampleWords)
    val seam = chooseSeam(talk, talkNext, open).let { if (heardByThree) it else alsoHeard(talk, talkNext, open, it) }
    fun List<Also>.counted(of: PartWords, other: PartWords) =
        map { Also(it.before + of.sampleWords, it.from + other.sampleWords, it.until + other.sampleWords) }
    return Seam(
        prevEnd = seam.prevEnd + before.sampleWords, nextStart = seam.nextStart + part.sampleWords, atMs = seam.atMs,
        alsoNext = seam.alsoNext.counted(before, part), alsoPrev = seam.alsoPrev.counted(part, before),
    )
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
