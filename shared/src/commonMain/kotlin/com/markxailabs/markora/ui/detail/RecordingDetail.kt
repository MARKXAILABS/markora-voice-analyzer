package com.markxailabs.markora.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.markxailabs.markora.db.FolderWithCount
import com.markxailabs.markora.library.FolderResult
import com.markxailabs.markora.ui.QuietTextButton
import com.markxailabs.markora.ui.library.NameDialog
import kotlinx.coroutines.launch
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.PlatformTextInputSession
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.player.PlayerError
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.player.SKIP_MS
import com.markxailabs.markora.ui.Glyphs
import com.markxailabs.markora.ui.QuietButton
import com.markxailabs.markora.ui.QuietSnackbarHost
import com.markxailabs.markora.ui.Space
import com.markxailabs.markora.ui.TabularNumbers
import com.markxailabs.markora.ui.TranscriptStateBadge
import com.markxailabs.markora.ui.VaultStateBadge
import com.markxailabs.markora.ui.activeLanguage
import com.markxailabs.markora.ui.glyph
import com.markxailabs.markora.ui.library.LocalDateText
import com.markxailabs.markora.ui.library.RecordingRowModel
import com.markxailabs.markora.ui.library.formatDuration
import com.markxailabs.markora.ui.library.glyph
import com.markxailabs.markora.ui.library.sourceWord
import com.markxailabs.markora.ui.player.PlayerBar
import com.markxailabs.markora.ui.player.part
import com.markxailabs.markora.ui.settings.glyphTag
import com.markxailabs.markora.ui.transcript.BackToCurrentLine
import com.markxailabs.markora.ui.transcript.BeginsAtTheDraft
import com.markxailabs.markora.ui.transcript.CardAct
import com.markxailabs.markora.ui.transcript.ClicksScrollNothing
import com.markxailabs.markora.ui.transcript.EditResult
import com.markxailabs.markora.ui.transcript.FindBar
import com.markxailabs.markora.ui.transcript.FollowState
import com.markxailabs.markora.ui.transcript.GoesToMatch
import com.markxailabs.markora.ui.transcript.MatchPlace
import com.markxailabs.markora.ui.transcript.TranscribeDialog
import com.markxailabs.markora.ui.transcript.TranscriptActions
import com.markxailabs.markora.ui.transcript.TranscriptCardModel
import com.markxailabs.markora.ui.transcript.TranscriptLine
import com.markxailabs.markora.ui.transcript.TranscriptUi
import com.markxailabs.markora.ui.transcript.backRoom
import com.markxailabs.markora.ui.transcript.cardOf
import com.markxailabs.markora.ui.transcript.cardToShow
import com.markxailabs.markora.ui.transcript.clearOfKeyboard
import com.markxailabs.markora.ui.transcript.numbered
import com.markxailabs.markora.ui.transcript.rememberFollowState
import com.markxailabs.markora.ui.transcript.rememberLineEditing
import com.markxailabs.markora.ui.transcript.touchesOf
import com.markxailabs.markora.ui.transcript.transcriptItems
import com.markxailabs.markora.ui.vaultStateWord
import com.markxailabs.markora.vault.VaultState
import kotlinx.coroutines.flow.StateFlow

/** Every act the detail can take; the shell routes them to the player and the LibraryController. */
class DetailActions(
    val onPlayPause: () -> Unit = {},
    val onSeek: (Long) -> Unit = {},
    val onSkip: (Long) -> Unit = {},
    val onSpeed: (Float) -> Unit = {},
    /** "Skip silence" (D-18): the setting of this device, not a part of the player's state. */
    val skipSilence: Boolean = false,
    val onSkipSilence: (Boolean) -> Unit = {},
    val onRetryDownload: (String) -> Unit = {},
    val onRetryPlayback: () -> Unit = {},
    /** "Save title" (D-10); null hides the overflow menu (no act, no control). */
    val onRename: (suspend (String) -> Unit)? = null,
    val onUseOriginalTitle: suspend () -> Unit = {},
    /** "Move recording": null = Unfiled (D-23). */
    val onMove: suspend (String?) -> Unit = {},
    /** Move to folder's "Add folder…"; returns the new folder for the radio list to select. */
    val onAddFolder: suspend (String) -> FolderResult = { FolderResult.NotEditable },
    /** The stored file behind "Show file details"; null hides the menu item. Asked only for a recording whose file is here. */
    val onFileDetails: (suspend () -> FileDetails?)? = null,
    /** "Open Settings" on the transcript's card. */
    val onOpenSettings: () -> Unit = {},
)

