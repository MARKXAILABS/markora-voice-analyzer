package com.markxailabs.markora.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.ui.detail.DetailPane
import java.awt.Component
import kotlin.test.Test
import kotlin.test.assertEquals
import java.awt.event.KeyEvent as AwtKeyEvent

/**
 * T-15: keys that type never reach the player. The field here stands in for the editor and the find bar; like them it tells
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
        onRoot().performKeyPress(KeyEvent(key, type, codePoint = letter?.code ?: 0, nativeEvent = native))
        waitForIdle()
    }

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
}
