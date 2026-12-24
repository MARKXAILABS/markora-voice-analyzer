@file:Suppress("DEPRECATION") // LocalClipboardManager: the only clipboard with a plain-text call in common code

package com.markxailabs.markora.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.ui.detail.DetailActions
import com.markxailabs.markora.ui.detail.FileDetails
import com.markxailabs.markora.ui.detail.RecordingDetail
import com.markxailabs.markora.ui.detail.formatSize
import com.markxailabs.markora.ui.library.LocalDateText
import com.markxailabs.markora.ui.library.RecordingRowModel
import com.markxailabs.markora.ui.shell.SystemDateText
import com.markxailabs.markora.vault.VaultState
import kotlin.test.Test
import kotlin.test.assertEquals

/** P4-WR-10: the two parts of the UI-SPEC recording detail that were missing (file details, Mac keys). */
@OptIn(ExperimentalTestApi::class)
class RecordingDetailUiTest {
    private val safe = RecordingRowModel(
        "r", "Standup", 1_764_000_000_000L, 125_000L, SourceKind.PLAUD, VaultState.SAFE, null, remoteGone = false, folderId = null,
        verifiedAtMs = 1_764_000_100_000L,
    )
    private val copied = mutableListOf<String>()
    private val clipboard = object : ClipboardManager {
        override fun setText(annotatedString: AnnotatedString) { copied += annotatedString.text }
        override fun getText(): AnnotatedString? = null
    }

    private fun ComposeUiTest.detail(row: RecordingRowModel, actions: DetailActions, status: PlayerStatus = PlayerStatus.PAUSED) = setContent {
        AppTheme(darkTheme = false) {
            CompositionLocalProvider(LocalDateText provides SystemDateText, LocalClipboardManager provides clipboard) {
                Box(Modifier.requiredSize(600.dp, 700.dp)) { RecordingDetail(row, PlayerState(status, 60_000, 125_000, 1.0f, null), actions) }
            }
        }
    }

    @Test
    fun fileDetailsShowFormatSizeAndAShortHashThatCopiesWhole() = runSkikoComposeUiTest(Size(800f, 800f), Density(1f)) {
        val sha = "0123456789abcdef".repeat(4)
        detail(safe, DetailActions(onRename = {}, onFileDetails = { FileDetails("ogg", 4_404_019, sha) }))
        onNodeWithContentDescription("Recording options").performClick()
        onNodeWithText("Show file details").performClick()
        onNodeWithText("File details").assertExists()
        onNodeWithText("OGG", substring = true).assertExists()
        onNodeWithText("4.2 MB", substring = true).assertExists()
        onNodeWithText("0123456789ab").assertExists() // the first 12 characters, no more
        onNodeWithText("0123456789abc", substring = true).assertDoesNotExist()
        onNodeWithText("Copy hash").performClick()
        assertEquals(listOf(sha), copied)
        onNodeWithText("Close details").performClick()
        onNodeWithText("File details").assertDoesNotExist()
    }

    /** No file here, or no host act behind it: no menu item (a control is never drawn before its act). */
    @Test
    fun noFileMeansNoFileDetails() {
        val cases = listOf(
            safe.copy(vaultState = VaultState.DOWNLOADING, verifiedAtMs = null) to DetailActions(onRename = {}, onFileDetails = { null }),
            safe to DetailActions(onRename = {}),
        )
        for ((row, actions) in cases) runSkikoComposeUiTest(Size(800f, 800f), Density(1f)) {
            detail(row, actions)
            onNodeWithContentDescription("Recording options").performClick()
            onNodeWithText("Rename").assertExists()
            onNodeWithText("Show file details").assertDoesNotExist()
        }
    }

    private class Keys {
        val calls = mutableListOf<String>()
        val actions = DetailActions(onPlayPause = { calls += "playPause" }, onSkip = { calls += "skip($it)" }, onRename = {})
    }