/** UI-SPEC "File details": the format by magic bytes (the vault's extension), the size and the SHA-256. Never a path or file name. */
data class FileDetails(val ext: String, val sizeBytes: Long, val sha256: String)

/** "812 KB", "4.2 MB", "1.5 GB". */
fun formatSize(bytes: Long): String {
    val kb = 1024L
    val mb = kb * 1024
    val gb = mb * 1024
    fun tenths(unit: Long) = ((bytes * 10 + unit / 2) / unit).let { "${it / 10}.${it % 10}" }
    return when {
        bytes < mb -> "${(bytes + kb - 1) / kb} KB"
        bytes < gb -> "${tenths(mb)} MB"
        else -> "${tenths(gb)} GB"
    }
}

/** The status card that replaces the player bar (UI-SPEC "Detail status card"); [action] is a label or null. */
data class StatusCardCopy(val glyph: ImageVector, val headline: String, val body: String, val action: String?)

/**
 * What the detail shows as this recording's vault state: the stored one, corrected by what the engine just found out
 * (P4-WR-02). The library learns a lost file only at the next startup check, and nothing else reports a format this
 * device cannot decode.
 */
private fun detailState(row: RecordingRowModel, player: PlayerState): VaultState = when {
    row.vaultState != VaultState.SAFE || player.status != PlayerStatus.ERROR -> row.vaultState
    player.error == PlayerError.UNSUPPORTED_FORMAT -> VaultState.CANT_PLAY_HERE
    player.error == PlayerError.FILE_MISSING -> VaultState.MISSING
    else -> VaultState.SAFE
}

/** Null when the player bar is shown: the audio is safe here and the engine has not failed. */
fun statusCardCopy(row: RecordingRowModel, player: PlayerState): StatusCardCopy? {
    val plaud = row.source == SourceKind.PLAUD
    val state = detailState(row, player)
    // Found missing by the engine, not yet by the library: a download would be skipped as already done, so the act
    // is the one that works now and again once the file is back.
    val foundMissing = state == VaultState.MISSING && row.vaultState != state
    return when (state) {
        VaultState.SAFE -> if (player.status != PlayerStatus.ERROR) {
            null
        } else {
            StatusCardCopy(
                Glyphs.Warning,
                "Couldn't play this recording",
                "The file itself is safe. Retry playback; if it fails again, restart the app.",
                "Retry playback",
            )
        }
        VaultState.CANT_PLAY_HERE -> StatusCardCopy(
            state.glyph,
            "Can't play this format on this device",
            "The file is safe and kept exactly as it arrived. Open the recording on your other device, or import an m4a, mp3, wav, ogg or opus copy.",
            null,
        )
        VaultState.NEEDS_ATTENTION -> StatusCardCopy(
            state.glyph,
            "Download needs attention",
            "The download stopped after several tries. Your recording is still in Plaud.",
            "Retry download",
        )
        VaultState.DAMAGED -> StatusCardCopy(
            state.glyph,
            "This copy is damaged",
            if (plaud) "The downloaded file didn't pass verification. Download it again; Plaud still has it." else "Import the original file again.",
            if (plaud) "Download audio again" else null,
        )
        VaultState.MISSING -> StatusCardCopy(
            state.glyph,
            "Audio file missing on this device",
            if (plaud) "It will download again on the next sync." else "Import the original file again.",
            if (foundMissing) "Retry playback" else if (plaud) "Download audio again" else null,
        )
        VaultState.WAITING, VaultState.WAITING_FOR_PLAUD, VaultState.DOWNLOADING, VaultState.PAUSED, VaultState.VERIFYING ->
            StatusCardCopy(
                state.glyph,
                "Not on this device yet",
                "${vaultStateWord(state, row.progressPct)}. It plays once it's downloaded and verified.",
                null,
            )
    }
}

const val DETAIL_TITLE_TAG = "detail-title"
const val STATUS_CARD_TAG = "status-card"

