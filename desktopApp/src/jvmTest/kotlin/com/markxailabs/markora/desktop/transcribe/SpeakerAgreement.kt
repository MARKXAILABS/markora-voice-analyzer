package com.markxailabs.markora.desktop.transcribe

import java.math.BigDecimal
import java.math.RoundingMode

/** One line of a transcript as the proofs see it: when, and by whom. [speaker] tells people apart and is never printed. */
internal class SpokenLine(val startMs: Long, val endMs: Long, val speaker: String?)

/** A stretch of [lengthMs] that is in the recording twice, from [originalMs] on and from [repeatMs] on. */
internal data class Repeat(val originalMs: Long, val repeatMs: Long, val lengthMs: Long)

/**
 * The repeat that `tools/proof/material.py` wrote into its [layout]: the first two rows with one name that begin at the same place of
 * their source. Null without one, and when a row is not one of the builder's.
 */
internal fun repeatIn(layout: List<String>): Repeat? {
    val rows = layout.map { (LAYOUT_ROW.matchEntire(it) ?: return null).groupValues.drop(1) }
    for ((i, a) in rows.withIndex()) for (b in rows.drop(i + 1)) if (a[0] == b[0] && a[3] == b[3]) {
        val (from, to) = a[1].toLong() to a[2].toLong()
        return Repeat(from, b[1].toLong(), minOf(to - from, b[2].toLong() - b[1].toLong()))
    }
    return null
}

private val LAYOUT_ROW = Regex("LAYOUT ([a-z0-9_]+) (\\d{1,12}) (\\d{1,12}) (\\d{1,12})")

/** Of [comparedMs], in which somebody talks in both hours, [sameMs] have the same person in both. */
internal class Agreement(val sameMs: Long, val comparedMs: Long) {
    /** Rounded down, so that nothing below a bar is printed as having reached it. Null when there was nothing to compare. */
    val percent: BigDecimal?
        get() = if (comparedMs == 0L) null else BigDecimal(sameMs * 100).divide(BigDecimal(comparedMs), 2, RoundingMode.DOWN)
}

/**
 * How much of the talk in the repeated stretch has the speaker that it had the first time (S-3, D-08, D-10). A moment counts when both
 * have a line there, so silence does not, nor does a line that only one of them has. A line without a speaker agrees with nobody.
 */
internal fun agreement(lines: List<SpokenLine>, repeat: Repeat): Agreement {
    val original = lines.filter { it.endMs > repeat.originalMs && it.startMs < repeat.originalMs + repeat.lengthMs }.sortedBy { it.startMs }
    val later = repeat.repeatMs - repeat.originalMs
    var same = 0L
    var compared = 0L
    for (line in lines) {
        val from = maxOf(line.startMs, repeat.repeatMs) - later
        val to = minOf(line.endMs, repeat.repeatMs + repeat.lengthMs) - later
        if (from >= to) continue
        compared += original.covered(from, to)
        same += original.filter { it.speaker != null && it.speaker == line.speaker }.covered(from, to)
    }
    return Agreement(same, compared)
}

/** How much of the stretch the lines cover. Where two lie over each other it counts once. They are in the order of their starts. */
private fun List<SpokenLine>.covered(fromMs: Long, toMs: Long): Long {
    var at = fromMs
    var ms = 0L
    for (line in this) {
        val end = minOf(line.endMs, toMs)
        val start = maxOf(line.startMs, at)
        if (start < end) {
            ms += end - start
            at = end
        }
    }
    return ms
}
