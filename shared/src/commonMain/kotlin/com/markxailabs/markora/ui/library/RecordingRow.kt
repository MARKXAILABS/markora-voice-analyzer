package com.markxailabs.markora.ui.library

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.transcript.TranscriptState
import com.markxailabs.markora.transcript.transcriptStateWord
import com.markxailabs.markora.ui.Glyphs
import com.markxailabs.markora.ui.QuietButton
import com.markxailabs.markora.ui.Space
import com.markxailabs.markora.ui.TabularNumbers
import com.markxailabs.markora.ui.TranscriptStateBadge
import com.markxailabs.markora.ui.VaultStateBadge
import com.markxailabs.markora.ui.activeLanguage
import com.markxailabs.markora.ui.selectedRail
import com.markxailabs.markora.ui.vaultStateWord
import com.markxailabs.markora.vault.VaultState

/**
 * One library row (C-13): title, times, state and ids only, never a path, URL or key (T-02-08-1). 02-13
 * appends `addedAtMs` (= `recording.discoveredAtMs`, the "Date added" sort).
 */
data class RecordingRowModel(
    val id: String,
    val title: String,
    val recordedAtMs: Long,
    val durationMs: Long?,
    val source: SourceKind,
    val vaultState: VaultState,
    val progressPct: Int?,
    val remoteGone: Boolean,
    val folderId: String?,
    val addedAtMs: Long = recordedAtMs,
    /** When the vault file last passed verification; null until safe (detail "Safe · verified {date}"). */
    val verifiedAtMs: Long? = null,
    /** The user renamed it (D-10): the rename dialog offers "Use original title". */
    val userTitled: Boolean = false,
    /** The transcript's own state (D-19), null for no badge; it never changes [vaultState]. */
    val transcriptState: TranscriptState? = null,
    /** Finished parts in percent, only while a run of several parts is at work. */
    val transcriptPct: Int? = null,
) {
    // T-12: state strings reach crash reports and logs; the title (user data) never does. Add new fields here too.
    override fun toString() = "RecordingRowModel(id=$id, title=****, recordedAtMs=$recordedAtMs, durationMs=$durationMs, " +
        "source=$source, vaultState=$vaultState, progressPct=$progressPct, remoteGone=$remoteGone, folderId=$folderId, " +
        "addedAtMs=$addedAtMs, verifiedAtMs=$verifiedAtMs, userTitled=$userTitled, " +
        "transcriptState=$transcriptState, transcriptPct=$transcriptPct)"
}

/** Locale and time-zone aware date text (system 12/24 h). The shell provides the platform one (java.time). */
interface DateText {
    /** "14:32" / "2:32 PM". */
    fun time(ms: Long): String

    /** "Mon 1 Dec 2026, 14:32". */
    fun dateTime(ms: Long): String

    /** A local calendar day (`LocalDate.toEpochDay`) as the active-filter chip shows it: "1 Dec 2026". */
    fun day(epochDay: Long): String
}

val LocalDateText = staticCompositionLocalOf<DateText> { error("DateText not provided: wrap the screen in AdaptiveShell or provide one") }

/** "38 s", "42 min", "1 h 05 min" (UI-SPEC Row). */
fun formatDuration(ms: Long): String {
    val s = maxOf(0L, ms) / 1000
    return when {
        s < 60 -> "$s s"
        s < 3600 -> "${s / 60} min"
        else -> "${s / 3600} h ${((s % 3600) / 60).toString().padStart(2, '0')} min"
    }
}

fun sourceWord(source: SourceKind): String = when (source) {
    SourceKind.PLAUD -> "Plaud"
    SourceKind.IMPORT -> "Imported"
    SourceKind.DRIVE -> "Drive inbox"
}

val SourceKind.glyph: ImageVector
    get() = when (this) {
        SourceKind.PLAUD -> Glyphs.Mic
        SourceKind.IMPORT -> Glyphs.AudioFile
        SourceKind.DRIVE -> Glyphs.MoveToInbox
    }

