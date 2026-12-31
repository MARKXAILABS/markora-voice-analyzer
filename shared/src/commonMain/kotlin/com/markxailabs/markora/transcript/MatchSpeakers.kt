package com.markxailabs.markora.transcript

import kotlin.math.roundToLong

/** A label is somebody known only on this much time in which both talk at once, and only with this share of it for one person. */
const val MIN_EVIDENCE_MS = 5_000L
const val MIN_SHARE = 0.60

/**
 * Who each label of a new answer is (C-09, D-08): the known person who talks when it does, or null for somebody new. For each
 * label, [evidence] holds the ms it shares with each person, by id. Several labels may be one person, which heals a split.
 * In doubt it is somebody new: a wrong name is worse than one person shown as two. More than half goes to one person at most,
 * so neither a tie nor the order of anything can decide.
 */
fun matchSpeakers(evidence: Map<Int, Map<String, Long>>): Map<Int, String?> = evidence.mapValues { (_, talk) ->
    val all = talk.values.sum()
    talk.entries.maxByOrNull { it.value }
        ?.takeIf { all >= MIN_EVIDENCE_MS && it.value * 100 >= all * (MIN_SHARE * 100).roundToLong() } // whole numbers: exactly 60% counts
        ?.key
}
