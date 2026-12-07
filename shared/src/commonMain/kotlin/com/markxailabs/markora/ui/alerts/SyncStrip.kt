package com.markxailabs.markora.ui.alerts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.ui.QuietButton
import com.markxailabs.markora.ui.Space
import com.markxailabs.markora.ui.TabularNumbers
import com.markxailabs.markora.ui.settings.relativeTime

const val SYNC_SPINNER_TAG = "sync-spinner"

/**
 * The sync status strip (UI-SPEC Library list pane item 3, "Sync status strip"; E5-loading): one Label line in
 * `onSurfaceVariant`. While [syncing] a 16 dp spinner leads "Syncing…"; after a complete list (C-07
 * `lastCompletedAtMs`) "Synced {relative time} · {n} recordings · {s} safe". "Sync now" (`QuietButton`) always trails.
 */
@Composable
fun SyncStrip(
    syncing: Boolean,
    lastCompletedAtMs: Long?,
    nowMs: Long,
    recordings: Int,
    safe: Int,
    onSyncNow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MaterialTheme.colorScheme
    val label = MaterialTheme.typography.bodyMedium.merge(TabularNumbers)
    Row(
        modifier.fillMaxWidth().padding(horizontal = Space.md, vertical = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.sm),
    ) {
        if (syncing) {
            CircularProgressIndicator(Modifier.size(16.dp).testTag(SYNC_SPINNER_TAG), strokeWidth = 2.dp)
            Text("Syncing…", style = label, color = c.onSurfaceVariant)
        } else if (lastCompletedAtMs != null) {
            val n = if (recordings == 1) "1 recording" else "$recordings recordings"
            Text(
                "Synced ${relativeTime(lastCompletedAtMs, nowMs)} · $n · $safe safe",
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