/** The row's L3 recovery act, or null: "Retry download" (Needs attention), "Download audio again" (Plaud copy lost). */
fun retryLabel(row: RecordingRowModel): String? = when {
    row.vaultState == VaultState.NEEDS_ATTENTION -> "Retry download"
    row.source == SourceKind.PLAUD && (row.vaultState == VaultState.DAMAGED || row.vaultState == VaultState.MISSING) ->
        "Download audio again"
    else -> null
}

/** The merged node's text: "{title}, {date}, {duration}, {state word}, {transcript word}"; the last only when there is one to say. */
fun rowSummary(row: RecordingRowModel, dates: DateText): String = listOfNotNull(
    row.title, dates.dateTime(row.recordedAtMs), row.durationMs?.let(::formatDuration), vaultStateWord(row.vaultState, row.progressPct),
    row.transcriptState?.let { transcriptStateWord(it, row.transcriptPct) },
).joinToString(", ")

/**
 * The L4 row (UI-SPEC "Row"): min 72 dp, the whole row is the target, title on one line with ellipsis, meta in
 * Label, the vault badge (glyph + word) trailing with the transcript's under it, a 4 dp progress bar while downloading
 * or transcribing several parts. The open recording in two-pane uses the SELECTED language (2 dp rail + title weight
 * 600), never a wash. No act here spends money: asking for a transcript is in the detail.
 */
@Composable
fun RecordingRow(row: RecordingRowModel, selected: Boolean, onClick: () -> Unit, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val dates = LocalDateText.current
    val c = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val summary = rowSummary(row, dates)
    Column(
        modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .activeLanguage(interaction)
            .then(if (selected) Modifier.selectedRail() else Modifier)
            .clickable(interactionSource = interaction, indication = LocalIndication.current, onClick = onClick)
            .semantics {
                contentDescription = summary
                this.selected = selected
            },
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.md, vertical = Space.md), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                Text(
                    row.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // Beside a long state word the parts go on below, a glyph never without its word; nothing is dropped or cut (M-05).
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                    MetaPart(null, "${dates.time(row.recordedAtMs)} ·")
                    row.durationMs?.let { MetaPart(null, "${formatDuration(it)} ·") }
                    MetaPart(row.source.glyph, if (row.remoteGone) "${sourceWord(row.source)} ·" else sourceWord(row.source))
                    if (row.remoteGone) MetaPart(Glyphs.CloudOff, "Removed from Plaud")
                }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                    VaultStateBadge(row.vaultState, row.progressPct)
                    row.transcriptState?.let { TranscriptStateBadge(it, row.transcriptPct) }
                }
                retryLabel(row)?.let { QuietButton(onClick = onRetry, label = it, modifier = Modifier.leaves(TIME_ROOM)) }
            }
        }
        // One bar for whichever is at work. A run of one part counts nothing (its percent is null) and gets no looping bar.
        val downloading = row.vaultState == VaultState.DOWNLOADING
        val pct = if (downloading) row.progressPct else row.transcriptPct
        if (pct != null) {
            LinearProgressIndicator(progress = { pct / 100f }, modifier = Modifier.fillMaxWidth().height(4.dp))
        } else if (downloading) {
            LinearProgressIndicator(Modifier.fillMaxWidth().height(4.dp))
        }
    }
}

/** "12:00 pm ·" in the widest letters we may meet: the longest thing in a row that cannot wrap. In sp, so it grows with the text. */
private val TIME_ROOM = 96.sp

/** [room] of the width stays for what stands before it: a long label then takes a second line, and the time beside it stays whole (M-05). */
private fun Modifier.leaves(room: TextUnit) = layout { button, constraints ->
    val placed = button.measure(constraints.copy(maxWidth = (constraints.maxWidth - room.roundToPx()).coerceAtLeast(constraints.minWidth)))
    layout(placed.width, placed.height) { placed.placeRelative(0, 0) }
}

@Composable
private fun MetaPart(glyph: ImageVector?, text: String) {
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
        if (glyph != null) Icon(glyph, contentDescription = null, tint = ink, modifier = Modifier.size(16.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium.merge(TabularNumbers), color = ink)
    }
}
