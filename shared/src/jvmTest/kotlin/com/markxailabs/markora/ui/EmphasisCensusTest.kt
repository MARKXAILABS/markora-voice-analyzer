package com.markxailabs.markora.ui

import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.hasScrollToIndexAction
import com.markxailabs.markora.app.AlertKind
import com.markxailabs.markora.app.AppAlert
import com.markxailabs.markora.app.Backlog
import com.markxailabs.markora.app.NoKeyNote
import com.markxailabs.markora.app.backlogOf
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.db.SpeakerEntity
import com.markxailabs.markora.library.LibraryQuery
import com.markxailabs.markora.library.TranscriptFilter
import com.markxailabs.markora.player.PlayerError
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.ui.library.FilterPanel
import com.markxailabs.markora.ui.library.LibraryActions
import com.markxailabs.markora.ui.library.LibraryScreen
import com.markxailabs.markora.ui.library.LibraryUiState
import com.markxailabs.markora.ui.settings.AccountRow
import com.markxailabs.markora.ui.settings.AccountState
import com.markxailabs.markora.ui.settings.SettingsActions
import com.markxailabs.markora.ui.settings.SettingsScreen
import com.markxailabs.markora.ui.settings.SettingsUiState
import com.markxailabs.markora.ui.transcript.CardState
import com.markxailabs.markora.ui.transcript.Hold
import com.markxailabs.markora.ui.transcript.RunFault
import com.markxailabs.markora.ui.transcript.TranscribeDialog
import com.markxailabs.markora.ui.transcript.TranscriptCardModel
import com.markxailabs.markora.ui.transcript.TranscriptNotice
import com.markxailabs.markora.ui.transcript.TranscriptUi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** M-12: of everything that can be pressed, only Play has a ground of its own. */
@OptIn(ExperimentalTestApi::class)
class EmphasisCensusTest {
    private var states = 0
    private var buttons = 0
    private val filled = mutableMapOf<String, Int>()