/**
 * The recording detail pane (UI-SPEC Layout › Recording detail pane, E6). Stateless. Nothing selected: one
 * centred line, no button. Otherwise the title (up to 3 lines), the metadata block with the vault badge, and at
 * the bottom either the player bar (Play is the only L2) or the status card; a disabled player is never drawn.
 * [onBack] is non-null only when the detail covers the list (one pane). Of [player] only the bar reads the position:
 * the rest is drawn again when its status or its error changes, not at every tick (T-18).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordingDetail(
    row: RecordingRowModel?,
    player: StateFlow<PlayerState>,
    actions: DetailActions,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    /** Live folders: the metadata's folder name and the Move to folder list. */
    folders: List<FolderWithCount> = emptyList(),
    transcript: TranscriptUi = TranscriptUi.Empty,
    /** The index of the line being played, if any. */
    currentLine: Int? = null,
    transcriptActions: TranscriptActions = TranscriptActions(),
    /** What the newest run says, or that there is none; null: nothing yet. Whether it is shown is decided here. */
    transcriptCard: TranscriptCardModel? = cardOf(transcript, row?.durationMs),
    /** Where the list stands and what moves it; an editor, a menu or a find bar holds it still through this. */
    follow: FollowState = rememberFollowState(row?.id),
) {
    var renaming by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf(false) }
    var asking by remember(row?.id) { mutableStateOf(false) }
    var details by remember(row?.id) { mutableStateOf<FileDetails?>(null) }
    val scope = rememberCoroutineScope()
    val engine by player.part { PlayerState(it.status, 0, null, 1f, it.error) }
    val card = row?.let { statusCardCopy(it, engine) }
    // IDLE: this recording is not in the engine (another one may be, and may be playing), so there is nothing
    // here to move; only Play loads it (P3-WR-20).
    val loaded = engine.status != PlayerStatus.IDLE
    val onSkip: (Long) -> Unit = {
        if (loaded) {
            follow.moved()
            actions.onSkip(it)
        }
    }
    val onSeek: (Long) -> Unit = {
        if (loaded) {
            follow.moved()
            actions.onSeek(it)
        }
    }
    val goTo = transcriptActions.onGoTo.takeIf { card == null }
    val lines = (transcript as? TranscriptUi.Loaded)?.lines.orEmpty()
    val onGoTo: ((TranscriptLine, Int?) -> Unit)? = if (goTo == null) null else ({ line, offset ->
        follow.tapped(lines.indexOfFirst { it.id == line.id })
        goTo(line, offset)
    })
    val follows = goTo != null && lines.isNotEmpty()
    SideEffect { follow.line = currentLine.takeIf { follows } }
    val keys = remember { FocusRequester() }
    val plays = row != null && card == null
    // After a correction the keys are the player's again, without a click: nothing else has the focus then.
    val find = transcriptActions.find.collectAsState().value?.takeIf { transcript is TranscriptUi.Loaded }
    val editing = rememberLineEditing(transcript, transcriptActions, follow, finding = find != null) { if (plays) keys.requestFocus() }
    val matchPlace = remember { MatchPlace() }
    GoesToMatch(find, matchPlace, follow)
    val canUndo by transcriptActions.canUndo.collectAsState()
    val snackbars = remember { SnackbarHostState() }
    // A newer change ends the offer to undo that stands, because that came too late; any other message waits for its end.
    if (row != null) LaunchedEffect(transcriptActions.notices, row.id) { // another recording ends what is said about this one
        transcriptActions.notices.collect { notice ->
            if (notice.undo != null) transcriptActions.offer?.cancel()
            val said = launch {
                val undo = notice.undo
                val answer = snackbars.showSnackbar(
                    notice.message, actionLabel = if (undo == null) null else "Undo", duration = if (undo == null) SnackbarDuration.Short else SnackbarDuration.Long,
                )
                if (answer == SnackbarResult.ActionPerformed) transcriptActions.onUndo(undo)
            }
            if (notice.undo != null) transcriptActions.offer = said
        }
    }
    DetailPane(plays, actions.onPlayPause, onSkip, modifier, keys) {
        if (row == null) {
            Box(Modifier.fillMaxSize().padding(Space.lg), contentAlignment = Alignment.Center) {
                Text("Select a recording to play it.", style = MaterialTheme.typography.bodyLarge)
            }
            return@DetailPane
        }
        val state = detailState(row, engine)
        // A transcript needs the file here to be sent, not to be played (UI-SPEC: both read "Safe").
        val here = state == VaultState.SAFE || state == VaultState.CANT_PLAY_HERE
        val ask: (() -> Unit)? = if (here && transcriptActions.onTranscribe != null) ({ asking = true }) else null
        val shown = cardToShow(transcriptCard, transcript, here, canAsk = ask != null)
        SideEffect { follow.itemsBefore = if (shown == null) 1 else 2 }
        BeginsAtTheDraft(transcript, transcriptActions, follow)
        Column(Modifier.fillMaxSize()) {
            // UI-SPEC detail top bar: Back on compact only; the overflow, in the order of Surface 6, at every width.
            if (find != null) {
                FindBar(find, transcriptActions)
            } else if (onBack != null || actions.onRename != null) {
                TopAppBar(
                    title = {},
                    navigationIcon = {
                        if (onBack != null) IconAction(Glyphs.ArrowBack, "Back", onClick = onBack)
                    },
                    actions = {
                        if (actions.onRename != null) {
                            Box {
                                var menu by remember { mutableStateOf(false) }
                                IconAction(Glyphs.MoreVert, "Recording options") { menu = true }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    val onFind = transcriptActions.onFind
                                    if (onFind != null && transcript is TranscriptUi.Loaded) {
                                        DropdownMenuItem(text = { Text("Find and replace") }, onClick = { menu = false; onFind() })
                                    }
                                    if (canUndo && transcript is TranscriptUi.Loaded) {
                                        DropdownMenuItem(
                                            text = { Text("Undo last change") },
                                            onClick = { menu = false; transcriptActions.undoLast() },
                                        )
                                    }
                                    if (ask != null && transcript is TranscriptUi.Loaded) {
                                        DropdownMenuItem(text = { Text("Transcribe again…") }, onClick = { menu = false; ask() })
                                    }
                                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; renaming = true })
                                    DropdownMenuItem(text = { Text("Move to folder…") }, onClick = { menu = false; moving = true })
                                    val fileDetails = actions.onFileDetails
                                    if (fileDetails != null && row.verifiedAtMs != null) {
                                        DropdownMenuItem(
                                            text = { Text("Show file details") },
                                            onClick = { menu = false; scope.launch { details = fileDetails() } },
                                        )
                                    }
                                }
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                )
            }
            // One list for everything: 31,000 lines are never composed together. Another recording starts at the top.
            Column(Modifier.weight(1f).fillMaxWidth().clearOfKeyboard(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    ClicksScrollNothing(follow) {
                        LazyColumn(
                            Modifier.fillMaxSize().touchesOf(follow),
                            state = follow.list,
                            // Every item brings its own sides and gaps: a line's rail and its target run to the edge of the column.
                            contentPadding = PaddingValues(top = Space.lg, bottom = if (follows) backRoom() else Space.lg),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            item(key = "title") {
                                Column(
                                    // Starts where the text of the lines does.
                                    Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(start = Space.md, bottom = Space.md),
                                    verticalArrangement = Arrangement.spacedBy(Space.md),
                                ) {
                                    Text(
                                        row.title,
                                        // The default family by name: without it Compose draws the same, but reports the layout of another font to a test.
                                        style = MaterialTheme.typography.headlineSmall.let { it.copy(fontFamily = it.fontFamily ?: FontFamily.Default) },
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.endSideUnlessAWordNeedsIt().testTag(DETAIL_TITLE_TAG),
                                    )
                                    Box(Modifier.padding(end = Space.lg)) { Metadata(row, state, folders) }
                                }
                            }
                            transcriptItems(
                                transcript,
                                currentLine,
                                onTranscribe = ask,
                                onGoTo = onGoTo,
                                card = shown,
                                onCardAct = { if (it.act == CardAct.OPEN_SETTINGS) actions.onOpenSettings() else transcriptActions.onCardAct?.invoke(it) },
                                editing = editing,
                                find = find,
                                matchPlace = matchPlace,
                            )
                        }
                    }
                    BackToCurrentLine(follow, Modifier)
                }
                // It takes its room from the end of the list: "Edit" on the next line brings it while that editor opens, and it must not lie on it.
                QuietSnackbarHost(snackbars)
            }
            if (card == null) {
                PlayerBar(player, actions.onPlayPause, onSeek, onSkip, actions.onSpeed, actions.skipSilence, actions.onSkipSilence)
            } else {
                StatusCard(card) {
                    if (card.action == "Retry playback") actions.onRetryPlayback() else actions.onRetryDownload(row.id)
                }
            }
        }
    }
    val transcribe = transcriptActions.onTranscribe
    if (asking && row != null && transcribe != null) {
        TranscribeDialog(
            row.durationMs,
            again = transcript is TranscriptUi.Loaded,
            isPaid = { transcriptActions.isPaid(row.id, it) },
            onDismiss = { asking = false },
            onTranscribe = { language ->
                // Leaving comes first (M-08): a second tap before the next frame finds nothing to pay for.
                if (asking) {
                    asking = false
                    transcribe(row.id, language)
                }
            },
        )
    }
    details?.let { FileDetailsDialog(it) { details = null } }
    val rename = actions.onRename
    if (renaming && row != null && rename != null) {
        NameDialog(
            "Rename recording", "Title", row.title, "Save title", "Keep title",
            onDismiss = { renaming = false },
            extra = if (row.userTitled) {
                {
                    val scope = rememberCoroutineScope()
                    QuietTextButton(onClick = { scope.launch { actions.onUseOriginalTitle(); renaming = false } }, label = "Use original title")
                }
            } else {
                null
            },
        ) {
            rename(it)
            FolderResult.Ok(row.id)
        }
    }
    val naming by transcriptActions.naming.collectAsState()
    naming?.takeIf { row != null }?.let { speaker ->
        NameDialog(
            "Rename ${speaker.name ?: speaker.numbered}", "Name", speaker.name.orEmpty(), "Save name", "Keep name",
            onDismiss = transcriptActions.onEndNaming, hint = "Leave empty to go back to ${speaker.numbered}.",
        ) { if (transcriptActions.onSaveName(speaker.id, it) == EditResult.Refused) FolderResult.NotSaved else FolderResult.Ok(speaker.id) }
    }
    if (moving && row != null) {
        MoveDialog(row.folderId, folders, actions.onAddFolder, onDismiss = { moving = false }) { actions.onMove(it) }
    }
}

