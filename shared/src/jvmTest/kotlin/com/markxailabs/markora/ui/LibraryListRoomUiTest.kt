package com.markxailabs.markora.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.app.AlertKind
import com.markxailabs.markora.app.AppAlert
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.library.DurationBand
import com.markxailabs.markora.library.LibraryEngine
import com.markxailabs.markora.library.LibraryQuery
import com.markxailabs.markora.library.StateFilter
import com.markxailabs.markora.ui.alerts.ALERT_BANNER_TAG
import com.markxailabs.markora.ui.alerts.MORE_ALERTS_TAG
import com.markxailabs.markora.ui.library.LIBRARY_LIST_TAG
import com.markxailabs.markora.ui.library.LibraryActions
import com.markxailabs.markora.ui.library.LibraryEmpty
import com.markxailabs.markora.ui.library.LibraryScreen
import com.markxailabs.markora.ui.library.LibraryUiState
import com.markxailabs.markora.ui.library.LocalDateText
import com.markxailabs.markora.ui.library.RecordingRowModel
import com.markxailabs.markora.ui.shell.SystemDateText
import com.markxailabs.markora.vault.VaultState
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** P4-WR-05: alerts, the inline calendar and the filter chips never take the recording list's room, and all stay reachable. */
@OptIn(ExperimentalTestApi::class)
class LibraryListRoomUiTest {
    private val now = 1_764_000_000_000L
    private val rows = List(30) { i ->
        RecordingRowModel("r$i", "Recording $i", now, 125_000L, SourceKind.PLAUD, VaultState.SAFE, null, remoteGone = false, folderId = null)
    }
    // November 2026 starts on a Sunday, so a Monday-first grid takes six weeks: the tallest month.
    private val sixWeeks = LibraryEngine({ now }, ZoneId.of("UTC"), Locale.UK).monthGrid(YearMonth.of(2026, 11), emptyMap(), null)
    private val four = listOf(
        AppAlert(AlertKind.NEEDS_RECONNECT), AppAlert(AlertKind.DROP_LIST, 3), AppAlert(AlertKind.STORAGE_FULL, 2), AppAlert(AlertKind.DOWNLOADS_NEED_ATTENTION, 4),
    )
    private val allFilters = LibraryQuery(
        sources = SourceKind.entries.toSet(), states = StateFilter.entries.toSet(), durations = DurationBand.entries.toSet(),
    )

    private fun ComposeUiTest.screen(width: Int, height: Int, compact: Boolean, actions: LibraryActions, state: () -> LibraryUiState) = setContent {
        AppTheme(darkTheme = false) {
            CompositionLocalProvider(LocalDateText provides SystemDateText) {
                Box(Modifier.requiredSize(width.dp, height.dp)) { LibraryScreen(state(), actions, compact = compact) }
            }
        }
    }

    /** Two whole rows fit in the list, inside the pane, and the first one is on screen. */
    private fun ComposeUiTest.assertListHasRoom(what: String, height: Int) {
        val list = onNodeWithTag(LIBRARY_LIST_TAG).getUnclippedBoundsInRoot()
        val seen = minOf(list.bottom, height.dp) - list.top
        assertTrue(seen >= 144.dp, "$what: the list has $seen of height (top ${list.top}, bottom ${list.bottom}, pane $height)")
        onNode(hasClickAction() and hasContentDescription("Recording 0,", substring = true)).assertIsDisplayed()
    }

    /** The Fold cover: 360 x 840 less the bottom bar. All four alerts open, then closed again. */
    @Test
    fun fourOpenAlertsOnTheCoverLeaveTheListAndCollapse() {
        for (width in listOf(360, 400)) runSkikoComposeUiTest(Size(1000f, 1000f), Density(1f)) {
            screen(width, 760, compact = true, LibraryActions(onReconnectPlaud = {}, onShowSyncDetails = {}, onShowAffected = {})) {
                LibraryUiState(rows, alerts = four, lastSyncedAtMs = now, nowMs = now)
            }
            assertListHasRoom("$width, two alerts", 760)
            onNodeWithTag(MORE_ALERTS_TAG).performScrollTo().performClick()
            assertEquals(4, onAllNodesWithTag(ALERT_BANNER_TAG).fetchSemanticsNodes().size)
            assertListHasRoom("$width, four alerts", 760)
            onNodeWithText("4 recordings need attention").performScrollTo().assertIsDisplayed()
            onNode(hasText("Sync now") and hasClickAction() and !hasAnyBannerAncestor()).performScrollTo().assertIsDisplayed()
            onNodeWithText("Show fewer alerts").performScrollTo().performClick()
            assertEquals(2, onAllNodesWithTag(ALERT_BANNER_TAG).fetchSemanticsNodes().size)
            onNodeWithTag(MORE_ALERTS_TAG).assertExists()
            onNodeWithText("Show fewer alerts").assertDoesNotExist()
        }
    }

    private fun hasAnyBannerAncestor() = androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag(ALERT_BANNER_TAG))

    /** The smallest Mac window (720 x 480, D-25): the tallest month, opened from the toolbar, and every filter chip. */
    @Test
    fun theCalendarInTheSmallestMacWindowLeavesTheList() = runSkikoComposeUiTest(Size(1000f, 1000f), Density(1f)) {
        var open by mutableStateOf(false)
        screen(360, 480, compact = false, LibraryActions(onToggleCalendar = { open = !open }, onQuery = {})) {
            LibraryUiState(rows, alerts = four, query = allFilters, calendar = sixWeeks, calendarOpen = open, lastSyncedAtMs = now, nowMs = now)
        }
        assertListHasRoom("closed", 480)
        onNodeWithContentDescription("Show calendar").performClick()
        waitForIdle()
        assertListHasRoom("open", 480)
        onNodeWithText("November 2026").assertIsDisplayed() // opening it brings it into view past the alerts
        val title = onNodeWithText("November 2026").getUnclippedBoundsInRoot()
        assertTrue(title.top >= 64.dp, "the month's name is cut off under the top bar (top ${title.top})")
        onNodeWithContentDescription("30").performScrollTo().assertIsDisplayed()
        onNodeWithText("Clear filters").performScrollTo().assertIsDisplayed()
    }

    /** The empty states scroll too, so their one button is always reachable. */
    @Test
    fun theEmptyStateButtonIsReachableInAShortPane() = runSkikoComposeUiTest(Size(1000f, 1000f), Density(1f)) {
        var connect = 0
        screen(360, 480, compact = false, LibraryActions(onConnectPlaud = { connect++ })) {
            LibraryUiState(emptyList(), alerts = four, empty = LibraryEmpty.NO_RECORDINGS, calendar = sixWeeks, calendarOpen = true, nowMs = now)
        }
        onNodeWithText("Connect Plaud").performScrollTo().assertIsDisplayed()
        onNodeWithText("Connect Plaud").performClick()
        assertEquals(1, connect)
    }

    /** With nothing above it the list keeps the whole pane: no room is held back. */
    @Test
    fun aQuietLibraryGivesTheListEverythingElse() = runSkikoComposeUiTest(Size(1000f, 1000f), Density(1f)) {
        screen(360, 760, compact = true, LibraryActions()) { LibraryUiState(rows, lastSyncedAtMs = now, nowMs = now) }
        val list = onNodeWithTag(LIBRARY_LIST_TAG).getUnclippedBoundsInRoot()
        assertTrue(list.top < 180.dp && list.bottom == 760.dp, "list ${list.top}..${list.bottom}")
    }
}
