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
import com.markxailabs.markora.ui.player.PlayerBar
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
        val items = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)).fetchSemanticsNodes()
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
                    Box(Modifier.requiredSize(width.dp, 300.dp)) { PlayerBar(fixed(ready(speed = 1.75f)), {}, {}, {}, {}) }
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
}
