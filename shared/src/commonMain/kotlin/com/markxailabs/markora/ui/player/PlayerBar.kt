package com.markxailabs.markora.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.player.SKIP_MS
import com.markxailabs.markora.player.SPEED_PRESETS
import com.markxailabs.markora.ui.Glyphs
import com.markxailabs.markora.ui.QuietButton
import com.markxailabs.markora.ui.Space
import com.markxailabs.markora.ui.TabularNumbers

/**
 * The one player bar over both engines (C-10, D-22, UI-SPEC "Player bar"). Row 1: the seek slider (the
 * accent's track and thumb) with elapsed and remaining in Caption tabular figures under its ends; while
 * dragging, elapsed shows the drag target. Row 2: "−15 s" · Play/Pause · "+15 s", centred, with the speed
 * button at the trailing edge. Play/Pause is the only L2 (56 dp tonal face, 32 dp glyph); every other act is
 * a QuietButton (UI-SPEC Emphasis Map, D-24). Play state = glyph shape plus the moving time; LOADING puts a
 * 24 dp spinner inside the same face.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerBar(
    state: PlayerState,
    onPlayPause: () -> Unit,
    onSeek: (Long) -> Unit,
    onSkip: (Long) -> Unit,
    onSpeed: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val duration = maxOf(0L, state.durationMs ?: 0L)
    var dragMs by remember { mutableStateOf<Long?>(null) }
    val shownMs = (dragMs ?: state.positionMs).coerceIn(0L, duration)
    val caption = MaterialTheme.typography.bodySmall.merge(TabularNumbers)

    Surface(modifier = modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column {
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
            Column(Modifier.padding(horizontal = Space.md, vertical = Space.sm)) {
                Slider(
                    value = shownMs.toFloat(),
                    onValueChange = { dragMs = it.toLong() },
                    onValueChangeFinished = {
                        dragMs?.let(onSeek)
                        dragMs = null
                    },
                    valueRange = 0f..maxOf(1f, duration.toFloat()),
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Seek" },
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatTime(shownMs), style = caption)
                    Text("−" + formatTime(duration - shownMs), style = caption)
                }
                Box(Modifier.fillMaxWidth().padding(top = Space.sm)) {
                    Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically) {
                        QuietButton(onClick = { onSkip(-SKIP_MS) }, label = "−15 s")
                        Spacer(Modifier.width(Space.md))
                        PlayPauseButton(state.status, onPlayPause)
                        Spacer(Modifier.width(Space.md))
                        QuietButton(onClick = { onSkip(SKIP_MS) }, label = "+15 s")
                    }
                    Box(Modifier.align(Alignment.CenterEnd)) { SpeedButton(state.speed, onSpeed) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayPauseButton(status: PlayerStatus, onPlayPause: () -> Unit) {
    val label = when (status) {
        PlayerStatus.LOADING -> "Loading"
        PlayerStatus.PLAYING -> "Pause"
        else -> "Play"
    }
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        FilledTonalIconButton(
            onClick = onPlayPause,
            modifier = Modifier.size(56.dp).semantics { contentDescription = label },
        ) {
            when (status) {
                PlayerStatus.LOADING -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                PlayerStatus.PLAYING -> Icon(Glyphs.Pause, contentDescription = null, modifier = Modifier.size(32.dp))
                else -> Icon(Glyphs.PlayArrow, contentDescription = null, modifier = Modifier.size(32.dp))
            }
        }
    }
}

@Composable
private fun SpeedButton(speed: Float, onSpeed: (Float) -> Unit) {
    var open by remember { mutableStateOf(false) }
    QuietButton(
        onClick = { open = true },
        label = speedLabel(speed),
        modifier = Modifier.semantics { contentDescription = "Playback speed ${speedLabel(speed)}" },
    )
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        for (s in SPEED_PRESETS) {
            val current = s == speed
            DropdownMenuItem(
                text = { Text(speedLabel(s), fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal) },
                onClick = {
                    open = false
                    onSpeed(s)
                },
                // SELECTED language: check + weight 600, never hue alone (UI-SPEC State Languages).
                leadingIcon = { if (current) Icon(Glyphs.Check, contentDescription = null) else Spacer(Modifier.size(24.dp)) },
                modifier = Modifier.semantics { selected = current },
            )
        }
    }
}

/** "0.75×", "1.0×", "1.25×" … "2.0×" (UI-SPEC Copywriting). */
fun speedLabel(speed: Float): String = "$speed×"

/** "1:05", "12:04", "1:02:03": minutes and seconds, hours only when needed. */
fun formatTime(ms: Long): String {
    val total = maxOf(0L, ms) / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    val ss = s.toString().padStart(2, '0')
    return if (h > 0) "$h:${m.toString().padStart(2, '0')}:$ss" else "$m:$ss"
}
