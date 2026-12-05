package com.markxailabs.markora.ui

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
import com.markxailabs.markora.fakes.FakePlayer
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
                state = s,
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
}
