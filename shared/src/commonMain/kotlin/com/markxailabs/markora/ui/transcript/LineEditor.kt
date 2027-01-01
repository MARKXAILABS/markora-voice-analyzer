package com.markxailabs.markora.ui.transcript

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import com.markxailabs.markora.ui.QuietButton
import com.markxailabs.markora.ui.Space
import kotlinx.coroutines.flow.collectLatest

/**
 * The text of a line while it is edited (D-16, UI-SPEC Surface 2). Every letter goes to the controller at once, so nothing is
 * lost with this field; it has the focus and is ready to type in when it opens, also after a fold. While a save is under way it
 * stays a field: one that takes no letters would give its keys to the player (T-15).
 */
@Composable
internal fun LineEditor(draft: LineDraft, editing: LineEditing) {
    val actions = editing.actions
    var field by remember { mutableStateOf(TextFieldValue(draft.text, TextRange(draft.caret))) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val place = remember { BringIntoViewRequester() }
    var height by remember { mutableStateOf(0) }
    LaunchedEffect(editing.follow) {
        focus.requestFocus()
        // Again when a row is added and when the phone's keyboard takes its part of the list.
        snapshotFlow { height to editing.follow.list.layoutInfo.viewportSize.height }.collectLatest {
            while (editing.follow.aiming) withFrameNanos {} // the click that opened it scrolls nothing (03-31); this comes after it
            place.bringIntoView()
        }
    }
    Column(Modifier.fillMaxWidth().bringIntoViewRequester(place).onSizeChanged { height = it.height }) {
        OutlinedTextField(
            value = field,
            onValueChange = { new ->
                field = new.copy(text = new.text.map { if (it in LINE_BREAKS) ' ' else it }.joinToString("")) // letter for letter, so the caret stays right
                actions.onDraft(field.text, field.selection.end)
            },
            modifier = Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { editing.typing = it.isFocused }.onPreviewKeyEvent { e ->
                val act: () -> Unit = when (e.key) {
                    Key.Enter, Key.NumPadEnter -> actions.onSaveDraft
                    Key.Escape -> actions.onDropDraft
                    Key.Tab -> ({ focusManager.moveFocus(if (e.isShiftPressed) FocusDirection.Previous else FocusDirection.Next) })
                    else -> return@onPreviewKeyEvent false
                }
                if (e.type == KeyEventType.KeyDown) act()
                true
            },
            textStyle = MaterialTheme.typography.bodyLarge,
            isError = draft.failed,
            supportingText = if (draft.failed) ({ Text("Couldn't save. Your text is still here; try again.") }) else null,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { actions.onSaveDraft() }),
        )
        FlowRow(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(Space.sm, Alignment.End)) {
            QuietButton(onClick = actions.onDropDraft, label = "Keep as it was")
            QuietButton(onClick = actions.onSaveDraft, label = "Save")
        }
    }
}

private const val LINE_BREAKS = "\n\r\u0085\u2028\u2029"
