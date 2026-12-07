package com.markxailabs.markora

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 02-12 Fold run: the layout report and the window resize arrive separately, so logging on each report wrote
 * `inner 360x840` on unfold and `cover 752x835` on fold (label of one screen, size of the other). A line is
 * logged only once a fresh report and a fresh size have both arrived. The sequences replay the Fold's log.
 */
class WindowFactPairingTest {
    private val out = mutableListOf<String>()
    private val p = WindowFactPairing { label, w, h -> out += "$label $w x $h" }

    @Test
    fun theFoldsUnfoldThenFoldSequenceLogsOnlyMatchingPairs() {
        p.size(360, 840); p.report(inner = false) // launch on the cover screen
        p.report(inner = true) // unfold: the hinge is reported while the window is still 360 wide
        p.size(752, 835)
        p.report(inner = true); p.report(inner = true) // WindowManager repeats the report after the resize
        p.report(inner = false) // fold: no hinge while the window is still 752 wide; the app then stops
        assertEquals(listOf("cover 360 x 840", "inner 752 x 835"), out)
    }

    @Test
    fun aResizeBeforeItsReportIsPairedToo() {
        p.size(360, 840); p.report(inner = false)
        p.size(752, 835); p.report(inner = true)
        p.report(inner = false); p.size(360, 840) // continued on the cover screen
        assertEquals(listOf("cover 360 x 840", "inner 752 x 835", "cover 360 x 840"), out)
    }

    @Test
    fun anUnchangedSizeIsNotFresh() {
        p.size(360, 840); p.report(inner = false)
        p.size(360, 840) // a configuration change that kept the size (theme, locale)
        p.report(inner = false)
        assertEquals(listOf("cover 360 x 840"), out)
    }
}
