package com.markxailabs.markora.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.vault.VaultState

/** The UI-SPEC word for a state; "Downloading 42%" only when the size is known. */
fun vaultStateWord(state: VaultState, progressPct: Int?): String = when (state) {
    VaultState.SAFE -> "Safe"
    VaultState.WAITING -> "Waiting"
    VaultState.WAITING_FOR_PLAUD -> "Waiting for Plaud"
    VaultState.DOWNLOADING -> if (progressPct == null) "Downloading" else "Downloading $progressPct%"
    VaultState.PAUSED -> "Paused"
    VaultState.VERIFYING -> "Verifying"
    VaultState.NEEDS_ATTENTION -> "Needs attention"
    VaultState.DAMAGED -> "Damaged"
    VaultState.MISSING -> "Missing"
    VaultState.CANT_PLAY_HERE -> "Can't play here"
}

/** One silhouette per state; no two states share one (UI-SPEC Vault State Contract). */
val VaultState.glyph: ImageVector
    get() = when (this) {
        VaultState.SAFE -> Glyphs.VerifiedUser
        VaultState.WAITING -> Glyphs.Schedule
        VaultState.WAITING_FOR_PLAUD -> Glyphs.HourglassTop
        VaultState.DOWNLOADING -> Glyphs.Download
        VaultState.PAUSED -> Glyphs.PauseCircle
        VaultState.VERIFYING -> Glyphs.Checklist
        VaultState.NEEDS_ATTENTION -> Glyphs.Warning
        VaultState.DAMAGED -> Glyphs.GppBad
        VaultState.MISSING -> Glyphs.UnknownDocument
        VaultState.CANT_PLAY_HERE -> Glyphs.VolumeOff
    }

/**
 * Glyph + word at rest, never hue alone (D-13, T-03). Safe is the quietest; every other state uses full
 * ink, and hue on the glyph only reinforces. The word is also the merged node's description, so tests
 * and screen readers read the state, never a colour.
 */
@Composable
fun VaultStateBadge(state: VaultState, progressPct: Int?, modifier: Modifier = Modifier) {
    val word = vaultStateWord(state, progressPct)
    val c = MaterialTheme.colorScheme
    val ink = if (state == VaultState.SAFE) c.onSurfaceVariant else c.onSurface
    val tint = when (state) {
        VaultState.DOWNLOADING, VaultState.VERIFYING -> c.primary
        VaultState.NEEDS_ATTENTION, VaultState.DAMAGED, VaultState.MISSING -> c.error
        else -> c.onSurfaceVariant
    }
    Row(
        modifier.semantics(mergeDescendants = true) { contentDescription = word },
        horizontalArrangement = Arrangement.spacedBy(Space.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(state.glyph, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        Text(word, color = ink, style = MaterialTheme.typography.bodyMedium.merge(TabularNumbers))
    }
}
