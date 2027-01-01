package com.markxailabs.markora.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.test.assertTrue
import com.markxailabs.markora.fakes.FakePlayer
import com.markxailabs.markora.fakes.fixed
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.player.SPEED_PRESETS
import com.markxailabs.markora.ui.player.PlayerBar
import com.markxailabs.markora.ui.player.speedLabel
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.isPopup
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class PlayerBarUiTest {
    private fun ready(status: PlayerStatus = PlayerStatus.READY, position: Long = 0, speed: Float = 1.0f) =
        PlayerState(status, position, 300_000, speed, null)

    /** The bar wired to a FakePlayer the way a host wires it to a real engine. */
    private fun ComposeUiTest.bar(player: FakePlayer) = setContent {
        AppTheme(darkTheme = false) {
            val s by player.state.collectAsState()
            PlayerBar(
                state = player.state,
                onPlayPause = { if (s.status == PlayerStatus.PLAYING) player.pause() else player.play() },
                onSeek = player::seekTo,
                onSkip = player::skipBy,
                onSpeed = player::setSpeed,
                skipSilence = false,
                onSkipSilence = player::setSkipSilence,
            )
        }
    }

    @Test
    fun playPauseCallsThePlayer() = runComposeUiTest {
        val player = FakePlayer(ready())
        bar(player)
        onNodeWithContentDescription("Play").performClick()
        player.state.value = ready(PlayerStatus.PLAYING)
        waitForIdle()
        onNodeWithContentDescription("Play").assertDoesNotExist()
        onNodeWithContentDescription("Pause").performClick()
        assertEquals(listOf("play", "pause"), player.calls)
    }

    @Test
    fun skipButtonsSendMinusAndPlus15s() = runComposeUiTest {
        val player = FakePlayer(ready(position = 60_000))
        bar(player)
        onNodeWithText("−15 s").performClick()
        onNodeWithText("+15 s").performClick()
        assertEquals(listOf("skipBy(-15000)", "skipBy(15000)"), player.calls)
    }

    @Test
    fun speedMenuListsSixPresetsAndMarksTheCurrent() = runComposeUiTest {
        val player = FakePlayer(ready(speed = 1.25f))
        bar(player)
        onNodeWithContentDescription("Playback speed 1.25×").performClick()
        val items = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected) and hasAnyAncestor(isPopup())).fetchSemanticsNodes()
        assertEquals(
            listOf("0.75×", "1.0×", "1.25×", "1.5×", "1.75×", "2.0×"),
            items.map { n -> n.config[SemanticsProperties.Text].joinToString("") { it.text } },
        )
        val selected = onAllNodes(isSelected()).fetchSemanticsNodes()
        assertEquals(1, selected.size)
        assertEquals("1.25×", selected.single().config[SemanticsProperties.Text].joinToString("") { it.text })
        onAllNodesWithText("1.5×")[0].performClick()
        assertEquals(listOf("setSpeed(1.5)"), player.calls)
    }

    @Test
    fun loadingShowsTheSpinnerAndNoPlayGlyph() = runComposeUiTest {
        bar(FakePlayer(ready(PlayerStatus.LOADING)))
        onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)).assertExists()
        onNodeWithContentDescription("Loading").assertExists()
        onNodeWithContentDescription("Play").assertDoesNotExist()
        onNodeWithContentDescription("Pause").assertDoesNotExist()
    }

    @Test
    fun elapsedAndRemainingRenderTabular() = runComposeUiTest {
        bar(FakePlayer(ready(position = 65_000)))
        onNodeWithText("1:05").assertExists()
        onNodeWithText("−3:55").assertExists()
    }

    @Test
    fun seekSliderSendsTheTarget() = runComposeUiTest {
        val player = FakePlayer(ready())
        bar(player)
        onNodeWithContentDescription("Seek").performSemanticsAction(SemanticsActions.SetProgress) { it(120_000f) }
        assertEquals(listOf("seekTo(120000)"), player.calls)
    }

    /** P4-WR-06: with no known duration the elapsed time still runs, no made-up remaining time shows, and no touch can seek. */
    @Test
    fun unknownDurationKeepsTheTimeAndNeverSeeks() {
        for (duration in listOf<Long?>(null, 0L)) runComposeUiTest {
            val player = FakePlayer(PlayerState(PlayerStatus.PLAYING, 600_000, duration, 1.0f, null))
            bar(player)
            onNodeWithText("10:00").assertExists()
            onNode(hasText("−", substring = true) and hasText(":", substring = true)).assertDoesNotExist()
            val slider = onNodeWithContentDescription("Seek")
            slider.assertIsNotEnabled()
            slider.performTouchInput { click(center) }
            slider.performSemanticsAction(SemanticsActions.SetProgress) { it(1f) } // a screen reader's way in: M3 keeps it on a disabled slider
            assertEquals(emptyList(), player.calls, "duration $duration: touching the slider moved playback")
            onNodeWithText("+15 s").performClick() // a skip needs no duration
            assertEquals(listOf("skipBy(15000)"), player.calls)
            // The engine reports the duration later: the whole bar is back.
            player.state.value = PlayerState(PlayerStatus.PLAYING, 600_000, 1_200_000, 1.0f, null)
            waitForIdle()
            onNodeWithText("−10:00").assertExists()
            slider.assertIsEnabled()
        }
    }

    /**
     * 02-18 render backstop finding: at the 400 dp cover (and the ~400 dp detail pane beside the list at 840 dp) the
     * centred skip/play cluster ran under the trailing speed button. No two controls may overlap at any width; the
     * cluster stays centred where it fits (1200 dp).
     */
    @Test
    fun controlsNeverOverlapAndClusterCentresWhenItFits() {
        for (width in listOf(200, 320, 400, 1200)) runSkikoComposeUiTest(Size(width.toFloat(), 300f), Density(1f)) {
            setContent {
                AppTheme(darkTheme = false) {
                    Box(Modifier.requiredSize(width.dp, 300.dp)) { PlayerBar(fixed(ready(speed = 1.75f)), {}, {}, {}, {}, false, {}) }
                }
            }
            val boxes = listOf(
                onNodeWithText("−15 s"), onNodeWithContentDescription("Play"), onNodeWithText("+15 s"),
                onNodeWithContentDescription("Playback speed 1.75×"),
            ).map { it.fetchSemanticsNode().boundsInRoot }
            for (i in boxes.indices) for (j in i + 1 until boxes.size) assertTrue(!boxes[i].overlaps(boxes[j]), "$width dp: controls overlap (${boxes[i]}, ${boxes[j]})")
            for (b in boxes) assertTrue(b.left >= 0f && b.right <= width + 0.5f, "$width dp: a control leaves the bar ($b)")
            if (width == 1200) assertTrue(abs(boxes[1].center.x - width / 2f) <= 1f, "1200 dp: Play is not centred (${boxes[1].center.x})")
        }
    }

    // ---- "Skip silence" (D-18, UI-SPEC Surface 8, E30) ----------------------------------------------------------

    /** The bar with a chip that really switches, in a window [width] dp wide: density 1, so a pixel is a dp. */
    private fun withChip(
        width: Int,
        scale: Float = 1f,
        wide: Boolean = false,
        state: PlayerState = ready(),
        check: ComposeUiTest.(MutableStateFlow<PlayerState>) -> Unit,
    ) = runSkikoComposeUiTest(Size(width.toFloat(), 400f), Density(1f, scale)) {
        val player = MutableStateFlow(state)
        val on = mutableStateOf(false)
        setContent {
            AppTheme(darkTheme = false) {
                WideLetters(wide) {
                    Box(Modifier.requiredSize(width.dp, 400.dp)) {
                        PlayerBar(player, {}, {}, {}, {}, skipSilence = on.value, onSkipSilence = { on.value = it })
                    }
                }
            }
        }
        check(player)
    }

    private fun ComposeUiTest.chip() = onNodeWithText(SKIP)

    private fun SemanticsNodeInteraction.box(): Rect =
        getUnclippedBoundsInRoot().let { Rect(it.left.value, it.top.value, it.right.value, it.bottom.value) }

    /** The rows of a text of 14 sp as it is drawn: a test is told the layout of another font. */
    private fun ComposeUiTest.rowsOf(text: String, scale: Float) =
        onNodeWithText(text, useUnmergedTree = true).box().let { (it.height / (20 * scale)).roundToInt() }

    /** M-03: one tap changes the chip and nothing else on the bar, at any width, and so does the next one. */
    @Test
    fun chipMovesNothing() = inBothLetters { wide ->
        for (width in listOf(280, 360, 520, 752)) for (scale in listOf(1f, 1.3f)) withChip(width, scale, wide) {
            fun places() = listOf(
                onNodeWithContentDescription("Seek"), onNodeWithText("−15 s"), onNodeWithContentDescription("Play"), onNodeWithText("+15 s"),
                chip(), onNodeWithContentDescription("Playback speed 1.0×"),
            ).map { it.box() }
            val off = places()
            chip().assertIsNotSelected().performClick()
            waitForIdle()
            chip().assertIsSelected()
            assertEquals(off, places(), "$width dp x$scale: switching on moved something")
            chip().performClick()
            waitForIdle()
            chip().assertIsNotSelected()
            assertEquals(off, places(), "$width dp x$scale: switching off moved something")
        }
    }

    /**
     * M-05: at 280 dp the chip and the speed stand on one row, 8 dp apart and whole, whatever the speed. They keep the bar's
     * sides of 16 dp; only in wide letters may the chip stand 8 dp in the leading one.
     */
    @Test
    fun groupFitsAt280() = inBothLetters { wide ->
        for (scale in listOf(1f, 1.3f)) for (speed in SPEED_PRESETS) withChip(280, scale, wide, ready(speed = speed)) {
            val what = "280 dp x$scale at ${speedLabel(speed)}"
            for (on in listOf(false, true)) {
                if (on) chip().performClick()
                waitForIdle()
                val c = chip().box()
                val s = onNodeWithContentDescription("Playback speed ${speedLabel(speed)}").box()
                assertEquals(c.center.y, s.center.y, 1f, "$what: one row")
                assertEquals(8f, s.left - c.right, 1f, "$what: 8 dp apart")
                assertTrue(c.left >= if (wide) 8f else 16f, "$what: the chip leaves the bar ($c)")
                assertEquals(264f, s.right, 1f, "$what: the speed keeps the trailing edge")
                assertEquals(1, rowsOf(SKIP, scale), "$what: '$SKIP' is on one row")
                assertEquals(1, rowsOf(speedLabel(speed), scale), "$what: the speed is on one row")
                for (control in listOf(chip(), onNodeWithContentDescription("Playback speed ${speedLabel(speed)}"))) {
                    val target = control.fetchSemanticsNode().touchBoundsInRoot
                    assertTrue(target.width >= 47.5f && target.height >= 47.5f, "$what: a target of $target")
                }
                for (label in listOf(SKIP, speedLabel(speed))) {
                    val text = onNodeWithText(label, useUnmergedTree = true).box()
                    val room = if (label == SKIP) c else s
                    assertTrue(text.left >= room.left + 7.5f && text.right <= room.right - 7.5f, "$what: '$label' $text has no side left in $room")
                }
            }
        }
    }

    /** Beyond the sizes one row is asked for, the speed goes below the chip: nothing is squeezed, cut or lost. */
    @Test
    fun atTheLargestTextTheGroupTakesTwoRows() = inBothLetters { wide ->
        for (width in listOf(280, 360, 752)) withChip(width, 2f, wide, ready(speed = 0.75f)) {
            val boxes = listOf(onNodeWithContentDescription("Play"), chip(), onNodeWithContentDescription("Playback speed 0.75×")).map { it.box() }
            for (i in boxes.indices) for (j in i + 1 until boxes.size) assertTrue(!boxes[i].overlaps(boxes[j]), "$width dp x2: $boxes")
            for (b in boxes) assertTrue(b.left >= 16f && b.right <= width - 15.5f, "$width dp x2: a control leaves the bar ($b)")
            assertEquals(listOf(1, 1), listOf(rowsOf(SKIP, 2f), rowsOf("0.75×", 2f)), "$width dp x2: rows of the labels")
            val label = onNodeWithText(SKIP, useUnmergedTree = true).box()
            assertTrue(label.top >= boxes[1].top + 3.5f && label.bottom <= boxes[1].bottom - 3.5f, "$width dp x2: '$SKIP' $label stands on the border of ${boxes[1]}")
        }
    }

    /** D-18: skipping changes no time that is shown. Elapsed and remaining stay the recording's own, also over a skipped pause. */
    @Test
    fun timesAreRecordingTime() = withChip(360, state = ready(PlayerStatus.PLAYING, position = 65_000)) { player ->
        fun shows(elapsed: String, remaining: String) {
            waitForIdle()
            onNodeWithText(elapsed).assertExists()
            onNodeWithText(remaining).assertExists()
        }
        shows("1:05", "−3:55")
        chip().performClick()
        shows("1:05", "−3:55")
        player.value = ready(PlayerStatus.PLAYING, position = 80_000) // the engine jumped over a pause
        shows("1:20", "−3:40")
        chip().performClick()
        shows("1:20", "−3:40")
    }

    private companion object {
        const val SKIP = "Skip silence"
    }
}
