package com.markxailabs.markora.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.fakes.fixed
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.settings.Provider
import com.markxailabs.markora.ui.detail.DetailActions
import com.markxailabs.markora.ui.detail.RecordingDetail
import com.markxailabs.markora.app.AlertKind
import com.markxailabs.markora.app.AppAlert
import com.markxailabs.markora.app.backlogOf
import com.markxailabs.markora.ui.library.LibraryActions
import com.markxailabs.markora.ui.library.LibraryScreen
import com.markxailabs.markora.ui.library.LibraryUiState
import com.markxailabs.markora.ui.library.LocalDateText
import com.markxailabs.markora.ui.library.RecordingRowModel
import com.markxailabs.markora.ui.settings.AccountRow
import com.markxailabs.markora.ui.settings.AccountState
import com.markxailabs.markora.ui.settings.KeyStatus
import com.markxailabs.markora.ui.settings.KeyStatusKind
import com.markxailabs.markora.ui.settings.ProviderKeyRow
import com.markxailabs.markora.ui.settings.SettingsActions
import com.markxailabs.markora.ui.settings.SettingsScreen
import com.markxailabs.markora.ui.settings.SettingsUiState
import com.markxailabs.markora.ui.settings.DriveRowState
import com.markxailabs.markora.ui.shell.SystemDateText
import com.markxailabs.markora.ui.transcript.TranscriptActions
import com.markxailabs.markora.vault.VaultState
import java.nio.file.Paths
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * WINDOWS #5 (UI-SPEC "Destructive and reversible confirmations", buttons "default focus first"): every confirm
 * dialog opens with keyboard focus on its safe button, so Enter or Space right after opening never destroys.
 * The census pins how many confirm dialogs exist and that every one goes through the shared [ConfirmDialog].
 */
@OptIn(ExperimentalTestApi::class)
class ConfirmDialogFocusTest {
    private val clock = TestClock()

    /** The screen a confirm dialog is opened on. */
    private enum class Host { SETTINGS, DETAIL, LIBRARY }

    /** One entry per confirm dialog in the app: how to open it, its title, its safe and its other label (the act that destroys or costs money), and where. */
    private class Confirm(val open: String, val title: String, val safe: String, val destructive: String, val host: Host = Host.SETTINGS)

    private val confirms = listOf(
        Confirm("Remove key", "Remove Deepgram key?", "Keep key", "Remove key"),
        Confirm("Disconnect Plaud", "Disconnect Plaud?", "Stay connected", "Disconnect Plaud"),
        Confirm("Disconnect Drive", "Disconnect Google Drive?", "Keep Drive connected", "Disconnect Drive"),
        Confirm("Transcribe…", "Transcribe this recording", "Don't transcribe", "Transcribe recording", Host.DETAIL),
        Confirm("Transcribe all…", "Transcribe 21 recordings?", "Don't transcribe", "Transcribe 21 recordings", Host.LIBRARY),
    )

    @Composable
    private fun Settings() = SettingsScreen(
        SettingsUiState(
            plaud = AccountRow(AccountState.CONNECTED),
            keys = listOf(ProviderKeyRow(Provider.DEEPGRAM, "c0de", KeyStatus(KeyStatusKind.WORKS, clock.now))),
            isMac = true,
            nowMs = clock.now,
            drive = DriveRowState.CONNECTED,
        ),
        SettingsActions(),
    )

    @Composable
    private fun Detail() = CompositionLocalProvider(LocalDateText provides SystemDateText) {
        RecordingDetail(
            RecordingRowModel("r", "Standup", clock.now, 1_800_000, SourceKind.PLAUD, VaultState.SAFE, null, remoteGone = false, folderId = null),
            fixed(PlayerState(PlayerStatus.IDLE, 0, 1_800_000, 1.0f, null)),
            DetailActions(),
            transcriptActions = TranscriptActions(onTranscribe = { _, _ -> }),
        )
    }

    @Composable
    private fun Library() = CompositionLocalProvider(LocalDateText provides SystemDateText) {
        val old = backlogOf(List(21) { "r$it" to 2_400_000L })
        LibraryScreen(LibraryUiState(emptyList(), alerts = listOf(AppAlert(AlertKind.BACKLOG, 21, backlog = old))), LibraryActions(onTranscribeAll = {}))
    }

    @Test
    fun everyConfirmDialogFocusesItsSafeButton() = runComposeUiTest {
        var host by mutableStateOf(Host.SETTINGS)
        setContent {
            AppTheme(darkTheme = false) {
                when (host) {
                    Host.SETTINGS -> Settings()
                    Host.DETAIL -> Detail()
                    Host.LIBRARY -> Library()
                }
            }
        }
        for (c in confirms) {
            host = c.host
            waitForIdle()
            onNodeWithText(c.open).performClick()
            onNodeWithText(c.title).assertExists()
            waitForIdle()
            onNodeWithText(c.safe).assertIsFocused()
            // The destructive button is the second node with its label (the first opened the dialog).
            onAllNodesWithText(c.destructive).let { it[it.fetchSemanticsNodes().size - 1] }.assertIsNotFocused()
            onNodeWithText(c.safe).performClick()
            onNodeWithText(c.title).assertDoesNotExist()
        }
    }

    /** Every AlertDialog in main code is accounted for; destructive confirms exist only as ConfirmDialog calls. */
    @Test
    fun censusOfConfirmDialogs() {
        val root = Paths.get(System.getProperty("markora.fixtures")).parent.parent.toFile()
        fun grepCount(literal: String): Map<String, Int> {
            val p = ProcessBuilder(
                "git", "grep", "--untracked", "-c", "-F", literal, "--",
                ":(glob)shared/src/*Main*/**", "androidApp/src/main", ":(glob)desktopApp/src/*Main*/**",
            ).directory(root).redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText().lines().filter { it.isNotBlank() }
            assertEquals(0, p.waitFor(), "git grep failed: $out")
            return out.associate { it.substringBeforeLast(':').substringAfterLast('/') to it.substringAfterLast(':').toInt() }
        }
        assertEquals(
            mapOf(
                "AppTheme.kt" to 1, // ConfirmDialog itself
                "SettingsScreen.kt" to 1, // the key entry dialog (a text field, not a confirm)
                "LibraryScreen.kt" to 1, // the refused-files list (one Close button, not a confirm)
                "FolderPane.kt" to 1, // NameDialog: New folder / Rename folder / Rename recording (a text field, not a confirm)
                "RecordingDetail.kt" to 2, // Move to folder (a radio list) and File details (Copy hash / Close): neither destroys anything
                "TranscribeDialog.kt" to 1, // the list of languages (it only chooses; the priced confirm is the shared one)
            ),
            grepCount("AlertDialog("),
        )
        val calls = grepCount("ConfirmDialog(").mapValues { (file, n) -> if (file == "AppTheme.kt") n - 1 else n }.values.sum()
        assertEquals(confirms.size, calls, "a confirm dialog without a focus check in everyConfirmDialogFocusesItsSafeButton")
    }
}
