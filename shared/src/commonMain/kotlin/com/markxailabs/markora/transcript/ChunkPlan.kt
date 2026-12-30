package com.markxailabs.markora.transcript

/**
 * How a long recording is cut into uploads (C-04, D-07). Here so far: what the price needs to know. The first value of C-04;
 * S-4's measurement keeps it or makes it 1_800_000 (03-11), and every estimate follows.
 */
const val CORE_MS = 3_300_000L

/** The end of a part that is sent again at the start of the next one, so that the two can be joined. */
const val OVERLAP_MS = 120_000L

/** A last part shorter than this is sent with the one before it. */
const val MIN_LAST_CORE_MS = 300_000L

/** How many uploads the recording takes from [coreStartMs] on, with [coreMs] of new audio in each. */
fun partsTotal(coreStartMs: Long, durationMs: Long, coreMs: Long): Int =
    ((durationMs - coreStartMs - MIN_LAST_CORE_MS + coreMs - 1) / coreMs).coerceAtLeast(1).toInt()
