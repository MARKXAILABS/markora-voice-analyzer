package com.markxailabs.markora.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.InternalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.room3.useReaderConnection
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.fakes.fixed
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.ui.detail.DetailActions
import com.markxailabs.markora.ui.detail.DetailPane
import com.markxailabs.markora.ui.detail.RecordingDetail
import com.markxailabs.markora.ui.library.LocalDateText
import com.markxailabs.markora.ui.library.RecordingRowModel
import com.markxailabs.markora.ui.shell.DETAIL_PANE_TAG
import com.markxailabs.markora.ui.shell.SystemDateText
import com.markxailabs.markora.ui.transcript.LineDraft
import com.markxailabs.markora.ui.transcript.TranscriptActions
import com.markxailabs.markora.ui.transcript.TranscriptLine
import com.markxailabs.markora.ui.transcript.TranscriptUi
import com.markxailabs.markora.vault.VaultState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import java.awt.Component
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import java.awt.event.KeyEvent as AwtKeyEvent

/**
 * T-15: keys that type never reach the player. The field in [pane] stands in for the editor and the find bar; like them it tells
 * the pane nothing about itself. Run by CI only; `tools/proof/ci-cases.txt` names every case, so none can be left out unseen.
 */
@OptIn(ExperimentalTestApi::class)
class TranscriptKeysUiTest {
    private val calls = mutableListOf<String>() // what the player was told
    private var typed by mutableStateOf(TextFieldValue())
    private var saves = 0

    private fun pane(test: ComposeUiTest.() -> Unit) = runComposeUiTest {
        setContent {
            AppTheme(darkTheme = false) {
                Box(Modifier.requiredSize(600.dp, 700.dp)) {
                    DetailPane(plays = true, onPlayPause = { calls += "playPause" }, onSkip = { calls += "skip($it)" }) {
                        Column {
                            Text("Standup") // empty ground: it takes no click
                            OutlinedTextField(typed, { typed = it }, singleLine = true) // one line, so that Tab leaves it
                            QuietButton(onClick = { saves++ }, label = "Save")
                        }
                    }
                }
            }
        }
        test()
    }

    private fun ComposeUiTest.field() = onNode(hasSetTextAction())

    private fun ComposeUiTest.clickGround() = onNodeWithText("Standup").performMouseInput { click() }

    /** One key as the Mac sends it: pressed, typed when it has a letter, let go. `pressKey` leaves out the middle one, the only one a field types on. */
    private fun ComposeUiTest.stroke(key: Key, letter: Char? = null) {
        send(KeyEventType.KeyDown, key)
        if (letter != null) send(KeyEventType.Unknown, Key.Unknown, letter)
        send(KeyEventType.KeyUp, key)
    }

    @OptIn(InternalComposeUiApi::class)
    private fun ComposeUiTest.send(type: KeyEventType, key: Key, letter: Char? = null) {
        val native = letter?.let { AwtKeyEvent(object : Component() {}, AwtKeyEvent.KEY_TYPED, 0L, 0, AwtKeyEvent.VK_UNDEFINED, it) }
        press(KeyEvent(key, type, codePoint = letter?.code ?: 0, nativeEvent = native))
    }

    /**
     * Gives a key to the scene, as the app's window does. Compose chooses there who gets it: an open menu or dialog, else the window's own
     * content. The tooltip of a focused button is a root of its own for a test, but takes no focus, so it never gets a key. False: nobody took it.
     */
    @OptIn(InternalComposeUiApi::class, InternalTestApi::class)
    private fun ComposeUiTest.press(key: KeyEvent): Boolean =
        runOnUiThread { (this as SkikoComposeUiTest).scene.sendKeyEvent(key) }.also { waitForIdle() }

    private fun ComposeUiTest.space() = stroke(Key.Spacebar, ' ')

    /** The button stays down for a while, as a hand holds it: whoever takes the focus at the press has it by then. */
    private fun ComposeUiTest.pressField(x: Float) {
        field().performMouseInput {
            moveTo(Offset(x, height / 2f))
            press()
        }
        waitForIdle()
        field().assertIsFocused()
        field().performMouseInput { release() }
        waitForIdle()
        field().assertIsFocused()
    }

    @Test
    fun spaceTypesInAField() = pane {
        field().performMouseInput { click() }
        stroke(Key.A, 'a')
        space()
        stroke(Key.B, 'b')
        assertEquals("a b", typed.text)
        assertEquals(emptyList(), calls)
    }

