package com.markxailabs.markora.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.fakes.fixed
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.transcript.TranscriptState
import com.markxailabs.markora.transcript.transcriptStateWord
import com.markxailabs.markora.ui.detail.DetailActions
import com.markxailabs.markora.ui.detail.RecordingDetail
import com.markxailabs.markora.ui.library.LocalDateText
import com.markxailabs.markora.ui.library.RecordingRow
import com.markxailabs.markora.ui.library.RecordingRowModel
import com.markxailabs.markora.ui.shell.SystemDateText
import com.markxailabs.markora.vault.VaultState
import org.junit.AfterClass
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** M-01: no state of the audio or of the transcript is told apart by colour. Measured on what is drawn, at the size it is drawn. */
@OptIn(ExperimentalTestApi::class)
class StateChannelCensusTest {
    private class Mark(val word: String, val glyph: ImageVector, val transcript: Boolean, val badge: @Composable () -> Unit)

    private val marks: List<Mark> =
        VaultState.entries.map { s -> Mark(vaultStateWord(s, 42), s.glyph, transcript = false) { VaultStateBadge(s, 42) } } +
            TranscriptState.entries.map { s -> Mark(transcriptStateWord(s, 40), s.glyph, transcript = true) { TranscriptStateBadge(s, 40) } }

    /** The 91 pairs a transcript glyph takes part in. */
    private fun transcriptPairs(): List<Pair<Int, Int>> =
        marks.indices.flatMap { a -> (a + 1 until marks.size).map { b -> a to b } }.filter { (a, b) -> marks[a].transcript || marks[b].transcript }

    /**
     * What both shapes cover, of all that either one covers. [a] and [b] say how much of each pixel is covered (0 to 1).
     * Taken twice, by the area covered and by the pixels covered by half or more; the worse of the two counts.
     */
    private fun overlap(a: List<Double>, b: List<Double>): Double {
        fun of(x: List<Double>, y: List<Double>) = x.indices.sumOf { min(x[it], y[it]) } / x.indices.sumOf { max(x[it], y[it]) }
        fun half(x: List<Double>) = x.map { if (it >= 0.5) 1.0 else 0.0 }
        return max(of(a, b), of(half(a), half(b)))
    }

    @Test
    fun seventeenWordsSeventeenPaths() {
        assertEquals(17, marks.size)
        for (words in listOf(
            marks.map { it.word },
            VaultState.entries.map { vaultStateWord(it, null) } + TranscriptState.entries.map { transcriptStateWord(it, null) },
        )) {
            assertEquals(17, words.toSet().size, "two states share a word: $words")
        }
        val shapes = marks.map { it.glyph.pathNodes() }
        assertTrue(shapes.all { it.isNotEmpty() && it.all { p -> p.isNotEmpty() } }, "a glyph has no path data")
        assertEquals(17, shapes.toSet().size, "two states share a glyph")
        proof.took("states", "${marks.map { it.word }.toSet().size} words, ${shapes.toSet().size} paths")
    }

    @Test
    fun overlapUnderHalfAt16px() = runSkikoComposeUiTest(Size(100f, 400f), Density(1f)) {
        setContent {
            Column(Modifier.background(Color.White)) {
                marks.forEachIndexed { i, m -> Icon(m.glyph, null, Modifier.size(16.dp).testTag("g$i"), tint = Color.Black) }
            }
        }
        val covered = marks.indices.map { i ->
            val px = onNodeWithTag("g$i").captureToImage().toPixelMap()
            assertEquals(16 to 16, px.width to px.height)
            List(256) { 1.0 - px[it % 16, it / 16].red } // black on white: the share of the pixel that is covered
        }
        marks.forEachIndexed { i, m -> assertTrue(covered[i].sum() >= 20, "${m.word}: nothing to see at 16 px") }
        val pairs = transcriptPairs()
        assertEquals(91, pairs.size)
        val measured = pairs.map { (a, b) -> overlap(covered[a], covered[b]) to "${marks[a].word} / ${marks[b].word}" }.sortedByDescending { it.first }
        println("glyph overlap at 16 px, worst five: ${measured.take(5)}")
        assertTrue(measured.first().first < 0.5,"look-alike glyphs: ${measured.filter { it.first >= 0.5 }}")
        proof.took("overlap", "at most %.2f in %d pairs".format(measured.first().first, pairs.size))
    }

    /**
     * The badges as they stand on a row's ground, with every colour taken out: the glyph (3:1) and the word (4.5:1) still
     * stand off the ground, and the glyph alone still tells a transcript state from the 16 others.
     */
    @Test
    fun greyscaleStillReads() {
        val grey = mutableListOf<Pair<Double, Double>>()
        for ((theme, colors) in mapOf("light" to LightColors, "dark" to DarkColors)) {
            runSkikoComposeUiTest(Size(300f, 500f), Density(1f)) {
                setContent {
                    AppTheme(darkTheme = theme == "dark") {
                        Column(Modifier.background(colors.surface)) { marks.forEachIndexed { i, m -> Box(Modifier.testTag("b$i")) { m.badge() } } }
                    }
                }
                val ground = colors.surface.luminance()
                val shapes = marks.mapIndexed { i, m ->
                    val px = onNodeWithTag("b$i").captureToImage().toPixelMap()
                    assertTrue(px.width > 20 && px.height >= 16, "$theme ${m.word}: a glyph and a word, not ${px.width} x ${px.height} px")
                    val top = (px.height - 16) / 2
                    val glyph = List(256) { contrast(px.grey(it % 16, top + it / 16), ground) }
                    val word = (0 until px.height).flatMap { y -> (20 until px.width).map { x -> contrast(px.grey(x, y), ground) } }
                    assertTrue(glyph.max() >= 3.0, "$theme ${m.word}: glyph at ${glyph.max()}:1")
                    assertTrue(word.strongest() >= 4.5, "$theme ${m.word}: word at ${word.strongest()}:1")
                    grey += glyph.max() to word.strongest()
                    // How far each pixel is from the ground, of the way to this glyph's strongest ink: its shape without its tint.
                    val off = List(256) { abs(tone(px[it % 16, top + it / 16]) - tone(colors.surface)) }
                    off.map { it / off.max() }
                }
                for ((a, b) in transcriptPairs()) {
                    val o = overlap(shapes[a], shapes[b])
                    assertTrue(o < 0.5, "$theme: ${marks[a].word} / ${marks[b].word} overlap by $o in grey")
                }
            }
        }
        proof.took("without colour", "%d badges in both themes, glyph at least %.1f:1, word at least %.1f:1".format(grey.size, grey.minOf { it.first }, grey.minOf { it.second }))
    }

