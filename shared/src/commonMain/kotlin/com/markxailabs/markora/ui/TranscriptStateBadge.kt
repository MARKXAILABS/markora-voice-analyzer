package com.markxailabs.markora.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.markxailabs.markora.transcript.TranscriptState
import com.markxailabs.markora.transcript.transcriptStateWord

/** One silhouette per state, none of them a [com.markxailabs.markora.vault.VaultState]'s (UI-SPEC Transcript State Contract). */
val TranscriptState.glyph: ImageVector
    get() = when (this) {
        TranscriptState.NOT_TRANSCRIBED -> Glyphs.ChatBubble
        TranscriptState.QUEUED -> Glyphs.Stacks
        TranscriptState.TRANSCRIBING -> Glyphs.GraphicEq
        TranscriptState.ON_HOLD -> Glyphs.FrontHand
        TranscriptState.FAILED -> Glyphs.PriorityHigh
        TranscriptState.TRANSCRIBED -> Glyphs.Notes
        TranscriptState.NO_SPEECH -> Glyphs.VoiceOverOff
    }

/** The colour of the [glyph], on the badge and on the card. */
internal val TranscriptState.tint: Color
    @Composable get() = when (this) {
        TranscriptState.TRANSCRIBING -> MaterialTheme.colorScheme.primary
        TranscriptState.FAILED -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

/**
 * What the transcript is doing, under the audio's own [VaultStateBadge] and never in its place (D-19). Quiet ink means that
 * nothing is happening and nothing is needed; [pct] is only there while a run of several parts is at work.
 */
@Composable
fun TranscriptStateBadge(state: TranscriptState, pct: Int?, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val ink = when (state) {
        TranscriptState.NOT_TRANSCRIBED, TranscriptState.TRANSCRIBED, TranscriptState.NO_SPEECH -> c.onSurfaceVariant
        else -> c.onSurface
    }
    StateBadge(state.glyph, transcriptStateWord(state, pct), ink, state.tint, modifier)
}
