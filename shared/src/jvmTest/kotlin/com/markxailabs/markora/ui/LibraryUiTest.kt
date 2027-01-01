package com.markxailabs.markora.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.app.AlertKind
import com.markxailabs.markora.app.AppAlert
import com.markxailabs.markora.app.AppGraph
import com.markxailabs.markora.app.LocalPrefs
import com.markxailabs.markora.app.WakeReason
import com.markxailabs.markora.db.FolderWithCount
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.fakes.FakeNet
import com.markxailabs.markora.fakes.FakePlaud
import com.markxailabs.markora.fakes.FakeS3
import com.markxailabs.markora.fakes.JvmTestPlatform
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.fakes.adaptiveInfo
import com.markxailabs.markora.fakes.fixed
import com.markxailabs.markora.library.FolderDeleted
import com.markxailabs.markora.library.FolderFilter
import com.markxailabs.markora.library.FolderResult
import com.markxailabs.markora.library.folderDeletedMessage
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.ui.detail.DetailActions
import com.markxailabs.markora.ui.detail.RecordingDetail
import com.markxailabs.markora.ui.library.FOLDER_OVERFLOW_TAG
import com.markxailabs.markora.ui.library.FOLDER_PANE_TAG
import com.markxailabs.markora.ui.library.FolderPane
import com.markxailabs.markora.ui.settings.glyphTag
import com.markxailabs.markora.ui.shell.AdaptiveShell
import com.markxailabs.markora.ui.shell.DETAIL_PANE_TAG
import com.markxailabs.markora.ui.shell.FOLDER_COLUMN_TAG
import com.markxailabs.markora.ui.shell.FOLDER_COLUMN_WIDTH_DP
import com.markxailabs.markora.ui.shell.LIST_PANE_TAG
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import kotlin.math.abs
import com.markxailabs.markora.library.DurationBand
import com.markxailabs.markora.library.LibraryEngine
import com.markxailabs.markora.library.LibraryQuery
import com.markxailabs.markora.library.SortDir
import com.markxailabs.markora.library.SortKey
import com.markxailabs.markora.library.StateFilter
import com.markxailabs.markora.library.TranscriptFilter
import com.markxailabs.markora.ui.library.ACTIVE_FILTERS_TAG
import com.markxailabs.markora.ui.library.FILTER_PANEL_TAG
import com.markxailabs.markora.ui.library.CALENDAR_DAY_TAG
import com.markxailabs.markora.ui.library.LIBRARY_LIST_TAG
import com.markxailabs.markora.ui.library.LibraryActions
import com.markxailabs.markora.ui.library.LibraryEmpty
import com.markxailabs.markora.ui.library.LibraryScreen
import com.markxailabs.markora.ui.library.LibraryUiState
import com.markxailabs.markora.ui.library.LocalDateText
import com.markxailabs.markora.transcript.TranscriptState
import com.markxailabs.markora.ui.library.RecordingRow
import com.markxailabs.markora.ui.library.RecordingRowModel
import com.markxailabs.markora.ui.shell.SystemDateText
import com.markxailabs.markora.vault.VaultState
import java.nio.file.Paths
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
        wide: Boolean = false,
    ): () -> LibraryQuery {
        var q by mutableStateOf(initial)
        setContent {
            AppTheme(darkTheme = false) {
                WideLetters(wide) {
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

    // ---- E28 the Transcript filter group --------------------------------------------------------------------

    private val phone = Size(360f, 900f) // the cover screen at its narrowest: the bottom sheet is 360 dp wide too
    private val transcriptWords = listOf("Not transcribed", "Transcript in progress", "Transcript failed", "Transcribed")

    private fun inPanel(label: String) = hasText(label) and hasAnyAncestor(hasTestTag(FILTER_PANEL_TAG))

    private fun assertWhole(l: TextLayoutResult, label: String) {
        assertEquals(1, l.lineCount, "$label on one line")
        assertFalse(l.isLineEllipsized(0), "$label is not ellipsized")
        assertTrue(l.getLineRight(0) <= l.size.width + 0.5f, "$label fits its box: line ${l.getLineRight(0)} vs ${l.size.width}")
    }

    /** E28-overflow, E28-long-text: at 360 dp the four chips wrap onto more rows and none is cut, chosen or not. */
    @Test
    fun transcriptGroupWholeAt360() = inBothLetters { wide -> runSkikoComposeUiTest(phone, Density(1f)) {
        library(listOf(row("a")), width = 360, wide = wide)
        onNodeWithContentDescription("Filters").performClick()
        waitForIdle()
        fun top(text: String) = onNode(inPanel(text), useUnmergedTree = true).getUnclippedBoundsInRoot().top
        // The word stands there twice; the other one is a sort choice, so something above it can be selected and clicked.
        val title = onNode(inPanel("Duration") and !hasAnyAncestor(hasClickAction() or isSelectable()), useUnmergedTree = true)
        fun check() {
            val bottoms = mutableListOf<Dp>()
            val tops = transcriptWords.map { label ->
                assertWhole(onNode(inPanel(label), useUnmergedTree = true).layout(), label)
                val chip = onNode(inPanel(label) and hasClickAction()).getUnclippedBoundsInRoot()
                assertTrue(chip.left >= 0.dp && chip.right <= 360.dp, "$label stays inside 360 dp ($chip)")
                bottoms += chip.bottom
                chip.top
            }
            assertTrue(tops.distinct().size > 1, "the chips use more than one row: $tops")
            assertTrue(tops.min() > top("Transcript"), "under their own title")
            val below = title.getUnclippedBoundsInRoot().top
            assertTrue(bottoms.max() <= below, "above the Duration group, whose title is at $below: $bottoms")
        }
        assertTrue(top("Vault state") < top("Transcript"), "the group comes after Vault state")
        check()
        // The sheet opens half-way, so these chips can lie below the window: press them by their click action.
        for (label in transcriptWords) {
            onNode(inPanel(label) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
        }
        for (label in transcriptWords) onNode(inPanel(label) and hasClickAction()).assert(isSelected())
        check()
    } }

    /** E28-zero-one-many and E28-partial: none, one or several; a recording without a badge shows only with none chosen. */
    @Test
    fun transcriptChipsFilterTheList() = runSkikoComposeUiTest(window, Density(1f)) {
        val states = listOf(TranscriptState.FAILED, TranscriptState.ON_HOLD, TranscriptState.TRANSCRIBED, null)
        val rows = states.mapIndexed { i, s -> row("r$i", minute = i).copy(transcriptState = s) }
        val q = library(rows)
        fun shown() = rows.filter { onAllNodes(hasText(it.title), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }.map { it.id }
        fun tap(label: String) {
            onNode(inPanel(label) and hasClickAction()).performScrollTo().performClick()
            waitForIdle()
        }
        onNodeWithText("Filters").performClick()
        assertEquals(listOf("r0", "r1", "r2", "r3"), shown())
        tap("Transcript failed")
        assertEquals(listOf("r0"), shown())
        onNodeWithText("Filters · 1").assertExists()
        tap("Transcript in progress")
        assertEquals(listOf("r0", "r1"), shown())
        assertEquals(setOf(TranscriptFilter.FAILED, TranscriptFilter.IN_PROGRESS), q().transcripts)
        tap("Transcript failed")
        tap("Transcript in progress")
        assertEquals(LibraryQuery(), q())
        assertEquals(listOf("r0", "r1", "r2", "r3"), shown())
    }

    /** E28-long-text: the active chips name the transcript, read whole at 360 dp, show the drawn ×, and take off only themselves. */
    @Test
    fun activeTranscriptChipsWholeAt360() = inBothLetters { wide -> runSkikoComposeUiTest(phone, Density(1f)) {
        val q = library(
            listOf(row("a").copy(transcriptState = TranscriptState.FAILED)), width = 360, wide = wide,
            initial = LibraryQuery(transcripts = setOf(TranscriptFilter.FAILED, TranscriptFilter.IN_PROGRESS)),
        )
        for (label in listOf("Transcript failed", "Transcript in progress")) {
            val text = onNode(hasText(label) and hasAnyAncestor(hasTestTag(ACTIVE_FILTERS_TAG)), useUnmergedTree = true)
            assertWhole(text.layout(), label)
            val node = onNodeWithContentDescription("Remove filter: $label")
            val chip = node.getUnclippedBoundsInRoot()
            assertTrue(chip.right <= 360.dp, "$label stays inside 360 dp (right = ${chip.right})")
            // The × is drawn between the words and the chip's end.
            val px = node.captureToImage().toPixelMap()
            val from = (text.getUnclippedBoundsInRoot().right - chip.left).value.toInt() + 4
            val inks = (from until px.width - 4).map { px[it, px.height / 2] }.distinct()
            assertTrue(inks.size > 1, "$label has no × after its words")
        }
        onNodeWithContentDescription("Remove filter: Transcript in progress").performClick()
        assertEquals(LibraryQuery(transcripts = setOf(TranscriptFilter.FAILED)), q())
        onNode(hasText("Recording a"), useUnmergedTree = true).assertExists()
    } }

    /** E28-empty: a transcript choice that matches nothing says so and offers the way out. */
    @Test
    fun transcriptFilterEmptyClear() = runSkikoComposeUiTest(window, Density(1f)) {
        val q = library(listOf(row("a")), initial = LibraryQuery(transcripts = setOf(TranscriptFilter.FAILED)))
        onNodeWithText("No recordings match these filters").assertExists()
        onNode(hasText("Clear filters") and !hasAnyAncestor(hasTestTag(ACTIVE_FILTERS_TAG))).performClick()
        assertEquals(LibraryQuery(), q())
        onNode(hasText("Recording a"), useUnmergedTree = true).assertExists()
    }

    /** UI-SPEC S-3: Material's own chip is called in one place, the shared `QuietFilterChip`. Comments do not count. */
    @Test
    fun noBareFilterChip() {
        val root = Paths.get(System.getProperty("markora.fixtures")).parent.parent.toFile()
        val main = listOf("shared", "androidApp", "desktopApp").flatMap { root.resolve("$it/src").listFiles().orEmpty().toList() }
            .filter { it.name.endsWith("Main") || it.name == "main" }
        val comments = Regex("""/\*.*?\*/|(?<!:)//[^\n]*""", RegexOption.DOT_MATCHES_ALL)
        val code = main.flatMap { dir -> dir.walkTopDown().filter { it.extension == "kt" }.toList() }.associate { it.name to it.readText().replace(comments, "") }
        assertTrue(code.size > 50, "the search found too few sources: ${code.size}")
        fun users(call: String) = code.filterValues { Regex("""\b$call\s*\(""").containsMatchIn(it) }.keys
        assertEquals(setOf("AppTheme.kt"), users("FilterChip"))
        assertTrue("FilterSheet.kt" in users("QuietFilterChip"), "the filter groups draw the shared chip")
    }

    // ---- E12 transcript state in the row --------------------------------------------------------------------

    /** The bar counts finished parts. With one part there is nothing to count, and a bar that only loops is not drawn. */
    @Test
    fun barOnlyForSeveralParts() = runSkikoComposeUiTest(window, Density(1f)) {
        val done = row("a").copy(transcriptState = TranscriptState.TRANSCRIBED)
        var model by mutableStateOf(done)
        setContent {
            AppTheme(darkTheme = false) {
                CompositionLocalProvider(LocalDateText provides SystemDateText) {
                    Box(Modifier.requiredSize(360.dp, 200.dp)) { RecordingRow(model, selected = false, onClick = {}, onRetry = {}) }
                }
            }
        }
        fun bars() = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo), useUnmergedTree = true)
            .fetchSemanticsNodes().map { it.config[SemanticsProperties.ProgressBarRangeInfo] }
        assertEquals(emptyList(), bars(), "a finished transcript")

        model = done.copy(transcriptState = TranscriptState.TRANSCRIBING)
        waitForIdle()
        onNode(hasText("Transcribing"), useUnmergedTree = true).assertExists()
        assertEquals(emptyList(), bars(), "one part")

        model = done.copy(transcriptState = TranscriptState.TRANSCRIBING, transcriptPct = 40)
        waitForIdle()
        onNode(hasText("Transcribing 40%"), useUnmergedTree = true).assertExists()
        assertEquals(listOf(ProgressBarRangeInfo(0.4f, 0f..1f)), bars(), "several parts: how many are done")

        // The download keeps its bar, and there is never more than one.
        model = done.copy(vaultState = VaultState.DOWNLOADING, progressPct = 70, transcriptState = null)
        waitForIdle()
        assertEquals(listOf(ProgressBarRangeInfo(0.7f, 0f..1f)), bars(), "a download")
    }

    // ---- E4 folders -----------------------------------------------------------------------------------------

    private fun folder(id: String, name: String, count: Int = 0, kind: String = "USER") = FolderWithCount(id, name, kind, count)

    private class FolderCalls {
        val renamed = mutableListOf<Pair<String, String>>()
        val deleted = mutableListOf<String>()
        var selected: FolderFilter = FolderFilter.All
    }

    /** The drawer in a [width] column; add/rename answer the way LibraryController does for these names. */
    private fun ComposeUiTest.pane(folders: List<FolderWithCount>, width: Int = 240, calls: FolderCalls = FolderCalls()): FolderCalls {
        setContent {
            AppTheme(darkTheme = false) {
                Box(Modifier.requiredSize(width.dp, 800.dp)) { paneContent(folders, calls) }
            }
        }
        return calls
    }

    @Composable
    private fun paneContent(folders: List<FolderWithCount>, calls: FolderCalls, modifier: Modifier = Modifier) {
        fun check(name: String, except: String?): FolderResult = when {
            name.isBlank() -> FolderResult.EmptyName
            folders.any { it.kind == "USER" && it.id != except && it.name.equals(name.trim(), ignoreCase = true) } -> FolderResult.DuplicateName
            else -> FolderResult.Ok(except ?: "new")
        }
        FolderPane(
            folders, calls.selected, onSelect = { calls.selected = it },
            onAdd = { check(it, null) },
            onRename = { id, n -> check(n, id).also { r -> if (r is FolderResult.Ok) calls.renamed += id to n } },
            onDelete = { calls.deleted += it },
            modifier = modifier,
        )
    }

    private val FolderWithCount.kind get() = sourceKind

    @Test
    fun drawerEmpty() = runSkikoComposeUiTest(window, Density(1f)) {
        pane(emptyList())
        onNodeWithText("All recordings").assertExists()
        onNodeWithText("Unfiled").assertExists()
        onNodeWithText("Folders").assertExists() // the section header
        onNodeWithText("Add folder").assertExists()
        val acts = onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag(FOLDER_PANE_TAG))).fetchSemanticsNodes()
            .map { n -> n.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: "?" }
        assertEquals(listOf("All recordings", "Unfiled", "Add folder"), acts, "smart views and Add folder only")
        onNode(hasText("All recordings") and isSelected()).assertExists()
    }

    @Test
    fun drawerCounts() = runSkikoComposeUiTest(window, Density(1f)) {
        pane(listOf(folder("e", "Empty one", 0), folder("p", "From Plaud", 3, kind = "PLAUD"), folder("t", "Trip", 12)))
        // Each row is one merged node: its name and its trailing texts (exact matches, so "0" is the count).
        fun item(name: String) = onNode(hasClickAction() and hasText(name))
        item("Empty one").assert(hasText("0"))
        item("Trip").assert(hasText("12"))
        // Plaud folder: "Plaud" caption + mic glyph, its count, and no overflow (sync owns it).
        item("From Plaud").assert(hasText("Plaud")).assert(hasText("3"))
        assertEquals(1, onAllNodesWithTag(glyphTag(Glyphs.Mic), useUnmergedTree = true).fetchSemanticsNodes().size, "the mic glyph, on the Plaud row only")
        val mic = onNodeWithTag(glyphTag(Glyphs.Mic), useUnmergedTree = true).getUnclippedBoundsInRoot()
        val plaudRow = item("From Plaud").getUnclippedBoundsInRoot()
        assertTrue(mic.top >= plaudRow.top && mic.bottom <= plaudRow.bottom, "the mic glyph sits in the Plaud row")
        onNodeWithContentDescription("Options for From Plaud").assertDoesNotExist()
        onNodeWithContentDescription("Options for Trip").assertExists()
        assertEquals(2, onAllNodesWithTag(FOLDER_OVERFLOW_TAG, useUnmergedTree = true).fetchSemanticsNodes().size, "overflow on USER folders only")
    }

    /** E4-long-text: a 60-character name ellipsizes on one line in the 240 dp column and in the drawer sheet. */
    @Test
    fun longFolderName() = runSkikoComposeUiTest(window, Density(1f)) {
        val long = "A very long folder name that keeps going well past sixty ch"
        assertEquals(59, long.length)
        val name = long + "s"
        var inDrawer by mutableStateOf(false)
        setContent {
            AppTheme(darkTheme = false) {
                if (inDrawer) {
                    Box(Modifier.requiredSize(400.dp, 800.dp)) { ModalDrawerSheet { paneContent(listOf(folder("l", name, 7)), FolderCalls()) } }
                } else {
                    Box(Modifier.requiredSize(240.dp, 800.dp)) { paneContent(listOf(folder("l", name, 7)), FolderCalls()) }
                }
            }
        }
        for (where in listOf("column", "drawer")) {
            if (where == "drawer") inDrawer = true
            waitForIdle()
            val l = onNode(hasText(name), useUnmergedTree = true).layout()
            assertEquals(1, l.lineCount, "$where: one line")
            assertTrue(l.isLineEllipsized(0), "$where: the name ellipsizes")
            onNode(hasText("7") and hasAnyAncestor(hasTestTag(FOLDER_PANE_TAG)), useUnmergedTree = true).assertExists() // the count stays
            val count = onNode(hasText("7") and hasAnyAncestor(hasTestTag(FOLDER_PANE_TAG)), useUnmergedTree = true).getUnclippedBoundsInRoot()
            val pane = onNodeWithTag(FOLDER_PANE_TAG).getUnclippedBoundsInRoot()
            assertTrue(count.right <= pane.right, "$where: the count stays inside the pane (${count.right} vs ${pane.right})")
        }
    }

    @Test
    fun deleteUndoSnackbar() = runSkikoComposeUiTest(window, Density(1f)) {
        val notices = MutableSharedFlow<FolderDeleted>(extraBufferCapacity = 1)
        val undone = mutableListOf<FolderDeleted>()
        val calls = FolderCalls()
        setContent {
            AppTheme(darkTheme = false) {
                CompositionLocalProvider(LocalDateText provides SystemDateText) {
                    Row(Modifier.requiredSize(1000.dp, 800.dp)) {
                        Box(Modifier.width(240.dp)) {
                            FolderPane(
                                listOf(folder("t", "Trip", 3)), FolderFilter.All, {}, { FolderResult.EmptyName }, { _, _ -> FolderResult.EmptyName },
                                onDelete = { id ->
                                    calls.deleted += id
                                    notices.tryEmit(FolderDeleted(id, 3))
                                },
                            )
                        }
                        LibraryScreen(
                            LibraryUiState(listOf(row("a"))),
                            LibraryActions(onUndoFolderDelete = { undone += it }),
                            folderNotices = notices,
                        )
                    }
                }
            }
        }
        onNodeWithContentDescription("Options for Trip").performClick()
        onNodeWithText("Delete").performClick() // no confirm dialog: the act is reversible
        assertEquals(listOf("t"), calls.deleted)
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Folder deleted. 3 recordings moved to Unfiled.")).fetchSemanticsNodes().isNotEmpty() }
        onNode(hasText("Undo") and hasClickAction()).performClick()
        waitUntil(timeoutMillis = 5_000) { undone.isNotEmpty() }
        assertEquals(listOf(FolderDeleted("t", 3)), undone)
        assertEquals("Folder deleted. 1 recording moved to Unfiled.", folderDeletedMessage(FolderDeleted("x", 1)))
    }

    @Test
    fun renameEmptyInline() = runSkikoComposeUiTest(window, Density(1f)) {
        val calls = pane(listOf(folder("t", "Trip"), folder("o", "Other")))
        onNodeWithContentDescription("Options for Trip").performClick()
        onNodeWithText("Rename").performClick()
        onNodeWithText("Keep name").assertExists()
        val field = onNode(hasSetTextAction())
        field.performTextClearance()
        onNode(hasText("Rename folder") and hasClickAction()).performClick()
        waitForIdle()
        onNodeWithText("Enter a name.").assertExists()
        onNode(hasText("Rename folder") and hasClickAction()).assertExists() // the dialog stays open
        field.performTextInput("other")
        onNodeWithText("Enter a name.").assertDoesNotExist() // typing clears the line
        onNode(hasText("Rename folder") and hasClickAction()).performClick()
        waitForIdle()
        onNodeWithText("A folder with this name already exists.").assertExists()
        assertTrue(calls.renamed.isEmpty())
        field.performTextClearance()
        field.performTextInput("Journeys")
        onNode(hasText("Rename folder") and hasClickAction()).performClick()
        waitForIdle()
        assertEquals(listOf("t" to "Journeys"), calls.renamed)
        onNodeWithText("Keep name").assertDoesNotExist() // closed
        // New folder: same inline line on an empty name.
        onNodeWithText("Add folder").performClick()
        onNode(hasText("Create folder") and hasClickAction()).performClick()
        waitForIdle()
        onNodeWithText("Enter a name.").assertExists()
        onNodeWithText("Don't create folder").performClick()
        onNodeWithText("Don't create folder").assertDoesNotExist()
    }

    @Test
    fun detailRenameMoveAndVerified() = runSkikoComposeUiTest(window, Density(1f)) {
        val renamed = mutableListOf<String>()
        val moved = mutableListOf<String?>()
        var originals = 0
        val verifiedAt = at(dec1, 40)
        val r = row("a").copy(folderId = "gone", verifiedAtMs = verifiedAt, userTitled = true)
        setContent {
            AppTheme(darkTheme = false) {
                CompositionLocalProvider(LocalDateText provides SystemDateText) {
                    Box(Modifier.requiredSize(700.dp, 800.dp)) {
                        RecordingDetail(
                            r, fixed(PlayerState(PlayerStatus.IDLE, 0, 60_000, 1.0f, null)),
                            DetailActions(
                                onRename = { renamed += it },
                                onUseOriginalTitle = { originals++ },
                                onMove = { moved += it },
                            ),
                            folders = listOf(folder("f1", "Trip"), folder("f2", "Work")),
                        )
                    }
                }
            }
        }
        // WINDOWS #8: "Safe · verified {date, time}"; a soft-deleted folder reads Unfiled.
        onNode(hasText("· verified ${SystemDateText.dateTime(verifiedAt)}"), useUnmergedTree = true).assertExists()
        onNode(hasText("Unfiled"), useUnmergedTree = true).assertExists()

        onNodeWithContentDescription("Recording options").performClick()
        onNodeWithText("Rename").performClick()
        onNodeWithText("Rename recording").assertExists()
        onNodeWithText("Use original title").performClick()
        waitForIdle()
        assertEquals(1, originals)
        onNodeWithText("Rename recording").assertDoesNotExist()

        onNodeWithContentDescription("Recording options").performClick()
        onNodeWithText("Rename").performClick()
        val field = onNode(hasSetTextAction())
        field.performTextClearance()
        field.performTextInput("Board meeting")
        onNodeWithText("Save title").performClick()
        waitForIdle()
        assertEquals(listOf("Board meeting"), renamed)

        onNodeWithContentDescription("Recording options").performClick()
        onNodeWithText("Move to folder…").performClick()
        val options = onAllNodes(hasClickAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected) and hasAnyAncestor(isDialog()))
            .fetchSemanticsNodes().mapNotNull { it.config.getOrNull(SemanticsProperties.Text)?.joinToString() }
        assertEquals(listOf("Unfiled", "Trip", "Work"), options, "Unfiled first, then the live folders")
        onNode(hasText("Unfiled") and isSelected()).assertExists() // its folder is gone, so it starts on Unfiled
        onNode(hasText("Work") and hasClickAction()).performClick()
        onNodeWithText("Add folder…").assertExists()
        onNodeWithText("Move recording").performClick()
        waitForIdle()
        assertEquals(listOf<String?>("f2"), moved)
    }

    // ---- shell: folder column, Show affected, speed -----------------------------------------------------------

    private class World(val graph: AppGraph, val scope: CoroutineScope, val platform: JvmTestPlatform)

    private fun world(): World {
        val clock = TestClock()
        val bytes = java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(System.getProperty("markora.fixtures")).resolve("opus.ogg"))
        val s3 = FakeS3().apply { put("/audio/f1.ogg", bytes) }
        val plaud = FakePlaud(bearer = TOKEN, s3Host = s3.host)
        plaud.recordings += FakePlaud.Rec("f1", "Shell recording", 1_763_990_000_000L, 5_006L)
        val net = FakeNet(plaud, s3)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val platform = JvmTestPlatform(net, TOKEN, clock.now, grant = true)
        val graph = AppGraph(platform, net.engine, scope, clock)
        runBlocking { graph.wake(WakeReason.APP_OPEN) }
        return World(graph, scope, platform)
    }

    private fun shell(width: Int, block: ComposeUiTest.(World) -> Unit) = runSkikoComposeUiTest(window, Density(1f)) {
        val w = world()
        try {
            setContent {
                AppTheme(darkTheme = false) {
                    Box(Modifier.requiredSize(width.dp, 800.dp)) {
                        AdaptiveShell(w.graph.library, w.graph.settings, w.graph.platform::newPlayer, windowAdaptiveInfo = adaptiveInfo(width, 800))
                    }
                }
            }
            waitUntil(timeoutMillis = 5_000) { onAllNodes(hasClickAction() and hasContentDescription("Shell recording", substring = true)).fetchSemanticsNodes().isNotEmpty() }
            block(w)
        } finally {
            w.scope.cancel()
            kotlinx.coroutines.runBlocking { w.scope.coroutineContext[kotlinx.coroutines.Job]?.join() } // a live query must not meet a closed database
            w.graph.db.close()
        }
    }

    /** UI-SPEC assumption 6: a permanent 240 dp folder column from 1200 dp; below, a drawer from the top bar button. */
    @Test
    fun columnAt1200() {
        shell(1200) {
            val col = onNodeWithTag(FOLDER_COLUMN_TAG).getUnclippedBoundsInRoot()
            assertTrue(abs((col.right - col.left).value - FOLDER_COLUMN_WIDTH_DP) <= 1f, "the column is 240 dp, was ${col.right - col.left}")
            onNodeWithContentDescription("Folders").assertDoesNotExist() // no drawer button beside a permanent column
            val list = onNodeWithTag(LIST_PANE_TAG).getUnclippedBoundsInRoot()
            assertTrue(list.left >= col.right, "the column sits between the rail and the list (${col.right} <= ${list.left})")
            onNodeWithTag(DETAIL_PANE_TAG).assertExists()
            onNodeWithText("Add folder").assertIsDisplayed()
        }
        shell(1000) {
            onNodeWithTag(FOLDER_COLUMN_TAG).assertDoesNotExist()
            onNodeWithText("Add folder").assertIsNotDisplayed()
            onNodeWithContentDescription("Folders").performClick()
            waitForIdle()
            onNodeWithText("Add folder").assertIsDisplayed()
            onNode(hasText("Unfiled") and hasClickAction()).performClick() // picking a view closes the drawer
            waitForIdle()
            onNodeWithText("Add folder").assertIsNotDisplayed()
            assertEquals(FolderFilter.Unfiled, it.graph.library.query.value.folder)
            onNode(hasText("Unfiled") and hasAnyAncestor(hasTestTag(LIST_PANE_TAG))).assertExists() // the top bar names the view
        }
    }

    /** WINDOWS #15 and #9: "Show affected recordings" applies the Needs attention filter; the last speed survives a restart. */
    @Test
    fun showAffectedAndSpeedPersist() {
        runSkikoComposeUiTest(window, Density(1f)) {
            var affected = 0
            setContent {
                AppTheme(darkTheme = false) {
                    CompositionLocalProvider(LocalDateText provides SystemDateText) {
                        Box(Modifier.requiredSize(1000.dp, 800.dp)) {
                            LibraryScreen(
                                LibraryUiState(listOf(row("a")), alerts = listOf(AppAlert(AlertKind.DOWNLOADS_NEED_ATTENTION, 1))),
                                LibraryActions(onShowAffected = { affected++ }),
                            )
                        }
                    }
                }
            }
            onNodeWithText("Show affected recordings").performClick()
            assertEquals(1, affected)
        }
        val w = world()
        try {
            val lib = w.graph.library
            lib.setQuery(LibraryQuery(sources = setOf(SourceKind.IMPORT), folder = FolderFilter.Unfiled, dayEpoch = 5, sort = SortKey.TITLE, dir = SortDir.ASC))
            lib.showAffected()
            assertEquals(
                LibraryQuery(sort = SortKey.TITLE, dir = SortDir.ASC, states = setOf(StateFilter.NEEDS_ATTENTION)),
                lib.query.value,
                "every affected recording, nothing else hiding one; sort kept",
            )
            lib.setPlaybackSpeed(1.5f)
            assertEquals(1.5f, LocalPrefs(w.platform.dataDir).playbackSpeed, "written to the per-device prefs")
        } finally {
            w.scope.cancel()
            kotlinx.coroutines.runBlocking { w.scope.coroutineContext[kotlinx.coroutines.Job]?.join() } // a live query must not meet a closed database
            w.graph.db.close()
        }
        // A shell on a graph whose prefs hold 1.75x sets it on the fresh player before any load.
        val w3 = world()
        try {
            w3.graph.library.setPlaybackSpeed(1.75f)
            runSkikoComposeUiTest(window, Density(1f)) {
                setContent {
                    AppTheme(darkTheme = false) {
                        Box(Modifier.requiredSize(1000.dp, 800.dp)) {
                            AdaptiveShell(w3.graph.library, w3.graph.settings, w3.graph.platform::newPlayer, windowAdaptiveInfo = adaptiveInfo(1000, 800))
                        }
                    }
                }
                waitUntil(timeoutMillis = 5_000) { w3.platform.players.isNotEmpty() && "setSpeed(1.75)" in w3.platform.players.single().calls }
                assertEquals("setSpeed(1.75)", w3.platform.players.single().calls.first())
            }
        } finally {
            w3.scope.cancel()
            kotlinx.coroutines.runBlocking { w3.scope.coroutineContext[kotlinx.coroutines.Job]?.join() } // a live query must not meet a closed database
            w3.graph.db.close()
        }
    }

    private companion object {
        const val TOKEN = "at_library_ui_fixture_0001" // pragma: allowlist secret gitleaks:allow (synthetic test bearer)
    }
}
