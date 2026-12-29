package com.markxailabs.markora.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.library.DurationBand
import com.markxailabs.markora.library.LibraryQuery
import com.markxailabs.markora.library.SortDir
import com.markxailabs.markora.library.SortKey
import com.markxailabs.markora.library.StateFilter
import com.markxailabs.markora.library.TranscriptFilter
import com.markxailabs.markora.library.defaultDir
import com.markxailabs.markora.library.dirLabel
import com.markxailabs.markora.library.durationLabel
import com.markxailabs.markora.library.sortLabel
import com.markxailabs.markora.library.stateLabel
import com.markxailabs.markora.library.transcriptLabel
import com.markxailabs.markora.ui.Glyphs
import com.markxailabs.markora.ui.QuietButton
import com.markxailabs.markora.ui.QuietFilterChip
import com.markxailabs.markora.ui.Space

const val FILTER_PANEL_TAG = "filter-panel"
const val ACTIVE_FILTERS_TAG = "active-filters"

/** The filters surface (UI-SPEC Filters surface): a bottom sheet on compact, a dropdown panel beside the button otherwise. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilterSheet(query: LibraryQuery, onChange: (LibraryQuery) -> Unit, open: Boolean, onDismiss: () -> Unit, compact: Boolean) {
    if (compact) {
        if (open) ModalBottomSheet(onDismissRequest = onDismiss) { FilterPanel(query, onChange, Modifier.verticalScroll(rememberScrollState())) }
    } else {
        // DropdownMenu scrolls its own content, so the panel adds no scroll of its own here.
        DropdownMenu(expanded = open, onDismissRequest = onDismiss) { FilterPanel(query, onChange, Modifier.widthIn(max = 360.dp)) }
    }
}

/**
 * Sort by (radio), direction (segmented, words per key), Source / Vault state / Transcript / Duration chips, "Clear filters".
 * Every choice applies at once (D-24: in memory, no loading state); SELECTED language = M3 mark + weight 600.
 */
@Composable
fun FilterPanel(query: LibraryQuery, onChange: (LibraryQuery) -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.padding(Space.md).testTag(FILTER_PANEL_TAG),
        verticalArrangement = Arrangement.spacedBy(Space.sm),
    ) {
        Section("Sort by")
        Column(Modifier.selectableGroup()) {
            for (k in SortKey.entries) {
                val selected = query.sort == k
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .selectable(selected, role = Role.RadioButton) { if (!selected) onChange(query.copy(sort = k, dir = defaultDir(k))) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = selected, onClick = null)
                    Text(sortLabel(k), Modifier.padding(start = Space.sm), fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
        Section("Direction")
        // Newest / longest / A–Z first, whichever reads naturally for the key.
        val dirs = if (query.sort == SortKey.TITLE) listOf(SortDir.ASC, SortDir.DESC) else listOf(SortDir.DESC, SortDir.ASC)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            dirs.forEachIndexed { i, d ->
                val selected = query.dir == d
                SegmentedButton(
                    selected = selected,
                    onClick = { onChange(query.copy(dir = d)) },
                    shape = SegmentedButtonDefaults.itemShape(i, dirs.size),
                ) { Text(dirLabel(query.sort, d), fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal) }
            }
        }
        Section("Source")
        ChipGroup(SourceKind.entries, query.sources, ::sourceWord) { onChange(query.copy(sources = it)) }
        Section("Vault state")
        ChipGroup(StateFilter.entries, query.states, ::stateLabel) { onChange(query.copy(states = it)) }
        Section("Transcript")
        ChipGroup(TranscriptFilter.entries, query.transcripts, ::transcriptLabel) { onChange(query.copy(transcripts = it)) }
        Section("Duration")
        ChipGroup(DurationBand.entries, query.durations, ::durationLabel) { onChange(query.copy(durations = it)) }
        if (query.activeCount > 0) QuietButton(onClick = { onChange(query.cleared()) }, label = "Clear filters")
    }
}

@Composable
private fun Section(text: String) = Text(text, style = MaterialTheme.typography.titleSmall)

@Composable
private fun <T> ChipGroup(all: List<T>, chosen: Set<T>, label: (T) -> String, onChange: (Set<T>) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.sm), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        for (v in all) {
            val selected = v in chosen
            QuietFilterChip(selected, onClick = { onChange(if (selected) chosen - v else chosen + v) }, label = label(v))
        }
    }
}

/**
 * The active-filter row (UI-SPEC item 5, E3-partial): one `InputChip` per active filter ("Plaud ×", "1 Dec 2026 ×"),
 * then "Clear filters". Hidden with no filter. On 400 dp the chips wrap onto more rows rather than clip.
 */
@Composable
fun ActiveFilters(query: LibraryQuery, dayLabel: (Long) -> String, onChange: (LibraryQuery) -> Unit, modifier: Modifier = Modifier) {
    if (query.activeCount == 0) return
    val chips = buildList<Pair<String, LibraryQuery>> {
        for (s in query.sources) add(sourceWord(s) to query.copy(sources = query.sources - s))
        for (s in query.states) add(stateLabel(s) to query.copy(states = query.states - s))
        for (t in query.transcripts) add(transcriptLabel(t) to query.copy(transcripts = query.transcripts - t))
        for (d in query.durations) add(durationLabel(d) to query.copy(durations = query.durations - d))
        query.dayEpoch?.let { add(dayLabel(it) to query.copy(dayEpoch = null)) }
    }
    FlowRow(
        modifier.fillMaxWidth().padding(horizontal = Space.md, vertical = Space.sm).testTag(ACTIVE_FILTERS_TAG),
        horizontalArrangement = Arrangement.spacedBy(Space.sm),
        verticalArrangement = Arrangement.spacedBy(Space.xs),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        for ((label, without) in chips) {
            InputChip(
                selected = false,
                onClick = { onChange(without) },
                label = { Text(label) },
                trailingIcon = {
                    Icon(Glyphs.Close, contentDescription = null, Modifier.size(18.dp))
                },
                modifier = Modifier.semantics { contentDescription = "Remove filter: $label" },
            )
        }
        QuietButton(onClick = { onChange(query.cleared()) }, label = "Clear filters")
    }
}
