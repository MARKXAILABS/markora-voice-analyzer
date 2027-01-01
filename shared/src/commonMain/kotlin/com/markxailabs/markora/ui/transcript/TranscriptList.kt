package com.markxailabs.markora.ui.transcript

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.markxailabs.markora.ui.QuietButton
import com.markxailabs.markora.ui.Space
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * The transcript's part of the detail list. [onTranscribe] and [onGoTo] are null where the act is not possible. The list
 * puts nothing between two items: every item brings its own sides and gaps.
 */
fun LazyListScope.transcriptItems(
    ui: TranscriptUi,
    currentLine: Int?,
    onTranscribe: (() -> Unit)?,
    onGoTo: ((TranscriptLine, Int?) -> Unit)?,
    /** From [cardToShow]; it stands before the first line, so [FollowState.itemsBefore] must count it. */
    card: TranscriptCardModel? = null,
    /** Every act of the card but "Transcribe…", which is [onTranscribe]. */
    onCardAct: (TranscriptCardModel) -> Unit = {},
    /** From [rememberLineEditing]; without it a line has no menu. */
    editing: LineEditing? = null,
    /** The open find bar, and who wants to know where its match stands. */
    find: FindUi? = null,
    matchPlace: MatchPlace? = null,
) {
    if (ui == TranscriptUi.Loading) item(key = "transcript-loading") { Loading() }
    val loaded = ui as? TranscriptUi.Loaded
    val lines = loaded?.lines.orEmpty()
    if (card != null) item(key = "transcript-card") {
        TranscriptCard(card, again = lines.isNotEmpty()) { if (card.act == CardAct.TRANSCRIBE) onTranscribe?.invoke() else onCardAct(card) }
    }
    val names = loaded?.speakers.orEmpty().associate { it.id to it.name }
    itemsIndexed(lines, key = { _, line -> line.id }, contentType = { _, _ -> TranscriptLine::class }) { i, line ->
        val speaker = names[line.speakerId].takeIf { i == 0 || lines[i - 1].speakerId != line.speakerId }
        // No line is "current" where nothing can be played.
        val playFrom: (() -> Unit)? = editing?.actions?.onPlayFrom?.takeIf { onGoTo != null }?.let { play ->
            {
                editing.follow.tapped(i)
                play(line)
            }
        }
        val found = find?.found?.inLine(i, line).orEmpty()
        TranscriptLineItem(
            line, speaker, current = i == currentLine && onGoTo != null, onGoTo, editing, playFrom, found, find?.current?.takeIf { it in found }, matchPlace,
        )
    }
}

/** What a line needs for its menu and its editor. [draft] is the open one of the recording on screen. */
@Stable
class LineEditing internal constructor(internal val actions: TranscriptActions, internal val follow: FollowState, internal val draft: State<LineDraft?>) {
    /** The field has the keyboard. */
    internal var typing by follow::typing
}

/**
 * The editing of the transcript [ui]. While a line is edited or the find bar is open ([finding]) the list follows nothing, and Back
 * is the editor's, then the bar's, before it is the shell's. All of it is here and not with the line: a line that is scrolled away
 * is gone, its draft is not. [onKeysFree] is called when an editor closes that had the keyboard, and when the bar does.
 */
@Composable
internal fun rememberLineEditing(ui: TranscriptUi, actions: TranscriptActions, follow: FollowState, finding: Boolean, onKeysFree: () -> Unit): LineEditing {
    val drafts = actions.drafts.collectAsState()
    val recordingId = (ui as? TranscriptUi.Loaded)?.recordingId
    val draft = remember(drafts, recordingId) { derivedStateOf { drafts.value[recordingId] } }
    val open by remember(draft) { derivedStateOf { draft.value != null } } // once for all the letters
    if (open || finding) DisposableEffect(follow) { // one hold for both, so the end of one is not the end of the other
        follow.editing = true
        onDispose { follow.editing = false }
    }
    // The last one that is on gets the event: the editor is further in than the bar.
    NavigationBackHandler(rememberNavigationEventState(NavigationEventInfo.None), isBackEnabled = finding, onBackCompleted = actions.onCloseFind)
    NavigationBackHandler(rememberNavigationEventState(NavigationEventInfo.None), isBackEnabled = open, onBackCompleted = actions.onBack)
    val editing = remember(actions, follow, draft) { LineEditing(actions, follow, draft) }
    val typed = remember(editing, open) { editing.typing } // read before the field goes, which takes the focus with it
    LaunchedEffect(editing, open) { if (!open && typed) onKeysFree() }
    var found by remember(editing) { mutableStateOf(false) }
    LaunchedEffect(editing, finding) {
        if (found && !finding && !open) onKeysFree()
        found = finding
    }
    return editing
}

