package com.markxailabs.markora.transcript

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** #c-04-spans, T-08: every moment of an upload leads back to its moment in the recording, also when silence was left out. */
class TimeMapPropertyTest {
    private companion object {
        const val PACKET_MS = 20L
        const val CASES = 10_000
    }

    /**
     * What the writer sends, packet by packet, against what the map says. A span begins anywhere, also inside a packet;
     * its length is whole packets, as the planner's are. Only the last one ends where the recording ends.
     */
    @Test
    fun randomSpanLists() {
        val seed = System.nanoTime()
        val random = Random(seed)
        var withGaps = 0
        repeat(CASES) { case ->
            val spans = randomSpans(random)
            val why = "seed $seed, case $case: ${spansJson(spans)}"
            if (spans.filter { it.role == SpanRole.CORE }.zipWithNext().any { (a, b) -> a.srcEndMs < b.srcStartMs }) withGaps++
            val map = TimeMap(spans)
            var upload = 0L
            for (span in spans) {
                assertEquals(span.role to span.srcStartMs, map.roleAt(upload) to map.toSourceMs(upload), "a border belongs to the later span. $why")
                var packet = (span.srcStartMs + PACKET_MS - 1) / PACKET_MS * PACKET_MS
                while (packet < span.srcEndMs) {
                    assertTrue(abs(map.toSourceMs(upload) - packet) < PACKET_MS, "the packet at $packet ms is said to be at ${map.toSourceMs(upload)}. $why")
                    assertEquals(span.role, map.roleAt(upload), why)
                    packet += PACKET_MS
                    upload += PACKET_MS
                }
            }
            val last = spans.last()
            for (past in listOf(0L, 1L, 60_000L)) {
                assertEquals(last.srcEndMs to last.role, map.toSourceMs(spans.sumOf { it.srcEndMs - it.srcStartMs } + past).let { it to map.roleAt(upload + past) }, why)
            }
        }
        println("randomSpanLists: $withGaps of $CASES lists had a gap between CORE spans")
        assertTrue(withGaps >= CASES / 3, "only $withGaps of $CASES lists had a gap between CORE spans, seed $seed")
    }

    /** Samples from anywhere before the part, the overlap, then one to five stretches of core, most of them with something left out between. */
    private fun randomSpans(random: Random): List<Span> = buildList {
        fun packets(most: Int) = random.nextInt(1, most) * PACKET_MS
        var at = random.nextLong(0, 100_000_000)
        repeat(random.nextInt(0, MAX_SAMPLES + 1)) {
            val start = random.nextLong(0, at + 1)
            add(Span(SpanRole.SAMPLE, start, start + packets(20)))
        }
        if (random.nextBoolean()) {
            val length = packets(50)
            add(Span(SpanRole.OVERLAP, at, at + length))
            at += length
        }
        val stretches = random.nextInt(1, 6)
        repeat(stretches) { i ->
            val length = packets(60) - if (i == stretches - 1) random.nextLong(0, PACKET_MS) else 0
            add(Span(SpanRole.CORE, at, at + length))
            at += length + if (random.nextInt(4) == 0) 0 else random.nextLong(1, 600_000)
        }
    }
}