/**
 * Whether a text field in the pane has the keyboard (T-15). Every field opens an input session while it has the focus and may
 * be typed in, so none has to say so itself.
 */
@OptIn(ExperimentalComposeUiApi::class)
private class Typing : PlatformTextInputInterceptor {
    private var sessions = 0

    /** The pane itself has the focus: then no field has it, even if its session is not closed yet. */
    var paneFocused = false
    val now: Boolean get() = sessions > 0 && !paneFocused

    override suspend fun interceptStartInputMethod(request: PlatformTextInputMethodRequest, nextHandler: PlatformTextInputSession): Nothing {
        sessions++
        try {
            nextHandler.startInputMethod(request)
        } finally {
            sessions--
        }
    }
}

/** The ground of the detail, and the player's keys on it while there is something to play. While a text field in [content] has the focus they are off. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun DetailPane(
    plays: Boolean, onPlayPause: () -> Unit, onSkip: (Long) -> Unit, modifier: Modifier = Modifier,
    /** Gives the pane the focus, and with it the player's keys; of use only while it [plays]. */
    focus: FocusRequester = remember { FocusRequester() },
    content: @Composable () -> Unit,
) {
    val typing = remember { Typing() }
    val keys = if (plays) Modifier.playerKeys(typing, focus, onPlayPause, onSkip) else Modifier
    Surface(modifier.fillMaxSize().then(keys), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        InterceptPlatformTextInput(typing, content)
    }
}

