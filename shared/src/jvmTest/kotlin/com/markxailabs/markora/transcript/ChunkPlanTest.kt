package com.markxailabs.markora.transcript

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** #c-04-spans, D-07: where a recording is cut. Every count comes from the constants, so the class passes at both core lengths. */
class ChunkPlanTest {
    private val minute = 60_000L
    private val cores = listOf(3_300_000L, 1_800_000L)

    /** Every part of the recording, planned one after the other as the job does it. */
    private fun planAll(durationMs: Long, coreMs: Long = CORE_MS, samples: List<Span> = emptyList()): List<List<Span>> = buildList {
        var at = 0L
        while (at < durationMs) {
            val left = partsTotal(at, durationMs, coreMs)
            val part = planNext(size, at, durationMs, coreMs, samples)
            add(part)
            at = part.core().srcEndMs
            assertEquals(left - 1, if (at == durationMs) 0 else partsTotal(at, durationMs, coreMs), "$durationMs ms: each part is one of the parts that were left")
        }
    }

    private fun List<Span>.core(): Span = single { it.role == SpanRole.CORE }
    private fun Span.lengthMs() = srcEndMs - srcStartMs
    private fun List<Span>.uploadMs() = sumOf { it.lengthMs() }

    /** The seed is new in every run and stands in every message. */
    private fun randomLengths(check: (durationMs: Long, coreMs: Long, why: String) -> Unit) {
        val seed = System.nanoTime()
        val random = Random(seed)
        repeat(10_000) {
            val duration = random.nextLong(1, 110_000_000)
            val coreMs = cores[it % 2]
            check(duration, coreMs, "seed $seed, $duration ms in cores of $coreMs")
        }
    }

    @Test
    fun boundaries() {
        assertEquals(CORE_MS + MIN_LAST_CORE_MS, SINGLE_MAX_MS)
        assertEquals(listOf(listOf(Span(SpanRole.CORE, 0, 1))), planAll(1))
        for (length in listOf(SINGLE_MAX_MS - 1, SINGLE_MAX_MS)) {
            assertEquals(listOf(listOf(Span(SpanRole.CORE, 0, length))), planAll(length), "$length ms: one part")
        }
        assertEquals(listOf(CORE_MS, MIN_LAST_CORE_MS + 1), planAll(SINGLE_MAX_MS + 1).map { it.core().lengthMs() }, "one ms more: two parts")

        // The last core of a recording of several parts: under five minutes it joins the one before, at five minutes it stands alone.
        val short = MIN_LAST_CORE_MS - 1
        assertEquals(listOf(CORE_MS, CORE_MS + short), planAll(2 * CORE_MS + short).map { it.core().lengthMs() })
        assertEquals(listOf(CORE_MS, CORE_MS, MIN_LAST_CORE_MS), planAll(2 * CORE_MS + MIN_LAST_CORE_MS).map { it.core().lengthMs() })

        val thirtyHours = 108_000_000L
        assertEquals((thirtyHours / CORE_MS + if (thirtyHours % CORE_MS >= MIN_LAST_CORE_MS) 1 else 0).toInt(), planAll(thirtyHours).size)
        if (CORE_MS == 3_300_000L) assertEquals(33, planAll(thirtyHours).size)
    }

    @Test
    fun coresCoverEverythingOnce() = randomLengths { duration, coreMs, why ->
        var at = 0L
        for (part in planAll(duration, coreMs)) {
            assertEquals(at, part.core().srcStartMs, why)
            assertTrue(part.core().lengthMs() > 0, why)
            at = part.core().srcEndMs
        }
        assertEquals(duration, at, why)
    }

