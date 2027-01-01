package com.markxailabs.markora.ui.transcript

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.transcript.SttLanguage
import com.markxailabs.markora.transcript.SttLanguages
import com.markxailabs.markora.transcript.SttPrice
import com.markxailabs.markora.ui.ConfirmDialog
import com.markxailabs.markora.ui.QuietTextButton
import com.markxailabs.markora.ui.RoomFor
import com.markxailabs.markora.ui.Space
import com.markxailabs.markora.ui.library.formatDuration

private const val MIXED = "multi"

/** The three rows of the operator's own languages (D-14); every other one is behind "Other language…". */
private val ROWS = listOf(MIXED to "Mixed Hindi + English", "hi" to "Hindi", "en" to "English")

private const val CHARGE = "Your Deepgram account is charged, or its free credit is used."
private const val KEPT = "Already transcribed with this setting. The kept result is used and nothing is sent to Deepgram."
private const val USE_KEPT = "Use kept transcript"
private const val WHAT_STAYS =
    "Your edits are kept. Speaker names are kept for every voice the app finds again. Any other voice gets a number, like Speaker 2."

/** Below this height (at text size 1.0) the cost and at least two rows no longer fit one below the other. */
private const val LOW_DP = 240

/** What the user agrees to before a transcript costs anything (D-05). */
private fun costSentence(durationMs: Long?, language: String): String {
    val price = SttPrice.aboutUsdOf(durationMs, language)
    val cost = if (durationMs == null || price == null) "The length of this recording isn't known, so the cost can't be estimated." else "${formatDuration(durationMs)}, $price."
    return "$cost $CHARGE"
}

/**
 * UI-SPEC Surface 6, one dialog with two titles: the language of a first transcript or of another one ([again]), and what it
 * costs, before [onTranscribe] gets a Deepgram code or `multi`. [isPaid] says whether a language would be served from what is
 * kept here; until it has answered, the price stands. When not everything fits, the rows scroll and the cost stays. In a window
 * too low for that (a phone on its side) all of it scrolls, the cost first, so that it is read before anything is confirmed.
 */
@Composable
fun TranscribeDialog(
    durationMs: Long?,
    again: Boolean,
    isPaid: suspend (language: String) -> Boolean,
    onDismiss: () -> Unit,
    onTranscribe: (language: String) -> Unit,
) {
    var language by remember { mutableStateOf(MIXED) }
    var other by remember { mutableStateOf<SttLanguage?>(null) } // stays named when another row is taken
    var choosing by remember { mutableStateOf(false) }
    val paid = remember { mutableStateMapOf<String, Boolean>() }
    LaunchedEffect(language) {
        for (code in ROWS.map { it.first } + language) if (code !in paid) paid[code] = isPaid(code)
    }
    if (choosing) {
        LanguageDialog(language, onKeep = { choosing = false }) { chosen ->
            language = chosen.code
            if (ROWS.none { it.first == chosen.code }) other = chosen
            choosing = false
        }
        return
    }
    val kept = paid[language] == true
    val act = if (again) "Transcribe again" else "Transcribe recording"
    ConfirmDialog(
        title = if (again) "Transcribe again" else "Transcribe this recording",
        body = null, // everything it says is in the part that can scroll
        safeLabel = if (again) "Keep this transcript" else "Don't transcribe",
        confirmLabel = if (kept) USE_KEPT else act,
        onSafe = onDismiss,
        onConfirm = { onTranscribe(language) },
        destructive = false,
        confirmLabels = listOf(act, USE_KEPT),
    ) {
        val cost = @Composable {
            // One language costs the same as any other, so these are all the sentences that can stand here.
            RoomFor(listOf(costSentence(durationMs, MIXED), costSentence(durationMs, "en"), KEPT)) {
                Text(if (kept) KEPT else costSentence(durationMs, language))
            }
        }
        val rows = @Composable {
            if (again) Text(WHAT_STAYS, Modifier.padding(bottom = Space.sm))
            Text("Language", style = MaterialTheme.typography.titleSmall)
            Column(Modifier.selectableGroup()) {
                for ((code, name) in ROWS) RadioRow(name, language == code) { language = code }
                RadioRow(other?.let { "Other language: ${it.name}" } ?: "Other language…", language == other?.code) { choosing = true }
            }
        }
        BoxWithConstraints {
            val scroll = rememberScrollState()
            if (maxHeight < LOW_DP.dp * LocalDensity.current.fontScale) {
                Column(Modifier.verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                    cost()
                    Column { rows() }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                    Column(Modifier.weight(1f, fill = false).verticalScroll(scroll)) { rows() }
                    cost()
                }
            }
        }
    }
}

private fun matching(filter: String) = SttLanguages.ALL.filter { it.name.contains(filter.trim(), ignoreCase = true) }

/**
 * "Choose a language": the whole list, narrowed by its filter. It only chooses, so it is no confirm. "Choose language" works
 * once the chosen row is among those shown: a filter that leaves one language has not taken it.
 */
@Composable
private fun LanguageDialog(current: String, onKeep: () -> Unit, onChoose: (SttLanguage) -> Unit) {
    var filter by remember { mutableStateOf("") }
    var choice by remember { mutableStateOf(SttLanguages.ALL.firstOrNull { it.code == current }) }
    val shown = matching(filter)
    val list = rememberLazyListState(initialFirstVisibleItemIndex = shown.indexOf(choice).coerceAtLeast(0))
    AlertDialog(
        onDismissRequest = onKeep,
        title = { Text("Choose a language") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                OutlinedTextField(
                    value = filter,
                    onValueChange = {
                        filter = it
                        list.requestScrollToItem(matching(it).indexOf(choice).coerceAtLeast(0)) // the choice, else the first match
                    },
                    label = { Text("Filter languages") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                // The same height with every filter, so the field and the buttons stay where they are; less in a low window.
                Box(Modifier.weight(1f, fill = false).height(320.dp).fillMaxWidth()) {
                    if (shown.isEmpty()) Text("No language matches", Modifier.padding(vertical = Space.md))
                    LazyColumn(Modifier.selectableGroup(), state = list) {
                        items(shown) { l -> RadioRow(l.name, choice == l) { choice = l } }
                    }
                }
            }
        },
        dismissButton = { QuietTextButton(onClick = onKeep, label = "Keep current choice") },
        confirmButton = { QuietTextButton(onClick = { choice?.let(onChoose) }, label = "Choose language", enabled = choice in shown) },
    )
}

/** Chosen = the filled radio and weight 600. The name wraps whole, and its room is that of weight 600, so nothing moves. */
@Composable
private fun RadioRow(name: String, chosen: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(chosen, role = Role.RadioButton, onClick = onClick).padding(vertical = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = chosen, onClick = null)
        RoomFor(listOf(name), Modifier.padding(start = Space.sm), FontWeight.SemiBold) {
            Text(name, fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal)
        }
    }
}
