@file:Suppress("DEPRECATION") // LocalClipboardManager: LocalClipboard has no plain-text entry in common code

package com.markxailabs.markora.ui.transcript

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import com.markxailabs.markora.ui.Glyphs
import com.markxailabs.markora.ui.detail.IconAction

/**
 * The button of a line and what it opens (UI-SPEC Surface 2): the acts that apply to this line, in a fixed order. One that does
 * not apply is absent, never grey. [text] is what the line shows now, which in an open editor is the draft.
 */
@Composable
internal fun LineMenu(line: TranscriptLine, text: String, editing: LineEditing, onPlayFrom: (() -> Unit)?, open: Boolean, onOpen: (Boolean) -> Unit, modifier: Modifier) {
    val clipboard = LocalClipboardManager.current
    val actions = editing.actions
    if (open) DisposableEffect(editing) {
        editing.follow.menuOpen = true
        onDispose { editing.follow.menuOpen = false }
    }
    Box(modifier) {
        IconAction(Glyphs.MoreVert, "Line options", Modifier.fillMaxSize()) { onOpen(true) }
        DropdownMenu(expanded = open, onDismissRequest = { onOpen(false) }) {
            @Composable
            fun item(label: String, act: (() -> Unit)?) {
                if (act != null) DropdownMenuItem(text = { Text(label) }, onClick = { onOpen(false); act() })
            }
            item("Play from here", onPlayFrom)
            item("Edit", actions.onEdit?.let { { it(line, null) } })
            item("Copy text", if (text.isBlank()) null else ({ clipboard.setText(AnnotatedString(text)) }))
            item("Rename speaker", actions.onRenameSpeaker?.let { rename -> line.speakerId?.let { { rename(it) } } })
            item("Use Deepgram's text", if (line.edited) actions.onUseMachineText?.let { { it(line) } } else null)
        }
    }
}

/**
 * The other ways to the menu and to the editor: a long press of a finger, the right mouse button, Shift+F10 or the Menu key;
 * and two clicks of the mouse. It only watches until it is sure, so the first tap or click acts at once (UI-SPEC Surface 1).
 */
@Composable
internal fun Modifier.opensMenuAndEditor(onMenu: () -> Unit, onEdit: () -> Unit): Modifier {
    val menu by rememberUpdatedState(onMenu)
    val edit by rememberUpdatedState(onEdit)
    return this
        .onKeyEvent { e ->
            (e.key == Key.Menu || e.key == Key.F10 && e.isShiftPressed).also { if (it && e.type == KeyEventType.KeyDown) menu() }
        }
        .pointerInput(Unit) {
            awaitPointerEventScope {
                var clickedAt: Long? = null
                while (true) {
                    val e = awaitPointerEvent(PointerEventPass.Initial)
                    val change = e.changes.singleOrNull() ?: continue
                    val mouse = change.type == PointerType.Mouse
                    when {
                        e.type == PointerEventType.Release && mouse -> clickedAt = change.uptimeMillis
                        e.type != PointerEventType.Press -> Unit
                        mouse && e.buttons.isSecondaryPressed -> {
                            change.consume()
                            menu()
                        }
                        mouse && e.buttons.isPrimaryPressed -> {
                            val before = clickedAt ?: continue
                            if (change.uptimeMillis - before > viewConfiguration.doubleTapTimeoutMillis) continue
                            change.consume()
                            consumeUntilUp()
                            clickedAt = null
                            edit()
                        }
                        // Taken already, and only what is above the line has seen it: this finger stopped the gliding list.
                        !mouse && !change.isConsumed && staysDown() -> {
                            menu()
                            consumeUntilUp()
                        }
                    }
                }
            }
        }
}

/** False as soon as the finger is lifted, or scrolls: then the list has taken the move. That the words have taken the press itself says nothing. */
private suspend fun AwaitPointerEventScope.staysDown(): Boolean = try {
    withTimeout(viewConfiguration.longPressTimeoutMillis) {
        do {
            val e = awaitPointerEvent(PointerEventPass.Final)
        } while (e.type == PointerEventType.Press || e.changes.all { it.pressed && !it.isConsumed })
    }
    false
} catch (_: PointerEventTimeoutCancellationException) {
    true
}

/** What is left of this press belongs to the act it was: it is no tap on the words, and no scroll. */
private suspend fun AwaitPointerEventScope.consumeUntilUp() {
    do {
        val e = awaitPointerEvent(PointerEventPass.Initial)
        e.changes.forEach { it.consume() }
    } while (e.changes.any { it.pressed })
}
