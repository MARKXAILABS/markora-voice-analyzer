package com.markxailabs.markora.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.fakes.fixed
import com.markxailabs.markora.player.PlayerError
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.ui.detail.statusCardCopy
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.ui.detail.DETAIL_TITLE_TAG
import com.markxailabs.markora.ui.detail.DetailActions
import com.markxailabs.markora.ui.detail.RecordingDetail
import com.markxailabs.markora.ui.detail.STATUS_CARD_TAG
import com.markxailabs.markora.ui.library.ImportNotice
import com.markxailabs.markora.ui.library.LIBRARY_LIST_TAG
import com.markxailabs.markora.ui.library.LibraryActions
import com.markxailabs.markora.ui.library.LibraryEmpty
import com.markxailabs.markora.ui.library.LibraryScreen
import com.markxailabs.markora.ui.library.LibraryUiState
import com.markxailabs.markora.ui.library.LocalDateText
import com.markxailabs.markora.ui.library.RecordingRowModel
import com.markxailabs.markora.ui.library.RefusedFile
import com.markxailabs.markora.ui.shell.SystemDateText
import com.markxailabs.markora.vault.VaultState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** E1 / E6 / E9 states of the stateless library and detail panes (UI-SPEC UI Considerations, Copywriting). */
@OptIn(ExperimentalTestApi::class)
class LibraryScreenUiTest {
    // The test window holds the largest frame (1000 x 880 dp at density 1), so nothing is placed off-root.
    private val WINDOW = Size(1280f, 1000f)

    private fun row(
        id: String,
        state: VaultState = VaultState.SAFE,
        title: String = "Recording $id",
        source: SourceKind = SourceKind.PLAUD,
        pct: Int? = null,
    ) = RecordingRowModel(id, title, 1_764_000_000_000L, 125_000L, source, state, pct, remoteGone = false, folderId = null)

    private fun ComposeUiTest.frame(width: Int = 400, height: Int = 880, content: @Composable () -> Unit) = setContent {
        AppTheme(darkTheme = false) {
            CompositionLocalProvider(LocalDateText provides SystemDateText) {
                Box(Modifier.requiredSize(width.dp, height.dp)) { content() }
            }
        }
    }

    private fun ComposeUiTest.screen(state: LibraryUiState, actions: LibraryActions = LibraryActions(), notices: MutableSharedFlow<ImportNotice>? = null) =
        frame { LibraryScreen(state, actions, compact = true, importNotices = notices ?: MutableSharedFlow()) }

    private fun ComposeUiTest.detail(row: RecordingRowModel?, player: PlayerState = idle(), width: Int = 1000) =
        frame(width = width) { RecordingDetail(row, fixed(player), DetailActions()) }

    private fun idle(status: PlayerStatus = PlayerStatus.IDLE) = PlayerState(status, 0, 125_000, 1.0f, null)

    private fun SemanticsNodeInteraction.layout(): TextLayoutResult {
        val out = mutableListOf<TextLayoutResult>()
        fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(out)
        return out.single()
    }

    /** Every text and description on screen, dialogs included, unmerged. */
    private fun ComposeUiTest.allText(): String = onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().joinToString("\n") { root ->
        fun walk(n: androidx.compose.ui.semantics.SemanticsNode): List<String> = n.config.map { "${it.value}" } + n.children.flatMap(::walk)
        walk(root).joinToString("\n")
    }

    // ---- E1 empty -------------------------------------------------------------------------------------------

    @Test
    fun emptyNoRecordings() = runSkikoComposeUiTest(WINDOW, Density(1f)) {
        var connect = 0
        screen(LibraryUiState(emptyList()), LibraryActions(onConnectPlaud = { connect++ }))
        onNodeWithText("No recordings yet").assertExists()
        onNodeWithText("Connect your Plaud account to bring in your recordings, or use Import to add an audio file.").assertExists()
        onNodeWithText("Connect Plaud").performClick()
        assertEquals(1, connect)
    }