/**
 * The list begins at the line of an open draft when the lines of a recording are first shown: a correction that could not be
 * stored is where its recording opens (UI-SPEC Surface 2). Once, so a fold or a look at Settings leaves the list where the user
 * put it. It stands after [FollowState.itemsBefore] is set, and before the list is laid out.
 */
@Composable
internal fun BeginsAtTheDraft(ui: TranscriptUi, actions: TranscriptActions, follow: FollowState) {
    val loaded = ui as? TranscriptUi.Loaded
    val begun = rememberSaveable(loaded?.recordingId) { mutableStateOf(false) }
    SideEffect {
        if (loaded == null || begun.value) return@SideEffect
        begun.value = true
        val draft = actions.drafts.value[loaded.recordingId] ?: return@SideEffect
        val line = loaded.lines.indexOfFirst { it.id == draft.lineId }
        if (line >= 0) follow.list.requestScrollToItem(line + follow.itemsBefore)
    }
}

/**
 * Ends where the phone's keyboard begins (M-10). What is below it, the player and the bottom bar, stays where it is and lies
 * under the keyboard, so this gives up only the part that the keyboard takes of it.
 */
@Composable
internal fun Modifier.clearOfKeyboard(): Modifier {
    val keyboard = WindowInsets.ime
    var below by remember { mutableStateOf(0) } // from its lower edge to the window's
    return this
        .onPlaced { below = it.findRootCoordinates().size.height - (it.positionInRoot().y.roundToInt() + it.size.height) }
        .layout { content, constraints ->
            val covered = (keyboard.getBottom(this) - below).coerceIn(0, constraints.maxHeight)
            val placed = content.measure(constraints.copy(minHeight = 0, maxHeight = constraints.maxHeight - covered))
            layout(placed.width, constraints.maxHeight) { placed.place(0, 0) }
        }
}

/** The list's place and what moves it, for the recording [of]: kept through a fold and a look at Settings, new for another one. */
@Composable
fun rememberFollowState(of: String?): FollowState = key(of) {
    val list = rememberLazyListState()
    val follow = rememberSaveable(list, saver = Saver(save = { it.following }, restore = { FollowState(list, it) })) { FollowState(list) }
    LaunchedEffect(follow) { follow.keep() }
    follow
}

/**
 * Tells [follow] while a finger or a mouse button is down on the list, and when the user takes over its scroll. Watches only;
 * every gesture stays with the list and its lines.
 */
internal fun Modifier.touchesOf(follow: FollowState) = pointerInput(follow) {
    try {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                follow.touched = event.changes.any { it.pressed }
                if (follow.touched || event.type == PointerEventType.Scroll || event.type == PointerEventType.PanMove) follow.taken()
            }
        }
    } finally {
        follow.touched = false
    }
}

/**
 * A click gives a line the focus, and the framework scrolls what has the focus whole onto the screen. Not under the pointer
 * of [follow]'s user: only a line reached with the keyboard is brought in.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ClicksScrollNothing(follow: FollowState, list: @Composable () -> Unit) {
    val spec = remember(follow) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) =
                if (follow.aiming) 0f else super.calculateScrollDistance(offset, size, containerSize).also { if (it != 0f) follow.brings() }
        }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec, content = list)
}

/** The way back to the voice. It floats over the list, [BACK_GAP] above its lower edge; [backRoom] lets the last line out from under it. */
@Composable
internal fun BackToCurrentLine(follow: FollowState, modifier: Modifier) {
    val lost by remember(follow) { derivedStateOf { follow.lost } } // the list tells its place at every pixel; this is asked once
    if (!lost) return
    QuietButton(
        onClick = follow::back,
        label = "Back to current line",
        // As high as its target, so the ground fills the border exactly.
        modifier = modifier.padding(horizontal = Space.md, vertical = BACK_GAP)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, ButtonDefaults.outlinedShape).heightIn(min = 48.dp),
    )
}

private val BACK_GAP = Space.md

/** Room for the button even with its label on two rows (a text size of 2.0 at 280 dp), and the same gap above it as below. */
@Composable
internal fun backRoom(): Dp = BACK_GAP * 3 + with(LocalDensity.current) { (MaterialTheme.typography.labelLarge.lineHeight * 2).toDp() }

/** Most transcripts are there sooner than this can be read, so nothing is said for the first 300 ms. */
@Composable
private fun Loading() {
    var late by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(300)
        late = true
    }
    if (!late) return
    Row(
        Modifier.widthIn(max = LINE_MAX_WIDTH).fillMaxWidth().padding(horizontal = Space.md).semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(Space.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
        Text("Loading transcript…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
