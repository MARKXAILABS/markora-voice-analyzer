package com.markxailabs.markora.ui.transcript

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.ui.Glyphs
import com.markxailabs.markora.ui.Space
import com.markxailabs.markora.ui.TabularNumbers
import com.markxailabs.markora.ui.activeLanguage
import com.markxailabs.markora.ui.currentLineRail
import com.markxailabs.markora.ui.player.formatTime

/** The widest a line, and anything else in its column, gets. */
internal val LINE_MAX_WIDTH = 720.dp

/** Kept free at the end of every header for the "Line options" button (03-36), so nothing moves when it comes. */
private val MENU_WIDTH = 48.dp

/**
 * One line (UI-SPEC "Anatomy of a line"). [speaker] is null where it is the same as on the line before, or not known.
 * A tap on the text goes to the word under it, a tap elsewhere to the line's start (T-15); neither waits for a second tap.
 * Without [onGoTo] it is text to read. The mark of the [current] line is drawn over padding that is always there: it moves nothing.
 */
@Composable
internal fun TranscriptLineItem(line: TranscriptLine, speaker: String?, current: Boolean, onGoTo: ((TranscriptLine, Int?) -> Unit)?) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val interaction = remember { MutableInteractionSource() }
    val target = if (onGoTo == null) {
        Modifier
    } else {
        Modifier
            .activeLanguage(interaction)
            .clickable(interaction, indication = null, onClickLabel = "Go to this line") { onGoTo(line, null) }
            .pointerHoverIcon(PointerIcon.Hand)
    }
    val words = if (onGoTo == null) {
        Modifier
    } else {
        Modifier.pointerInput(line, onGoTo) { detectTapGestures { at -> onGoTo(line, layout?.getOffsetForPosition(at)) } }
    }
    Column(
        Modifier
            .widthIn(max = LINE_MAX_WIDTH)
            .fillMaxWidth()
            .then(target)
            .then(if (current) Modifier.currentLineRail() else Modifier)
            .semantics(mergeDescendants = true) { if (current) stateDescription = "Current line" }
            .padding(start = Space.md, end = Space.md, bottom = Space.sm),
        verticalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        Box(Modifier.heightIn(min = 48.dp).padding(end = MENU_WIDTH), contentAlignment = Alignment.BottomStart) {
            Header(speaker, formatTime(line.startMs), line.edited)
        }
        val body = MaterialTheme.typography.bodyLarge.merge(WholeRows)
        if (line.text.isBlank()) {
            // The user cleared it (D-12). There is no word to go to, so a tap here is a tap on the line.
            Text("Text removed", style = body, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Text(line.text, words, style = body, onTextLayout = { layout = it })
        }
    }
}

/** The first and the last row are as high as those between them, so a line's height is a whole number of rows and a mark above or below a letter has its room. */
private val WholeRows = TextStyle(lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Proportional, LineHeightStyle.Trim.None))

/**
 * Name, time and edited mark on one baseline. Where they do not fit, the name gives way, but never below 48 dp of it: from
 * there on the mark goes on below (an edited line hours into a recording, at a text size of 2.0). Time and mark are never cut.
 */
@Composable
private fun Header(speaker: String?, time: String, edited: Boolean) {
    val c = MaterialTheme.colorScheme
    val caption = MaterialTheme.typography.bodySmall
    Layout({
        Text(time, style = caption.merge(TabularNumbers), color = c.onSurfaceVariant, maxLines = 1, softWrap = false)
        // Always there, so the order below holds; empty it takes no room and says nothing.
        Row(horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalAlignment = Alignment.CenterVertically) {
            if (edited) {
                Icon(Glyphs.Edit, contentDescription = null, Modifier.size(16.dp), tint = c.onSurfaceVariant)
                Text("Edited", style = caption, color = c.onSurfaceVariant, maxLines = 1, softWrap = false)
            }
        }
        if (speaker != null) {
            Text(speaker, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }) { parts, constraints ->
        val room = constraints.maxWidth
        val gap = Space.sm.roundToPx()
        val timeBox = parts[0].measure(Constraints())
        val mark = parts[1].measure(Constraints())
        val markRoom = if (edited) gap + mark.width else 0
        val least = parts.getOrNull(2)?.let { minOf(it.maxIntrinsicWidth(Constraints.Infinity), 48.dp.roundToPx()) + gap } ?: 0
        val below = least + timeBox.width + markRoom > room
        val name = parts.getOrNull(2)?.measure(Constraints(maxWidth = (room - gap - timeBox.width - if (below) 0 else markRoom).coerceAtLeast(0)))

        val row = listOfNotNull(name, timeBox, mark.takeIf { edited && !below })
        val baseline = row.maxOf { it[FirstBaseline] }
        val height = row.maxOf { baseline - it[FirstBaseline] + it.height }
        layout(room, if (edited && below) height + mark.height else height) {
            var x = 0
            for (part in row) {
                part.placeRelative(x, baseline - part[FirstBaseline])
                x += part.width + gap
            }
            if (edited && below) mark.placeRelative(0, height)
        }
    }
}
