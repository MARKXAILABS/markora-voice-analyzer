package com.markxailabs.markora.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.app.AppAlert
import com.markxailabs.markora.app.Backlog
import com.markxailabs.markora.library.DayGroup
import com.markxailabs.markora.library.FolderDeleted
import com.markxailabs.markora.library.folderDeletedMessage
import com.markxailabs.markora.library.LibraryQuery
import com.markxailabs.markora.library.MonthGrid
import com.markxailabs.markora.ui.Glyphs
import com.markxailabs.markora.ui.alerts.AlertAction
import com.markxailabs.markora.ui.alerts.AlertBanners
import com.markxailabs.markora.ui.alerts.SyncStrip
import com.markxailabs.markora.ui.alerts.backlogQuestion
import com.markxailabs.markora.ui.ConfirmDialog
import com.markxailabs.markora.ui.QuietButton
import com.markxailabs.markora.ui.QuietSnackbarHost
import com.markxailabs.markora.ui.QuietTextButton
import com.markxailabs.markora.ui.Space
import com.markxailabs.markora.vault.VaultState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** Which "Library states" copy an empty list shows (UI-SPEC Copywriting). 02-10/02-13 pick the last three. */
enum class LibraryEmpty { NO_RECORDINGS, FIRST_SYNC, PLAUD_EMPTY, FOLDER_EMPTY, FILTERED_EMPTY, UNREADABLE }

data class LibraryUiState(
    /** The rows the list shows, already filtered and sorted (LibraryController.visible). */
    val rows: List<RecordingRowModel>,
    val selectedId: String? = null,
    val syncing: Boolean = false,
    val empty: LibraryEmpty = LibraryEmpty.NO_RECORDINGS,
    val title: String = "All recordings",
    val lastSyncedAtMs: Long? = null,
    val nowMs: Long = 0,
    /** Lasting alerts, already ordered and one per kind (LibraryController.alerts, C-13). */
    val alerts: List<AppAlert> = emptyList(),
    /** Day groups for date sorts; null draws [rows] as one flat list (duration and title sorts, D-24). */
    val groups: List<DayGroup>? = null,
    /** The whole library, for the sync strip: filters narrow the list, never the counts (C-07). */
    val totalCount: Int = rows.size,
    val safeCount: Int = rows.count { it.vaultState == VaultState.SAFE || it.vaultState == VaultState.CANT_PLAY_HERE },
    /** The sort and filters in force (D-24): the active-filter chips and the filters surface read it. */
    val query: LibraryQuery = LibraryQuery(),
    /** "Filters · {n}". */
    val filterCount: Int = query.activeCount,
    /** The calendar month shown (precomputed by LibraryEngine.monthGrid); null hides the calendar toggle. */
    val calendar: MonthGrid? = null,
    /** Medium/expanded: the inline calendar is expanded (kept per device). Compact uses a sheet instead. */
    val calendarOpen: Boolean = false,
) {
    // T-12: [title] can be a folder name.
    override fun toString() = "LibraryUiState(rows=${rows.size}, selectedId=$selectedId, syncing=$syncing, empty=$empty, " +
        "totalCount=$totalCount, safeCount=$safeCount, alerts=$alerts, filterCount=$filterCount)"
}

