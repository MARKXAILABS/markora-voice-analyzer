package com.markxailabs.markora.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.player.SKIP_MS
import com.markxailabs.markora.player.SPEED_PRESETS
import com.markxailabs.markora.ui.Glyphs
import com.markxailabs.markora.ui.QuietButton
import com.markxailabs.markora.ui.QuietFilterChip
import com.markxailabs.markora.ui.Space
import com.markxailabs.markora.ui.TabularNumbers
import kotlinx.coroutines.flow.StateFlow

/**
 * The one player bar over both engines (C-10, D-22, UI-SPEC "Player bar"). Row 1: the seek slider (the
 * accent's track and thumb) with elapsed and remaining in Caption tabular figures under its ends; while
 * dragging, elapsed shows the drag target. While the duration is unknown the elapsed time still runs, the slider is
 * disabled and no remaining time shows (P4-WR-06). Row 2: "−15 s" · Play/Pause · "+15 s", centred, with "Skip silence"
 * and the speed button at the trailing edge. Skipping changes neither time: both stay the recording's own (D-18).
 * Play/Pause is the only L2 (56 dp tonal face, 32 dp glyph); every other act is a QuietButton, and the chip a
 * QuietFilterChip (UI-SPEC Emphasis Map, D-24). Play state = glyph shape plus the moving time; LOADING puts a
 * 24 dp spinner inside the same face. The position changes many times a second and is read here and nowhere else (T-18).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PlayerBar(
    state: StateFlow<PlayerState>,
    onPlayPause: () -> Unit,
    onSeek: (Long) -> Unit,
    onSkip: (Long) -> Unit,
    onSpeed: (Float) -> Unit,
    skipSilence: Boolean,
    onSkipSilence: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val now by state.part { it }
    // Unknown until the engine reports it, or for good when the file has none: nothing is clamped to it then.
    val duration = now.durationMs?.takeIf { it > 0 }
    var dragMs by remember { mutableStateOf<Long?>(null) }
    val shownMs = (dragMs ?: now.positionMs).coerceIn(0L, duration ?: Long.MAX_VALUE)
    val caption = MaterialTheme.typography.bodySmall.merge(TabularNumbers)

    Surface(modifier = modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column {
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
            Column(Modifier.padding(horizontal = Space.md, vertical = Space.sm)) {
                Slider(
                    value = if (duration == null) 0f else shownMs.toFloat(),
                    // M3 keeps the screen reader's SetProgress on a disabled slider, so the guard is here too.
                    onValueChange = { if (duration != null) dragMs = it.toLong() },
                    onValueChangeFinished = {
                        dragMs?.let(onSeek)
                        dragMs = null
                    },
                    enabled = duration != null, // no scale to seek on; the remaining time is absent too
                    valueRange = 0f..(duration?.toFloat() ?: 1f),
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Seek" },
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatTime(shownMs), style = caption)
                    if (duration != null) Text("−" + formatTime(duration - shownMs), style = caption)
                }
                ControlsRow(
                    cluster = {
                        // Wraps only when even the cluster alone is wider than the pane.
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(Space.md, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(Space.sm),
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            QuietButton(onClick = { onSkip(-SKIP_MS) }, label = "−15 s")
                            PlayPauseButton(now.status, onPlayPause)
                            QuietButton(onClick = { onSkip(SKIP_MS) }, label = "+15 s")
                        }
                    },
                    chip = { QuietFilterChip(skipSilence, { onSkipSilence(!skipSilence) }, "Skip silence", reserveCheck = true) },
                    speed = { Box { SpeedButton(now.speed, onSpeed) } },
                    modifier = Modifier.fillMaxWidth().padding(top = Space.sm),
                )
            }
        }
    }
}

/**
 * What [of] reads from the player's state; who reads it is drawn again only when that part changes. Unlike collectAsState
 * it shows another flow's value at once: the bar of a recording just opened never shows the place of the one before.
 */
@Composable
internal fun <T> StateFlow<PlayerState>.part(of: (PlayerState) -> T): State<T> {
    val shown = remember(this) { mutableStateOf(of(value)) }
    LaunchedEffect(this) { collect { shown.value = of(it) } }
    return shown
}

/**
 * UI-SPEC player bar row 2: the skip/play cluster centred and one group at the trailing edge, "Skip silence" and then the
 * speed. The cluster never runs under the group (02-18 render backstop: they overlapped at the 400 dp cover and in the
 * narrow two-pane detail): it moves left just enough when the centre would collide, and when both cannot share one row
 * the group takes its own row, still trailing. Where even that is short (280 dp, large text, wide letters) the speed's
 * sides give way first, then 8 dp of the bar's leading side; where one row cannot hold both, the speed stands below.
 */
@Composable
private fun ControlsRow(cluster: @Composable () -> Unit, chip: @Composable () -> Unit, speed: @Composable () -> Unit, modifier: Modifier) {
    Layout(contents = listOf(cluster, chip, speed), modifier = modifier) { (c, k, s), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val w = constraints.maxWidth
        val gap = Space.sm.roundToPx()
        val cl = c.single().measure(loose)
        val ch = k.single().measure(loose)
        // What the speed needs beside the chip: a QuietButton can do with 8 dp at each side of its label, for its usual 24.
        val least = ch.width + gap + s.single().maxIntrinsicWidth(Constraints.Infinity) - 2 * (Space.lg - Space.sm).roundToPx()
        val room = if (least <= w) w else w + gap
        val beside = least <= room
        val sp = s.single().measure(loose.copy(maxWidth = if (beside) room - gap - ch.width else w))
        val group = if (beside) ch.width + gap + sp.width else maxOf(ch.width, sp.width)
        // A chip in a row of its own brings its touch room above and below, so the rows stand closer there.
        val under = ch.height + Space.xs.roundToPx()
        val groupHeight = if (beside) maxOf(ch.height, sp.height) else under + sp.height
        val centred = (w - cl.width) / 2
        val together = cl.width + gap + group <= w
        val below = cl.height + if (beside) gap else Space.xs.roundToPx()
        val h = if (together) maxOf(cl.height, groupHeight) else below + groupHeight
        val top = if (together) (h - groupHeight) / 2 else below
        layout(w, h) {
            cl.place(if (together) minOf(centred, w - group - gap - cl.width) else maxOf(0, centred), if (together) (h - cl.height) / 2 else 0)
            ch.place(if (beside) w - group else w - ch.width, if (beside) top + (groupHeight - ch.height) / 2 else top)
            sp.place(w - sp.width, if (beside) top + (groupHeight - sp.height) / 2 else top + under)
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