/** A mouse press in the pane. [onGround]: with the main button, and nothing in the pane took it. */
private class Press(val onGround: Boolean)

/**
 * UI-SPEC "Mac keys when the detail has focus": Space = play/pause, left / right = -15 s / +15 s. A mouse press anywhere
 * in the detail, or Tab, gives it focus; the focus ring shows only when the keyboard did. While a text field has the focus,
 * only a press on empty ground does. Where only touch is used the pane is not focusable at all, so a screen reader meets the
 * same nodes as before.
 */
@Composable
private fun Modifier.playerKeys(typing: Typing, focus: FocusRequester, onPlayPause: () -> Unit, onSkip: (Long) -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val keyboard = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    var press by remember { mutableStateOf<Press?>(null) } // the last one (Compose calls the input mode Touch after one)
    var clicked by remember { mutableStateOf(false) }
    var spaceDown by remember { mutableStateOf(false) }
    LaunchedEffect(press) { // after the frame that makes the pane focusable, and after the pressed field took the focus
        val last = press ?: return@LaunchedEffect
        if (typing.now && !last.onGround) return@LaunchedEffect
        clicked = true
        focus.requestFocus()
    }
    return this
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val e = awaitPointerEvent()
                    if (e.type == PointerEventType.Press && e.changes.any { it.type == PointerType.Mouse }) {
                        press = Press(onGround = e.buttons.isPrimaryPressed && e.changes.none { it.isConsumed })
                    }
                }
            }
        }
        .onKeyEvent { e ->
            val plain = !e.isMetaPressed && !e.isCtrlPressed && !e.isAltPressed && !e.isShiftPressed
            val down = e.type == KeyEventType.KeyDown
            when {
                !plain || typing.now -> false
                e.key == Key.Spacebar -> {
                    // On release, like a button: a held key repeats its press.
                    if (!down && spaceDown) onPlayPause()
                    spaceDown = down
                    true
                }
                e.key == Key.DirectionLeft || e.key == Key.DirectionRight -> {
                    if (down) onSkip(if (e.key == Key.DirectionLeft) -SKIP_MS else SKIP_MS)
                    true
                }
                else -> false
            }
        }
        .focusRequester(focus)
        .onFocusChanged {
            typing.paneFocused = it.isFocused
            if (!it.isFocused) {
                clicked = false
                spaceDown = false
            }
        }
        .then(if (clicked) Modifier else Modifier.activeLanguage(interaction))
        .focusable(enabled = keyboard || press != null, interactionSource = interaction)
}

