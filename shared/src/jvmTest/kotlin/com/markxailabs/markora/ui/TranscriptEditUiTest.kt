@file:Suppress("DEPRECATION") // LocalClipboardManager: the only clipboard with a plain-text call in common code

package com.markxailabs.markora.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalPlatformWindowInsets
import androidx.compose.ui.platform.PlatformInsets
import androidx.compose.ui.platform.PlatformWindowInsets
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pan
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performTrackpadInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.OnBackCompletedFallback
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import com.markxailabs.markora.app.AppGraph
import com.markxailabs.markora.app.PlatformServices
import com.markxailabs.markora.app.WakeReason
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.db.SpeakerEntity
import com.markxailabs.markora.db.TranscriptEntity
import com.markxailabs.markora.db.TranscriptSegmentEntity
import com.markxailabs.markora.fakes.FakeNet
import com.markxailabs.markora.fakes.FakePlaud
import com.markxailabs.markora.fakes.FakePlayer
import com.markxailabs.markora.fakes.FakeS3
import com.markxailabs.markora.fakes.JvmTestPlatform
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.fakes.adaptiveInfo
import com.markxailabs.markora.fakes.fixed
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.transcript.PackedWords
import com.markxailabs.markora.transcript.WordBorder
import com.markxailabs.markora.transcript.findAll
import com.markxailabs.markora.ui.detail.DETAIL_TITLE_TAG
import com.markxailabs.markora.ui.detail.DetailActions
import com.markxailabs.markora.ui.detail.RecordingDetail
import com.markxailabs.markora.ui.library.LocalDateText
import com.markxailabs.markora.ui.library.RecordingRowModel
import com.markxailabs.markora.ui.shell.AdaptiveShell
import com.markxailabs.markora.ui.shell.DETAIL_PANE_TAG
import com.markxailabs.markora.ui.shell.SystemDateText
import com.markxailabs.markora.ui.transcript.CardState
import com.markxailabs.markora.ui.transcript.FollowState
import com.markxailabs.markora.ui.transcript.LineDraft
import com.markxailabs.markora.ui.transcript.SpeakerLabel
import com.markxailabs.markora.ui.transcript.TranscriptActions
import com.markxailabs.markora.ui.transcript.TranscriptCardModel
import com.markxailabs.markora.ui.transcript.TranscriptLine
import com.markxailabs.markora.ui.transcript.TranscriptNotice
import com.markxailabs.markora.ui.transcript.TranscriptUi
import com.markxailabs.markora.ui.transcript.rememberFollowState
import com.markxailabs.markora.vault.VaultState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Paths
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The menu of a line and its editor in place (D-16, UI-SPEC Surface 2): what they offer, and every way out of the editor. */
@OptIn(ExperimentalTestApi::class)
class TranscriptEditUiTest {
    private val inDetail = hasAnyAncestor(hasTestTag(DETAIL_PANE_TAG))

    private fun SemanticsNodeInteraction.box(): Rect = getUnclippedBoundsInRoot().let { Rect(it.left.value, it.top.value, it.right.value, it.bottom.value) }

    internal fun ComposeUiTest.count(of: String) = onAllNodesWithText(of, useUnmergedTree = true).fetchSemanticsNodes().size
    private fun ComposeUiTest.words(of: String) = onNodeWithText(of, useUnmergedTree = true)
    private fun ComposeUiTest.menuOf(line: String) = onNode(hasContentDescription(OPTIONS) and hasAnyAncestor(hasText(line)))

    /** The items of the open menu, top to bottom. */
    private fun ComposeUiTest.items() = onAllNodes(hasClickAction() and hasAnyAncestor(isPopup())).fetchSemanticsNodes()
        .sortedBy { it.positionInRoot.y }.mapNotNull { it.config.getOrNull(SemanticsProperties.Text)?.single()?.text }

    internal fun ComposeUiTest.choose(line: String, item: String) {
        menuOf(line).performClick()
        onNode(hasText(item) and hasAnyAncestor(isPopup())).performClick()
        waitForIdle()
    }

    // ---- the detail alone -----------------------------------------------------------------------------------

    /** The detail over a small stand-in for the controller. Density 1: a dp is a pixel. */
    private inner class Stage(var lines: List<TranscriptLine>) {
        val acts = mutableListOf<String>()
        val drafts = MutableStateFlow(emptyMap<String, LineDraft>())
        val notices = Channel<TranscriptNotice>(1)
        var ink = Color.Unspecified
        lateinit var follow: FollowState
        var row by mutableStateOf(recording)
        var currentLine by mutableStateOf<Int?>(null)

        /** How much of the window the phone's keyboard covers. */
        var keyboard by mutableStateOf(0)
        var copied: String? = null
        fun open(line: TranscriptLine, offset: Int? = null) {
            acts += "edit ${line.id} $offset"
            drafts.value = mapOf("r" to LineDraft(line.id, line.text, offset ?: line.text.length, line.edited))
        }
        val actions = TranscriptActions(
            onGoTo = { line, offset -> acts += "go ${line.id} $offset" },
            drafts = drafts,
            onEdit = ::open,
            onDraft = { _, text, caret -> drafts.value = drafts.value.mapValues { it.value.copy(text = text, caret = caret) } },
            onSaveDraft = { acts += "save" },
            onDropDraft = { acts += "drop"; drafts.value = emptyMap() },
            onPlayFrom = { acts += "play ${it.id}" },
            onUseMachineText = { acts += "machine ${it.id}" },
            onRenameSpeaker = { acts += "rename $it" },
            onUndo = { acts += "undo $it" },
            notices = notices.receiveAsFlow(),
        )
    }

    private val recording = RecordingRowModel("r", "Site visit", 1_764_000_000_000L, 600_000L, SourceKind.PLAUD, VaultState.SAFE, null, remoteGone = false, folderId = null)

    private fun line(id: Long, text: String, speaker: String? = "s1", edited: Boolean = false) = TranscriptLine(id, id * 1_000, id * 1_000 + 900, speaker, text, edited)