/** A null act hides its control: a button is never drawn before the act behind it exists. */
class LibraryActions(
    val onOpen: (String) -> Unit = {},
    val onRetry: (String) -> Unit = {},
    val onImport: () -> Unit = {},
    val onSyncNow: () -> Unit = {},
    val onFilters: (() -> Unit)? = null,
    val onConnectPlaud: (() -> Unit)? = null,
    val onReconnectPlaud: (() -> Unit)? = null,
    /** "Reconnect Google Drive" on the DRIVE_ACCESS_REMOVED banner (02-15). */
    val onReconnectDrive: (() -> Unit)? = null,
    val onClearFilters: (() -> Unit)? = null,
    /** "Try again" on a library that could not be opened. */
    val onReadAgain: (() -> Unit)? = null,
    val onShowSyncDetails: (() -> Unit)? = null,
    /** Applies the Needs attention filter (02-13). */
    val onShowAffected: (() -> Unit)? = null,
    /** Applies the "Transcript failed" filter: the same words on another banner, so another act. */
    val onShowFailed: (() -> Unit)? = null,
    /** From the banners about the Deepgram key. */
    val onOpenSettings: (() -> Unit)? = null,
    /** The user says there is Deepgram credit again. */
    val onTryNow: (() -> Unit)? = null,
    /** The yes to a question that named count, hours and cost: for these recordings and no others. It spends money. */
    val onTranscribeAll: ((Backlog) -> Unit)? = null,
    /** "Not now", said of these recordings. */
    val onNotNow: ((Backlog) -> Unit)? = null,
    /** Applies a sort/filter choice (D-24); non-null shows the Filters button and the active-filter chips act. */
    val onQuery: ((LibraryQuery) -> Unit)? = null,
    /** Expands or collapses the inline calendar (medium/expanded). */
    val onToggleCalendar: () -> Unit = {},
    /** Calendar month navigation: -1 / +1, 0 = "Go to today". */
    val onCalendarMonth: (Int) -> Unit = {},
    /** Opens the folder drawer (below 1200 dp); null hides the leading folder button (the column is permanent). */
    val onFolders: (() -> Unit)? = null,
    /** The folder-delete snackbar's "Undo". */
    val onUndoFolderDelete: (FolderDeleted) -> Unit = {},
) {
    /**
     * The act behind a banner button; null hides the button. [backlog] is what the question on the screen counts: "Transcribe
     * all…" only hands it to [ask], which shows the cost first.
     */
    fun forAlert(a: AlertAction, backlog: Backlog?, ask: (Backlog) -> Unit): (() -> Unit)? = when (a) {
        AlertAction.RECONNECT_PLAUD -> onReconnectPlaud
        AlertAction.SYNC_NOW -> onSyncNow
        AlertAction.SHOW_SYNC_DETAILS -> onShowSyncDetails
        AlertAction.SHOW_AFFECTED -> onShowAffected
        AlertAction.RECONNECT_DRIVE -> onReconnectDrive
        AlertAction.OPEN_SETTINGS -> onOpenSettings
        AlertAction.TRY_NOW -> onTryNow
        AlertAction.SHOW_FAILED -> onShowFailed
        AlertAction.TRANSCRIBE_ALL -> if (backlog != null && onTranscribeAll != null) ({ ask(backlog) }) else null
        AlertAction.NOT_NOW -> if (backlog != null && onNotNow != null) ({ onNotNow(backlog) }) else null
    }
}

/** One refused file: the sanitised name and its one line of copy (C-11). */
data class RefusedFile(val name: String, val reason: String) {
    override fun toString() = "RefusedFile(name=****, reason=$reason)" // T-12: never the file name
}

/** One import batch's result, as the snackbar reads it (E9: one snackbar per batch). */
data class ImportNotice(
    val total: Int,
    val imported: Int,
    val alreadyInLibrary: Int,
    val title: String?,
    val recordingId: String?,
    val refused: List<RefusedFile>,
) {
    // T-12: never the title; the refused list prints through RefusedFile's own redacted toString.
    override fun toString() = "ImportNotice(total=$total, imported=$imported, alreadyInLibrary=$alreadyInLibrary, " +
        "title=${title?.let { "****" }}, recordingId=$recordingId, refused=$refused)"
}

/** UI-SPEC "Import (snackbars; one per batch)". */
fun importMessage(n: ImportNotice): String {
    val landed = n.imported + n.alreadyInLibrary
    return when {
        n.refused.isNotEmpty() -> "Imported $landed of ${n.total}. ${n.refused.size} couldn't be imported."
        n.total == 1 && n.alreadyInLibrary == 1 -> "Already in your library: \"${n.title}\"."
        n.total == 1 -> "Imported \"${n.title}\"."
        else -> "Imported $landed recordings."
    }
}

fun importAction(n: ImportNotice): String? = when {
    n.refused.isNotEmpty() -> "Show refused files"
    n.total == 1 && n.recordingId != null -> "Show recording"
    else -> null
}

const val LIBRARY_LIST_TAG = "library-list"

/** Below this pane width the top bar gives Filters its icon form so the view name keeps some room. */
private val NARROW_BAR = 480.dp

/** The height the list (or its empty state) always keeps: a day header and two 72 dp rows. */
private val LIST_MIN_HEIGHT = 184.dp

