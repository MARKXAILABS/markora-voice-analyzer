package com.markxailabs.markora.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.library.DurationBand
import com.markxailabs.markora.library.LibraryEngine
import com.markxailabs.markora.library.LibraryQuery
import com.markxailabs.markora.library.SortDir
import com.markxailabs.markora.library.SortKey
import com.markxailabs.markora.library.StateFilter
import com.markxailabs.markora.ui.library.ACTIVE_FILTERS_TAG
import com.markxailabs.markora.ui.library.CALENDAR_DAY_TAG
import com.markxailabs.markora.ui.library.LIBRARY_LIST_TAG
import com.markxailabs.markora.ui.library.LibraryActions
import com.markxailabs.markora.ui.library.LibraryEmpty
import com.markxailabs.markora.ui.library.LibraryScreen
import com.markxailabs.markora.ui.library.LibraryUiState
import com.markxailabs.markora.ui.library.LocalDateText
import com.markxailabs.markora.ui.library.RecordingRowModel
import com.markxailabs.markora.ui.shell.SystemDateText
import com.markxailabs.markora.vault.VaultState
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * E2 (calendar), E3 (sort and filters) and E4 (folders) on the stateless screens, driven the way the controller
 * drives them: the test holds the query and recomputes the view with the real [LibraryEngine].
 */
@OptIn(ExperimentalTestApi::class)
class LibraryUiTest {
    private val window = Size(1400f, 1000f) // density 1: dp == px; every frame fits inside the root
    private val zone = ZoneId.systemDefault()
    private val dec1 = LocalDate.of(2026, 12, 1)

    /** "Now" is 1 Dec 2026, 15:00 local: the 1st is today. */
    private val engine = LibraryEngine({ dec1.atTime(15, 0).atZone(zone).toInstant().toEpochMilli() }, zone, Locale.UK)

    private fun at(day: LocalDate, minute: Int = 0) = day.atTime(9, minute).atZone(zone).toInstant().toEpochMilli()

    private fun row(id: String, day: LocalDate = dec1, minute: Int = 0, source: SourceKind = SourceKind.PLAUD, dur: Long = 60_000) =
        RecordingRowModel(id, "Recording $id", at(day, minute), dur, source, VaultState.SAFE, null, remoteGone = false, folderId = null)

    /** Renders the library pane over [all] and returns a reader for the query the screen last applied. */
    private fun ComposeUiTest.library(
        all: List<RecordingRowModel>,
        width: Int = 1000,
        initial: LibraryQuery = LibraryQuery(),
        month: YearMonth = YearMonth.of(2026, 12),
    ): () -> LibraryQuery {
        var q by mutableStateOf(initial)
        setContent {
            AppTheme(darkTheme = false) {
                CompositionLocalProvider(LocalDateText provides SystemDateText) {
                    Box(Modifier.requiredSize(width.dp, 900.dp)) {
                        val v = engine.view(all, emptySet(), q)
                        val empty = when {
                            v.isFolderEmpty -> LibraryEmpty.FOLDER_EMPTY
                            v.isFilteredEmpty -> LibraryEmpty.FILTERED_EMPTY
                            else -> LibraryEmpty.NO_RECORDINGS
                        }
                        LibraryScreen(
                            LibraryUiState(
                                v.rows, groups = v.groups, empty = empty, totalCount = all.size, query = q,
                                calendar = engine.monthGrid(month, engine.countsByDay(all), q.dayEpoch), calendarOpen = true,
                            ),
                            LibraryActions(onQuery = { q = it }, onClearFilters = { q = q.cleared() }),
                            compact = width < 600,
                        )
                    }
                }
            }
        }
        return { q }
    }

    /** The calendar cell for day [dom] of the shown month (its description starts with the numeral). */
    private fun ComposeUiTest.cell(dom: Int): SemanticsNodeInteraction = onNode(
        hasTestTag(CALENDAR_DAY_TAG) and SemanticsMatcher("day $dom") {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()?.substringBefore(',') == "$dom"
        },
    )

    private fun SemanticsNodeInteraction.description(): String =
        fetchSemanticsNode().config[SemanticsProperties.ContentDescription].first()

    private fun SemanticsNodeInteraction.layout(): TextLayoutResult {
        val out = mutableListOf<TextLayoutResult>()
        fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(out)
        return out.single()
    }

