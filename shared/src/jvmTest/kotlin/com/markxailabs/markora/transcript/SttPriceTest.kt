package com.markxailabs.markora.transcript

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** #c-08-requests and the UI-SPEC's "Formats": every price a person reads before a transcript costs anything. */
class SttPriceTest {
    private val minute = 60_000L
    private val cores = listOf(3_300_000L, 1_800_000L)

    /** The price of a recording of [minutes], mixed languages, cut into cores of [coreMs]. */
    private fun recording(minutes: Long, coreMs: Long) = SttPrice.aboutUsd(SttPrice.uploadMsOf(minutes * minute, coreMs), "multi")

    @Test
    fun formats() {
        // Never free, and never less than a cent.
        for (ms in listOf(1L, 2_002L, minute)) assertEquals("about US$0.01", SttPrice.aboutUsd(ms, "multi"), "$ms ms")

        assertEquals(listOf("about US$0.22", "about US$0.23"), cores.map { recording(42, it) })
        assertEquals(listOf("about US$0.31", "about US$0.32"), cores.map { recording(60, it) })
        assertEquals("about US$0.31", SttPrice.aboutUsd(60 * minute, "multi"), "one upload of an hour has nothing added to it")
        assertEquals(recording(42, CORE_MS), SttPrice.aboutUsd(SttPrice.uploadMsOf(42 * minute), "multi"), "the app's own core length is the one that counts")

        // From a dollar on to the nearest ten cents.
        assertEquals(4_368_000, SttPrice.microUsd(14 * 60 * minute, "multi"), "control")
        assertEquals("about US$4.40", SttPrice.aboutUsd(14 * 60 * minute, "multi"))
        assertEquals(1_000_000, SttPrice.microUsd(11_538_462, "multi"), "control")
        assertEquals("about US$1.00", SttPrice.aboutUsd(11_538_462, "multi"))
        assertEquals("about US$0.99", SttPrice.aboutUsd(190 * minute, "multi"), "98.8 cents: still to the cent")
        assertEquals("about US$1.10", SttPrice.aboutUsd(202 * minute, "multi"), "1.0504 dollars: up")
        assertEquals("about US$1.00", SttPrice.aboutUsd(201 * minute, "multi"), "1.0452 dollars: down")

        assertEquals("about US$0.26", SttPrice.aboutUsd(60 * minute, "hi"))
        for (one in SttLanguages.ALL) assertEquals("about US$0.26", SttPrice.aboutUsd(60 * minute, one.code), "${one.name}: one language is cheaper than mixed")
    }

    /** The end of each part is sent again with the next one, and Deepgram charges for it. */
    @Test
    fun sixtyThreeMinutesOfParts() {
        assertEquals(65 * minute, SttPrice.uploadMsOf(63 * minute, coreMs = 3_300_000), "2 parts")
        assertEquals("about US$0.34", recording(63, 3_300_000))
        assertEquals("about US$0.33", SttPrice.aboutUsd(63 * minute, "multi"), "control: without the overlap it would read less than it costs")

        // C-04's borders, at both core lengths.
        fun parts(coreMs: Long, vararg lengths: Long) = lengths.map { partsTotal(0, it, coreMs) }
        assertEquals(listOf(1, 1, 2, 33), parts(3_300_000, 1, 3_600_000, 3_600_001, 108_000_000))
        assertEquals(listOf(1, 1, 2, 60), parts(1_800_000, 1, 2_100_000, 2_100_001, 108_000_000))
        assertEquals(1, partsTotal(coreStartMs = 3_300_000, durationMs = 3_780_000, coreMs = 3_300_000), "what is left after the first part")
        for (coreMs in cores) for (length in listOf(3_600_000L, 3_600_001L, 7_200_000L, 108_000_000L)) {
            val overlaps = (partsTotal(0, length, coreMs) - 1) * OVERLAP_MS
            assertEquals(length + overlaps, SttPrice.uploadMsOf(length, coreMs), "$length ms in cores of $coreMs")
        }
        assertTrue(CORE_MS in cores, "S-4 chooses one of the two (C-04)")
    }

    @Test
    fun unknownLengthHasNoPrice() {
        for (length in listOf(null, 0L, -1L)) assertNull(SttPrice.aboutUsdOf(length, "multi"), "$length")
        assertEquals(recording(63, CORE_MS), SttPrice.aboutUsdOf(63 * minute, "multi"), "control: a known one has the price of all its parts")
    }
}