    @Test
    fun arrowsMoveTheCaret() = pane {
        typed = TextFieldValue("ab")
        pressField(x = 100f) // right of the text: the caret goes to its end
        val carets = listOf(Key.DirectionLeft, Key.DirectionLeft, Key.DirectionLeft, Key.DirectionRight).map {
            stroke(it)
            typed.selection
        }
        assertEquals(listOf(1, 0, 0, 1).map { TextRange(it) }, carets, "at the end of the text an arrow is still the field's")
        assertEquals(emptyList(), calls)
    }

    @Test
    fun mousePressKeepsFieldFocus() = pane {
        typed = TextFieldValue("ab")
        clickGround()
        space()
        assertEquals("ab" to listOf("playPause"), typed.text to calls.toList(), "the pane has the keys to begin with")
        calls.clear()

        pressField(x = 100f)
        pressField(x = 4f) // on the edge, beside the text; the field had the focus already
        space()
        assertEquals(" ab" to emptyList<String>(), typed.text to calls.toList())

        onNodeWithText("Standup").performMouseInput { rightClick() }
        waitForIdle()
        field().assertIsFocused()

        clickGround()
        waitForIdle()
        field().assertIsNotFocused()
        space()
        assertEquals(" ab" to listOf("playPause"), typed.text to calls.toList(), "a click on empty ground gives the keys back")
    }

    @Test
    fun keysWorkAgainAfterTheField() = pane {
        field().performMouseInput { click() }
        pressField(x = 100f) // an empty field
        space()
        assertEquals(" " to emptyList<String>(), typed.text to calls.toList())
        clickGround()
        space()
        stroke(Key.DirectionLeft)
        stroke(Key.DirectionRight)
        assertEquals(" " to listOf("playPause", "skip(-15000)", "skip(15000)"), typed.text to calls.toList())
    }

    /** The editor of a line itself, in the whole detail with a recording that plays. Nothing in it says a word to the pane about its keys. */
    @Test
    fun realEditorKeepsItsKeys() = runComposeUiTest {
        val drafts = MutableStateFlow(mapOf("r" to LineDraft(1, "")))
        val actions = TranscriptActions(
            onGoTo = { _, _ -> calls += "goTo" }, drafts = drafts, onPlayFrom = { calls += "playFrom" },
            onEdit = { _, _ -> }, onDraft = { line, text, caret -> drafts.value = mapOf("r" to LineDraft(line, text, caret)) },
            onSaveDraft = { saves++ },
        )
        setContent {
            AppTheme(darkTheme = false) {
                CompositionLocalProvider(LocalDateText provides SystemDateText) {
                    Box(Modifier.requiredSize(600.dp, 700.dp)) {
                        RecordingDetail(
                            RecordingRowModel("r", "Standup", 1_764_000_000_000L, 9_000L, SourceKind.PLAUD, VaultState.SAFE, null, remoteGone = false, folderId = null),
                            fixed(PlayerState(PlayerStatus.PLAYING, 500, 9_000, 1.0f, null)),
                            DetailActions(onPlayPause = { calls += "playPause" }, onSeek = { calls += "seek($it)" }, onSkip = { calls += "skip($it)" }),
                            transcript = TranscriptUi.Loaded("r", listOf(TranscriptLine(1, 0, 900, null, "one", edited = false)), emptyList()),
                            currentLine = 0, transcriptActions = actions,
                        )
                    }
                }
            }
        }
        waitForIdle()
        field().assertIsFocused() // it is ready to type in when it opens
        stroke(Key.A, 'a')
        space()
        stroke(Key.B, 'b')
        stroke(Key.DirectionLeft)
        stroke(Key.C, 'c')
        assertEquals("a cb", drafts.value.getValue("r").text)
        assertEquals(emptyList(), calls)
        stroke(Key.Enter, '\n')
        assertEquals("a cb" to 1, drafts.value.getValue("r").text to saves, "Return saves, and is no line break")
        assertEquals(emptyList(), calls)
    }

    /** The rule is about text fields alone: Space presses the button that has the focus, and there the arrows are the player's. */
    @Test
    fun buttonsKeepSpace() = pane {
        repeat(2) { stroke(Key.Tab) } // the pane, the field
        field().assertIsFocused()
        space()
        assertEquals(Triple(" ", 0, emptyList<String>()), Triple(typed.text, saves, calls.toList()))
        stroke(Key.Tab)
        space()
        assertEquals(Triple(" ", 1, emptyList<String>()), Triple(typed.text, saves, calls.toList()))
        stroke(Key.DirectionRight)
        assertEquals(listOf("skip(15000)"), calls)
    }

    // ---- the window's shortcuts, over the whole shell (UI-SPEC "Keyboard and pointer (Mac)") ---------------

