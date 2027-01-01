package com.markxailabs.markora.ui.transcript

import androidx.compose.foundation.LocalIndication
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
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.transcript.Match
import com.markxailabs.markora.ui.Glyphs
import com.markxailabs.markora.ui.Space
import com.markxailabs.markora.ui.TabularNumbers
import com.markxailabs.markora.ui.activeLanguage
import com.markxailabs.markora.ui.currentLineRail
import com.markxailabs.markora.ui.player.formatTime
import kotlin.math.ceil
import kotlin.math.floor

/** The widest a line, and anything else in its column, gets. */
internal val LINE_MAX_WIDTH = 720.dp

/** The "Line options" button at the end of every header. It is kept free where there is none, so a line wraps the same with and without it. */
private val MENU_WIDTH = 48.dp

/**
 * One line (UI-SPEC "Anatomy of a line"). [speaker] is null where it is the same as on the line before, or not known.
 * A tap on the text goes to the word under it, a tap elsewhere to the line's start (T-15); neither waits for a second tap.
 * Without [onGoTo] it is text to read. The mark of the [current] line is drawn over padding that is always there: it moves nothing.
 * With [editing] its speaker's name asks for another one, and it has its menu and, while it is the line being edited, a field in the place of its text. Then it is no target
 * itself: a space typed in the field would press it.
 * [found] is what the find bar found in it, and [on] the match the user is on, if that is here; [place] gets to know where it stands.
 */
@Composable
internal fun TranscriptLineItem(
    line: TranscriptLine, speaker: String?, current: Boolean, onGoTo: ((TranscriptLine, Int?) -> Unit)?, editing: LineEditing? = null, onPlayFrom: (() -> Unit)? = null,
    found: List<Match> = emptyList(), on: Match? = null, place: MatchPlace? = null,
) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var clicked by remember { mutableStateOf<Int?>(null) } // the character of the last tap, where the editor puts its caret
    var menu by remember { mutableStateOf(false) }
    val draft by remember(editing, line.id) { derivedStateOf { editing?.draft?.value?.takeIf { it.lineId == line.id } } }
    val interaction = remember { MutableInteractionSource() }
    val target = if (onGoTo == null || draft != null) {
        Modifier
    } else {
        Modifier
            .activeLanguage(interaction)
            .clickable(interaction, indication = null, onClickLabel = "Go to this line") {
                clicked = null
                onGoTo(line, null)
            }
            .pointerHoverIcon(PointerIcon.Hand)
    }
    val words = if (onGoTo == null) {
        Modifier
    } else {
        Modifier.pointerInput(line, onGoTo) {
            detectTapGestures { at ->
                clicked = layout?.getOffsetForPosition(at)
                onGoTo(line, clicked)
            }
        }
    }
    val opens = if (editing == null || draft != null) Modifier else Modifier.opensMenuAndEditor({ menu = true }) { editing.actions.onEdit?.invoke(line, clicked) }
    Column(
        Modifier
            .widthIn(max = LINE_MAX_WIDTH)
            .fillMaxWidth()
            .then(opens)
            .then(target)
            .then(if (current) Modifier.currentLineRail() else Modifier)
            .semantics(mergeDescendants = true) {
                if (current) stateDescription = "Current line"
                if (onPlayFrom != null) customActions = listOf(CustomAccessibilityAction("Play from here") { onPlayFrom(); true })
            }
            .padding(start = Space.md, end = Space.md, bottom = Space.sm),
        verticalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        Box(contentAlignment = Alignment.BottomEnd) {
            Box(Modifier.heightIn(min = 48.dp).padding(end = MENU_WIDTH), contentAlignment = Alignment.BottomStart) {
                val rename = editing?.actions?.onRenameSpeaker?.let { ask -> line.speakerId?.let { { ask(it) } } }
                Header(speaker, rename, formatTime(line.startMs), draft?.edited ?: line.edited)
            }
            if (editing != null) LineMenu(line, draft?.text ?: line.text, editing, onPlayFrom, menu, { menu = it }, Modifier.size(MENU_WIDTH))
        }
        val body = MaterialTheme.typography.bodyLarge.merge(WholeRows)
        val open = draft
        if (open != null && editing != null) {
            LineEditor(open, editing)
        } else if (line.text.isBlank()) {
            // The user cleared it (D-12). There is no word to go to, so a tap here is a tap on the line.
            Text("Text removed", style = body, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            val now = { layout?.takeIf { it.layoutInput.text.text == line.text } } // what was laid out, if it is still this text
            val marks = if (found.isEmpty()) Modifier else Modifier.matchMarks(found, on, now)
            val sought = if (on != null && place != null) Modifier.bringIntoViewRequester(place.requester) else Modifier
            if (on != null && place != null) DisposableEffect(place, on, line.text) {
                val here = MatchPlace.Of(on) { now()?.rowsOf(on)?.firstOrNull() }
                place.of = here
                onDispose { if (place.of === here) place.of = null } // the line of the next match may have come first
            }
            Text(line.text, words.then(sought).then(marks), style = body, onTextLayout = { layout = it })
        }
    }
}

