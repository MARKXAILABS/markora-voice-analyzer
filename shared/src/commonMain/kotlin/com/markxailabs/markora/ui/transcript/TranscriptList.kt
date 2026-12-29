package com.markxailabs.markora.ui.transcript

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.ui.QuietButton
import com.markxailabs.markora.ui.Space
import com.markxailabs.markora.ui.TabularNumbers
import com.markxailabs.markora.ui.activeLanguage
import com.markxailabs.markora.ui.player.formatTime

/** The transcript's part of the detail list. [onTranscribe] and [onGoTo] are null where the act is not possible. */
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
                Line(line, speaker, current = i == currentLine, onGoTo)
            }
        }
    }
}

private fun LazyListScope.note(headline: String, body: String?, action: @Composable () -> Unit = {}) = item(key = "transcript-note") {
    Column(Modifier.widthIn(max = 720.dp), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
        Text(headline, style = MaterialTheme.typography.titleSmall)
        body?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
        action()
    }
}

/**
 * Speaker, time and text. A tap on the text goes to the word under it, a tap elsewhere to the line's start (T-15). Neither
 * waits for a second tap. The mark of the current line, the menu and the final measures come with 03-12.
 */
@Composable
private fun Line(line: TranscriptLine, speaker: String?, current: Boolean, onGoTo: ((TranscriptLine, Int?) -> Unit)?) {
    val c = MaterialTheme.colorScheme
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val interaction = remember { MutableInteractionSource() }
    val target = if (onGoTo == null) {
        Modifier
    } else {
        Modifier
            .activeLanguage(interaction)
            .clickable(interaction, indication = null, onClickLabel = "Go to this line") { onGoTo(line, null) }
            .pointerHoverIcon(PointerIcon.Hand)
    }
    val words = if (onGoTo == null) {
        Modifier
    } else {
        Modifier.pointerInput(line, onGoTo) { detectTapGestures { at -> onGoTo(line, layout?.getOffsetForPosition(at)) } }
    }
    Column(
        Modifier.widthIn(max = 720.dp).fillMaxWidth().then(target).semantics { if (current) stateDescription = "Current line" }.padding(vertical = Space.sm),
        verticalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            if (speaker != null) {
                Text(
                    speaker,
                    Modifier.weight(1f, fill = false).alignByBaseline(), // a long name gives way, the time never does
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                formatTime(line.startMs),
                Modifier.alignByBaseline(),
                style = MaterialTheme.typography.bodySmall.merge(TabularNumbers),
                color = c.onSurfaceVariant,
            )
        }
        Text(line.text, words, style = MaterialTheme.typography.bodyLarge, onTextLayout = { layout = it })
    }
}