    /** UI-SPEC "Mac keys when the detail has focus": Space = play/pause, left / right = -15 s / +15 s. A click focuses it. */
    @Test
    fun keysControlPlaybackOnceTheDetailHasFocus() = runSkikoComposeUiTest(Size(800f, 800f), Density(1f)) {
        val k = Keys()
        detail(safe, k.actions, PlayerStatus.PLAYING)
        onRoot().performKeyInput { pressKey(Key.Spacebar); pressKey(Key.DirectionLeft) }
        assertEquals(emptyList(), k.calls, "keys act only while the detail has focus")
        onNodeWithText("Standup").performMouseInput { click() }
        onRoot().performKeyInput { pressKey(Key.Spacebar); pressKey(Key.DirectionLeft); pressKey(Key.DirectionRight) }
        assertEquals(listOf("playPause", "skip(-15000)", "skip(15000)"), k.calls)
        k.calls.clear()
        onRoot().performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(Key.DirectionLeft) } }
        assertEquals(emptyList(), k.calls, "a shortcut is not a player key")
        onRoot().performKeyInput { keyDown(Key.Spacebar); advanceEventTime(2_000); keyUp(Key.Spacebar) } // held: the system repeats the key
        assertEquals(listOf("playPause"), k.calls)
    }

    /** Clicking Play with the mouse leaves the keys working, and one Space is one act. */
    @Test
    fun keysWorkAfterClickingPlay() = runSkikoComposeUiTest(Size(800f, 800f), Density(1f)) {
        val k = Keys()
        detail(safe, k.actions)
        onNodeWithContentDescription("Play").performMouseInput { click() }
        onNodeWithText("Standup").performKeyInput { pressKey(Key.Spacebar); pressKey(Key.DirectionRight) }
        assertEquals(listOf("playPause", "playPause", "skip(15000)"), k.calls)
    }

    /** Without a mouse: Tab stops at the detail first, then moves on to its buttons, which keep their own Space. */
    @Test
    fun tabReachesTheDetailAndThenItsButtons() = runSkikoComposeUiTest(Size(800f, 800f), Density(1f)) {
        val k = Keys()
        detail(safe, k.actions)
        onRoot().performKeyInput { pressKey(Key.Tab); pressKey(Key.Spacebar) }
        assertEquals(listOf("playPause"), k.calls)
        onRoot().performKeyInput { pressKey(Key.Tab); pressKey(Key.Spacebar) } // Recording options
        onNodeWithText("Rename").assertExists()
        assertEquals(listOf("playPause"), k.calls)
    }

    /** Behind the status card there is nothing to play, so the keys do nothing. */
    @Test
    fun noKeysWithoutAPlayer() = runSkikoComposeUiTest(Size(800f, 800f), Density(1f)) {
        val k = Keys()
        detail(safe.copy(vaultState = VaultState.DOWNLOADING), k.actions)
        onNodeWithText("Standup").performMouseInput { click() }
        onRoot().performKeyInput { pressKey(Key.Spacebar); pressKey(Key.DirectionRight) }
        assertEquals(emptyList(), k.calls)
    }

    /** Typing a title with spaces must never reach the player. */
    @Test
    fun typingInADialogNeverPlays() = runSkikoComposeUiTest(Size(800f, 800f), Density(1f)) {
        val k = Keys()
        detail(safe, k.actions)
        onNodeWithText("Standup").performMouseInput { click() }
        onNodeWithContentDescription("Recording options").performClick()
        onNodeWithText("Rename").performClick()
        onNode(hasSetTextAction()).performKeyInput { pressKey(Key.Spacebar); pressKey(Key.DirectionLeft) }
        assertEquals(emptyList(), k.calls)
    }

    @Test
    fun sizesReadInTheUnitThatFits() {
        assertEquals(
            listOf("0 KB", "1 KB", "999 KB", "1.0 MB", "4.2 MB", "123.0 MB", "1.5 GB"),
            listOf(0L, 200L, 1_022_976L, 1_048_576L, 4_404_019L, 128_974_848L, 1_610_612_736L).map(::formatSize),
        )
    }
}
