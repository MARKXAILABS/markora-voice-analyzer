package com.markxailabs.markora.ui.transcript

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.markxailabs.markora.ui.QuietButton
import com.markxailabs.markora.ui.Space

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
        TranscriptUi.Loading -> Unit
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