    @OptIn(InternalComposeUiApi::class)
    private fun detail(vararg lines: TranscriptLine, width: Int = 360, height: Int = 900, check: ComposeUiTest.(Stage) -> Unit) =
        runSkikoComposeUiTest(Size(width.toFloat(), height.toFloat()), Density(1f)) {
            val s = Stage(lines.toList())
            val insets = object : PlatformWindowInsets {
                override val ime: PlatformInsets get() = PlatformInsets(bottom = s.keyboard)
            }
            val clipboard = object : ClipboardManager {
                override fun setText(annotatedString: AnnotatedString) { s.copied = annotatedString.text }
                override fun getText(): AnnotatedString? = null
            }
            setContent {
                AppTheme(darkTheme = false) {
                    s.ink = MaterialTheme.colorScheme.inverseOnSurface
                    CompositionLocalProvider(LocalDateText provides SystemDateText, LocalPlatformWindowInsets provides insets, LocalClipboardManager provides clipboard) {
                        Box(Modifier.requiredSize(width.dp, height.dp)) {
                            RecordingDetail(
                                s.row, fixed(PlayerState(PlayerStatus.PAUSED, 0, 600_000, 1.0f, null)), DetailActions(),
                                transcript = TranscriptUi.Loaded("r", s.lines, listOf(SpeakerLabel("s1", "Speaker 1"))), currentLine = s.currentLine,
                                transcriptActions = s.actions, follow = rememberFollowState("r").also { s.follow = it },
                            )
                        }
                    }
                }
            }
            waitForIdle()
            check(s)
        }