/**
 * The library list pane (UI-SPEC Layout › Library list pane, D-24). Stateless. Top bar: title (ellipsizes
 * first), Filters, Import (always last, always with its word). Then the alert banners (02-10), the sync strip,
 * and the lazy list or the empty-state copy. No L2 control in any state: every act is a QuietButton.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    state: LibraryUiState,
    actions: LibraryActions,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    importNotices: Flow<ImportNotice> = emptyFlow(),
    folderNotices: Flow<FolderDeleted> = emptyFlow(),
    listState: LazyListState = rememberLazyListState(),
    syncStrip: @Composable () -> Unit = {
        SyncStrip(state.syncing, state.lastSyncedAtMs, state.nowMs, state.totalCount, state.safeCount, actions.onSyncNow)
    },
) {
    val snackbars = remember { SnackbarHostState() }
    var refused by remember { mutableStateOf<List<RefusedFile>?>(null) }
    var asked by remember { mutableStateOf<Backlog?>(null) } // as it was when the question was opened
    var filtersOpen by remember { mutableStateOf(false) }
    var calendarSheet by remember { mutableStateOf(false) }
    var revealCalendar by remember { mutableStateOf(false) }
    val onQuery = actions.onQuery
    val dates = LocalDateText.current
    val pickDay: (Long) -> Unit = { epoch ->
        onQuery?.invoke(state.query.copy(dayEpoch = epoch))
        calendarSheet = false
    }
    LaunchedEffect(importNotices) {
        importNotices.collect { n ->
            val action = importAction(n)
            val result = snackbars.showSnackbar(
                importMessage(n),
                actionLabel = action,
                duration = if (action != null) SnackbarDuration.Long else SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) {
                if (n.refused.isNotEmpty()) refused = n.refused else n.recordingId?.let(actions.onOpen)
            }
        }
    }

    LaunchedEffect(folderNotices) {
        folderNotices.collect { d ->
            // Reversible delete: no dialog, an Undo snackbar with the long duration (UI-SPEC confirmations).
            val result = snackbars.showSnackbar(folderDeletedMessage(d), actionLabel = "Undo", duration = SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed) actions.onUndoFolderDelete(d)
        }
    }

    // The bar collapses Filters by the pane's own width, not the window class: a two-pane list pane
    // (Fold inner screen, 334dp) is narrower than a compact window and squeezed the title to nothing. There
    // Import is its word alone and the two labelled buttons take M3's extra-small padding, so the title keeps room
    // next to the calendar and an active filter count.
    BoxWithConstraints(modifier) {
    val narrowBar = compact || maxWidth < NARROW_BAR
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { actions.onFolders?.let { IconAction(Glyphs.Folder, "Folders", it) } },
                actions = {
                    state.calendar?.let {
                        val open = if (compact) calendarSheet else state.calendarOpen
                        IconAction(Glyphs.CalendarMonth, if (open) "Hide calendar" else "Show calendar") {
                            if (compact) {
                                calendarSheet = !calendarSheet
                            } else {
                                revealCalendar = !open // opened by hand: it may sit below the alerts
                                actions.onToggleCalendar()
                            }
                        }
                    }
                    if (actions.onFilters != null || onQuery != null) {
                        Box {
                            FiltersButton(state.filterCount, narrowBar) {
                                actions.onFilters?.invoke()
                                if (onQuery != null) filtersOpen = true
                            }
                            if (onQuery != null && !compact) {
                                FilterSheet(state.query, onQuery, open = filtersOpen, onDismiss = { filtersOpen = false }, compact = false)
                            }
                        }
                    }
                    Spacer(Modifier.size(Space.sm))
                    QuietButton(
                        onClick = actions.onImport,
                        label = "Import",
                        glyph = Glyphs.FileOpen.takeUnless { narrowBar },
                        contentPadding = if (narrowBar) ButtonDefaults.ExtraSmallContentPadding else ButtonDefaults.ContentPadding,
                    )
                    Spacer(Modifier.size(Space.sm))
                },
            )
        },
        snackbarHost = { QuietSnackbarHost(snackbars) },
    ) { padding ->
        BoxWithConstraints(Modifier.padding(padding).fillMaxSize()) {
            // Everything above the list scrolls inside what the list leaves over, so the list never loses its room
            // to open alerts, the calendar or the chips (P4-WR-05).
            val headerMax = maxOf(maxHeight - LIST_MIN_HEIGHT, maxHeight / 2)
            val header = rememberScrollState()
            Column(Modifier.fillMaxSize()) {
                Column(Modifier.heightIn(max = headerMax).verticalScroll(header)) {
                    val backlog = state.alerts.firstNotNullOfOrNull { it.backlog }
                    AlertBanners(state.alerts, { a -> actions.forAlert(a, backlog) { asked = it } }, compact = compact)
                    syncStrip()
                    if (!compact && state.calendarOpen) {
                        state.calendar?.let {
                            val reveal = remember { BringIntoViewRequester() }
                            val topPart = with(LocalDensity.current) { Rect(0f, 0f, 1f, headerMax.toPx()) } // the calendar can be taller than the header
                            CalendarMonth(it, pickDay, actions.onCalendarMonth, Modifier.bringIntoViewRequester(reveal))
                            LaunchedEffect(reveal) {
                                if (revealCalendar) {
                                    withFrameNanos {} // laid out first: the header cannot scroll to what it has not measured
                                    reveal.bringIntoView(topPart)
                                }
                                revealCalendar = false
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    if (onQuery != null) ActiveFilters(state.query, dates::day, onQuery)
                }
                // A header cut off by the list needs an edge, or its last line reads as part of the first row.
                if (header.canScrollForward || header.canScrollBackward) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                if (state.rows.isEmpty()) {
                    EmptyState(state.empty, actions)
                } else {
                    Timeline(state.groups, state.rows, state.selectedId, actions.onOpen, actions.onRetry, listState = listState)
                }
            }
        }
    }
    }

    if (compact && onQuery != null) {
        FilterSheet(state.query, onQuery, open = filtersOpen, onDismiss = { filtersOpen = false }, compact = true)
    }
    if (compact && calendarSheet) {
        state.calendar?.let { grid ->
            ModalBottomSheet(onDismissRequest = { calendarSheet = false }) { CalendarMonth(grid, pickDay, actions.onCalendarMonth) }
        }
    }

    asked?.let { b ->
        val question = backlogQuestion(b)
        ConfirmDialog(
            title = question.title,
            body = null, // it is in the part that can scroll
            safeLabel = "Don't transcribe",
            confirmLabel = question.confirm,
            onSafe = { asked = null },
            onConfirm = {
                // A second tap can come before the dialog has gone: it finds nothing to say yes to (M-08).
                if (asked != null) {
                    asked = null
                    actions.onTranscribeAll?.invoke(b)
                }
            },
            destructive = false,
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                for (paragraph in question.body) Text(paragraph)
            }
        }
    }

    refused?.let { files ->
        AlertDialog(
            onDismissRequest = { refused = null },
            title = { Text("Refused files") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                    for (f in files) {
                        Column {
                            Text(f.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(f.reason, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
            confirmButton = { QuietTextButton(onClick = { refused = null }, label = "Close list") },
        )
    }
}

/** An icon-only top bar act: tooltip + content description (UI-SPEC Component Inventory, IconButton). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IconAction(glyph: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        IconButton(onClick = onClick) { Icon(glyph, contentDescription = label) }
    }
}

/** "Filters" / "Filters · 2"; on compact it collapses to the glyph plus the count ("· 2"), Import keeps its word (E8). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FiltersButton(count: Int, compact: Boolean, onClick: () -> Unit) {
    val full = if (count > 0) "Filters · $count" else "Filters"
    when {
        !compact -> QuietButton(onClick = onClick, label = full, glyph = Glyphs.FilterList)
        count > 0 -> QuietButton(
            onClick = onClick,
            label = "· $count",
            glyph = Glyphs.FilterList,
            modifier = Modifier.semantics { contentDescription = full },
            contentPadding = ButtonDefaults.ExtraSmallContentPadding,
        )
        else -> TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
            tooltip = { PlainTooltip { Text(full) } },
            state = rememberTooltipState(),
        ) {
            IconButton(onClick = onClick) { Icon(Glyphs.FilterList, contentDescription = full) }
        }
    }
}

@Composable
private fun EmptyState(kind: LibraryEmpty, actions: LibraryActions) {
    val (heading, body, action) = when (kind) {
        LibraryEmpty.NO_RECORDINGS -> Triple(
            "No recordings yet",
            "Connect your Plaud account to bring in your recordings, or use Import to add an audio file.",
            actions.onConnectPlaud?.let { "Connect Plaud" to it },
        )
        LibraryEmpty.FIRST_SYNC -> Triple("Bringing in your recordings", "Listing your Plaud recordings. They appear here as they download.", null)
        LibraryEmpty.PLAUD_EMPTY -> Triple(
            "No recordings in your Plaud account",
            "New recordings appear here after the Plaud app uploads them. If the Plaud app shows recordings, reconnect your account.",
            actions.onReconnectPlaud?.let { "Reconnect Plaud" to it },
        )
        LibraryEmpty.FILTERED_EMPTY -> Triple(
            "No recordings match these filters",
            "Remove a filter to see more.",
            actions.onClearFilters?.let { "Clear filters" to it },
        )
        LibraryEmpty.FOLDER_EMPTY -> Triple("This folder is empty", "Move recordings here from a recording's menu.", null)
        LibraryEmpty.UNREADABLE -> Triple(
            "Couldn't open your recordings",
            "They are still on this device. If it is full, free some space, then try again.",
            actions.onReadAgain?.let { "Try again" to it },
        )
    }
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.lg), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 480.dp).padding(top = Space.xxl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Space.md),
        ) {
            Text(heading, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Text(body, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            action?.let { (label, onClick) -> QuietButton(onClick = onClick, label = label) }
        }
    }
}