    private fun PixelMap.grey(x: Int, y: Int): Float = this[x, y].luminance()

    /** The grey of a greyscale picture of [c]. */
    private fun tone(c: Color): Double = 0.299 * c.red + 0.587 * c.green + 0.114 * c.blue

    private fun contrast(a: Float, b: Float): Double = (max(a, b) + 0.05) / (min(a, b) + 0.05)

    /** The contrast the strongest 3% of the pixels reach: the strokes, not one lucky pixel (M-02). */
    private fun List<Double>.strongest(): Double = sortedDescending()[size * 3 / 100]

    private val row = RecordingRowModel(
        "a", "Site visit", 1_796_000_000_000L, 125_000L, SourceKind.PLAUD, VaultState.SAFE, null, remoteGone = false, folderId = null,
        verifiedAtMs = 1_796_000_000_000L, transcriptState = TranscriptState.TRANSCRIBING, transcriptPct = 40,
    )

    private fun ComposeUiTest.places(model: () -> RecordingRowModel) = setContent {
        AppTheme(darkTheme = false) {
            CompositionLocalProvider(LocalDateText provides SystemDateText) {
                Column {
                    Box(Modifier.requiredSize(360.dp, 100.dp).testTag(ROW)) { RecordingRow(model(), selected = false, onClick = {}, onRetry = {}) }
                    Box(Modifier.requiredSize(360.dp, 700.dp).testTag(DETAIL)) {
                        RecordingDetail(model(), fixed(PlayerState(PlayerStatus.IDLE, 0, 125_000, 1.0f, null)), DetailActions())
                    }
                }
            }
        }
    }

    private fun ComposeUiTest.badges(place: String, word: String? = null) = onAllNodes(
        (hasTestTag(STATE_BADGE_TAG) and hasAnyAncestor(hasTestTag(place))).let { if (word == null) it else it and hasContentDescription(word) },
        useUnmergedTree = true,
    )

    private fun ComposeUiTest.box(place: String, word: String): Rect = badges(place, word).fetchSemanticsNodes().single().boundsInRoot

    private fun ComposeUiTest.pixels(place: String, word: String): IntArray =
        badges(place, word)[0].captureToImage().toPixelMap().let { px -> px.buffer.copyOf() }

    /** S-1: two badges in two places, all drawn by the one [StateBadge]; the transcript's never moves or repaints the audio's. */
    @Test
    fun badgePlaces() = runSkikoComposeUiTest(Size(400f, 900f), Density(1f)) {
        var model by mutableStateOf(row)
        places { model }
        assertEquals(4, onAllNodesWithTag(STATE_BADGE_TAG, useUnmergedTree = true).fetchSemanticsNodes().size)
        for ((place, gap) in listOf(ROW to 4f, DETAIL to 8f)) {
            assertEquals(
                listOf("Safe", "Transcribing 40%"),
                badges(place).fetchSemanticsNodes().map { it.config[SemanticsProperties.ContentDescription].single() },
            )
            val safe = box(place, "Safe")
            val transcript = box(place, "Transcribing 40%")
            assertTrue(transcript.top >= safe.bottom + gap - 0.5f, "$place: the second badge is under the first: $safe, $transcript")
            if (place == ROW) assertEquals(gap, transcript.top - safe.bottom, 0.5f, "xs between the two badges of a row")
            if (place == ROW) assertEquals(safe.right, transcript.right, 0.5f, "a row aligns its badges at the end edge")
            if (place == DETAIL) assertEquals(safe.left, transcript.left, 0.5f, "the detail aligns its badges at the start edge")
        }
        val withIt = listOf(ROW, DETAIL).map { box(it, "Safe") to pixels(it, "Safe") }

        // No state to say (the audio is not safe and nothing is there to read): no badge, and "Safe" is where and what it was.
        model = row.copy(transcriptState = null, transcriptPct = null)
        waitForIdle()
        assertEquals(2, onAllNodesWithTag(STATE_BADGE_TAG, useUnmergedTree = true).fetchSemanticsNodes().size)
        listOf(ROW, DETAIL).forEachIndexed { i, place ->
            assertEquals(withIt[i].first, box(place, "Safe"), "$place: the audio's badge moved")
            assertContentEquals(withIt[i].second, pixels(place, "Safe"), "$place: the audio's badge changed")
        }

        model = row.copy(transcriptState = TranscriptState.FAILED, transcriptPct = null)
        waitForIdle()
        for (place in listOf(ROW, DETAIL)) assertEquals(1, badges(place, "Transcript failed").fetchSemanticsNodes().size, "$place: one badge per recording")
    }

    companion object {
        private const val ROW = "census-row"
        private const val DETAIL = "census-detail"
        private val proof = Proof("M-01", "states", "overlap", "without colour")

        @AfterClass
        @JvmStatic
        fun say() = proof.say()
    }
}