    /** E6: the acts that apply, in their order; the others are absent. Three ways lead to the same menu at the same place. */
    @Test
    fun menuItemsPerLine() = detail(line(1, "plain"), line(2, "mended", edited = true), line(3, "nobody", speaker = null), line(4, "", edited = true)) { s ->
        assertEquals(4, onAllNodes(hasContentDescription(OPTIONS)).fetchSemanticsNodes().size, "one button on each line")
        menuOf("plain").box().let { assertEquals(48f to 48f, it.width to it.height) }
        val all = listOf("Play from here", "Edit", "Copy text", "Rename speaker", "Use Deepgram's text")
        fun offered(line: String): List<String> {
            menuOf(line).performClick()
            waitForIdle()
            assertTrue(s.follow.menuOpen, "the list waits while a menu is open")
            return items().also {
                onNode(hasText("Edit") and hasAnyAncestor(isPopup())).performClick()
                waitForIdle()
                s.drafts.value = emptyMap()
                waitForIdle()
                assertTrue(!s.follow.menuOpen && items().isEmpty(), "an act closes the menu")
            }
        }
        assertEquals(all - "Use Deepgram's text", offered("plain"))
        assertEquals(all, offered("mended"))
        assertEquals(all - "Rename speaker" - "Use Deepgram's text", offered("nobody"))
        assertEquals(all - "Copy text", offered("Text removed"))

        val places = listOf<() -> Unit>(
            { menuOf("plain").performClick() },
            { words("plain").performTouchInput { longClick() } },
            { words("plain").performMouseInput { rightClick() } },
            { onNode(hasText("plain") and hasClickAction()).requestFocus(); onRoot().performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.F10) } } },
        ).mapIndexed { way, open ->
            s.acts.clear()
            open()
            waitForIdle()
            assertEquals(all - "Use Deepgram's text", items())
            assertEquals(emptyList(), s.acts, "opening the menu is no tap on the line")
            onNode(hasText("Play from here") and hasAnyAncestor(isPopup())).box().also {
                val item = onNode(hasText("Play from here") and hasAnyAncestor(isPopup()))
                // The finger that opened it chooses, too: a mouse that comes after a finger sends the line below a press of its own.
                if (way == 1) item.performTouchInput { click() } else item.performClick()
                waitForIdle()
                assertEquals(listOf("play 1"), s.acts, "way $way")
            }
        }
        assertEquals(1, places.distinct().size, "the same place: $places")

        s.acts.clear()
        choose("mended", "Use Deepgram's text")
        choose("plain", "Rename speaker")
        assertEquals(listOf("machine 2", "rename s1"), s.acts)
        val said = onNode(hasText("nobody") and hasClickAction()).fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals(listOf("Play from here"), said.map { it.label }, "a screen reader has it on the line itself")

        s.row = s.row.copy(vaultState = VaultState.WAITING) // nothing to play yet
        waitForIdle()
        menuOf("plain").performClick()
        waitForIdle()
        assertEquals(listOf("Edit", "Copy text", "Rename speaker"), items())
    }

    @Test
    fun copyTextCopiesTheLine() = detail(line(1, "one"), line(2, "नमस्ते and hello")) { s ->
        choose("नमस्ते and hello", "Copy text")
        assertEquals("नमस्ते and hello", s.copied)
        assertEquals(emptyList(), s.acts)
    }

    /** D-15: nothing moves the list while a line is edited, and there is no way back to the voice on screen. */
    @Test
    fun followIsOffWhileEditing() = detail(*Array(60) { line(it + 1L, "Line $it") }) { s ->
        s.currentLine = 0
        waitForIdle()
        choose("Line 1", "Edit")
        assertTrue(s.follow.editing)
        val before = s.follow.list.firstVisibleItemIndex to s.follow.list.firstVisibleItemScrollOffset
        s.currentLine = 40
        waitForIdle()
        assertEquals(before, s.follow.list.firstVisibleItemIndex to s.follow.list.firstVisibleItemScrollOffset)
        assertEquals(0, count("Back to current line"))
        onNodeWithText("Keep as it was").performClick()
        waitForIdle()
        assertTrue(!s.follow.editing)
        assertEquals(1, onAllNodes(hasText("Line 40") and hasClickAction()).fetchSemanticsNodes().size, "then it goes to the voice")
    }

    private fun ComposeUiTest.editor() = onNode(hasSetTextAction())

    /** M-10: a line of 60 words on the cover screen with the keyboard open. Editor and buttons stand above it; the player stays under it. */
    @Test
    fun keyboardNeverCoversTheEditor() {
        val long = List(60) { "word$it" }.joinToString(" ")
        detail(*Array(30) { line(it + 1L, if (it == 12) long else "Line $it") }, height = 840) { s ->
            onNode(hasScrollToIndexAction()).performScrollToIndex(6)
            waitForIdle()
            val play = onNodeWithContentDescription("Play").box()
            s.open(s.lines[12])
            waitForIdle()
            for (px in listOf(100, 200, 330)) { // it slides in
                s.keyboard = px
                waitForIdle()
            }
            editor().assertIsFocused()
            val list = onNode(hasScrollToIndexAction()).box()
            assertEquals(840f - 330, list.bottom, "the list ends where the keyboard begins: no gap, nothing behind it")
            assertTrue(onNodeWithText("Save").box().bottom <= list.bottom, "Save stands at ${onNodeWithText("Save").box()}, the keyboard from ${list.bottom}")
            assertTrue(editor().box().top >= list.top, "its first row is on screen too: ${editor().box()} in $list")
            assertEquals(play, onNodeWithContentDescription("Play").box(), "the player is not pushed up")

            // It grows with its text, and the row that is typed in stays in sight.
            val before = editor().box().height
            editor().performTextInput(" and more".repeat(20))
            waitForIdle()
            assertTrue(editor().box().height > before + 48)
            val typed = mutableListOf<TextLayoutResult>().also { editor().fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(it) }.single()
            val caret = editor().box().top + 16 + typed.getLineBottom(typed.lineCount - 1)
            assertTrue(caret <= list.bottom + 8, "the last row ends at $caret, the keyboard begins at ${list.bottom}")
            s.keyboard = 0
            waitForIdle()
            assertTrue(onNode(hasScrollToIndexAction()).box().bottom > 600f, "the list has its room again")
        }
    }

    /**
     * UI-SPEC Surface 2, "After a restart too": a text that was not stored is where the recording begins, with its error. The player
     * stands at another line, and the card above the lines counts as an item. Once it is open, the list is the user's.
     */
    @Test
    fun aKeptDraftIsWhereTheListBegins() = inBothLetters { wide ->
        for (card in listOf(null, TranscriptCardModel(CardState.Queued(), "run-2"))) runSkikoComposeUiTest(Size(360f, 780f), Density(1f)) {
            val lines = List(300) { line(it + 1L, "Line ${it + 1}") }
            val drafts = MutableStateFlow(emptyMap<String, LineDraft>())
            var ui by mutableStateOf<TranscriptUi>(TranscriptUi.Loading)
            var shown by mutableStateOf(true)
            val actions = TranscriptActions(drafts = drafts, onEdit = { _, _ -> })
            lateinit var follow: FollowState
            setContent {
                AppTheme(darkTheme = false) {
                    WideLetters(wide) {
                        CompositionLocalProvider(LocalDateText provides SystemDateText) {
                            val places = rememberSaveableStateHolder()
                            if (shown) places.SaveableStateProvider("detail") {
                                Box(Modifier.requiredSize(360.dp, 780.dp)) {
                                    RecordingDetail(
                                        recording, fixed(PlayerState(PlayerStatus.PAUSED, 0, 600_000, 1.0f, null)), DetailActions(), transcript = ui,
                                        currentLine = 3, transcriptActions = actions, transcriptCard = card, follow = rememberFollowState("r").also { follow = it },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            waitForIdle()
            drafts.value = mapOf("r" to LineDraft(200, "what was typed", failed = true, reads = "Line 200"))
            ui = TranscriptUi.Loaded("r", lines, listOf(SpeakerLabel("s1", "Speaker 1")))
            waitForIdle()
            val window = onRoot().box()
            for (what in listOf(onNode(hasSetTextAction() and hasText("what was typed")), words("Couldn't save. Your text is still here; try again."))) {
                val box = what.box()
                assertTrue(box.top >= window.top && box.bottom <= window.bottom && box.height > 0, "card $card: $box in $window")
            }
            assertEquals(0, onAllNodes(hasTestTag(DETAIL_TITLE_TAG)).fetchSemanticsNodes().size, "the title is above it")
            assertEquals(199 + if (card == null) 1 else 2, follow.list.firstVisibleItemIndex, "the list begins at the line itself")

            // The user scrolls away, looks at Settings and comes back: the list stands where it stood.
            onNode(hasScrollToIndexAction()).performScrollToIndex(40)
            waitForIdle()
            val left = follow.list.firstVisibleItemIndex
            shown = false
            waitForIdle()
            shown = true
            waitForIdle()
            assertEquals(left, follow.list.firstVisibleItemIndex)
        }
    }

    private fun Stage.place() = follow.list.firstVisibleItemIndex to follow.list.firstVisibleItemScrollOffset

    /** "Edit" on the lowest line that is whole on screen, and the phone's keyboard slides in under it: the list must move for that. */
    private fun ComposeUiTest.editAboveTheKeyboard(s: Stage) {
        val edge = onNode(hasScrollToIndexAction()).box().bottom
        val low = s.lines.last { l -> onAllNodesWithText(l.text).fetchSemanticsNodes().any { it.layoutInfo.isPlaced && it.boundsInRoot.bottom < edge } }
        choose(low.text, "Edit")
        val before = s.place()
        for (px in listOf(100, 200, 330)) {
            s.keyboard = px
            waitForIdle()
        }
        assertTrue(s.place() != before, "control: the keyboard moves the list, from $before")
    }

    /** D-15, M-10: the app scrolls the edited line over the keyboard, and not the user. So the list goes after the voice again. */
    @Test
    fun keyboardDoesNotEndTheFollowing() {
        for (way in listOf("Save", "Keep as it was")) detail(*Array(60) { line(it + 1L, "Line $it") }, height = 840) { s ->
            s.currentLine = 0
            waitForIdle()
            editAboveTheKeyboard(s)
            val up = s.place()
            editor().performTextInput(" and more".repeat(20))
            waitForIdle()
            assertTrue(s.place() != up, "control: another row moves the list")
            s.keyboard = 0
            waitForIdle()
            onNodeWithText(way).performClick()
            s.drafts.value = emptyMap() // stored, or dropped
            waitForIdle()
            for (i in listOf(40, 3)) {
                s.currentLine = i
                waitForIdle()
                assertEquals(1, onAllNodes(hasText("Line $i") and hasClickAction()).fetchSemanticsNodes().count { it.layoutInfo.isPlaced }, "$way: it goes to line $i")
                assertEquals(0, count("Back to current line"), way)
            }
        }
    }

    /** UI-SPEC "Follow": off as soon as the user scrolls, also over an open editor, and a keyboard does not turn it on again. */
    @Test
    fun userScrollEndsTheFollowingOverAnEditor() {
        fun ComposeUiTest.wheel() = onNode(hasScrollToIndexAction()).performMouseInput {
            moveTo(Offset(40f, 200f))
            repeat(3) { scroll(2f) }
        }
        fun ComposeUiTest.finger() = onNode(hasScrollToIndexAction()).performTouchInput { swipe(Offset(4f, 400f), Offset(4f, 200f), 400) }
        fun ComposeUiTest.trackpad() = onNode(hasScrollToIndexAction()).performTrackpadInput {
            moveTo(Offset(40f, 200f))
            pan(Offset(0f, 200f))
        }
        fun ComposeUiTest.whileItComesUp(s: Stage, scroll: ComposeUiTest.() -> Unit) {
            editAboveTheKeyboard(s)
            s.keyboard = 0
            waitForIdle()
            val before = s.place()
            mainClock.autoAdvance = false
            s.keyboard = 400
            repeat(4) { mainClock.advanceTimeByFrame() }
            assertTrue(s.follow.list.isScrollInProgress && s.place() != before, "control: the editor is on its way")
            scroll()
            mainClock.autoAdvance = true
        }
        val ways = mapOf<String, ComposeUiTest.(Stage) -> Unit>(
            "a finger" to { s -> editAboveTheKeyboard(s); finger() },
            "the wheel" to { s -> editAboveTheKeyboard(s); wheel() },
            "a screen reader" to { s ->
                editAboveTheKeyboard(s)
                val by = assertNotNull(onNode(hasScrollToIndexAction()).fetchSemanticsNode().config[SemanticsActions.ScrollBy].action)
                runOnIdle { by(0f, 200f) }
            },
            "a trackpad" to { s -> editAboveTheKeyboard(s); trackpad() },
            "the wheel while the keyboard comes up" to { s -> whileItComesUp(s) { wheel() } },
            "a finger while the keyboard comes up" to { s -> whileItComesUp(s) { finger() } },
            "a trackpad while the keyboard comes up" to { s -> whileItComesUp(s) { trackpad() } },
            "a finger before the editor" to { s -> finger(); waitForIdle(); editAboveTheKeyboard(s) },
        )
        val wrong = mutableListOf<String>()
        for ((how, scroll) in ways) detail(*Array(60) { line(it + 1L, "Line $it") }, height = 840) { s ->
            s.currentLine = 0
            waitForIdle()
            scroll(s)
            waitForIdle()
            s.keyboard = 0
            waitForIdle()
            s.drafts.value = emptyMap()
            waitForIdle()
            val read = s.place()
            s.currentLine = 40
            waitForIdle()
            if (s.place() != read) wrong += "$how: the list leaves the place the user is at"
            if (count("Back to current line") != 1) wrong += "$how: no way back to the voice"
        }
        assertEquals(emptyList(), wrong)
    }

    /** 03-31: a click scrolls nothing. The editor it opens on a line that the edge cuts does come in. */
    @Test
    fun editorOnACutLineComesIn() = detail(*Array(60) { line(it + 1L, "Line $it") }, height = 940) { s ->
        val list = onNode(hasScrollToIndexAction()).box()
        val cut = s.follow.list.layoutInfo.visibleItemsInfo.last().index - 1 // the title is before the lines
        val line = onNode(hasText("Line $cut") and hasClickAction())
        assertTrue(line.box().bottom > list.bottom && line.box().top + 20 < list.bottom, "the edge cuts it: ${line.box()} in $list")
        line.performMouseInput { doubleClick(Offset(100f, 10f)) }
        waitForIdle()
        editor().assertIsFocused()
        assertTrue(onNodeWithText("Save").box().bottom <= list.bottom, "${onNodeWithText("Save").box()} in $list")
    }

    // ---- through the shell ---------------------------------------------------------------------------------

    /** Sends what the system's Back sends. [unheard] counts the ones that nobody took. */
    internal class Back : NavigationEventDispatcherOwner {
        var unheard = 0
        var sent = 0
        private val input = DirectNavigationEventInput()
        override val navigationEventDispatcher = NavigationEventDispatcher(OnBackCompletedFallback { unheard++ }).also { it.addInput(input) }
        fun press() {
            sent++
            input.backCompleted()
        }
    }

    internal class App(val graph: AppGraph, val player: FakePlayer, val back: Back, val recording: String, val window: (Int) -> Unit) {
        fun stored() = runBlocking { graph.db.transcriptDao().lines("run").map { it.text } }
        fun edits() = runBlocking { graph.db.transcriptDao().edits(recording) }
        fun moves() = player.calls.filter { it.startsWith("seekTo") || it == "play" }
    }

    internal fun ComposeUiTest.until(what: String, check: () -> Boolean) = try {
        waitUntil(timeoutMillis = 5_000) { check() }
    } catch (e: Exception) {
        throw AssertionError("waited for: $what", e)
    }

    /** On the line, but on none of its words and not on its speaker, who is a target of its own. A finger reaches 12 dp beyond the words. */
    private fun ComposeUiTest.tapBeside(line: String) = onNode(hasText(line) and hasClickAction() and inDetail).performTouchInput { click(Offset(width / 2f, 10f)) }

    private val field = hasSetTextAction() and inDetail
    /** Of the player bar. Not its Play button: that one shows its tooltip with the focus, and the first Escape is the tooltip's. */
    private fun ComposeUiTest.slider() = onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress) and inDetail)

    private fun ComposeUiTest.isOpen() = onAllNodes(field).fetchSemanticsNodes().isNotEmpty()
    private fun ComposeUiTest.closed() = until("the editor to close") { !isOpen() }

    internal fun ComposeUiTest.edit(line: String, text: String) {
        choose(line, "Edit")
        until("the editor") { isOpen() }
        onNode(field).assertTextContains(line)
        onNode(field).performTextReplacement(text)
        waitForIdle()
    }

    /** D-16: on the Mac two clicks on a word open the editor at that word. The first one has moved the position, and no sound begins. */
    @Test
    fun doubleClickOpensTheEditor() = shell(mac = true, width = 1000) { app ->
        words(SECOND).performTouchInput { doubleClick() }
        until("the taps") { app.moves().isNotEmpty() }
        waitForIdle()
        assertTrue(!isOpen(), "two taps of a finger are two taps")
        app.player.calls.clear()

        val layout = mutableListOf<TextLayoutResult>().also { words(SECOND).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(it) }.single()
        val at = layout.getBoundingBox(SECOND.indexOf("budget") + 2).centerLeft + Offset(1f, 0f)
        words(SECOND).performMouseInput { doubleClick(at) }
        until("the editor") { isOpen() }
        onNode(field).assertTextContains(SECOND)
        onNode(field).assertIsFocused()
        assertEquals(SECOND.indexOf("budget") + 2, onNode(field).fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange].start, "the caret is where the click was")
        until("the position") { app.moves().isNotEmpty() }
        assertEquals(listOf("seekTo(${LINE_MS + 20})"), app.moves(), "the word's own time, once, and no sound")
    }

    /** D-16: Back stores and closes the editor; only the next one leaves the recording. */
    @Test
    fun backClosesTheEditorFirst() {
        for (width in listOf(360, 752)) shell(width = width) { app ->
            edit(FIRST, "we met Anna")
            runOnUiThread { app.back.press() }
            closed()
            assertEquals("we met Anna", app.stored()[0], "$width: stored")
            assertEquals(1, count("we met Anna"), "$width: and shown")
            assertEquals(app.recording, app.graph.library.selected.value, "$width: the recording is still open")
            assertEquals(0, app.back.unheard)

            runOnUiThread { app.back.press() }
            waitForIdle()
            if (width == 360) {
                assertNull(app.graph.library.selected.value, "then the list is back")
                assertEquals(0, app.back.unheard)
            } else {
                assertEquals(app.recording, app.graph.library.selected.value)
                assertEquals(1, app.back.unheard, "both panes show: nothing here takes it")
            }
        }
    }

    @Test
    fun returnSaves() = shell(mac = true, width = 1000) { app ->
        edit(FIRST, "we met\nAnna")
        onNode(field).assertTextContains("we met Anna") // a pasted line break
        onNode(field).performKeyInput { pressKey(Key.Enter) }
        closed()
        assertEquals("we met Anna", app.stored()[0])
        assertEquals(0, app.back.sent)

        edit(SECOND, "phone") // "Done" on the phone's keyboard
        onNode(field).performImeAction()
        closed()
        assertEquals(listOf("we met Anna", "phone"), app.stored())
        assertEquals(emptyList(), app.moves(), "typing and Return are nothing to the player")
    }

    @Test
    fun leavingLineSaves() = shell { app ->
        edit(FIRST, "we met Anna")
        choose(SECOND, "Edit")
        until("the other editor") { onAllNodes(field and hasText(SECOND)).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(1, onAllNodes(field).fetchSemanticsNodes().size, "one line at a time")
        assertEquals("we met Anna", app.stored()[0])

        onNode(field).performTextReplacement("the next review")
        tapBeside("we met Anna") // a tap on another line leaves this one too
        closed()
        assertEquals(listOf("we met Anna", "the next review"), app.stored())
    }

    @Test
    fun leavingRecordingSaves() = shell { app ->
        edit(FIRST, "we met Anna")
        onNodeWithContentDescription("Back").performClick()
        until("the save") { app.stored()[0] == "we met Anna" }
        assertNull(app.graph.library.selected.value)
        openRecording()
        until("the line") { count("we met Anna") == 1 }
        assertTrue(!isOpen())
    }

    /** D-16: Escape in the editor's own field drops the draft. Anywhere else it saves: Compose hands an Escape that no field took on as a back event. */
    @Test
    fun escapeDrops() = shell(mac = true, width = 1000) { app ->
        edit(FIRST, "nonsense")
        onNode(field).performKeyInput { pressKey(Key.Escape) }
        closed()
        assertEquals(0, app.back.sent, "the field took it: it is no Back for anyone else")
        assertEquals(app.recording, app.graph.library.selected.value)
        assertEquals(listOf(FIRST, SECOND), app.stored())
        assertEquals(emptyList(), app.edits())
        assertEquals(1, count(FIRST))

        edit(FIRST, "we met Anna")
        slider().requestFocus()
        slider().assertIsFocused()
        assertTrue(isOpen(), "looking elsewhere is not leaving the line")
        slider().performKeyInput { pressKey(Key.Escape) }
        closed()
        assertEquals(1, app.back.sent)
        assertEquals(app.recording, app.graph.library.selected.value, "the recording is still open")
        assertEquals(listOf("we met Anna", SECOND), app.stored(), "Escape beside the editor's field saves")
        assertEquals(1, count("we met Anna"))
    }

    @Test
    fun keepAsItWasDrops() = shell { app ->
        edit(FIRST, "nonsense")
        onNodeWithText("Keep as it was").performClick()
        closed()
        assertEquals(1, count(FIRST))
        assertEquals(emptyList(), app.edits())
    }

    /** E7-error, E8-error. */
    @Test
    fun refusedSaveKeepsEditorOpen() = shell { app ->
        val tries = AtomicInteger()
        app.graph.transcript.stampWith { tries.incrementAndGet(); error("a full disk") }
        edit(FIRST, "we met Anna")
        assertEquals(0, count(REFUSED))
        onNodeWithText("Save").performClick()
        until("the error") { count(REFUSED) == 1 }
        onNode(field).assertTextContains("we met Anna")
        assertEquals(0, count("Edited"), "nothing was saved, so nothing is marked")
        runOnUiThread { app.back.press() } // refused again: the text is worth more than the way out
        until("the second refusal") { tries.get() == 2 && app.graph.transcript.actions.drafts.value.values.single().failed }
        waitForIdle()
        assertEquals(1, count(REFUSED))
        assertTrue(isOpen())

        app.graph.transcript.stampWith(app.graph::nextHlc)
        onNodeWithText("Save").performClick()
        closed()
        assertEquals("we met Anna", app.stored()[0])
        assertEquals(1, count("Edited"))
    }

    /** E7-loading, E8-loading: the draft stays until it is stored; the mark comes with the text, in the same frame. */
    @Test
    fun editedMarkAppearsWithTheText() = shell { app ->
        val disk = CompletableDeferred<Unit>()
        app.graph.transcript.stampWith { disk.await(); app.graph.nextHlc() }
        edit(FIRST, "we met Anna")
        assertEquals(0, count("Edited"), "an open draft is not marked")
        onNodeWithText("Save").performClick()
        waitForIdle()
        onNode(field).assertTextContains("we met Anna")
        assertEquals(0, count("Edited"))

        mainClock.autoAdvance = false
        fun look() = listOf<Any>(isOpen(), count("Edited"), count(FIRST))
        val seen = mutableListOf(look()) // before the disk answers: a fast one is done before the first frame
        disk.complete(Unit)
        until("the save") {
            mainClock.advanceTimeByFrame()
            val now = look()
            if (seen.lastOrNull() != now) seen += now
            !isOpen()
        }
        assertEquals(listOf(listOf<Any>(true, 0, 0), listOf<Any>(false, 1, 0)), seen, "editor open, mark, old text")
    }

    /** M-08: both taps come before the next frame can take the button away. */
    @Test
    fun doubleSaveIsOne() = shell { app ->
        val asked = AtomicInteger()
        app.graph.transcript.stampWith { asked.incrementAndGet(); app.graph.nextHlc() }
        fun twice() {
            val save = assertNotNull(onNodeWithText("Save").fetchSemanticsNode().config[SemanticsActions.OnClick].action)
            runOnUiThread { repeat(2) { save() } }
        }
        edit(FIRST, "we met Anna")
        twice()
        closed()
        assertEquals(1, asked.get())
        assertEquals(1, app.edits().map { it.batchId }.distinct().size)

        app.graph.transcript.stampWith { asked.incrementAndGet(); error("a full disk") }
        edit(SECOND, "the next review")
        twice()
        until("the error") { count(REFUSED) == 1 }
        waitForIdle()
        assertEquals(2, asked.get(), "the second tap does not try again either")
    }

    /** Only this act and Play start sound. */
    @Test
    fun playFromHereStarts() = shell { app ->
        choose(SECOND, "Play from here")
        until("the sound") { "play" in app.player.calls }
        assertEquals(listOf("seekTo($LINE_MS)", "play"), app.moves())
        assertEquals(1, app.player.loads.size)
    }

    @Test
    fun tapStillNeverStarts() = shell { app ->
        words(SECOND).performTouchInput { click() }
        tapBeside(FIRST)
        until("the taps") { app.moves().lastOrNull() == "seekTo(0)" }
        menuOf(SECOND).performClick()
        onNode(hasText("Edit") and hasAnyAncestor(isPopup())).performClick()
        until("the editor") { isOpen() }
        assertTrue("play" !in app.player.calls, "${app.player.calls}")
    }

    /** E7-empty, E8-long-text. */
    @Test
    fun removedTextLine() = shell { app ->
        edit(FIRST, "  ")
        onNodeWithText("Save").performClick()
        closed()
        assertEquals(listOf(1, 1), listOf(count("Text removed"), count("Edited")))
        assertEquals("", app.stored()[0])
        choose("Text removed", "Edit")
        until("the editor") { isOpen() }
        onNode(field).performTextReplacement("back again")
        onNodeWithText("Save").performClick()
        closed()
        assertEquals("back again", app.stored()[0])
    }

    /** M-10: the draft is not a part of the screen that folding builds anew. */
    @Test
    fun draftSurvivesFold() = shell { app ->
        edit(FIRST, "we met Anna")
        for ((width, text) in listOf(752 to "we met Anna", 360 to "we met Anna!")) {
            app.window(width)
            waitForIdle()
            onNode(field).assertTextContains(text)
            onNode(field).assertIsFocused()
            onNode(field).performTextInput("!") // and it goes on where the user was
        }
        onNode(field).performImeAction()
        closed()
        assertEquals("we met Anna!!", app.stored()[0])
    }

    /** After Return the keys are the player's again: the user corrects a word and goes on listening. */
    @Test
    fun spacePlaysAfterTheEditor() = shell(mac = true, width = 1000) { app ->
        app.player.state.value = PlayerState(PlayerStatus.PAUSED, 0, 6_000, 1.0f, null)
        words(FIRST).performMouseInput { doubleClick() }
        until("the editor") { isOpen() }
        onNode(field).performTextReplacement("we met Anna")
        onNode(field).performKeyInput { pressKey(Key.Enter) }
        closed()
        waitForIdle()
        app.player.calls.clear()
        onRoot().performKeyInput { pressKey(Key.Spacebar) }
        waitForIdle()
        assertEquals(listOf("play"), app.player.calls)
    }

    // ---- Undo (E10) ----------------------------------------------------------------------------------------

    private fun App.loaded() = graph.transcript.ui.value as TranscriptUi.Loaded

    private fun ComposeUiTest.save() {
        onNodeWithText("Save").performClick()
        closed()
    }

    /** "Undo" of the snackbar that says [message]. */
    private fun ComposeUiTest.undo(message: String) {
        until("'$message'") { count(message) == 1 }
        onNode(hasText("Undo") and hasClickAction()).performClick()
        until("the end of '$message'") { count(message) == 0 }
    }

    private fun ComposeUiTest.undoLastChange() {
        onNodeWithContentDescription("Recording options").performClick()
        onNode(hasText(UNDO_LAST) and hasAnyAncestor(isPopup())).performClick()
        waitForIdle()
    }

    /** E10-loading, D-16: the offer comes when the change is stored, and brings back what was there, the user's own words too. */
    @Test
    fun undoAfterEverySave() = shell { app ->
        val disk = CompletableDeferred<Unit>()
        app.graph.transcript.stampWith { disk.await(); app.graph.nextHlc() }
        edit(FIRST, "we met Anna")
        onNodeWithText("Save").performClick()
        waitForIdle()
        assertEquals(0, count(SAVED) + count("Undo"), "nothing is stored yet")
        disk.complete(Unit)
        undo(SAVED)
        until("the words of before") { count(FIRST) == 1 }
        assertEquals(listOf(FIRST, SECOND), app.stored())
        assertEquals(0, count("Edited"))

        edit(FIRST, "we met Anna")
        save()
        choose("we met Anna", "Use Deepgram's text")
        undo("Deepgram's text is back.")
        until("the user's words") { count("we met Anna") == 1 }
        assertEquals(listOf("we met Anna", SECOND), app.stored())
        assertEquals(1, count("Edited"))

        edit(SECOND, SECOND)
        save()
        waitForIdle()
        assertEquals(0, count(SAVED) + count("Undo"), "nothing was changed, so there is nothing to take back")
    }

    /** E10-empty, E10-partial: the second item, and only while there is a change. */
    @Test
    fun undoInOverflow() = shell { app ->
        onNodeWithContentDescription("Recording options").performClick()
        waitForIdle()
        val before = items()
        assertEquals(listOf("Find and replace", "Transcribe again…"), before.take(2))
        assertTrue(UNDO_LAST !in before)
        runBlocking { app.graph.transcript.saveLine(app.loaded().lines[0].id, "we met Anna") }
        until("the item") { items() == before.take(1) + UNDO_LAST + before.drop(1) }
        onNode(hasText(UNDO_LAST) and hasAnyAncestor(isPopup())).performClick()
        until("the words of before") { count(FIRST) == 1 }
        assertEquals(listOf(FIRST, SECOND), app.stored())

        edit(FIRST, "we met Anna")
        save()
        until("the snackbar") { count(SAVED) == 1 }
        undoLastChange()
        mainClock.advanceTimeBy(500) // it fades, long before its own time is over
        assertEquals(0, count(SAVED), "an offer that came too late")
        until("the words of before") { count(FIRST) == 1 }

        val lines = app.loaded().lines
        runBlocking { app.graph.transcript.replace(lines, findAll(lines.map { it.text }, "e", wholeWords = false), "E") }
        until("both lines") { count("wE mEt ana") == 1 && count("thE nExt budgEt rEviEw") == 1 }
        undoLastChange()
        until("both lines as before") { count(FIRST) == 1 && count(SECOND) == 1 }
        assertEquals(listOf(FIRST, SECOND), app.stored(), "one step for all of it")
        undo("2 lines changed back.")
        until("both lines again") { count("wE mEt ana") == 1 && count("thE nExt budgEt rEviEw") == 1 }
        waitForIdle()
        assertEquals(0, count("Undo") + count("2 lines changed back."), "its own Undo says nothing more")
    }

    /** E10-error: whatever was refused, the text stays and the app says so. */
    @Test
    fun refusedUndoSaysSo() = shell { app ->
        edit(FIRST, "we met Anna")
        save()
        app.graph.transcript.stampWith { error("a full disk") }
        undo(SAVED)
        val notUndone = "Couldn't undo. Nothing was changed; try again."
        val notBack = "Couldn't bring back Deepgram's text. Your text is unchanged; try again."
        for ((refusal, act) in listOf(notUndone to {}, notUndone to { undoLastChange() }, notBack to { choose("we met Anna", "Use Deepgram's text") })) {
            act()
            until("the refusal") { count(refusal) == 1 }
            assertEquals(0, count(REFUSED), "no text of the user's waits here")
            assertEquals(1, count("we met Anna"))
            assertEquals(listOf("we met Anna", SECOND), app.stored())
            mainClock.advanceTimeBy(SNACKBAR_MS)
            until("the end of the message") { count(refusal) == 0 }
        }
    }

    /** D-12. An offer to undo is not cut short by it. How it fits is in `snackbarsAt280`. */
    @Test
    fun rerunMessage() = shell { app ->
        runBlocking {
            app.graph.transcript.saveLine(app.loaded().lines[0].id, "we met Anna")
            app.graph.transcript.renameSpeaker("s1", "Ben")
            app.graph.land("run-2", app.recording, listOf(FIRST to "s1", "the next review" to "s1"))
        }
        until("the news") { count("Transcript updated. 1 edit and 1 speaker name kept.") == 1 }
        assertEquals(0, count("Undo"))
        until("the new run") { count("the next review") == 1 }
        mainClock.advanceTimeBy(SNACKBAR_MS)

        edit("the next review", "the next meeting")
        runBlocking { app.graph.land("run-3", app.recording, listOf(FIRST to null, "the next" to null, "review" to null)) }
        save()
        until("the offer") { count(SAVED) == 1 }
        until("the lines of the new run") { count("review") == 1 }
        mainClock.advanceTimeBy(SNACKBAR_MS / 2)
        assertEquals(1, count(SAVED))
        mainClock.advanceTimeBy(SNACKBAR_MS / 2) // the offer has ended, and the news, which stands 4 s, has not
        until("the news, after the offer") { count("Transcript updated. 2 edits kept.") == 1 }
        assertEquals(0, count(SAVED))
    }

    /** S-6: one look for both hosts. Comments do not count. */
    @Test
    fun twoSnackbarHosts() {
        val root = Paths.get(System.getProperty("markora.fixtures")).parent.parent.toFile()
        val comments = Regex("""/\*.*?\*/|(?<!:)//[^\n]*""", RegexOption.DOT_MATCHES_ALL)
        val code = listOf("shared", "androidApp", "desktopApp").flatMap { root.resolve("$it/src").listFiles().orEmpty().toList() }
            .filter { it.name.endsWith("Main") || it.name == "main" }
            .flatMap { dir -> dir.walkTopDown().filter { it.extension == "kt" }.toList() }.associate { it.name to it.readText().replace(comments, "") }
        fun users(call: String) = code.filterValues { Regex("""\b$call\s*\(""").containsMatchIn(it) }.keys
        assertEquals(setOf("AppTheme.kt"), users("SnackbarHost") + users("Snackbar"))
        assertEquals(setOf("LibraryScreen.kt", "RecordingDetail.kt"), users("QuietSnackbarHost") - "AppTheme.kt")

        detail(line(1, "one")) { s ->
            s.notices.trySend(TranscriptNotice(SAVED, "act 7"))
            until("the snackbar") { count(SAVED) == 1 }
            val style = mutableListOf<TextLayoutResult>().also { words("Undo").fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(it) }.single().layoutInput.style
            assertEquals(FontWeight.SemiBold to s.ink, style.fontWeight to style.color)
            undo(SAVED)
            assertEquals(listOf("undo act 7"), s.acts, "the act it was offered for")
        }
    }

    /** "Edit" on the next line stores the one before, so the offer comes while the next editor opens: on the phone, right over the keyboard. */
    @Test
    fun snackbarNeverCoversTheEditor() = detail(*Array(30) { line(it + 1L, "Line $it") }, height = 840) { s ->
        onNode(hasScrollToIndexAction()).performScrollToIndex(6)
        s.open(s.lines[10])
        waitForIdle()
        s.keyboard = 330
        waitForIdle()
        s.notices.trySend(TranscriptNotice(SAVED, "act"))
        until("the snackbar") { count(SAVED) == 1 }
        waitForIdle()
        val snackbar = words(SAVED).box()
        assertTrue(snackbar.bottom <= 840 - 330, "over the keyboard: $snackbar")
        for (button in listOf("Save", "Keep as it was")) assertTrue(onNodeWithText(button).box().bottom <= snackbar.top, "'$button' at ${onNodeWithText(button).box()}, the message at $snackbar")
        editor().assertIsFocused()
        assertTrue(editor().box().top >= onNode(hasScrollToIndexAction()).box().top)
    }

    /** The prohibition of the plan. Something newer has come by another way: then the offer is over, and nothing changes. */
    @Test
    fun undoTakesBackOnlyItsOwnAct() = shell { app ->
        edit(FIRST, "we met Anna")
        save()
        until("the offer") { count(SAVED) == 1 }
        runBlocking { app.graph.transcript.saveLine(app.loaded().lines[1].id, "the next review") }
        undo(SAVED)
        mainClock.advanceTimeBy(1_000)
        waitForIdle()
        assertEquals(listOf("we met Anna", "the next review"), app.stored())
        assertEquals(listOf(1, 1, 0), listOf(count("we met Anna"), count("the next review"), count(REFUSED)))
    }

    /** What is typed in an open editor is never lost by an undo, also of the very line that is edited. */
    @Test
    fun undoLeavesTheEditor() = shell { app ->
        edit(FIRST, "we met Anna")
        save()
        edit(SECOND, "the next review")
        undoLastChange()
        until("the words of before") { count(FIRST) == 1 }
        onNode(field).assertTextContains("the next review")
        save()
        assertEquals(listOf(FIRST, "the next review"), app.stored())

        edit("the next review", "the next review today")
        undo(SAVED)
        until("the undo") { app.stored()[1] == SECOND }
        onNode(field).assertTextContains("the next review today")
        save()
        assertEquals(listOf(FIRST, "the next review today"), app.stored())
    }

    /** An offer belongs to its recording: it is not made, and not left standing, over another one or over the list. */
    @Test
    fun snackbarStaysWithItsRecording() = shell { app ->
        edit(FIRST, "we met Anna")
        save()
        until("the offer") { count(SAVED) == 1 }
        edit(SECOND, "the next review")
        onNodeWithContentDescription("Back").performClick()
        until("the save") { app.stored()[1] == "the next review" }
        openRecording()
        until("the line") { count("the next review") == 1 }
        waitForIdle()
        assertEquals(0, count(SAVED))
        undoLastChange()
        until("the undo") { count(SECOND) == 1 }
        assertEquals(listOf("we met Anna", SECOND), app.stored())

        edit(SECOND, "the next meeting")
        runOnUiThread { app.graph.transcript.open("another one") } // a tap in the other pane
        until("the save") { app.stored()[1] == "the next meeting" }
        mainClock.advanceTimeBy(500)
        waitForIdle()
        assertEquals(0, count(SAVED))
    }

    private fun ComposeUiTest.openRecording() {
        val row = hasClickAction() and hasContentDescription(TITLE, substring = true)
        until("the library") { onAllNodes(row).fetchSemanticsNodes().isNotEmpty() }
        onNode(row).performClick()
    }

    /**
     * The shell with one recording open that has the [lines], each with the speaker it is said by. The Fold, or the [mac], whose
     * window hands an Escape nobody took on as Back.
     */
    internal fun shell(
        mac: Boolean = false, width: Int = 360, lines: List<Pair<String, String?>> = listOf(FIRST to "s1", SECOND to "s1"), block: ComposeUiTest.(App) -> Unit,
    ) = runSkikoComposeUiTest(Size(1400f, 1000f), Density(1f)) {
        val clock = TestClock()
        val s3 = FakeS3().apply { put("/audio/f1.ogg", Files.readAllBytes(Paths.get(System.getProperty("markora.fixtures")).resolve("opus.ogg"))) }
        val plaud = FakePlaud(bearer = TOKEN, s3Host = s3.host)
        plaud.recordings += FakePlaud.Rec("f1", TITLE, 1_763_990_000_000L, 6_000L)
        val net = FakeNet(plaud, s3)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val platform = JvmTestPlatform(net, TOKEN, clock.now)
        val graph = AppGraph(object : PlatformServices by platform { override val isMac = mac }, net.engine, scope, clock)
        val back = Back()
        var window by mutableStateOf(width)
        try {
            val recording = runBlocking {
                graph.wake(WakeReason.APP_OPEN)
                val recording = graph.db.recordingDao().safeRecordingIds().single()
                val runs = graph.db.transcriptDao()
                runs.insertSpeakers(lines.mapNotNull { it.second }.distinct().mapIndexed { i, id -> SpeakerEntity(id, recording, i + 1) })
                graph.land("run", recording, lines)
                recording
            }
            setContent {
                AppTheme(darkTheme = false) {
                    CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides back) {
                        val escape = Modifier.onKeyEvent {
                            (mac && it.key == Key.Escape && it.type == KeyEventType.KeyDown).also { taken -> if (taken) back.press() }
                        }
                        Box(Modifier.requiredSize(window.dp, 840.dp).then(escape)) {
                            AdaptiveShell(graph.library, graph.settings, platform::newPlayer, windowAdaptiveInfo = adaptiveInfo(window, 840))
                        }
                    }
                }
            }
            openRecording()
            until("the lines") { count(lines[1].first) == 1 }
            block(App(graph, platform.players.single(), back, recording) { window = it })
        } finally {
            scope.cancel()
            runBlocking { scope.coroutineContext[Job]?.join() } // a live query must not meet a closed database
            graph.db.close()
        }
    }

    /** A run with these [lines] becomes the current one. */
    private suspend fun AppGraph.land(run: String, recording: String, lines: List<Pair<String, String?>>) {
        val runs = db.transcriptDao()
        runs.insertRun(
            TranscriptEntity(
                id = run, recordingId = recording, audioSha256 = "ab", deviceId = "device-1", provider = "deepgram", model = "nova-3",
                language = "multi", params = run, createdAtMs = 1,
            ),
        )
        runs.insertLines(
            lines.mapIndexed { i, (text, speaker) ->
                val start = i * LINE_MS
                TranscriptSegmentEntity(
                    transcriptId = run, idx = i, startMs = start, endMs = start + LINE_MS, speakerId = speaker, text = text, words = PackedWords.encode(borders(text, start)),
                )
            },
        )
        runs.complete(run, 1, nextHlc())
    }

    internal companion object {
        const val OPTIONS = "Line options"
        const val REFUSED = "Couldn't save. Your text is still here; try again."
        const val SAVED = "Line saved."
        const val UNDO_LAST = "Undo last change"
        const val SNACKBAR_MS = 10_500L // the long one
        const val TITLE = "Fixture recording one"
        const val FIRST = "we met ana"
        const val SECOND = "the next budget review"
        const val LINE_MS = 3_000L
        const val TOKEN = "at_edit_fixture_0001" // pragma: allowlist secret gitleaks:allow (synthetic test bearer)

        /** One word per space-separated token, 10 ms apart. */
        fun borders(text: String, startMs: Long): List<WordBorder> {
            var at = 0
            return text.split(' ').mapIndexed { i, w ->
                WordBorder(at, at + w.length, startMs + i * 10, startMs + i * 10 + 9).also { at += w.length + 1 }
            }
        }
    }
}