/**
 * 16 dp free at the end, as beside the lines. A word that is too wide for that, but not for the pane, takes of it what it
 * needs rather than be broken in two (a large text size in a narrow pane). A word wider than the pane breaks (UI-SPEC "Scripts
 * and wrapping") and leaves the side free.
 */
private fun Modifier.endSideUnlessAWordNeedsIt() = layout { text, constraints ->
    val room = (constraints.maxWidth - Space.md.roundToPx()).coerceAtLeast(0)
    val word = text.minIntrinsicWidth(Constraints.Infinity)
    val placed = text.measure(constraints.copy(minWidth = 0, maxWidth = if (word in room..constraints.maxWidth) word else room))
    layout(placed.width, placed.height) { placed.placeRelative(0, 0) }
}

/** UI-SPEC "File details" dialog. The hash is shown short and copied whole. */
@Suppress("DEPRECATION") // LocalClipboardManager: LocalClipboard has no plain-text entry in common code
@Composable
private fun FileDetailsDialog(d: FileDetails, onClose: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("File details") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                for ((label, value) in listOf("Format" to d.ext.uppercase(), "Size" to formatSize(d.sizeBytes), "SHA-256" to d.sha256.take(12))) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(value, style = MaterialTheme.typography.bodyLarge.merge(TabularNumbers))
                    }
                }
            }
        },
        dismissButton = { QuietTextButton(onClick = { clipboard.setText(AnnotatedString(d.sha256)) }, label = "Copy hash") },
        confirmButton = { QuietTextButton(onClick = onClose, label = "Close details") },
    )
}

/**
 * UI-SPEC "Move to folder": a radio list ("Unfiled" first, then the live folders), "Add folder…", then "Leave in
 * place" / "Move recording". A soft-deleted folder is not listed, so its recordings start on "Unfiled".
 */
