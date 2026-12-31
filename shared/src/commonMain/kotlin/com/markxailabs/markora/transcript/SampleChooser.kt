package com.markxailabs.markora.transcript

/** Who talks this long in the overlap is known from there and needs no clip (D-08). */
const val ENOUGH_TALK_MS = 10_000L

/** The start of a stretch that was cut out: Opus needs it to warm up, so it can sound rough. It lies inside a clip and counts for nothing. */
const val WARM_UP_MS = 100L

/**
 * The voices that go along with the next part, whose [overlap] lies at the end of the finished [parts] (D-08, spike S-3): for each
 * person who hardly talks there a clip of at most [SAMPLE_MS] in which only they do, in the order of the recording. When there are more
 * than [MAX_SAMPLES], those who talk most in the recording have a clip.
 *
 * It keeps nothing: a clip that a part was sent with already is found in that part's spans and is taken again. A new one is the stretch
 * with the most talk in the earliest answer that has one long enough to tell who it is.
 */
fun chooseSamples(parts: List<PartWords>, overlap: Span): List<Span> {
    val words = joinParts(parts).utterances.flatMap { it.words }.sortedBy { it.startMs }.toList()
    val talk = HashMap<Int, Long>()
    val known = HashMap<Int, Long>()
    for (word in words) {
        val person = word.speaker ?: continue
        talk[person] = (talk[person] ?: 0) + word.endMs - word.startMs
        known[person] = (known[person] ?: 0) + word.msIn(overlap.srcStartMs, overlap.srcEndMs)
    }
    val sent = parts.flatMap { it.spans }.filter { it.role == SpanRole.SAMPLE }.distinct()
    val alone = aloneIn(words, untilMs = overlap.srcStartMs)
    fun partOf(span: Span) = parts.indexOfFirst { span.srcStartMs < it.spans.last().srcEndMs }
    return talk.keys.filter { known.getValue(it) < ENOUGH_TALK_MS }
        .sortedWith(compareByDescending<Int> { talk.getValue(it) }.thenBy { it })
        .mapNotNull { person ->
            sent.firstOrNull { words.evidence(person, it) >= MIN_EVIDENCE_MS } ?: alone[person]?.let { clips ->
                clips.filter { partOf(it) == partOf(clips.first()) }.maxBy { words.evidence(person, it) }
            }
        }
        .take(MAX_SAMPLES)
        .sortedBy { it.srcStartMs }
}

/**
 * For each person the starts of the stretches, before [untilMs], in which nobody else says a word: whole packets, because the time map
 * would drift otherwise, and only those with [MIN_EVIDENCE_MS] of talk. A word without a label is somebody else's.
 */
private fun aloneIn(words: List<Word>, untilMs: Long): Map<Int, List<Span>> {
    val clips = HashMap<Int, ArrayList<Span>>()
    var busyUntil = 0L
    var i = 0
    while (i < words.size) {
        val person = words[i].speaker
        val first = i
        val from = maxOf(busyUntil, words[first].startMs - WARM_UP_MS)
        while (i < words.size && words[i].speaker == person) busyUntil = maxOf(busyUntil, words[i++].endMs)
        val to = minOf(from + SAMPLE_MS, untilMs, words.getOrNull(i)?.startMs ?: untilMs)
        val span = Span(SpanRole.SAMPLE, from, from + (to - from) / WHOLE_PACKETS_MS * WHOLE_PACKETS_MS)
        if (person != null && words.subList(first, i).evidence(person, span) >= MIN_EVIDENCE_MS) clips.getOrPut(person) { ArrayList() } += span
    }
    return clips
}

/** How long [person] talks in the clip [span], without its warm-up. */
private fun List<Word>.evidence(person: Int, span: Span): Long =
    sumOf { if (it.speaker == person) it.msIn(span.srcStartMs + WARM_UP_MS, span.srcEndMs) else 0 }

private fun Word.msIn(fromMs: Long, toMs: Long): Long = (minOf(endMs, toMs) - maxOf(startMs, fromMs)).coerceAtLeast(0)