    // ---- E2 calendar ----------------------------------------------------------------------------------------

    @Test
    fun calendarEmptyDays() = runSkikoComposeUiTest(window, Density(1f)) {
        library(listOf(row("nov", LocalDate.of(2026, 11, 3)))) // a row in another month only
        val cells = onAllNodesWithTag(CALENDAR_DAY_TAG).fetchSemanticsNodes()
        assertEquals(31, cells.size, "December has 31 cells")
        assertTrue(onAllNodes(hasTestTag(CALENDAR_DAY_TAG) and hasClickAction()).fetchSemanticsNodes().isEmpty(), "no day is clickable")
        for (n in cells) {
            val d = n.config[SemanticsProperties.ContentDescription].first()
            assertFalse("recording" in d, "numerals only: $d")
        }
        onNodeWithText("December 2026").assertExists()
    }

    @Test
    fun calendarCounts() = runSkikoComposeUiTest(window, Density(1f)) {
        val dec2 = dec1.plusDays(1)
        library(listOf(row("one", dec1)) + (0 until 120).map { row("m$it", dec2, it % 60) })
        assertEquals("1, 1 recording, today", cell(1).description())
        cell(1).assert(hasClickAction())
        // Numeral "1" and count "1" under it.
        val ones = onAllNodes(hasText("1") and hasAnyAncestor(hasTestTag(CALENDAR_DAY_TAG) and hasContentDescription("1, 1 recording, today")), useUnmergedTree = true)
        assertEquals(2, ones.fetchSemanticsNodes().size)
        assertEquals("2, 120 recordings", cell(2).description())
        onNode(hasText("99+"), useUnmergedTree = true).assertExists()
        onNode(hasText("120"), useUnmergedTree = true).assertDoesNotExist()
    }

    /** Today and the selected day are told apart by words in semantics (and rings + weight), never hue alone. */
    @Test
    fun calendarTodayAndSelected() = runSkikoComposeUiTest(window, Density(1f)) {
        val dec5 = dec1.plusDays(4)
        library(listOf(row("a", dec1), row("b", dec5)), initial = LibraryQuery(dayEpoch = dec5.toEpochDay()))
        assertTrue("today" in cell(1).description())
        assertFalse("selected" in cell(1).description())
        cell(1).assert(!isSelected())
        assertTrue("selected" in cell(5).description())
        assertFalse("today" in cell(5).description())
        cell(5).assert(isSelected())
        // The selected numeral is weight 600.
        val numeral = onNode(hasText("5") and hasAnyAncestor(hasTestTag(CALENDAR_DAY_TAG) and isSelected()), useUnmergedTree = true)
        assertEquals(androidx.compose.ui.text.font.FontWeight.SemiBold, numeral.layout().layoutInput.style.fontWeight)
    }

    @Test
    fun calendarTapFilters() = runSkikoComposeUiTest(window, Density(1f)) {
        val q = library(listOf(row("today", dec1), row("other", dec1.plusDays(3))))
        onNodeWithTag(ACTIVE_FILTERS_TAG).assertDoesNotExist()
        cell(1).performClick()
        assertEquals(dec1.toEpochDay(), q().dayEpoch)
        onNodeWithText("1 Dec 2026", useUnmergedTree = true).assertExists()
        onNodeWithContentDescription("Remove filter: 1 Dec 2026").assertExists()
        onNode(hasText("Recording today"), useUnmergedTree = true).assertExists()
        onNode(hasText("Recording other"), useUnmergedTree = true).assertDoesNotExist()
        onNodeWithContentDescription("Remove filter: 1 Dec 2026").performClick()
        assertNull(q().dayEpoch)
        onNodeWithTag(ACTIVE_FILTERS_TAG).assertDoesNotExist()
        onNode(hasText("Recording other"), useUnmergedTree = true).assertExists()
    }

    // ---- E3 sort and filters --------------------------------------------------------------------------------

    @Test
    fun filterDefaults() = runSkikoComposeUiTest(window, Density(1f)) {
        val q = library(listOf(row("a")))
        onNodeWithTag(ACTIVE_FILTERS_TAG).assertDoesNotExist()
        onNodeWithText("Filters").performClick() // medium width: the dropdown panel
        onNode(hasText("Date recorded") and isSelected()).assertExists()
        onNode(hasText("Newest first") and isSelected()).assertExists()
        onNode(hasText("Oldest first") and isSelected()).assertDoesNotExist()
        assertEquals(LibraryQuery(), q())
    }