    private val whole = TranscriptEditUiTest()

    /** A text field takes its undo by the keys of the system it runs on, whatever the shell is told. CI runs this on Linux. */
    private val onAMac = System.getProperty("os.name").startsWith("Mac")

    /** [key] with Cmd on the [mac], with Ctrl elsewhere. False: nobody took it. */
    @OptIn(InternalComposeUiApi::class)
    private fun ComposeUiTest.chord(key: Key, mac: Boolean = true, shift: Boolean = false, alt: Boolean = false, command: Boolean = true): Boolean =
        listOf(KeyEventType.KeyDown, KeyEventType.KeyUp).map { type ->
            press(KeyEvent(key, type, isCtrlPressed = command && !mac, isMetaPressed = command && mac, isAltPressed = alt, isShiftPressed = shift))
        }.first()

    private fun ComposeUiTest.findField() = onNode(hasSetTextAction() and hasText("Find"))
    private fun ComposeUiTest.fields() = onAllNodes(hasSetTextAction() and hasAnyAncestor(hasTestTag(DETAIL_PANE_TAG))).fetchSemanticsNodes().size
    private fun ComposeUiTest.until(what: String, check: () -> Boolean) = with(whole) { until(what, check) }
    private fun ComposeUiTest.count(of: String) = with(whole) { count(of) }

    /** [line] reads [text] now, and the offer to undo that is on the screen; not the one of an earlier change. */
    private fun ComposeUiTest.change(app: TranscriptEditUiTest.App, line: String, text: String) {
        val earlier = app.graph.transcript.actions.offer
        with(whole) { edit(line, text) }
        onNodeWithText("Save").performClick()
        until("the offer") { app.graph.transcript.actions.offer !== earlier && count("Undo") == 1 }
    }

