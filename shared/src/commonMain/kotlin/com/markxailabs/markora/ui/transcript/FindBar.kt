package com.markxailabs.markora.ui.transcript

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.selectAll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldLabelPosition
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.markxailabs.markora.transcript.Match
import com.markxailabs.markora.ui.Glyphs
import com.markxailabs.markora.ui.QuietButton
import com.markxailabs.markora.ui.QuietFilterChip
import com.markxailabs.markora.ui.RoomFor
import com.markxailabs.markora.ui.Space
import com.markxailabs.markora.ui.TabularNumbers
import com.markxailabs.markora.ui.detail.IconAction
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

/**
 * "Find and replace" in the place of the detail's top bar (D-16, UI-SPEC Surface 3): four rows in a narrow pane, two from
 * [TWO_ROWS_FROM] on, and the same parts in both, so a fold takes the focus from none of them. What cannot be done without a match
 * is not drawn, but keeps its place, so nothing moves while the user types.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FindBar(find: FindUi, actions: TranscriptActions) {
    val query = rememberField(find.query, actions.onFindText)
    val by = rememberField(find.by, actions.onReplaceText)
    val focus = remember { FocusRequester() }
    LaunchedEffect(find.asked) {
        query.edit { selectAll() }
        focus.requestFocus()
    }
    val n = find.found?.matches?.size ?: 0
    val some = n > 0
    val keys = Modifier.fillMaxWidth().onPreviewKeyEvent { e ->
        val act: () -> Unit = when (e.key) {
            Key.Enter, Key.NumPadEnter -> ({ actions.onFindStep(if (e.isShiftPressed) -1 else 1) })
            Key.Escape -> actions.onCloseFind // here, and not as a back event: that is an open editor's first
            else -> return@onPreviewKeyEvent false
        }
        if (e.type == KeyEventType.KeyDown) act()
        true
    }
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.windowInsetsPadding(TopAppBarDefaults.windowInsets)) {
            Parts(
                find = { Field(query, "Find", keys.focusRequester(focus), ImeAction.Search) { actions.onFindStep(1) } },
                matches = {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.sm), itemVerticalAlignment = Alignment.CenterVertically) {
                        ProvideTextStyle(MaterialTheme.typography.bodyMedium.merge(TabularNumbers)) {
                            RoomFor(listOf("No matches", "$n of $n"), Modifier.heightIn(min = 48.dp), alignment = Alignment.CenterStart) {
                                val count = if (some) "${find.at + 1} of $n" else if (find.found != null) "No matches" else ""
                                Text(count, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                            }
                        }
                        KeepsItsPlace(some) { IconAction(Glyphs.KeyboardArrowUp, "Previous match") { actions.onFindStep(-1) } }
                        KeepsItsPlace(some) { IconAction(Glyphs.KeyboardArrowDown, "Next match") { actions.onFindStep(1) } }
                        QuietFilterChip(find.wholeWords, actions.onWholeWords, "Whole words", reserveCheck = true)
                    }
                },
                close = { IconAction(Glyphs.Close, "Close find", onClick = actions.onCloseFind) },
                by = { Field(by, "Replace with (empty removes the word)", keys, ImeAction.Done, null) },
                replace = {
                    KeepsItsPlace(false) { ReplaceButtons(100, actions) } // as high as for any number up to 999
                    KeepsItsPlace(some) { ReplaceButtons(n, actions) }
                },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun ReplaceButtons(n: Int, actions: TranscriptActions) = FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
    QuietButton(onClick = { actions.onReplace(false) }, label = "Replace")
    QuietButton(onClick = { actions.onReplace(true) }, label = "Replace all $n")
}

/** What is typed here is the controller's at once: a fold or a look at Settings cannot drop it. */
@Composable
private fun rememberField(text: String, onText: (String) -> Unit): TextFieldState {
    val field = remember { TextFieldState(text) }
    val tell by rememberUpdatedState(onText)
    LaunchedEffect(field) { snapshotFlow { field.text.toString() }.collect { tell(it) } }
    return field
}

/** A row of text in a field: Hindi needs 27 sp, Latin letters 24, and what is typed must not move the list below. */
private val FIELD_TEXT = 28.sp

/** What a field has above and below its text, together. */
private val FIELD_PADDING = 32.dp