/**
 * Behind the letters, from where they have been laid out: no style of the text changes, so none can move it (M-03). Two shapes, not
 * two colours: a line on the lower edge of the row, and a closed box for [on], around the letters. Both end half a stroke below that
 * edge: the deepest Hindi signs leave only 1 dp free above it, and the next row leaves 4 below it (M-07).
 */
@Composable
private fun Modifier.matchMarks(found: List<Match>, on: Match?, text: () -> TextLayoutResult?): Modifier {
    val c = MaterialTheme.colorScheme
    val (line, box) = c.outline to c.onSurface
    return drawBehind {
        val laidOut = text() ?: return@drawBehind
        val thick = 2.dp.toPx()
        for (match in found) for (row in laidOut.rowsOf(match)) {
            val low = row.bottom + floor(thick / 2)
            if (match == on) {
                val edge = Rect(row.left - thick, row.top, row.right + thick, low).deflate(thick / 2)
                drawRect(box, edge.topLeft, edge.size, style = Stroke(thick))
            } else {
                drawRect(line, Offset(row.left, low - thick), Size(row.width, thick))
            }
        }
    }
}

/** The part of each row that [match] takes, on whole pixels and as high as the row: one with Hindi in it can be higher than the next. */
private fun TextLayoutResult.rowsOf(match: Match): List<Rect> = (getLineForOffset(match.start)..getLineForOffset(match.end - 1)).mapNotNull { row ->
    val from = maxOf(match.start, getLineStart(row))
    val to = minOf(match.end, getLineEnd(row, visibleEnd = true))
    if (from >= to) return@mapNotNull null
    // Not `getPathForRange`: for a part of a Hindi syllable, as "प" in "पू", it is empty.
    val end = when {
        to < getLineEnd(row) -> getHorizontalPosition(to, usePrimaryDirection = true)
        getBidiRunDirection(to - 1) == ResolvedTextDirection.Rtl -> getLineLeft(row)
        else -> getLineRight(row)
    }
    var at = from
    var start = getHorizontalPosition(at, usePrimaryDirection = true)
    while (start == end && at > getLineStart(row)) start = getHorizontalPosition(--at, usePrimaryDirection = true) // a sign alone: its whole syllable
    val bottom = if (row < lineCount - 1) getLineTop(row + 1) else size.height.toFloat()
    Rect(floor(minOf(start, end)), getLineTop(row), ceil(maxOf(start, end)), bottom)
}

/** The first and the last row are as high as those between them, so a line's height is a whole number of rows and a mark above or below a letter has its room. */
private val WholeRows = TextStyle(lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Proportional, LineHeightStyle.Trim.None))

/**
 * Name, time and edited mark on one baseline. Where they do not fit, the name gives way, but never below 48 dp of it: from
 * there on the mark goes on below (an edited line hours into a recording, at a text size of 2.0). Time and mark are never cut.
 * With [onName] the name is a target as high as the header, and looks as it does without.
 */
@Composable
private fun Header(speaker: String?, onName: (() -> Unit)?, time: String, edited: Boolean) {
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
            if (onName != null) {
                val interaction = remember { MutableInteractionSource() }
                Box(
                    Modifier
                        .activeLanguage(interaction)
                        .clickable(interaction, LocalIndication.current, role = Role.Button, onClick = onName)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .semantics { contentDescription = "Rename $speaker" },
                )
            }
        }
    }) { parts, constraints ->
        val room = constraints.maxWidth
        val gap = Space.sm.roundToPx()
        val finger = 48.dp.roundToPx()
        val timeBox = parts[0].measure(Constraints())
        val mark = parts[1].measure(Constraints())
        val markRoom = if (edited) gap + mark.width else 0
        val least = parts.getOrNull(2)?.let { (if (onName != null) finger else minOf(it.maxIntrinsicWidth(Constraints.Infinity), finger)) + gap } ?: 0
        val below = least + timeBox.width + markRoom > room
        val name = parts.getOrNull(2)?.measure(Constraints(maxWidth = (room - gap - timeBox.width - if (below) 0 else markRoom).coerceAtLeast(0)))

        val row = listOfNotNull(name, timeBox, mark.takeIf { edited && !below })
        val baseline = row.maxOf { it[FirstBaseline] }
        val first = row.maxOf { baseline - it[FirstBaseline] + it.height }
        val rows = if (edited && below) first + mark.height else first
        // The target is laid over the rows and not around the name: so it is high enough, and the header no higher than without it.
        val target = parts.getOrNull(3)?.measure(Constraints.fixed(maxOf(name?.width ?: 0, finger), maxOf(rows, finger)))
        val height = target?.height ?: rows
        layout(room, height) {
            val top = height - rows
            var x = 0
            for (part in row) {
                part.placeRelative(x, top + baseline - part[FirstBaseline])
                x += (if (part === name && target != null) target.width else part.width) + gap
            }
            if (edited && below) mark.placeRelative(0, top + first)
            target?.placeRelative(0, 0)
        }
    }
}
