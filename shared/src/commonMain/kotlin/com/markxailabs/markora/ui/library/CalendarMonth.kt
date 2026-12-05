package com.markxailabs.markora.ui.library

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.library.DayCell
import com.markxailabs.markora.library.MonthGrid
import com.markxailabs.markora.library.countLabel
import com.markxailabs.markora.library.recordingsLabel
import com.markxailabs.markora.ui.Glyphs
import com.markxailabs.markora.ui.QuietButton
import com.markxailabs.markora.ui.Space
import com.markxailabs.markora.ui.TabularNumbers

const val CALENDAR_TAG = "calendar"
const val CALENDAR_DAY_TAG = "calendar-day"

/**
 * The month grid (UI-SPEC Calendar month grid, E2). Title, weekday initials and cell layout arrive precomputed
 * ([MonthGrid] from `LibraryEngine.monthGrid`, locale-aware), so this stays free of time libraries. 48 dp cells: the
 * numeral, and a Caption count under days with recordings. Today: 1 dp `outline` ring + "today"; the selected day:
 * 2 dp `primary` ring + weight 600 + "selected" (never hue alone). Days with no recordings are not clickable.
 * [onMonthChange] gets -1 / +1 for prev / next and 0 for "Go to today".
 */
@Composable
fun CalendarMonth(grid: MonthGrid, onSelect: (Long) -> Unit, onMonthChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth().padding(horizontal = Space.md, vertical = Space.sm).testTag(CALENDAR_TAG), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
            // Long month names wrap rather than clip (E2-long-text).
            Text(grid.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            MonthButton(Glyphs.ChevronLeft, "Previous month") { onMonthChange(-1) }
            MonthButton(Glyphs.ChevronRight, "Next month") { onMonthChange(1) }
            QuietButton(onClick = { onMonthChange(0) }, label = "Go to today")
        }
        Row(Modifier.fillMaxWidth()) {
            for (w in grid.weekdayInitials) {
                Text(
                    w,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).padding(vertical = Space.xs),
                )
            }
        }
        for (week in grid.cells.chunked(7)) {
            Row(Modifier.fillMaxWidth()) {
                for (i in 0 until 7) {
                    Box(Modifier.weight(1f).height(48.dp), contentAlignment = Alignment.Center) {
                        week.getOrNull(i)?.let { DayCellView(it, onSelect) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCellView(cell: DayCell, onSelect: (Long) -> Unit) {
    val c = MaterialTheme.colorScheme
    val description = listOfNotNull(
        cell.dayOfMonth.toString(),
        recordingsLabel(cell.count).takeIf { cell.count > 0 },
        "today".takeIf { cell.isToday },
        "selected".takeIf { cell.isSelected },
    ).joinToString(", ")
    val ring = when {
        cell.isSelected -> Modifier.border(2.dp, c.primary, CircleShape)
        cell.isToday -> Modifier.border(1.dp, c.outline, CircleShape)
        else -> Modifier
    }
    val click = if (cell.count > 0) Modifier.clickable(role = Role.Button) { onSelect(cell.dayEpoch) } else Modifier
    Column(
        Modifier.size(44.dp).then(ring).clip(CircleShape).then(click).testTag(CALENDAR_DAY_TAG)
            .semantics(mergeDescendants = true) {
                contentDescription = description
                selected = cell.isSelected
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            cell.dayOfMonth.toString(),
            style = MaterialTheme.typography.bodyMedium.merge(TabularNumbers),
            fontWeight = if (cell.isSelected) FontWeight.SemiBold else FontWeight.Normal,
        )
        if (cell.count > 0) {
            Text(countLabel(cell.count), style = MaterialTheme.typography.bodySmall.merge(TabularNumbers), color = c.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MonthButton(glyph: ImageVector, label: String, onClick: () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        IconButton(onClick = onClick) { Icon(glyph, contentDescription = label) }
    }
}