    @Test
    fun emptyFolderAndEmptyFilter() = runSkikoComposeUiTest(WINDOW, Density(1f)) {
        var clear = 0
        var ui by mutableStateOf(LibraryUiState(emptyList(), empty = LibraryEmpty.FOLDER_EMPTY))
        frame { LibraryScreen(ui, LibraryActions(onClearFilters = { clear++ }), compact = true) }
        onNodeWithText("This folder is empty").assertExists()
        onNodeWithText("Move recordings here from a recording's menu.").assertExists()
        onNodeWithText("Clear filters").assertDoesNotExist()
        ui = LibraryUiState(emptyList(), empty = LibraryEmpty.FILTERED_EMPTY)
        waitForIdle()
        onNodeWithText("No recordings match these filters").assertExists()
        onNodeWithText("Remove a filter to see more.").assertExists()
        onNodeWithText("Clear filters").performClick()
        assertEquals(1, clear)
    }

    // ---- E1 loading -----------------------------------------------------------------------------------------

    @Test
    fun firstSyncShowsStripSpinner() = runSkikoComposeUiTest(WINDOW, Density(1f)) {
        screen(LibraryUiState(emptyList(), syncing = true, empty = LibraryEmpty.FIRST_SYNC))
        onNodeWithText("Syncing…").assertExists()
        onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)).assertExists()
        onNodeWithText("Bringing in your recordings").assertExists()
        onNodeWithText("Sync now").assertExists()
    }

    @Test
    fun downloadingRowShowsPercentAndBar() = runSkikoComposeUiTest(WINDOW, Density(1f)) {
        screen(LibraryUiState(listOf(row("a", VaultState.DOWNLOADING, pct = 42))))
        onNodeWithContentDescription("Downloading 42%").assertExists()
        onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(0.42f, 0f..1f))).assertExists()
    }

    // ---- E1 error / partial ---------------------------------------------------------------------------------

    @Test
    fun errorRowsOfferTheirRecovery() = runSkikoComposeUiTest(WINDOW, Density(1f)) {
        val retried = mutableListOf<String>()
        screen(
            LibraryUiState(
                listOf(
                    row("n", VaultState.NEEDS_ATTENTION),
                    row("d", VaultState.DAMAGED),
                    row("m", VaultState.MISSING),
                    row("i", VaultState.DAMAGED, source = SourceKind.IMPORT),
                ),
            ),
            LibraryActions(onRetry = { retried += it }),
        )
        onNodeWithContentDescription("Needs attention").assertExists()
        onNodeWithContentDescription("Missing").assertExists()
        assertEquals(2, onAllNodes(hasContentDescription("Damaged")).fetchSemanticsNodes().size)
        onNodeWithText("Retry download").performClick()
        // Plaud damaged + Plaud missing offer it; the imported damaged copy has no download to repeat.
        val again = onAllNodesWithText("Download audio again")
        assertEquals(2, again.fetchSemanticsNodes().size)
        again[0].performClick()
        again[1].performClick()
        assertEquals(listOf("n", "d", "m"), retried)
        val text = allText()
        for (raw in listOf("VERIFY_FAILED", "HTTP_", "Exception", "errorKind")) assertTrue(raw !in text, "raw error text: $raw")
    }

    @Test
    fun partialRowsShowTheirWordAndNoPlay() = runSkikoComposeUiTest(WINDOW, Density(1f)) {
        screen(LibraryUiState(listOf(row("w", VaultState.WAITING), row("v", VaultState.VERIFYING), row("p", VaultState.WAITING_FOR_PLAUD))))
        onNodeWithContentDescription("Waiting").assertExists()
        onNodeWithContentDescription("Verifying").assertExists()
        onNodeWithContentDescription("Waiting for Plaud").assertExists()
        onNodeWithContentDescription("Play").assertDoesNotExist()
    }

    @Test
    fun notSafeDetailHasNoPlayer() = runSkikoComposeUiTest(WINDOW, Density(1f)) {
        detail(row("w", VaultState.DOWNLOADING, pct = 10))
        onNodeWithTag(STATUS_CARD_TAG).assertExists()
        onNodeWithText("Not on this device yet").assertExists()
        onNodeWithText("Downloading 10%. It plays once it's downloaded and verified.").assertExists()
        onNodeWithContentDescription("Play").assertDoesNotExist()
        onNodeWithContentDescription("Seek").assertDoesNotExist()
    }

    // ---- E1 overflow ----------------------------------------------------------------------------------------

    @Test
    fun fiveHundredRowsScrollLazilyAndTitlesEllipsize() = runSkikoComposeUiTest(WINDOW, Density(1f)) {
        val long = "A very long recording title that keeps going well past the width of the cover screen, again and again"
        val rows = List(500) { i -> row("r%03d".format(i), title = if (i == 0) long else "Recording $i") }
        screen(LibraryUiState(rows))
        val composed = onAllNodes(hasClickAction() and hasContentDescription("Recording ", substring = true)).fetchSemanticsNodes().size
        assertTrue(composed in 1..40, "a lazy list composes only what fits; composed $composed of 500")
        val title = onNode(hasText(long), useUnmergedTree = true)
        assertEquals(1, title.layout().lineCount)
        assertTrue(title.layout().isLineEllipsized(0), "the title ellipsizes on one line")
        onNodeWithTag(LIBRARY_LIST_TAG).performScrollToIndex(499)
        onNode(hasText("Recording 499"), useUnmergedTree = true).assertExists()
    }

    // ---- E6 -------------------------------------------------------------------------------------------------

    @Test
    fun nothingSelectedSaysSoWithNoButton() = runSkikoComposeUiTest(WINDOW, Density(1f)) {
        detail(null)
        onNodeWithText("Select a recording to play it.").assertExists()
        assertEquals(0, onAllNodes(hasClickAction()).fetchSemanticsNodes().size)
    }

    @Test
    fun loadingShowsSpinnerInThePlayFace() = runSkikoComposeUiTest(WINDOW, Density(1f)) {
        detail(row("s"), idle(PlayerStatus.LOADING))
        onNodeWithContentDescription("Loading").assertExists()
        onNodeWithContentDescription("Play").assertDoesNotExist()
        onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)).assertExists()
    }

    @Test
    fun unplayableReplacesThePlayerWithTheStatusCard() = runSkikoComposeUiTest(WINDOW, Density(1f)) {
        detail(row("u", VaultState.CANT_PLAY_HERE))
        onNodeWithTag(STATUS_CARD_TAG).assertExists()
        onNodeWithText("Can't play this format on this device").assertExists()
        onNodeWithText(
            "The file is safe and kept exactly as it arrived. Open the recording on your other device, or import an m4a, mp3, wav, ogg or opus copy.",
        ).assertExists()
        onNodeWithContentDescription("Safe").assertExists() // the detail still says Safe
        onNodeWithContentDescription("Play").assertDoesNotExist()
        onNodeWithContentDescription("Seek").assertDoesNotExist()
    }

    @Test
    fun playbackErrorOffersRetryPlayback() = runSkikoComposeUiTest(WINDOW, Density(1f)) {
        detail(row("e"), PlayerState(PlayerStatus.ERROR, 0, 125_000, 1.0f, com.markxailabs.markora.player.PlayerError.DECODE_FAILED))
        onNodeWithText("Couldn't play this recording").assertExists()
        onNodeWithText("Retry playback").assertExists()
        onNodeWithContentDescription("Play").assertDoesNotExist()
    }

    /** P4-WR-02: each playback failure on safe audio gets the UI-SPEC card for its own reason, not one shared text. */
    @Test
    fun aFormatThisDeviceCannotPlaySaysSoAndOffersNoRetry() = runSkikoComposeUiTest(WINDOW, Density(1f)) {
        detail(row("f"), PlayerState(PlayerStatus.ERROR, 0, 125_000, 1.0f, PlayerError.UNSUPPORTED_FORMAT))
        onNodeWithText("Can't play this format on this device").assertExists()
        onNodeWithText(
            "The file is safe and kept exactly as it arrived. Open the recording on your other device, or import an m4a, mp3, wav, ogg or opus copy.",
        ).assertExists()
        onNodeWithContentDescription("Safe").assertExists()
        onNodeWithText("Retry playback").assertDoesNotExist()
        onNodeWithText("Couldn't play this recording").assertDoesNotExist()
    }

    @Test
    fun aMissingFileIsNeverCalledSafeByTheCard() {
        val body = mapOf(SourceKind.PLAUD to "It will download again on the next sync.", SourceKind.IMPORT to "Import the original file again.")
        for ((source, copy) in body) runSkikoComposeUiTest(WINDOW, Density(1f)) {
            detail(row("m").copy(source = source), PlayerState(PlayerStatus.ERROR, 0, 125_000, 1.0f, PlayerError.FILE_MISSING))
            onNodeWithText("Audio file missing on this device").assertExists()
            onNodeWithText(copy).assertExists()
            onNodeWithText("The file itself is safe", substring = true).assertDoesNotExist()
            onNodeWithContentDescription("Missing").assertExists() // the badge agrees with the card
            onNodeWithContentDescription("Safe").assertDoesNotExist()
            onNodeWithText("Retry playback").assertExists() // the way back once the file is here again
        }
    }

    @Test
    fun otherPlaybackFailuresKeepTheRetryCard() {
        for (e in listOf(PlayerError.DECODE_FAILED, PlayerError.OUTPUT_UNAVAILABLE, null)) {
            val card = statusCardCopy(row("e"), PlayerState(PlayerStatus.ERROR, 0, 125_000, 1.0f, e))
            assertEquals("Couldn't play this recording" to "Retry playback", card?.headline to card?.action, "$e")
        }
    }

    @Test
    fun longDetailTitleStopsAtThreeLines() = runSkikoComposeUiTest(WINDOW, Density(1f)) {
        val long = List(40) { "word$it" }.joinToString(" ")
        detail(row("t", title = long), width = 400)
        val layout = onNodeWithTag(DETAIL_TITLE_TAG, useUnmergedTree = true).layout()
        assertEquals(3, layout.lineCount)
        assertTrue(layout.isLineEllipsized(2), "the third line ends in an ellipsis")
    }

    // ---- E9 -------------------------------------------------------------------------------------------------

    @Test
    fun oneSnackbarPerImportBatchAndRefusedList() = runSkikoComposeUiTest(WINDOW, Density(1f)) {
        val notices = MutableSharedFlow<ImportNotice>(extraBufferCapacity = 4)
        screen(LibraryUiState(listOf(row("a"))), notices = notices)
        waitForIdle()
        notices.tryEmit(
            ImportNotice(
                total = 3, imported = 2, alreadyInLibrary = 0, title = null, recordingId = null,
                refused = listOf(RefusedFile("notes", "Not a supported audio format (m4a, mp3, wav, ogg, opus).")),
            ),
        )
        notices.tryEmit(ImportNotice(total = 1, imported = 1, alreadyInLibrary = 0, title = "Second", recordingId = "a", refused = emptyList()))
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Imported 2 of 3. 1 couldn't be imported.").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Imported \"Second\".").assertDoesNotExist() // one batch, one snackbar, one at a time
        onNodeWithText("Show refused files").performClick()
        onNodeWithText("Refused files").assertExists()
        onNodeWithText("notes").assertExists()
        onNodeWithText("Not a supported audio format (m4a, mp3, wav, ogg, opus).").assertExists()
        onNodeWithText("Close list").performClick()
        onNodeWithText("Refused files").assertDoesNotExist()
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Imported \"Second\".").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Show recording").assertExists()
    }

    // ---- D-13 -----------------------------------------------------------------------------------------------

    /** Every state reads as glyph + word at rest: the word is text on its own node, never left to hue (D-13). */
    @Test
    fun noHueOnlyStates() = runSkikoComposeUiTest(WINDOW, Density(1f)) {
        val rows = VaultState.entries.map { s -> row(s.name, s, pct = if (s == VaultState.DOWNLOADING) 42 else null) }
        screen(LibraryUiState(rows))
        for (r in rows) {
            val word = vaultStateWord(r.vaultState, r.progressPct)
            onNodeWithTag(LIBRARY_LIST_TAG).performScrollToIndex(rows.indexOf(r))
            onNode(hasContentDescription(word) and hasText(word)).assertExists()
            onNode(hasClickAction() and hasContentDescription("${r.title}, ", substring = true))
                .assert(SemanticsMatcher("summary ends with the state word") { n ->
                    n.config[androidx.compose.ui.semantics.SemanticsProperties.ContentDescription].any { it.endsWith(", $word") }
                })
        }
    }
}
