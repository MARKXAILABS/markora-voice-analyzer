package com.markxailabs.markora.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.app.AppAlert
import com.markxailabs.markora.ui.Glyphs
import com.markxailabs.markora.ui.alerts.AlertAction
import com.markxailabs.markora.ui.alerts.AlertBanners
import com.markxailabs.markora.ui.QuietButton
import com.markxailabs.markora.ui.QuietTextButton
import com.markxailabs.markora.ui.Space
import com.markxailabs.markora.ui.TabularNumbers
import com.markxailabs.markora.ui.settings.relativeTime
import com.markxailabs.markora.vault.VaultState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** Which "Library states" copy an empty list shows (UI-SPEC Copywriting). 02-10/02-13 pick the last three. */
enum class LibraryEmpty { NO_RECORDINGS, FIRST_SYNC, PLAUD_EMPTY, FOLDER_EMPTY, FILTERED_EMPTY }

data class LibraryUiState(
    val rows: List<RecordingRowModel>,
    val selectedId: String? = null,
    val syncing: Boolean = false,
    val empty: LibraryEmpty = LibraryEmpty.NO_RECORDINGS,
    val title: String = "All recordings",
    val filterCount: Int = 0,
    val lastSyncedAtMs: Long? = null,
    val nowMs: Long = 0,
    /** Lasting alerts, already ordered and one per kind (LibraryController.alerts, C-13). */
    val alerts: List<AppAlert> = emptyList(),
)

/** A null act hides its control: a button is never drawn before the act behind it exists. */
class LibraryActions(
    val onOpen: (String) -> Unit = {},
    val onRetry: (String) -> Unit = {},
    val onImport: () -> Unit = {},
    val onSyncNow: () -> Unit = {},
    val onFilters: (() -> Unit)? = null,
    val onConnectPlaud: (() -> Unit)? = null,
    val onReconnectPlaud: (() -> Unit)? = null,
    val onClearFilters: (() -> Unit)? = null,
    val onShowSyncDetails: (() -> Unit)? = null,
    /** Applies the Needs attention filter (02-13); hidden until that filter exists. */
    val onShowAffected: (() -> Unit)? = null,
) {
    /** The act behind a banner button; null hides the button. */
    fun forAlert(a: AlertAction): (() -> Unit)? = when (a) {
        AlertAction.RECONNECT_PLAUD -> onReconnectPlaud
        AlertAction.SYNC_NOW -> onSyncNow
        AlertAction.SHOW_SYNC_DETAILS -> onShowSyncDetails
        AlertAction.SHOW_AFFECTED -> onShowAffected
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

private fun plural(n: Int) = if (n == 1) "1 recording" else "$n recordings"

const val LIBRARY_LIST_TAG = "library-list"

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
    listState: LazyListState = rememberLazyListState(),
    banners: @Composable () -> Unit = { AlertBanners(state.alerts, actions::forAlert, compact = compact) },
    syncStrip: @Composable () -> Unit = { SyncStrip(state, actions.onSyncNow) },
) {
    val snackbars = remember { SnackbarHostState() }
    var refused by remember { mutableStateOf<List<RefusedFile>?>(null) }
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

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(state.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                actions = {
                    actions.onFilters?.let { FiltersButton(state.filterCount, compact, it) }
                    Spacer(Modifier.size(Space.sm))
                    QuietButton(onClick = actions.onImport, label = "Import", glyph = Glyphs.FileOpen)
                    Spacer(Modifier.size(Space.sm))
                },
            )
        },
        snackbarHost = {
            SnackbarHost(snackbars) { data ->
                // Snackbar actions use inverseOnSurface at weight 600, not inversePrimary (UI-SPEC Component Inventory).
                Snackbar(data, actionColor = MaterialTheme.colorScheme.inverseOnSurface)
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            banners()
            syncStrip()
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            if (state.rows.isEmpty()) {
                EmptyState(state.empty, actions)
            } else {
                LazyColumn(Modifier.fillMaxSize().testTag(LIBRARY_LIST_TAG), state = listState) {
                    items(state.rows, key = { it.id }) { row ->
                        RecordingRow(
                            row,
                            selected = row.id == state.selectedId,
                            onClick = { actions.onOpen(row.id) },
                            onRetry = { actions.onRetry(row.id) },
                        )
                    }
                }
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

/**
 * The minimal sync status strip (UI-SPEC "Sync status strip": Running and OK). 02-10's SyncStrip replaces it
 * through the [LibraryScreen] `syncStrip` slot with the offline / 429 / not-connected lines.
 */
@Composable
fun SyncStrip(state: LibraryUiState, onSyncNow: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val label = MaterialTheme.typography.bodyMedium.merge(TabularNumbers)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Space.md, vertical = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.sm),
    ) {
        if (state.syncing) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Text("Syncing…", style = label, color = c.onSurfaceVariant)
        } else if (state.lastSyncedAtMs != null) {
            val safe = state.rows.count { it.vaultState == VaultState.SAFE || it.vaultState == VaultState.CANT_PLAY_HERE }
            Text(
                "Synced ${relativeTime(state.lastSyncedAtMs, state.nowMs)} · ${plural(state.rows.size)} · $safe safe",
                style = label,
                color = c.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        Spacer(Modifier.weight(1f))
        QuietButton(onClick = onSyncNow, label = "Sync now")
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
    }
    Box(Modifier.fillMaxSize().padding(horizontal = Space.lg), contentAlignment = Alignment.TopCenter) {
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