    @Test
    fun filterChipsAndCount() = runSkikoComposeUiTest(window, Density(1f)) {
        library(listOf(row("a")), initial = LibraryQuery(sources = setOf(SourceKind.PLAUD), durations = setOf(DurationBand.UNDER_5_MIN)))
        val chips = onAllNodes(hasContentDescription("Remove filter:", substring = true)).fetchSemanticsNodes()
        assertEquals(2, chips.size)
        onNodeWithContentDescription("Remove filter: Plaud").assertExists()
        onNodeWithContentDescription("Remove filter: Under 5 min").assertExists()
        onNodeWithText("Filters · 2").assertExists()
    }

    @Test
    fun filteredEmptyClear() = runSkikoComposeUiTest(window, Density(1f)) {
        val rows = listOf(row("a"), row("b", minute = 5))
        val q = library(rows, initial = LibraryQuery(sources = setOf(SourceKind.DRIVE)))
        onNodeWithText("No recordings match these filters").assertExists()
        onNodeWithText("Remove a filter to see more.").assertExists()
        onNode(hasText("Clear filters") and !hasAnyAncestor(hasTestTag(ACTIVE_FILTERS_TAG))).performClick()
        assertEquals(LibraryQuery(), q())
        onNodeWithText("No recordings match these filters").assertDoesNotExist()
        onNodeWithTag(LIBRARY_LIST_TAG).assertExists()
        for (r in rows) onNode(hasText(r.title), useUnmergedTree = true).assertExists()
    }

    /** E3-long-text: on the 400 dp cover the chips wrap onto more rows; every label renders whole. */
    @Test
    fun chipsWrapAt400() = runSkikoComposeUiTest(window, Density(1f)) {
        val q = LibraryQuery(
            sources = setOf(SourceKind.DRIVE),
            states = setOf(StateFilter.NOT_YET_SAFE, StateFilter.NEEDS_ATTENTION),
            durations = setOf(DurationBand.FROM_30_MIN_TO_2_H),
        )
        library(listOf(row("a")), width = 400, initial = q)
        val labels = listOf("Drive inbox", "Not yet safe", "Needs attention", "30 min–2 h")
        val tops = labels.map { label ->
            val text = onNode(hasText(label, substring = false) and hasAnyAncestor(hasTestTag(ACTIVE_FILTERS_TAG)), useUnmergedTree = true)
            val l = text.layout()
            assertEquals(1, l.lineCount, "$label on one line")
            // The drawn line ends inside the text box (hasVisualOverflow compares against the wrap width the chip
            // measured with, not the drawn glyphs, so it is not a truncation signal here).
            assertFalse(l.isLineEllipsized(0), "$label is not ellipsized")
            assertTrue(l.getLineRight(0) <= l.size.width + 0.5f, "$label fits its box: line ${l.getLineRight(0)} vs ${l.size.width}")
            val chip = onNodeWithContentDescription("Remove filter: $label").getUnclippedBoundsInRoot()
            assertTrue(chip.right <= 400.dp, "$label stays inside 400 dp (right = ${chip.right})")
            chip.top
        }
        assertTrue(tops.distinct().size > 1, "four chips use more than one row: $tops")
    }

    /** Direction words follow the sort key; the compact surface is the bottom sheet. */
    @Test
    fun directionLabels() = runSkikoComposeUiTest(window, Density(1f)) {
        val q = library(listOf(row("a")), width = 400, initial = LibraryQuery(sort = SortKey.DURATION))
        onNodeWithContentDescription("Filters").performClick()
        waitForIdle()
        onNode(hasText("Longest first") and isSelected()).assertExists()
        onNodeWithText("Shortest first").assertExists()
        onNodeWithText("Newest first").assertDoesNotExist()
        onNode(hasText("Title") and hasClickAction()).performClick()
        assertEquals(SortKey.TITLE, q().sort)
        assertEquals(SortDir.ASC, q().dir, "titles start A–Z")
        onNode(hasText("A–Z") and isSelected()).assertExists()
        onNodeWithText("Z–A").assertExists()
        onNodeWithText("Z–A").performClick()
        assertEquals(SortDir.DESC, q().dir)
    }
}
