@file:Suppress("DEPRECATION") // LocalClipboardManager: the only clipboard with a plain-text call in common code

package com.markxailabs.markora.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.fakes.fixed
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.ui.detail.DetailActions
import com.markxailabs.markora.ui.detail.FileDetails
import com.markxailabs.markora.ui.detail.RecordingDetail
import com.markxailabs.markora.ui.detail.formatSize
import com.markxailabs.markora.ui.library.LocalDateText
import com.markxailabs.markora.ui.library.RecordingRowModel
import com.markxailabs.markora.transcript.SttPrice
import com.markxailabs.markora.ui.shell.SystemDateText
import com.markxailabs.markora.ui.transcript.SpeakerLabel
import com.markxailabs.markora.ui.transcript.TranscriptActions
import com.markxailabs.markora.ui.transcript.TranscriptLine
import com.markxailabs.markora.ui.transcript.TranscriptUi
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
                Box(Modifier.requiredSize(600.dp, 700.dp)) { RecordingDetail(row, fixed(PlayerState(status, 60_000, 125_000, 1.0f, null)), actions) }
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

    private val asked = mutableListOf<String>()
    private val went = mutableListOf<Pair<Long, Int?>>()
    private val transcriptActions = TranscriptActions(
        onTranscribe = { id, language -> asked += "$id $language" },
        onGoTo = { line, offset -> went += line.id to offset },
    )

    private fun ComposeUiTest.withTranscript(
        row: RecordingRowModel, ui: () -> TranscriptUi, actions: TranscriptActions = transcriptActions, currentLine: () -> Int? = { null },
        detail: DetailActions = DetailActions(), wide: Boolean = false,
    ) = setContent {
        AppTheme(darkTheme = false) {
            WideLetters(wide) {
                CompositionLocalProvider(LocalDateText provides SystemDateText) {
                    Box(Modifier.requiredSize(600.dp, 700.dp)) {
                        RecordingDetail(
                            row, fixed(PlayerState(PlayerStatus.PAUSED, 0, row.durationMs, 1.0f, null)), detail,
                            transcript = ui(), currentLine = currentLine(), transcriptActions = actions,
                        )
                    }
                }
            }
        }
    }

    /** D-05, D-14: money is spent by one deliberate act, after a sentence that names the cost. */
    @Test
    fun confirmNamesTheCost() = runSkikoComposeUiTest(Size(800f, 800f), Density(1f)) {
        withTranscript(safe.copy(durationMs = 1_800_000), { TranscriptUi.Empty })
        onNodeWithText("Not transcribed").assertExists()
        fun ask() = onNodeWithText("Transcribe…").performClick()

        ask()
        onNodeWithText("Transcribe this recording").assertExists()
        onNodeWithText("Your edits", substring = true).assertDoesNotExist() // there is nothing yet that could be kept
        onNodeWithText("30 min, about US$0.16. Your Deepgram account is charged, or its free credit is used.").assertExists()
        waitForIdle()
        onNodeWithText("Don't transcribe").assertIsFocused()
        onNodeWithText("Don't transcribe").performClick()
        onNodeWithText("Transcribe this recording").assertDoesNotExist()
        assertEquals(emptyList(), asked, "the safe act asks for nothing")

        ask()
        assertEquals(emptyList(), asked, "opening the dialog asks for nothing")
        onNodeWithText("Transcribe recording").performClick()
        onNodeWithText("Transcribe this recording").assertDoesNotExist()
        assertEquals(listOf("r multi"), asked)
    }

    /** Under a dollar to the cent, from a dollar on to ten cents, never "free"; an unknown length is said, not guessed. */
    @Test
    fun theCostSentenceAtEveryLength() {
        assertEquals(listOf(312_000L, 156_000L, 174L), listOf(3_600_000L, 1_800_000L, 2_002L).map { SttPrice.microUsd(it, "multi") })
        assertEquals(listOf(258_000L, 143L), listOf(3_600_000L, 2_002L).map { SttPrice.microUsd(it, "hi") })
        val charge = "Your Deepgram account is charged, or its free credit is used."
        val cases = listOf(
            2_002L to "2 s, about US$0.01. $charge",
            11_490_000L to "3 h 11 min, about US$1.00. $charge", // 99.58 cents
            108_000_000L to "30 h 00 min, about US$9.70. $charge", // 33 parts: 32 overlaps of 2 minutes are sent, and paid for, twice
            null to "The length of this recording isn't known, so the cost can't be estimated. $charge",
        )
        for ((ms, sentence) in cases) runSkikoComposeUiTest(Size(800f, 800f), Density(1f)) {
            withTranscript(safe.copy(durationMs = ms), { TranscriptUi.Empty })
            onNodeWithText("Transcribe…").performClick()
            onNodeWithText(sentence).assertExists()
        }
    }

    /** No act behind it, or no audio here to send: no button (a control is never drawn before its act). */
    @Test
    fun nothingToTranscribeMeansNoButton() {
        val cases = listOf(safe to TranscriptActions(), safe.copy(vaultState = VaultState.DOWNLOADING, verifiedAtMs = null) to transcriptActions)
        for ((row, actions) in cases) runSkikoComposeUiTest(Size(800f, 800f), Density(1f)) {
            withTranscript(row, { TranscriptUi.Empty }, actions)
            onNodeWithText("Standup").assertExists()
            onNodeWithText("Transcribe…").assertDoesNotExist()
        }
    }

    private val line = TranscriptLine(1, 0, 4_000, "s1", "Good morning", edited = false)
    private val spoken = TranscriptUi.Loaded(
        "r",
        listOf(line, line.copy(id = 2, startMs = 5_000, text = "नमस्ते everyone"), line.copy(id = 3, startMs = 65_000, speakerId = "s2", text = "Hello")),
        listOf(SpeakerLabel("s1", "Speaker 1"), SpeakerLabel("s2", "Asha")),
    )

    /** D-02, D-12: a second transcript is asked for in one place, in the dialog of the first one, and says what stays. */
    @Test
    fun transcribeAgainIsInTheOverflow() = inBothLetters { wide ->
        asked.clear()
        val none = listOf(TranscriptUi.Empty, TranscriptUi.Loading, TranscriptUi.Waiting, TranscriptUi.Unreadable)
        for (ui in none) runSkikoComposeUiTest(Size(800f, 800f), Density(1f)) {
            withTranscript(safe, { ui }, detail = DetailActions(onRename = {}), wide = wide)
            onNodeWithContentDescription("Recording options").performClick()
            onNodeWithText("Rename").assertExists()
            onNodeWithText("Transcribe again…").assertDoesNotExist()
        }
        runSkikoComposeUiTest(Size(800f, 800f), Density(1f)) { itAsksForTheSecondOne(wide) }
    }

    private fun ComposeUiTest.itAsksForTheSecondOne(wide: Boolean) {
        withTranscript(safe.copy(durationMs = 1_800_000), { spoken }, detail = DetailActions(onRename = {}, onFileDetails = { null }), wide = wide)
        fun menu() = onNodeWithContentDescription("Recording options").performClick()
        menu()
        val items = listOf("Transcribe again…", "Rename", "Move to folder…", "Show file details")
        val tops = items.map { onNodeWithText(it).getUnclippedBoundsInRoot().top }
        assertEquals(tops.sorted(), tops, "the order of the UI-SPEC")
        onNodeWithText("Transcribe again…").performClick()
        onNodeWithText("Rename").assertDoesNotExist()
        assertEquals(2, onAllNodesWithText("Transcribe again").fetchSemanticsNodes().size, "the title and the act")
        onNodeWithText("Transcribe this recording").assertDoesNotExist()
        onNodeWithText("Your edits are kept. Speaker names are kept for every voice the app finds again. Any other voice gets a number, like Speaker 2.").assertExists()
        onNodeWithText("30 min, about US$0.16. Your Deepgram account is charged, or its free credit is used.").assertExists()
        waitForIdle()
        onNodeWithText("Keep this transcript").assertIsFocused()
        onNodeWithText("Keep this transcript").performClick()
        onNodeWithText("Keep this transcript").assertDoesNotExist()
        assertEquals(emptyList(), asked)

        menu()
        onNodeWithText("Transcribe again…").performClick()
        onNodeWithText("Hindi").performClick()
        onNode(hasText("Transcribe again") and hasClickAction()).performClick()
        onNodeWithText("Keep this transcript").assertDoesNotExist()
        assertEquals(listOf("r hi"), asked)
    }

    /** No act behind it, or no audio here to send: the item is not there, with or without a transcript. */
    @Test
    fun nothingToSendMeansNoSecondTranscript() = inBothLetters { wide ->
        val cases = listOf(safe to TranscriptActions(), safe.copy(vaultState = VaultState.MISSING, verifiedAtMs = null) to transcriptActions)
        for ((row, actions) in cases) runSkikoComposeUiTest(Size(800f, 800f), Density(1f)) {
            withTranscript(row, { spoken }, actions, detail = DetailActions(onRename = {}), wide = wide)
            onNodeWithContentDescription("Recording options").performClick()
            onNodeWithText("Rename").assertExists()
            onNodeWithText("Transcribe again…").assertDoesNotExist()
        }
    }

    /** D-15: from asking to reading. Speaker, time and text of each line; a speaker is named when it changes. */
    @Test
    fun linesReplaceTheButton() = runSkikoComposeUiTest(Size(800f, 800f), Density(1f)) {
        var ui by mutableStateOf<TranscriptUi>(TranscriptUi.Empty)
        var current by mutableStateOf<Int?>(null)
        withTranscript(safe, { ui }, currentLine = { current })
        onNodeWithText("Transcribe…").assertExists()

        ui = TranscriptUi.Waiting
        onNodeWithText("Transcribing").assertExists()
        onNodeWithText("The transcript appears here when it's done. You can listen meanwhile.").assertExists()
        onNodeWithText("Transcribe…").assertDoesNotExist()

        ui = spoken
        onNodeWithText("Transcribing").assertDoesNotExist()
        onNodeWithText("Transcribe…").assertDoesNotExist()
        onNodeWithText("Standup").assertExists() // one list: the title is still its first item
        fun texts(of: String) = onAllNodesWithText(of, useUnmergedTree = true).fetchSemanticsNodes().size
        for (text in listOf("Good morning", "नमस्ते everyone", "Hello", "0:05", "1:05")) assertEquals(1, texts(text), text)
        assertEquals(listOf(1, 1), listOf(texts("Speaker 1"), texts("Asha")), "once per turn, not once per line")

        onNode(hasStateDescription("Current line")).assertDoesNotExist()
        current = 1
        onNode(hasStateDescription("Current line")).assert(hasText("नमस्ते everyone"))
    }

    /** The two ends that are not lines: a run without a word, and a database that cannot be read. Neither offers to pay again. */
    @Test
    fun noWordsAndNoAnswerSaySo() = runSkikoComposeUiTest(Size(800f, 800f), Density(1f)) {
        var ui by mutableStateOf<TranscriptUi>(TranscriptUi.Loaded("r", emptyList(), emptyList()))
        withTranscript(safe, { ui })
        onNodeWithText("No speech found").assertExists()
        ui = TranscriptUi.Unreadable
        onNodeWithText("Couldn't open this transcript").assertExists()
        ui = TranscriptUi.Loading
        onNodeWithText("Not transcribed").assertDoesNotExist()
        onNodeWithText("Transcribe…").assertDoesNotExist()
    }

    /** A line is a target only where the audio can be played; the text shows either way. */
    @Test
    fun linesArePlainTextWhereTheAudioCannotPlay() {
        for (state in listOf(VaultState.SAFE, VaultState.CANT_PLAY_HERE, VaultState.MISSING)) runSkikoComposeUiTest(Size(800f, 800f), Density(1f)) {
            went.clear()
            withTranscript(safe.copy(vaultState = state), { spoken })
            onNodeWithText("Hello", useUnmergedTree = true).performTouchInput { click(Offset(2f, 10f)) }
            waitForIdle()
            assertEquals(if (state == VaultState.SAFE) listOf<Pair<Long, Int?>>(3L to 0) else emptyList(), went, "$state")
        }
    }

    @Test
    fun sizesReadInTheUnitThatFits() {
        assertEquals(
            listOf("0 KB", "1 KB", "999 KB", "1.0 MB", "4.2 MB", "123.0 MB", "1.5 GB"),
            listOf(0L, 200L, 1_022_976L, 1_048_576L, 4_404_019L, 128_974_848L, 1_610_612_736L).map(::formatSize),
        )
    }
}