    /**
     * Looks at everything that can be pressed, in every window there is. A button's box has round corners, so the pixel in its
     * corner is the ground it stands on, and one just inside its border, above what it says, is what it is filled with.
     * "Back to current line" floats over text and so has the list's neutral container under it (UI-SPEC): that one colour is its.
     */
    private fun ComposeUiTest.look(what: String, dark: Boolean, plays: Boolean = false, of: SemanticsMatcher = hasClickAction()) {
        waitForIdle()
        states++
        val scheme = if (dark) DarkColors else LightColors
        val all = onAllNodes(hasClickAction() and !hasSetTextAction() and of)
        val here = mutableListOf<String>()
        // What an open menu or dialog lies on has that window's pixels, not its own: it is looked at in the states without one.
        val windows = onAllNodes(isPopup() or isDialog()).fetchSemanticsNodes()
        fun covered(n: SemanticsNode) = windows.any { w -> generateSequence(n) { it.parent }.none { it.id == w.id } && w.boundsInWindow.overlaps(n.boundsInWindow) }
        var playIsSeen = false
        // The keyboard's focus tints whatever it is on, and a question starts on its safe button: Tab takes it on, and the button is looked at without it.
        val button = isFocused() and hasClickAction() and !hasSetTextAction()
        val focused = onAllNodes(if (windows.isEmpty()) button else button and hasAnyAncestor(isPopup() or isDialog())) // the window behind has a focus of its own
        if (focused.fetchSemanticsNodes().isNotEmpty()) {
            val first = focused[0].fetchSemanticsNode().id
            focused[0].performKeyInput { pressKey(Key.Tab) }
            waitForIdle()
            assertTrue(focused.fetchSemanticsNodes().none { it.id == first }, "$what: control: the focus went on")
        }
        all.fetchSemanticsNodes().forEachIndexed { i, n ->
            if (covered(n)) return@forEachIndexed
            if (n.config.getOrNull(SemanticsProperties.Focused) == true) return@forEachIndexed // looked at in the other question
            if (SemanticsProperties.ContentDescription in n.config && n.config[SemanticsProperties.ContentDescription] == listOf("Play")) playIsSeen = true
            if (!n.layoutInfo.isPlaced || n.boundsInRoot.height < n.size.height || n.boundsInRoot.width < n.size.width) return@forEachIndexed // cut by an edge: seen whole elsewhere
            val name = (n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }).joinToString(" ").take(40)
            val px = all[i].captureToImage().toPixelMap()
            val (ground, fill) = px[px.width - 1, 0] to px[px.width - 7, px.height / 4] // at the end, because a line's rail is at its start
            buttons++
            if (ground == fill) return@forEachIndexed
            if (name == "Back to current line") assertEquals<Color>(scheme.surfaceContainerHigh, fill, "$what: the ground of '$name'") else here += name
        }
        for (name in here) filled.merge(name, 1, Int::plus)
        assertTrue(all.fetchSemanticsNodes().isNotEmpty(), "$what: control: there is something to look at")
        assertTrue(playIsSeen == plays || windows.isNotEmpty(), "$what: control: Play is there")
        assertEquals(if (playIsSeen) listOf("Play") else emptyList(), here, "$what ${if (dark) "dark" else "light"}: what has a ground of its own")
    }

    private val lines = PhaseScreen.mixedLines(40)
    private val lost = TranscriptCardModel(CardState.AnswerLost("about US$0.05", 4, "about US$0.05"), "run", 3, 8)

    private fun detail(what: String, dark: Boolean, plays: Boolean = true, width: Int = 400, set: PhaseScreen.() -> Unit = {}, act: ComposeUiTest.(PhaseScreen) -> Unit = {}) {
        val s = PhaseScreen(lines).apply(set)
        inFrame(width, 900, dark = dark, content = { s.Detail(width, 900) }) {
            waitForIdle()
            act(s)
            look(what, dark, plays)
        }
    }

    private fun ComposeUiTest.press(label: String) {
        onNode(hasClickAction() and (hasText(label) or hasContentDescription(label))).performClick()
        waitForIdle()
    }

    private fun ComposeUiTest.isOpen(window: androidx.compose.ui.test.SemanticsMatcher) =
        assertTrue(onAllNodes(hasClickAction() and hasAnyAncestor(window)).fetchSemanticsNodes().isNotEmpty(), "control: it is open")

    @Test
    fun onlyPlayIsEmphasised() {
        for (dark in listOf(false, true)) {
            detail("the text", dark)
            detail("silence skipped", dark, set = { skipSilence = true; current = 1 })
            detail("away from the line", dark, set = { current = 30 }) {
                onNode(hasScrollToIndexAction()).performScrollToIndex(3)
            }
            for ((name, card) in cards) {
                detail("the card: $name", dark, set = { ui = TranscriptUi.Empty; this.card = card })
                detail("over the text: $name", dark, set = { this.card = card })
            }
            detail("find", dark, set = { search("Hello") }) { onNodeWithText("1 of 7").assertExists() }
            detail("find in a wide pane", dark, width = 752, set = { search("Hello"); find.value = find.value!!.copy(wholeWords = true) })
            detail("the editor", dark, set = { edit(lines[1], failed = true) })
            detail("the snackbar", dark, set = { notices.trySend(TranscriptNotice("Line saved.", "act")) }) {
                waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Undo")).fetchSemanticsNodes().isNotEmpty() }
                mainClock.advanceTimeBy(500)
            }
            detail("the menu of the recording", dark) { press("Recording options"); isOpen(isPopup()) }
            detail("the menu of a line", dark) { onAllNodes(hasContentDescription("Line options"))[1].performClick(); waitForIdle(); isOpen(isPopup()) }
            detail("the speeds", dark) { onNodeWithContentDescription("Playback speed 1.0×").performClick(); waitForIdle(); isOpen(isPopup()) }
            detail("a name", dark, set = { naming.value = SpeakerEntity("s1", "r", 1) }) { isOpen(isDialog()) }
            detail("the title", dark) { press("Recording options"); onNode(hasText("Rename") and hasAnyAncestor(isPopup())).performClick(); waitForIdle(); isOpen(isDialog()) }
            detail("the question before a first run", dark, set = { ui = TranscriptUi.Empty; card = TranscriptCardModel(CardState.NotTranscribed(600_000, "about US$0.05")) }) {
                press("Transcribe…")
                isOpen(isDialog())
            }
            detail("nothing plays", dark, plays = false, set = { player.value = PlayerState(PlayerStatus.ERROR, 0, 600_000, 1f, PlayerError.DECODE_FAILED) })

            for ((again, kept) in listOf(true to false, true to true)) inFrame(400, 900, dark = dark, content = { TranscribeDialog(600_000, again, { kept }, {}, {}) }) {
                look("the question before a run, kept=$kept", dark)
                press("Other language…")
                look("the languages", dark)
            }
            for (kind in AlertKind.entries) {
                val alert = AppAlert(kind, 21, 1, NoKeyNote.ON_HOLD, backlogOf(List(21) { "r$it" to 2_100_000L }))
                val state = LibraryUiState(listOf(PhaseScreen.recordingRow()), alerts = listOf(alert))
                for (width in listOf(360, 752)) inFrame(width, 900, dark = dark, content = { LibraryScreen(state, LibraryActions(onTranscribeAll = { _: Backlog -> }), compact = width < 600) }) {
                    look("$kind at $width", dark)
                    if (kind == AlertKind.BACKLOG) {
                        press("Transcribe all…")
                        isOpen(isDialog())
                        look("the question about all at $width", dark)
                    }
                }
            }
            // Of the filters this phase has the chips. The sort direction above them is Phase 2's: a chosen value, no act, in Material's tint.
            inFrame(400, 1_600, dark = dark, content = { Surface { FilterPanel(LibraryQuery(sources = setOf(SourceKind.PLAUD), transcripts = setOf(TranscriptFilter.entries.first())), {}) } }) {
                look("the filters", dark, of = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
            }
            inFrame(400, 1_600, dark = dark, content = { SettingsScreen(SettingsUiState(AccountRow(AccountState.CONNECTED), emptyList(), isMac = true, nowMs = 1, transcribesNew = true), SettingsActions()) }) {
                // The switch itself shows by its track that it is on (M-02 measures that): it is no button.
                look("the settings", dark, of = !SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
            }
        }

        // In the code too: a filled one that no state above shows would be found here. The first is Play; the other stands on the
        // page before the app is entered at all (Phase 1), where nothing of this phase is.
        val calls = productSources.mapValues { (_, code) -> Regex("""(?<!fun )\b(Button|Filled\w*Button|ElevatedButton|\w*FloatingActionButton)\s*\(""").findAll(code).map { it.groupValues[1] }.toList() }.filterValues { it.isNotEmpty() }
        assertEquals(mapOf("PlayerBar.kt" to listOf("FilledTonalIconButton"), "ConsentScreen.kt" to listOf("Button")), calls)
        assertEquals(setOf("Play"), filled.keys)
        println("PROOF M-12: $states states, $buttons sightings of a control, filled or tonal: Play ${filled["Play"]} times, never two at once, any other 0 times; 1 tonal button in the code of the phase pass=yes")
    }

    private val cards = mapOf(
        "no key" to TranscriptCardModel(CardState.NeedsKey), "waiting" to TranscriptCardModel(CardState.Queued(1_764_000_000_000L, RunFault.PROVIDER, "about US$0.05"), "run", 3, 8),
        "working" to TranscriptCardModel(CardState.Transcribing, "run", 3, 8), "no credit" to TranscriptCardModel(CardState.OnHold(Hold.NO_CREDIT), "run", 3, 8),
        "failed" to TranscriptCardModel(CardState.Failed(RunFault.PROVIDER, "about US$0.05"), "run", 3, 8), "lost" to lost,
    )
}