@Composable
private fun MoveDialog(
    current: String?,
    folders: List<FolderWithCount>,
    onAddFolder: suspend (String) -> FolderResult,
    onDismiss: () -> Unit,
    onMove: suspend (String?) -> Unit,
) {
    var choice by remember { mutableStateOf(current?.takeIf { id -> folders.any { it.id == id } }) }
    var adding by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move to folder") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                val options = listOf<Pair<String?, String>>(null to "Unfiled") + folders.map { it.id to it.name }
                for ((id, name) in options) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(choice == id, role = Role.RadioButton) { choice = id },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = choice == id, onClick = null)
                        Text(
                            name,
                            Modifier.padding(start = Space.sm),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (choice == id) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
                QuietTextButton(onClick = { adding = true }, label = "Add folder…")
            }
        },
        dismissButton = { QuietTextButton(onClick = onDismiss, label = "Leave in place") },
        confirmButton = {
            QuietTextButton(onClick = { scope.launch { onMove(choice); onDismiss() } }, label = "Move recording")
        },
    )
    if (adding) {
        NameDialog("New folder", "Folder name", "", "Create folder", "Don't create folder", onDismiss = { adding = false }) { name ->
            onAddFolder(name).also { if (it is FolderResult.Ok) choice = it.id }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun IconAction(glyph: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        IconButton(onClick = onClick, modifier = modifier) { Icon(glyph, contentDescription = label) }
    }
}

@Composable
private fun Metadata(row: RecordingRowModel, state: VaultState, folders: List<FolderWithCount>) {
    val c = MaterialTheme.colorScheme
    val label = MaterialTheme.typography.bodyMedium.merge(TabularNumbers)
    val dates = LocalDateText.current
    Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
        Text(dates.dateTime(row.recordedAtMs), style = label, color = c.onSurfaceVariant)
        row.durationMs?.let { Text(formatDuration(it), style = label, color = c.onSurfaceVariant) }
        GlyphLine(row.source.glyph, sourceWord(row.source))
        // A soft-deleted folder is not live, so its recordings read "Unfiled" (D-23).
        GlyphLine(Glyphs.Folder, folders.firstOrNull { it.id == row.folderId }?.name ?: "Unfiled")
        // "Can't play here" is a playback fact, not a vault one: the detail still says Safe (UI-SPEC Vault State Contract).
        val safe = state == VaultState.SAFE || state == VaultState.CANT_PLAY_HERE
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
            VaultStateBadge(if (safe) VaultState.SAFE else state, row.progressPct)
            val verified = row.verifiedAtMs
            if (safe && verified != null) Text("· verified ${dates.dateTime(verified)}", style = label, color = c.onSurfaceVariant)
        }
        row.transcriptState?.let { TranscriptStateBadge(it, row.transcriptPct) }
        if (row.remoteGone) GlyphLine(Glyphs.CloudOff, "Removed from Plaud")
    }
}

@Composable
private fun GlyphLine(glyph: ImageVector, word: String) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier.semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        Icon(glyph, contentDescription = null, tint = c.onSurfaceVariant, modifier = Modifier.size(16.dp))
        Text(word, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
    }
}

@Composable
internal fun StatusCard(
    copy: StatusCardCopy,
    modifier: Modifier = Modifier.fillMaxWidth().testTag(STATUS_CARD_TAG),
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onAction: () -> Unit,
) {
    Surface(modifier, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        Row(Modifier.padding(Space.md), horizontalArrangement = Arrangement.spacedBy(Space.md)) {
            Icon(copy.glyph, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp).testTag(glyphTag(copy.glyph)))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                Text(copy.headline, style = MaterialTheme.typography.titleSmall)
                Text(copy.body, style = MaterialTheme.typography.bodyLarge)
                copy.action?.let { QuietButton(onClick = onAction, label = it, modifier = Modifier.underTheGlyphIfThatSavesARow(24.dp + Space.md)) }
            }
        }
    }
}

/** The button starts under the text. Where its label would take one more row there, it starts [indent] earlier, under the glyph. */
private fun Modifier.underTheGlyphIfThatSavesARow(indent: Dp) = layout { button, constraints ->
    val room = constraints.maxWidth
    val more = indent.roundToPx()
    val shift = if (button.minIntrinsicHeight(room + more) < button.minIntrinsicHeight(room)) more else 0
    val placed = button.measure(constraints.copy(maxWidth = room + shift))
    layout((placed.width - shift).coerceAtLeast(0), placed.height) { placed.placeRelative(-shift, 0) }
}
