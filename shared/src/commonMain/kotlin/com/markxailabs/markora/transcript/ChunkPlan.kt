package com.markxailabs.markora.transcript

/**
 * How a long recording is cut into uploads (C-04, D-07). S-4 measured the value: one hour took 254 s at most, far from the
 * 600 s after which Deepgram gives up, so the core stays at 55 minutes. Every other number and every estimate follows from it.
 */
const val CORE_MS = 3_300_000L

/** The end of a part that is sent again at the start of the next one, so that the two can be joined. */
const val OVERLAP_MS = 120_000L

/** A last part shorter than this is sent with the one before it. */
const val MIN_LAST_CORE_MS = 300_000L

/** The longest recording that goes up in one piece. */
const val SINGLE_MAX_MS = CORE_MS + MIN_LAST_CORE_MS

/** The length of one voice sample at the head of a part, and how many a part may carry. */
const val SAMPLE_MS = 15_000L
const val MAX_SAMPLES = 12

/**
 * The longest file that goes up whole because its format cannot be cut here: 90 minutes (D-03). A longer one is refused before
 * any charge. The number is a working assumption: it is the operator's open point P-4.
 */
const val WHOLE_FILE_MAX_MS = 5_400_000L

/** The largest such file: Deepgram takes up to 2 GB in one request (D-03). */
const val WHOLE_FILE_MAX_BYTES = 2_000_000_000L

/** The limit that a file is over which can only go up whole. */
enum class WholeFileLimit { LENGTH, SIZE }

/**
 * The one rule for what can never be sent (#c-08-requests), for a file that cannot be cut, so for all that is not Ogg/Opus.
 * Null: it can go. A file over both limits is too long. Exactly at a limit, or with a length nobody knows, it is not over it.
 */
fun wholeFileLimit(sizeBytes: Long, lengthMs: Long?): WholeFileLimit? = when {
    lengthMs != null && lengthMs > WHOLE_FILE_MAX_MS -> WholeFileLimit.LENGTH
    sizeBytes > WHOLE_FILE_MAX_BYTES -> WholeFileLimit.SIZE
    else -> null
}

/** Where the span of a file ends that is not Ogg/Opus and whose length nobody knows: at the longest there can be. */
const val UNKNOWN_LENGTH_MS = WHOLE_FILE_MAX_MS

/** 20, 40 and 60 ms packets, and every shorter kind, end together here: a cut at a multiple of this splits no packet. */
private const val WHOLE_PACKETS_MS = 120L

/** How many uploads the recording takes from [coreStartMs] on, with [coreMs] of new audio in each. */
fun partsTotal(coreStartMs: Long, durationMs: Long, coreMs: Long): Int {
    if (coreStartMs == 0L && durationMs <= coreMs + MIN_LAST_CORE_MS) return 1
    return ((durationMs - coreStartMs - MIN_LAST_CORE_MS + coreMs) / coreMs).coerceAtLeast(1).toInt()
}

/**
 * The spans of part [idx], whose new audio starts at [coreStartMs]: the voice [samples], the end of the part before, the
 * core. It never leaves anything out: the core ends where the next part's begins, or where the recording ends (D-09).
 */
fun planNext(idx: Int, coreStartMs: Long, durationMs: Long, coreMs: Long, samples: List<Span>): List<Span> = buildList {
    addAll(samples)
    if (idx > 0) add(Span(SpanRole.OVERLAP, (coreStartMs - OVERLAP_MS).coerceAtLeast(0), coreStartMs))
    add(Span(SpanRole.CORE, coreStartMs, if (partsTotal(coreStartMs, durationMs, coreMs) == 1) durationMs else coreStartMs + coreMs))
}

/**
 * The same part with half of its own core, for a part that took Deepgram too long; the rest becomes the start of the next
 * part. Not [planNext] with a shorter core: that would join a short rest again and give the same upload once more. Null
 * when the core is too short to be halved.
 */
fun halved(spans: List<Span>): List<Span>? {
    val core = spans.last()
    val half = (core.srcEndMs - core.srcStartMs) / 2 / WHOLE_PACKETS_MS * WHOLE_PACKETS_MS
    return if (half == 0L) null else spans.dropLast(1) + core.copy(srcEndMs = core.srcStartMs + half)
}