    @Test
    fun overlapIsTwoMinutes() {
        val parts = planAll(3 * CORE_MS)
        assertEquals(listOf(SpanRole.CORE), parts.first().map { it.role }, "nothing comes before the first part")
        for (part in parts.drop(1)) {
            val start = part.core().srcStartMs
            assertEquals(listOf(Span(SpanRole.OVERLAP, start - 2 * minute, start), part.core()), part)
        }
        val sample = Span(SpanRole.SAMPLE, minute, minute + SAMPLE_MS)
        assertEquals(listOf(SpanRole.SAMPLE, SpanRole.OVERLAP, SpanRole.CORE), planNext(1, CORE_MS, 2 * CORE_MS, CORE_MS, listOf(sample)).map { it.role })
        // A part that was cut very short after two timeouts: the next one cannot reach back further than the recording does.
        assertEquals(Span(SpanRole.OVERLAP, 0, 75_000), planNext(1, 75_000, 5 * minute, CORE_MS, emptyList()).first())
    }

    @Test
    fun noUploadPassesTheLimit() {
        val samples = List(MAX_SAMPLES) { Span(SpanRole.SAMPLE, it * minute, it * minute + SAMPLE_MS) }
        var joined = 0
        randomLengths { duration, coreMs, why ->
            val parts = planAll(duration, coreMs, samples)
            parts.forEachIndexed { i, part ->
                // A first part knows no voice yet, so it never has samples.
                val upload = if (i == 0) part.core().lengthMs() else part.uploadMs()
                val isJoined = i > 0 && i == parts.lastIndex && part.core().lengthMs() > coreMs
                if (isJoined) joined++
                assertTrue(upload <= (if (isJoined) 65 else 60) * minute, "part $i has $upload ms. $why")
            }
        }
        assertTrue(joined > 100, "control: $joined joined last parts")
    }

    @Test
    fun halfCoreAfterTimeout() {
        val duration = 3 * CORE_MS
        val second = planNext(1, CORE_MS, duration, CORE_MS, emptyList())
        val half = assertHalf(second, CORE_MS / 2)
        val end = half.core().srcEndMs
        assertEquals(2, partsTotal(end, duration, CORE_MS), "the parts after it are planned from its end")
        assertEquals(
            listOf(Span(SpanRole.OVERLAP, end - OVERLAP_MS, end), Span(SpanRole.CORE, end, end + CORE_MS)),
            planNext(2, end, duration, CORE_MS, emptyList()),
        )
        assertNull(halved(listOf(Span(SpanRole.CORE, 0, 200))), "a fifth of a second has no two halves")
    }

    @Test
    fun shortPartIsHalvedToo() {
        val coreMs = 3_300_000L
        for ((core, half) in listOf(40 * minute to 20 * minute, 8 * minute to 4 * minute, 5 * minute to 150_000L)) {
            val duration = 2 * coreMs + core
            val last = planNext(2, 2 * coreMs, duration, coreMs, emptyList())
            assertEquals(core, last.core().lengthMs(), "control: the last core stands alone")
            val shorter = assertHalf(last, half)
            assertEquals(core - half, planNext(3, shorter.core().srcEndMs, duration, coreMs, emptyList()).core().lengthMs(), "the rest is a part of its own")
        }
    }

    /** D-03: what can only go up whole. Exactly at a limit is not over it, and a file over both is too long. */
    @Test
    fun wholeFileLimits() {
        val bytes = 2_000_000_000L
        val ms = 5_400_000L
        assertNull(wholeFileLimit(bytes, ms), "exactly at both")
        assertEquals(WholeFileLimit.SIZE, wholeFileLimit(bytes + 1, ms), "one byte more")
        assertEquals(WholeFileLimit.LENGTH, wholeFileLimit(bytes, ms + 1), "one ms more")
        assertEquals(WholeFileLimit.LENGTH, wholeFileLimit(bytes + 1, ms + 1), "both")
        assertNull(wholeFileLimit(bytes, null), "a length nobody knows")
        assertEquals(WholeFileLimit.SIZE, wholeFileLimit(bytes + 1, null), "a length nobody knows, and one byte more")
    }

    /** The same start, [expected] ms of the same core, everything before the core as it was. */
    private fun assertHalf(part: List<Span>, expected: Long): List<Span> {
        val half = checkNotNull(halved(part))
        assertEquals(part.dropLast(1), half.dropLast(1))
        assertEquals(part.core().srcStartMs to expected, half.core().srcStartMs to half.core().lengthMs())
        assertNotEquals(spansJson(part), spansJson(half), "other spans, so another key")
        return half
    }
}
