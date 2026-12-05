package com.markxailabs.markora.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.ui.Glyphs
import com.markxailabs.markora.ui.QuietButton
import com.markxailabs.markora.ui.Space
import com.markxailabs.markora.ui.TabularNumbers
import com.markxailabs.markora.ui.VaultStateBadge
import com.markxailabs.markora.ui.glyph
import com.markxailabs.markora.ui.library.LocalDateText
import com.markxailabs.markora.ui.library.RecordingRowModel
import com.markxailabs.markora.ui.library.formatDuration
import com.markxailabs.markora.ui.library.glyph
import com.markxailabs.markora.ui.library.sourceWord
import com.markxailabs.markora.ui.player.PlayerBar
import com.markxailabs.markora.ui.vaultStateWord
import com.markxailabs.markora.vault.VaultState

/** Every act the detail can take; the shell routes them to the player and the LibraryController. */
class DetailActions(
    val onPlayPause: () -> Unit = {},
    val onSeek: (Long) -> Unit = {},
    val onSkip: (Long) -> Unit = {},
    val onSpeed: (Float) -> Unit = {},
    val onRetryDownload: (String) -> Unit = {},
    val onRetryPlayback: () -> Unit = {},
)

/** The status card that replaces the player bar (UI-SPEC "Detail status card"); [action] is a label or null. */
data class StatusCardCopy(val glyph: ImageVector, val headline: String, val body: String, val action: String?)

/** Null when the player bar is shown: the audio is safe here and the engine has not failed. */
fun statusCardCopy(row: RecordingRowModel, player: PlayerState): StatusCardCopy? {
    val plaud = row.source == SourceKind.PLAUD
    return when (row.vaultState) {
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
            row.vaultState.glyph,
            "Can't play this format on this device",
            "The file is safe and kept exactly as it arrived. Open the recording on your other device, or import an m4a, mp3, wav, ogg or opus copy.",
            null,
        )
        VaultState.NEEDS_ATTENTION -> StatusCardCopy(
            row.vaultState.glyph,
            "Download needs attention",
            "The download stopped after several tries. Your recording is still in Plaud.",
            "Retry download",
        )
        VaultState.DAMAGED -> StatusCardCopy(
            row.vaultState.glyph,
            "This copy is damaged",
            if (plaud) "The downloaded file didn't pass verification. Download it again; Plaud still has it." else "Import the original file again.",
            if (plaud) "Download audio again" else null,
        )
        VaultState.MISSING -> StatusCardCopy(
            row.vaultState.glyph,
            "Audio file missing on this device",
            if (plaud) "It will download again on the next sync." else "Import the original file again.",
            if (plaud) "Download audio again" else null,
        )
        VaultState.WAITING, VaultState.WAITING_FOR_PLAUD, VaultState.DOWNLOADING, VaultState.PAUSED, VaultState.VERIFYING ->
            StatusCardCopy(
                row.vaultState.glyph,
                "Not on this device yet",
                "${vaultStateWord(row.vaultState, row.progressPct)}. It plays once it's downloaded and verified.",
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
 * [onBack] is non-null only when the detail covers the list (one pane).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordingDetail(
    row: RecordingRowModel?,
    player: PlayerState,
    actions: DetailActions,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        if (row == null) {
            Box(Modifier.fillMaxSize().padding(Space.lg), contentAlignment = Alignment.Center) {
                Text("Select a recording to play it.", style = MaterialTheme.typography.bodyLarge)
            }
            return@Surface
        }
        Column(Modifier.fillMaxSize()) {
            if (onBack != null) {
                TopAppBar(
                    title = {},
                    navigationIcon = {
                        TooltipBox(
                            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
                            tooltip = { PlainTooltip { Text("Back") } },
                            state = rememberTooltipState(),
                        ) {
                            IconButton(onClick = onBack) { Icon(Glyphs.ArrowBack, contentDescription = "Back") }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                )
            }
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(Space.lg),
                verticalArrangement = Arrangement.spacedBy(Space.md),
            ) {
                Column(Modifier.widthIn(max = 720.dp), verticalArrangement = Arrangement.spacedBy(Space.md)) {
                    Text(
                        row.title,
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag(DETAIL_TITLE_TAG),
                    )
                    Metadata(row)
                }
            }
            val card = statusCardCopy(row, player)
            if (card == null) {
                PlayerBar(player, actions.onPlayPause, actions.onSeek, actions.onSkip, actions.onSpeed)
            } else {
                StatusCard(card) {
                    if (card.action == "Retry playback") actions.onRetryPlayback() else actions.onRetryDownload(row.id)
                }
            }
        }
    }
}

@Composable
private fun Metadata(row: RecordingRowModel) {
    val c = MaterialTheme.colorScheme
    val label = MaterialTheme.typography.bodyMedium.merge(TabularNumbers)
    val dates = LocalDateText.current
    Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
        Text(dates.dateTime(row.recordedAtMs), style = label, color = c.onSurfaceVariant)
        row.durationMs?.let { Text(formatDuration(it), style = label, color = c.onSurfaceVariant) }
        GlyphLine(row.source.glyph, sourceWord(row.source))
        if (row.folderId == null) Text("Unfiled", style = label, color = c.onSurfaceVariant)
        // "Can't play here" is a playback fact, not a vault one: the detail still says Safe (UI-SPEC Vault State Contract).
        VaultStateBadge(if (row.vaultState == VaultState.CANT_PLAY_HERE) VaultState.SAFE else row.vaultState, row.progressPct)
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
private fun StatusCard(copy: StatusCardCopy, onAction: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth().testTag(STATUS_CARD_TAG), color = c.surfaceContainerHighest) {
        Row(Modifier.padding(Space.md), horizontalArrangement = Arrangement.spacedBy(Space.md)) {
            Icon(copy.glyph, contentDescription = null, tint = c.onSurfaceVariant, modifier = Modifier.size(24.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                Text(copy.headline, style = MaterialTheme.typography.titleSmall)
                Text(copy.body, style = MaterialTheme.typography.bodyLarge)
                copy.action?.let { QuietButton(onClick = onAction, label = it) }
            }
        }
    }
}
