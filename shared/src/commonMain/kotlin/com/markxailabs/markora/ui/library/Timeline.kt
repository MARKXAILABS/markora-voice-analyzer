package com.markxailabs.markora.ui.library

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.markxailabs.markora.library.DayGroup
import com.markxailabs.markora.ui.Space

const val DAY_HEADER_TAG = "day-header"

/**
 * The library list (UI-SPEC Timeline list): date sorts group by local day under sticky headers in Label 600
 * ("Today · 3 recordings"); duration and title sorts ([groups] null) are one flat list. Lazy either way.
 */
@Composable
fun Timeline(
    groups: List<DayGroup>?,
    rows: List<RecordingRowModel>,
    selectedId: String?,
    onOpen: (String) -> Unit,
    onRetry: (String) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
) {
    LazyColumn(modifier.fillMaxSize().testTag(LIBRARY_LIST_TAG), state = listState) {
        if (groups == null) {
            rowItems(rows, selectedId, onOpen, onRetry)
        } else {
            for (g in groups) {
                // A sorted list holds each day once, so its label is a unique key.
                stickyHeader(key = "day:${g.label}") { DayHeader(g) }
                rowItems(g.rows, selectedId, onOpen, onRetry)
            }
        }
    }
}

private fun LazyListScope.rowItems(rows: List<RecordingRowModel>, selectedId: String?, onOpen: (String) -> Unit, onRetry: (String) -> Unit) =
    items(rows, key = { it.id }) { row ->
        RecordingRow(row, selected = row.id == selectedId, onClick = { onOpen(row.id) }, onRetry = { onRetry(row.id) })
    }

@Composable
private fun DayHeader(g: DayGroup) {
    // An opaque ground so rows scrolling under the sticky header never show through.
    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surface) {
        Text(
            g.header,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = Space.md, vertical = Space.sm).testTag(DAY_HEADER_TAG).semantics { heading() },
        )
    }
}
