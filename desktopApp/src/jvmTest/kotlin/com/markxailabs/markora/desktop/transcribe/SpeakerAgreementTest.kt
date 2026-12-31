package com.markxailabs.markora.desktop.transcribe

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** S-3 (D-08), D-10: how much of a repeated hour has the speaker it had the first time. */
class SpeakerAgreementTest {
    private val hour = 3_600_000L
    private val repeat = Repeat(originalMs = 0, repeatMs = 2 * hour, lengthMs = hour)

    private fun line(startMs: Long, endMs: Long, who: String?) = SpokenLine(startMs, endMs, who)

    /** The same lines two hours later, each said by [who] of the one who said it first. */
    private fun again(lines: List<SpokenLine>, shiftMs: Long = 0, who: (String?) -> String? = { it }) =
        lines.map { line(it.startMs + 2 * hour + shiftMs, it.endMs + 2 * hour + shiftMs, who(it.speaker)) }

    @Test
    fun agreement() {
        // a talks for 60 s, b for 30 s, c for 10 s, with silence between them.
        val first = listOf(line(0, 60_000, "a"), line(100_000, 130_000, "b"), line(1_000_000, 1_010_000, "c"))
        val between = listOf(line(hour, 2 * hour, "x"))
        fun compare(second: List<SpokenLine>, original: List<SpokenLine> = first) = agreement(original + between + second, repeat)

        assertEquals("100.00", compare(again(first)).percent.toString())
        assertEquals(100_000, compare(again(first)).comparedMs, "silence is not counted, and the hour between is not looked at")
        assertEquals("70.00", compare(again(first) { if (it == "b") "new" else it }).percent.toString(), "b's share")
        assertEquals("30.00", compare(again(first) { when (it) { "a" -> "c"; "c" -> "a"; else -> it } }).percent.toString(), "two swapped")
        assertEquals("60.00", compare(again(first) { if (it == "a") it else null }).percent.toString(), "without a label it is nobody's")
        val unknown = listOf(line(0, 60_000, null))
        assertEquals("0.00", compare(again(unknown), unknown).percent.toString(), "nor is it the same nobody")

        // Where only one of the two hours has a line there is nothing to compare.
        assertEquals("100.00" to 40_000L, compare(again(first).drop(1)).let { it.percent.toString() to it.comparedMs })
        assertEquals("100.00", compare(again(first, shiftMs = 150)).percent.toString(), "borders move from answer to answer")
        assertNull(compare(emptyList()).percent, "nothing to compare is not 0 and not 100")

        // Two people at once, and lines of one person that lie over each other.
        val both = listOf(line(0, 60_000, "a"), line(30_000, 90_000, "b"), line(40_000, 50_000, "b"))
        assertEquals("100.00", compare(again(both), both).percent.toString())
        assertEquals("100.00" to 130_000L, compare(again(both), both.reversed()).let { it.percent.toString() to it.comparedMs }, "in any order")
        // A line over the border of the hour counts only inside it.
        val over = listOf(line(hour - 10_000, hour + 50_000, "a"))
        assertEquals("100.00" to 10_000L, compare(again(over), over).let { it.percent.toString() to it.comparedMs })
        // Never rounded up over the bar: 94.999% is not 95.
        val long = listOf(line(0, 94_999, "a"), line(94_999, 100_000, "b"))
        assertEquals("94.99", compare(again(long) { if (it == "b") "new" else it }, long).percent.toString())
    }

    @Test
    fun theLayoutNamesTheRepeat() {
        val rows = listOf("LAYOUT hour1 0 3600000 0", "LAYOUT hour2 3600000 7200000 0", "LAYOUT hour1 7200000 10800000 0")
        assertEquals(repeat, repeatIn(rows))
        assertNull(repeatIn(rows.dropLast(1)), "nothing is repeated")
        for (bad in listOf("LAYOUT hour1 0 3600000", "LAYOUT hour1 0 x 0", "", "hour1 0 1 0")) assertNull(repeatIn(rows + bad), "'$bad'")
    }
}