    /** From the library too, and where nothing has the focus. In an open bar the text to look for is selected, to be typed over. */
    @Test
    fun cmdFOpensAndSelects() {
        for (mac in listOf(true, false)) whole.shell(mac = mac, width = 1000) { app ->
            val find = app.graph.transcript.actions.find
            chord(Key.F, mac = !mac)
            assertNull(find.value, "mac=$mac: the other system's keys")
            chord(Key.F, mac, shift = true)
            chord(Key.F, mac, alt = true)
            chord(Key.F, mac, command = false)
            assertNull(find.value, "mac=$mac: other keys")

            chord(Key.F, mac)
            findField().assertIsFocused()
            findField().performTextInput("budget")
            until("the match") { count("1 of 1") == 1 }
            onNode(hasSetTextAction() and hasText("Replace with (empty removes the word)")).requestFocus()
            chord(Key.F, mac)
            findField().assertIsFocused()
            assertEquals(TextRange(0, 6), findField().fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange], "mac=$mac")
            assertEquals("budget", find.value?.query)

            runOnUiThread { app.graph.transcript.actions.onCloseFind() }
            waitForIdle()
            onNode(hasClickAction() and hasContentDescription("Fixture recording one", substring = true)).requestFocus()
            app.window(360) // the row that had the focus is gone, and nothing else has it
            waitForIdle()
            chord(Key.F, mac)
            findField().assertIsFocused()
        }
    }

    @Test
    fun cmdFWithoutTranscript() = whole.shell(mac = true, width = 1000) { app ->
        val find = app.graph.transcript.actions.find
        onNode(hasText("Settings") and hasClickAction()).performClick()
        waitForIdle()
        chord(Key.F)
        assertNull(find.value, "the transcript is not on the screen")
        onNode(hasText("Library") and hasClickAction()).performClick()
        waitForIdle()
        runOnUiThread { app.graph.library.select(null) }
        waitForIdle()
        chord(Key.F)
        assertNull(find.value, "no recording is open")
        assertEquals(0, fields())
    }

    /** The last change, whichever it was; its offer on the screen ends with it. An undo is a change too, so the next one brings it back (03-17). */
    @Test
    fun cmdZUndoesTranscript() {
        for (mac in listOf(true, false)) whole.shell(mac = mac, width = 1000) { app ->
            val actions = app.graph.transcript.actions
            val before = app.stored()
            assertFalse(actions.canUndo.value)
            assertFalse(chord(Key.Z, mac), "mac=$mac: there is nothing to take back")
            assertEquals(before to emptyList(), app.stored() to app.edits())
            assertEquals(0, count("Undo") + count(TranscriptEditUiTest.REFUSED), "mac=$mac: a notice about nothing")

            change(app, before[0], "we met Anna")
            change(app, before[1], "the next review")
            val both = listOf("we met Anna", "the next review")
            assertEquals(both, app.stored())
            val offer = assertNotNull(actions.offer)
            assertTrue(offer.isActive)
            assertTrue(chord(Key.Z, mac))
            assertFalse(offer.isActive, "mac=$mac: the offer is about a change that is gone")
            until("the last change taken back") { app.stored() == listOf("we met Anna", before[1]) }
            until("the end of the offer, and what was done") { count(TranscriptEditUiTest.SAVED) == 0 && count("1 line changed back.") == 1 }

            val edits = app.edits()
            assertFalse(chord(Key.Z, mac, shift = true), "mac=$mac: with Shift")
            assertFalse(chord(Key.Z, mac = !mac), "mac=$mac: the other system's keys")
            assertEquals(listOf("we met Anna", before[1]) to edits, app.stored() to app.edits())

            assertTrue(chord(Key.Z, mac))
            until("the last change brought back, and the first one as it was") { app.stored() == both }
        }
    }

    /** In a text field it is the field's own, also where that has nothing to take back. */
    @Test
    fun cmdZInFieldIsTheFields() = whole.shell(mac = onAMac, width = 1000) { app ->
        val before = app.stored()
        change(app, before[0], "we met Anna")
        chord(Key.F, onAMac)
        findField().assertIsFocused()
        chord(Key.Z, onAMac)
        assertEquals("we met Anna", app.stored()[0], "an empty field")
        findField().performTextInput("budget")
        waitForIdle()
        chord(Key.Z, onAMac)
        assertEquals("", app.graph.transcript.actions.find.value?.query, "what was typed is taken back")
        assertEquals("we met Anna", app.stored()[0])

        runOnUiThread { app.graph.transcript.actions.onCloseFind() }
        waitForIdle()
        with(whole) { choose("the next budget review", "Edit") }
        until("the editor") { fields() == 1 }
        chord(Key.Z, onAMac)
        assertEquals("we met Anna", app.stored()[0], "the editor of a line")
    }

    /** In a field Escape is for what that field belongs to: the bar closes, and the open editor stays with its text. The next one is nobody's, and saves. */
    @Test
    fun escapeInTheBarIsTheBars() = whole.shell(mac = true, width = 1000) { app ->
        chord(Key.F)
        with(whole) { choose("the next budget review", "Edit") }
        until("the editor") { fields() == 3 }
        onNode(hasSetTextAction() and hasText("the next budget review")).performTextReplacement("the next review")
        chord(Key.F)
        findField().assertIsFocused()
        chord(Key.Escape, command = false)
        assertEquals(listOf("the next review"), app.graph.transcript.actions.drafts.value.values.map { it.text })
        assertEquals(1, fields(), "the editor, and no bar")
        assertEquals(emptyList(), app.edits())

        chord(Key.Escape, command = false)
        until("the editor to close") { fields() == 0 }
        assertEquals("the next review", app.stored()[1])
        assertEquals(app.recording, app.graph.library.selected.value, "the recording is still open")
    }

    /** One thing at a time, from the inside: the menu, the editor, which saves its draft, the bar. */
    @Test
    fun escapeClosesInnermost() = whole.shell(mac = true, width = 1000) { app ->
        fun open() = Triple(onAllNodes(isPopup() and hasAnyDescendant(hasText("Edit"))).fetchSemanticsNodes().size, app.graph.transcript.actions.drafts.value.size, fields())
        chord(Key.F)
        with(whole) { choose("the next budget review", "Edit") }
        until("the editor") { fields() == 3 }
        onNode(hasContentDescription("Line options") and hasAnyAncestor(hasText("we met ana"))).performClick()
        waitForIdle()
        val seen = mutableListOf(open())
        repeat(3) { i ->
            // The window makes every Escape that nobody took a back event; the harness does so only for its own layer, which a menu is not in.
            if (i == 0) runOnUiThread { app.back.press() } else chord(Key.Escape, command = false)
            if (i == 1) until("the editor to close") { fields() < 3 }
            waitForIdle()
            seen += open()
        }
        assertEquals(listOf(Triple(1, 1, 3), Triple(0, 1, 3), Triple(0, 0, 2), Triple(0, 0, 0)), seen.toList())
        assertEquals(app.recording, app.graph.library.selected.value, "the recording is still open")
        assertEquals(emptyList(), app.edits())

        // A tooltip that the focus has opened is one more thing, and the innermost.
        chord(Key.F)
        with(whole) { choose("the next budget review", "Edit") }
        until("the editor") { fields() == 3 }
        onNode(hasSetTextAction() and hasText("the next budget review")).performTextReplacement("the next review")
        stroke(Key.Tab) // the keyboard is in use, so a button can have the focus
        onNode(hasContentDescription("Line options") and hasAnyAncestor(hasText("we met ana"))).requestFocus()
        waitForIdle()
        fun hinted() = open().copy(first = count("Line options"))
        val left = listOf(hinted()) + List(3) { i ->
            chord(Key.Escape, command = false)
            if (i == 1) until("the editor to close") { fields() < 3 }
            hinted()
        }
        assertEquals(listOf(Triple(1, 1, 3), Triple(0, 1, 3), Triple(0, 0, 2), Triple(0, 0, 0)), left, "the tooltip, the editor, the bar")
        assertEquals(app.recording, app.graph.library.selected.value)
        assertEquals(listOf("we met ana", "the next review"), app.stored(), "beside the editor's field Escape saves")
    }

    /** In both fields of the bar. Return in "Replace with" replaces nothing. */
    @Test
    fun returnNextShiftReturnPrevious() = whole.shell(mac = true, width = 1000, lines = listOf("ana one" to "s1", "ana two" to "s1", "ana three" to "s1")) { app ->
        val before = app.stored()
        chord(Key.F)
        findField().performTextInput("ana")
        until("the count") { count("1 of 3") == 1 }
        for (field in listOf("Find", "Replace with (empty removes the word)")) {
            onNode(hasSetTextAction() and hasText(field)).requestFocus()
            val seen = listOf(false, false, false, true, true).map { back ->
                chord(Key.Enter, command = false, shift = back)
                app.graph.transcript.actions.find.value!!.at
            }
            assertEquals(listOf(1, 2, 0, 2, 1), seen, field)
            chord(Key.Enter, command = false, shift = true)
        }
        assertEquals(before, app.stored())
        assertEquals(emptyList(), app.moves(), "looking is not going there")
    }

    @Test
    fun returnOnAFocusedLineGoesThere() = whole.shell(mac = true, width = 1000) { app ->
        stroke(Key.Tab) // the keyboard is in use, so a line can have the focus
        app.player.calls.clear()
        val line = onNode(hasText("the next budget review") and hasClickAction() and !hasSetTextAction())
        line.requestFocus()
        line.assertIsFocused()
        chord(Key.Enter, command = false)
        until("the position") { app.moves().isNotEmpty() }
        assertEquals(1, app.moves().size, "${app.moves()}")
        assertTrue(app.moves().single().startsWith("seekTo("), "there, and no sound: ${app.moves()}")
    }

    /** No key and no chord asks for a transcript, asks for a price, or gives a line Deepgram's text back. */
    @Test
    fun noShortcutSpends() {
        for (mac in listOf(true, false)) whole.shell(mac = mac, width = 1000) { app ->
            change(app, "we met ana", "we met Anna")
            val actions = app.graph.transcript.actions
            fun rows() = runBlocking {
                app.graph.db.useReaderConnection { c ->
                    c.usePrepared("SELECT (SELECT COUNT(*) FROM transcript), (SELECT COUNT(*) FROM job WHERE kind = 'TRANSCRIBE'), (SELECT COUNT(*) FROM transcript_edit)") {
                        it.step()
                        listOf(it.getInt(0), it.getInt(1), it.getInt(2))
                    }
                }
            }
            val before = rows() to app.stored()
            val keys = ((AwtKeyEvent.VK_A..AwtKeyEvent.VK_Z) + (AwtKeyEvent.VK_0..AwtKeyEvent.VK_9) + (AwtKeyEvent.VK_F1..AwtKeyEvent.VK_F12)).map { Key(it) } +
                listOf(Key.Enter, Key.Delete, Key.Backspace, Key.Comma, Key.Period, Key.Slash)
            for (key in keys) for (shift in listOf(false, true)) for (alt in listOf(false, true)) for (command in listOf(false, true)) {
                if (key == Key.Z && command && !shift && !alt) continue // takes back the change: `cmdZUndoesTranscript`
                chord(key, mac, shift, alt, command)
                val what = "mac=$mac: $key shift=$shift alt=$alt command=$command"
                assertEquals(0, onAllNodes(isDialog()).fetchSemanticsNodes().size, "$what opens a dialog")
                assertEquals(emptyMap(), actions.drafts.value, what)
                if (actions.find.value != null) {
                    runOnUiThread { actions.onCloseFind() }
                    waitForIdle()
                }
            }
            assertEquals(before, rows() to app.stored(), "mac=$mac")
        }
    }
}
