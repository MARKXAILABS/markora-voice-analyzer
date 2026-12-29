package com.markxailabs.markora.ui.transcript

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.ui.QuietButton
import com.markxailabs.markora.ui.Space
import kotlinx.coroutines.delay

/**
 * The transcript's part of the detail list. [onTranscribe] and [onGoTo] are null where the act is not possible. The list
 * puts nothing between two items: every item brings its own sides and gaps.
 */
fun LazyListScope.transcriptItems(
    ui: TranscriptUi,
    currentLine: Int?,
    onTranscribe: (() -> Unit)?,
    onGoTo: ((TranscriptLine, Int?) -> Unit)?,
) {
    when (ui) {
        TranscriptUi.Loading -> item(key = "transcript-loading") { Loading() }
        TranscriptUi.Empty -> if (onTranscribe != null) note("Not transcribed", null) { QuietButton(onClick = onTranscribe, label = "Transcribe…") }
        TranscriptUi.Waiting -> note("Transcribing", "The transcript appears here when it's done. You can listen meanwhile.")
        TranscriptUi.Unreadable ->
            note("Couldn't open this transcript", "It is still stored on this device. Close the recording and open it again.")
        is TranscriptUi.Loaded -> {
            if (ui.lines.isEmpty()) note("No speech found", "There were no words to write down. The audio is kept, and you can still play it.")
            val names = ui.speakers.associate { it.id to it.name }
            itemsIndexed(ui.lines, key = { _, line -> line.id }, contentType = { _, _ -> TranscriptLine::class }) { i, line ->
                val speaker = names[line.speakerId].takeIf { i == 0 || ui.lines[i - 1].speakerId != line.speakerId }
                // No line is "current" where nothing can be played.
                TranscriptLineItem(line, speaker, current = i == currentLine && onGoTo != null, onGoTo)
            }
        }
    }
}

/** Most transcripts are there sooner than this can be read, so nothing is said for the first 300 ms. */
@Composable
private fun Loading() {
    var late by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(300)
        late = true
    }
    if (!late) return
    Row(
        Modifier.widthIn(max = LINE_MAX_WIDTH).fillMaxWidth().padding(horizontal = Space.md).semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(Space.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
        Text("Loading transcript…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun LazyListScope.note(headline: String, body: String?, action: @Composable () -> Unit = {}) = item(key = "transcript-note") {
    Column(
        Modifier.widthIn(max = LINE_MAX_WIDTH).fillMaxWidth().padding(horizontal = Space.md),
        verticalArrangement = Arrangement.spacedBy(Space.sm),
    ) {
        Text(headline, style = MaterialTheme.typography.titleSmall)
        body?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
        action()
    }
}