/** Its label is always small and above the text, so that the field is as high with the focus as without. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Field(text: TextFieldState, label: String, modifier: Modifier, key: ImeAction, onKey: KeyboardActionHandler?) = OutlinedTextField(
    state = text,
    modifier = modifier.heightIn(min = with(LocalDensity.current) { (FIELD_TEXT.toPx() + MaterialTheme.typography.bodySmall.lineHeight.toPx() / 2).toDp() } + FIELD_PADDING),
    labelPosition = TextFieldLabelPosition.Attached(alwaysMinimize = true),
    label = { Text(label) },
    keyboardOptions = KeyboardOptions(imeAction = key),
    onKeyboardAction = onKey,
    lineLimits = TextFieldLineLimits.SingleLine,
)

/** [content] has its room also where it is not [shown]; then it is not there to be seen, pressed, read out or reached with Tab. */
@Composable
private fun KeepsItsPlace(shown: Boolean, content: @Composable () -> Unit) = Box(
    (if (shown) Modifier else Modifier.clearAndSetSemantics {}).layout { part, constraints ->
        val placed = part.measure(constraints)
        layout(placed.width, placed.height) { if (shown) placed.place(0, 0) } // what is not placed takes neither a press nor the focus
    },
) { content() }

private val TWO_ROWS_FROM = 600.dp

/** What a field keeps beside buttons that need much room (a big text size): these take a second row then. */
private val LEAST_FIELD = 160.dp

@Composable
private fun Parts(
    find: @Composable () -> Unit, matches: @Composable () -> Unit, close: @Composable () -> Unit, by: @Composable () -> Unit, replace: @Composable () -> Unit,
) = Layout(
    content = { for (part in listOf(find, matches, close, by, replace)) Box { part() } },
    modifier = Modifier.fillMaxWidth().padding(horizontal = Space.md, vertical = Space.sm),
) { parts, constraints ->
    val room = constraints.maxWidth
    val gap = Space.sm.roundToPx()
    val twoRows = room + 2 * Space.md.roundToPx() >= TWO_ROWS_FROM.roundToPx()
    val closing = parts[2].measure(Constraints())
    val beside = (if (twoRows) room - gap - LEAST_FIELD.roundToPx() else room).coerceAtLeast(0)
    val matching = parts[1].measure(Constraints(maxWidth = (beside - if (twoRows) gap + closing.width else 0).coerceAtLeast(0)))
    val replacing = parts[4].measure(Constraints(maxWidth = beside))
    fun field(part: Int, taken: Int) = parts[part].measure(Constraints.fixedWidth((room - taken).coerceAtLeast(0)))
    val finding = field(0, gap + closing.width + if (twoRows) gap + matching.width else 0)
    val with = field(3, if (twoRows) gap + replacing.width else 0)
    // A field's box ends at its lower edge and its label stands over the upper one, so what is beside it is centred on the box.
    fun besideField(field: Int, part: Int) = (field - (FIELD_TEXT.roundToPx() + FIELD_PADDING.roundToPx() + part) / 2).coerceAtLeast(0)
    if (twoRows) {
        val first = maxOf(finding.height, besideField(finding.height, matching.height) + matching.height)
        val second = maxOf(with.height, besideField(with.height, replacing.height) + replacing.height)
        layout(room, first + gap + second) {
            finding.placeRelative(0, 0)
            matching.placeRelative(finding.width + gap, besideField(finding.height, matching.height))
            closing.placeRelative(room - closing.width, besideField(finding.height, closing.height))
            with.placeRelative(0, first + gap)
            replacing.placeRelative(with.width + gap, first + gap + besideField(with.height, replacing.height))
        }
    } else {
        layout(room, finding.height + matching.height + with.height + replacing.height + 3 * gap) {
            finding.placeRelative(0, 0)
            closing.placeRelative(room - closing.width, besideField(finding.height, closing.height))
            var y = finding.height + gap
            for (row in listOf(matching, with, replacing)) {
                row.placeRelative(0, y)
                y += row.height + gap
            }
        }
    }
}

/** Where the match stands that the user is on. Only its own line knows that, and only while it is drawn. */
@Stable
class MatchPlace internal constructor() {
    internal class Of(val match: Match, private val where: () -> Rect?) {
        fun row() = where()
    }

    internal val requester = BringIntoViewRequester()
    internal var of by mutableStateOf<Of?>(null)
}

/**
 * Takes the list to the match the user is on, if it is out of sight. Once per match: the user may look around meanwhile. That ends
 * the following as a scroll does, or the list would go back to the voice as soon as the bar is closed.
 */
@Composable
internal fun GoesToMatch(find: FindUi?, place: MatchPlace, follow: FollowState) {
    val found = find?.found
    val match = find?.current
    LaunchedEffect(found, match) {
        if (match == null) return@LaunchedEffect
        val item = match.line + follow.itemsBefore
        val list = follow.list
        if (list.layoutInfo.visibleItemsInfo.none { it.index == item }) {
            follow.left()
            list.scrollToItem(item, -list.layoutInfo.viewportSize.height / 4)
        }
        // Nothing comes while that line is edited: then its field is what the user sees.
        place.requester.bringIntoView(snapshotFlow { place.of?.takeIf { it.match == match }?.row() }.filterNotNull().first())
    }
}
