package com.markxailabs.markora.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Surface
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.app.AlertKind
import com.markxailabs.markora.app.AppAlert
import com.markxailabs.markora.app.Backlog
import com.markxailabs.markora.app.NoKeyNote
import com.markxailabs.markora.db.FolderWithCount
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.db.SpeakerEntity
import com.markxailabs.markora.fakes.SeededTranscript
import com.markxailabs.markora.fakes.fixed
import com.markxailabs.markora.library.DurationBand
import com.markxailabs.markora.library.FolderFilter
import com.markxailabs.markora.library.FolderResult
import com.markxailabs.markora.library.LibraryEngine
import com.markxailabs.markora.library.LibraryQuery
import com.markxailabs.markora.library.StateFilter
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.transcript.Match
import com.markxailabs.markora.transcript.TranscriptState
import com.markxailabs.markora.transcript.transcriptStateWord
import com.markxailabs.markora.ui.alerts.ALERT_BANNER_TAG
import com.markxailabs.markora.ui.alerts.AlertBanners
import com.markxailabs.markora.ui.alerts.alertCopy
import com.markxailabs.markora.ui.detail.DETAIL_TITLE_TAG
import com.markxailabs.markora.ui.detail.DetailActions
import com.markxailabs.markora.ui.detail.RecordingDetail
import com.markxailabs.markora.ui.library.ACTIVE_FILTERS_TAG
import com.markxailabs.markora.ui.library.CALENDAR_TAG
import com.markxailabs.markora.ui.library.CalendarMonth
import com.markxailabs.markora.ui.library.FOLDER_PANE_TAG
import com.markxailabs.markora.ui.library.FilterPanel
import com.markxailabs.markora.ui.library.FolderPane
import com.markxailabs.markora.ui.library.ImportNotice
import com.markxailabs.markora.ui.library.LibraryActions
import com.markxailabs.markora.ui.library.LibraryScreen
import com.markxailabs.markora.ui.library.LibraryUiState
import com.markxailabs.markora.ui.library.LocalDateText
import com.markxailabs.markora.ui.library.RecordingRow
import com.markxailabs.markora.ui.library.RecordingRowModel
import com.markxailabs.markora.ui.library.RefusedFile
import com.markxailabs.markora.ui.library.importMessage
import com.markxailabs.markora.ui.settings.AccountRow
import com.markxailabs.markora.ui.settings.AccountState
import com.markxailabs.markora.ui.settings.KeyStatus
import com.markxailabs.markora.ui.settings.KeyStatusKind
import com.markxailabs.markora.ui.settings.ProviderKeyRow
import com.markxailabs.markora.ui.settings.SETTINGS_COLUMN_TAG
import com.markxailabs.markora.ui.settings.SettingsActions
import com.markxailabs.markora.ui.settings.SettingsScreen
import com.markxailabs.markora.ui.settings.SettingsUiState
import com.markxailabs.markora.settings.Provider
import com.markxailabs.markora.ui.shell.FOLDER_COLUMN_WIDTH_DP
import com.markxailabs.markora.ui.shell.SystemDateText
import com.markxailabs.markora.ui.player.formatTime
import com.markxailabs.markora.ui.settings.glyphTag
import com.markxailabs.markora.ui.transcript.CardState
import com.markxailabs.markora.ui.transcript.FindUi
import com.markxailabs.markora.ui.transcript.FollowState
import com.markxailabs.markora.ui.transcript.Found
import com.markxailabs.markora.ui.transcript.Hold
import com.markxailabs.markora.ui.transcript.LineDraft
import com.markxailabs.markora.ui.transcript.RunFault
import com.markxailabs.markora.ui.transcript.SpeakerLabel
import com.markxailabs.markora.ui.transcript.TRANSCRIPT_CARD_TAG
import com.markxailabs.markora.ui.transcript.TranscribeDialog
import com.markxailabs.markora.ui.transcript.TranscriptActions
import com.markxailabs.markora.ui.transcript.TranscriptCardModel
import com.markxailabs.markora.ui.transcript.TranscriptLine
import com.markxailabs.markora.ui.transcript.TranscriptNotice
import com.markxailabs.markora.ui.transcript.TranscriptUi
import com.markxailabs.markora.ui.transcript.TranscriptUpdated
import com.markxailabs.markora.ui.transcript.transcriptCardCopy
import com.markxailabs.markora.vault.VaultState
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import javax.imageio.ImageIO
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The nine UI-SPEC "resolved (backstop)" rows (D-24, D-25; 02-18 Task 1). Each case renders at the Fold's measured
 * cover (360 dp) and inner (752 dp) widths, at the widths assumed before (400 and 840 dp) and at a wide Mac window (1200 dp), asserts geometry through semantics bounds and
 * [TextLayoutResult], and writes `build/renders/<case>-<width>.png` (shared/build, git-ignored, C-01). The PNGs are
 * for review only (recorded as ATTESTED in the evidence); the assertions here are the measured check.
 */
@OptIn(ExperimentalTestApi::class)
class RenderBackstopTest {
    private val zone = ZoneId.systemDefault()
    private val dec1 = LocalDate.of(2026, 12, 1)
    private val noon = dec1.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    private fun row(id: String, title: String = "Recording $id", state: VaultState = VaultState.SAFE, pct: Int? = null) =
        RecordingRowModel(id, title, noon, 125_000L, SourceKind.PLAUD, state, pct, remoteGone = false, folderId = null)

    /**
     * One fresh composition per width (no snackbar or sheet state carries over), [check] on it, then the PNG of
     * [target] (the whole frame unless the case names a popup node). In [wide] letters see [inBothLetters].
     */
    private fun renderAt(
        case: String,
        content: @Composable (width: Int) -> Unit,
        target: (width: Int) -> SemanticsMatcher = { hasTestTag(FRAME) },
        widths: List<Int> = WIDTHS,
        fontScale: Float = 1f,
        dark: Boolean = false,
        height: Int = HEIGHT,
        wide: Boolean = false,
        check: ComposeUiTest.(width: Int) -> Unit,
    ) {
        for (width in widths) {
            // The window is the frame (density 1: dp == px), so sheets and popups get the real width too.
            runSkikoComposeUiTest(Size(width.toFloat(), height.toFloat()), Density(1f, fontScale)) {
                setContent {
                    AppTheme(darkTheme = dark) {
                        WideLetters(wide) {
                            CompositionLocalProvider(LocalDateText provides SystemDateText) {
                                Box(Modifier.requiredSize(width.dp, height.dp).testTag(FRAME)) { content(width) }
                            }
                        }
                    }
                }
                waitForIdle()
                check(width)
                val out = File(RENDERS, "$case${if (wide) "-wide" else ""}-$width.png")
                out.parentFile.mkdirs()
                assertTrue(ImageIO.write(onNode(target(width)).captureToImage().toAwtImage(), "png", out), "no PNG writer")
            }
        }
    }

    private fun SemanticsNodeInteraction.layout(): TextLayoutResult {
        val out = mutableListOf<TextLayoutResult>()
        fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(out)
        return out.single()
    }

    /** Unclipped bounds in px (density 1): clipped bounds would hide exactly the overflow these checks look for. */
    private fun SemanticsNodeInteraction.bounds(): Rect = getUnclippedBoundsInRoot().let { Rect(it.left.value, it.top.value, it.right.value, it.bottom.value) }

    /** Every character laid out and visible: no ellipsis, no height overflow, the last line ends at the text end. */
    private fun TextLayoutResult.whole(what: String) {
        val last = lineCount - 1
        assertFalse(isLineEllipsized(last), "$what is ellipsized")
        assertFalse(didOverflowHeight, "$what overflows its height")
        assertEquals(layoutInput.text.length, getLineEnd(last, visibleEnd = true), "$what is cut")
    }

    /**
     * Line boxes are at least 1.2 x the font size (the 24sp/16sp and 28sp/22sp UI-SPEC pairs leave matra room):
     * the laid-out height per line and every baseline-to-baseline step. Skiko's getLineTop/getLineBottom read
     * top == bottom (measured in this plan), so the box height, baselines and declared line height carry the checks;
     * getLineBottom is only a secondary bound on an ellipsized last line.
     */
    private fun TextLayoutResult.roomyLines(what: String) {
        val font = layoutInput.style.fontSize.value // sp == px at density 1, font scale 1
        assertTrue(size.height >= lineCount * 1.2f * font - 0.5f, "$what: ${size.height} px for $lineCount lines of a $font px font")
        for (i in 1 until lineCount) {
            val step = getLineBaseline(i) - getLineBaseline(i - 1)
            assertTrue(step >= 1.2f * font, "$what: line $i is $step px below line ${i - 1} for a $font px font")
        }
        val last = lineCount - 1
        val ellipsized = isLineEllipsized(last)
        val facts = "$lineCount lines, ellipsized=$ellipsized, box ${size.height} px"
        if (!ellipsized) {
            assertFalse(didOverflowHeight, "$what: the last line box is clipped ($facts)")
        } else {
            // UI-SPEC E6 overflow: "up to 3 lines then ellipsis". maxLines truncation sets didOverflowHeight by design,
            // so the contract is that the LAST VISIBLE line still fits inside the measured box. Layout bounds below;
            // the decisive proof of no cropped matra or descender is the caller's pixel ink check (inkInsideBox).
            // Not `lineCount x lineHeight <= box`: line-height trimming removes the half-leading above line 1 and
            // below the last line, so a clean 3-line Heading (28 sp line height) measures 82 px on CI's Linux fonts.
            val lineHeight = layoutInput.style.lineHeight.value // sp == px at density 1
            assertTrue(lineHeight > 0f, "$what: the style declares no line height ($facts)")
            val floor = last * lineHeight + font // every earlier line a full line box, the last at least one em
            assertTrue(size.height + 0.5f >= floor, "$what: line ${last + 1} has ${size.height - last * lineHeight} px, under one $font px em ($facts)")
            // Skiko's line tops/bottoms read top == baseline (measured 2026-12-06), so this is a secondary bound only.
            assertTrue(getLineBottom(last) <= size.height + 0.5f, "$what: line ${last + 1} bottom ${getLineBottom(last)} px is outside the box ($facts)")
        }
    }

    /**
     * Measured ink check: the captured text box has no glyph ink in its first and last pixel rows. Text ink that
     * crossed the box edge (a clipped matra above or a descender below) would leave non-uniform pixels there.
     */
    private fun SemanticsNodeInteraction.inkInsideBox(what: String) {
        val px = captureToImage().toPixelMap()
        for (y in listOf(0, px.height - 1)) {
            val ground = px[0, y]
            for (x in 0 until px.width) assertEquals(ground, px[x, y], "$what: ink touches the box edge at ($x, $y)")
        }
    }

    // ---- E1 -------------------------------------------------------------------------------------------------

    /** E1-long-text: a Devanagari + Latin title in a row is one line (ellipsis allowed) with matra room. */
    @Test
    fun e1MixedScriptRow() = renderAt("e1MixedScriptRow", { RecordingRow(row("m", MIXED_TITLE), selected = false, onClick = {}, onRetry = {}) }) { width ->
        val title = onNode(hasText(MIXED_TITLE), useUnmergedTree = true)
        val l = title.layout()
        assertEquals(1, l.lineCount, "$width: one line")
        if (!l.isLineEllipsized(0)) l.whole("$width: title")
        l.roomyLines("$width: title")
        title.inkInsideBox("$width: title")
        assertTrue(title.bounds().right <= width + 0.5f, "$width: the title stays inside the row")
    }

    // ---- E2 -------------------------------------------------------------------------------------------------

    /** E2-long-text: el-GR's month name ("Σεπτέμβριος") and weekday initials render whole at every width. */
    @Test
    fun e2LongMonthLocale() {
        val greek = LibraryEngine({ noon }, zone, Locale.forLanguageTag("el-GR"))
        val grid = greek.monthGrid(YearMonth.of(2026, 9), emptyMap(), null)
        assertTrue(grid.title.startsWith("Σεπτέμβριος"), "the long month name is under test: ${grid.title}")
        renderAt("e2LongMonthLocale", { CalendarMonth(grid, {}, {}) }) { width ->
            val head = onNode(hasText(grid.title), useUnmergedTree = true)
            head.layout().whole("$width: month header")
            assertTrue(head.bounds().right <= width + 0.5f, "$width: the month header stays inside")
            for (w in grid.weekdayInitials.distinct()) {
                for (n in onAllNodes(hasText(w) and hasAnyAncestor(hasTestTag(CALENDAR_TAG)), useUnmergedTree = true).fetchSemanticsNodes()) {
                    val out = mutableListOf<TextLayoutResult>()
                    n.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(out)
                    val l = out.single()
                    assertEquals(1, l.lineCount, "$width: initial $w on one line")
                    l.whole("$width: initial $w")
                    assertTrue(l.getLineRight(0) <= l.size.width + 0.5f, "$width: initial $w overflows its cell")
                }
            }
        }
    }

    /** E2-loading: while rows load (sync running, a download in flight) the calendar subtree has no spinner. */
    @Test
    fun e2NoSpinner() {
        val engine = LibraryEngine({ noon }, zone, Locale.UK)
        val rows = listOf(row("d", state = VaultState.DOWNLOADING), row("s"))
        val state = LibraryUiState(
            rows, syncing = true, nowMs = noon,
            calendar = engine.monthGrid(YearMonth.of(2026, 12), engine.countsByDay(rows), null), calendarOpen = true,
        )
        val progress = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
        renderAt(
            "e2NoSpinner",
            { width -> LibraryScreen(state, LibraryActions(), compact = width < COMPACT) },
            target = { width -> if (width < COMPACT) hasTestTag(CALENDAR_TAG) else hasTestTag(FRAME) },
        ) { width ->
            if (width < COMPACT) {
                onNodeWithContentDescription("Show calendar").performClick() // compact: the calendar is a sheet
                waitForIdle()
            }
            onNodeWithTag(CALENDAR_TAG).assertExists()
            assertTrue(onAllNodes(progress, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty(), "$width: rows are loading (strip / row progress)")
            val inCalendar = onAllNodes(progress and hasAnyAncestor(hasTestTag(CALENDAR_TAG)), useUnmergedTree = true).fetchSemanticsNodes()
            assertTrue(inCalendar.isEmpty(), "$width: the calendar has its own spinner (${inCalendar.size})")
        }
    }

    // ---- E3 -------------------------------------------------------------------------------------------------

    /** E3-long-text: four active chips wrap onto more than one row at 400 dp; no chip label is cut anywhere. */
    @Test
    fun e3ChipsWrap() {
        val q = LibraryQuery(
            sources = setOf(SourceKind.DRIVE),
            states = setOf(StateFilter.NOT_YET_SAFE, StateFilter.NEEDS_ATTENTION),
            durations = setOf(DurationBand.FROM_30_MIN_TO_2_H),
        )
        val labels = listOf("Drive inbox", "Not yet safe", "Needs attention", "30 min–2 h")
        renderAt("e3ChipsWrap", { width -> LibraryScreen(LibraryUiState(listOf(row("a")), query = q), LibraryActions(onQuery = {}), compact = width < COMPACT) }) { width ->
            val tops = labels.map { label ->
                val l = onNode(hasText(label) and hasAnyAncestor(hasTestTag(ACTIVE_FILTERS_TAG)), useUnmergedTree = true).layout()
                assertEquals(1, l.lineCount, "$width: $label on one line")
                l.whole("$width: $label")
                assertTrue(l.getLineRight(0) <= l.size.width + 0.5f, "$width: $label overflows its chip")
                val chip = onNodeWithContentDescription("Remove filter: $label").bounds()
                assertTrue(chip.right <= width + 0.5f, "$width: $label chip leaves the frame (${chip.right})")
                chip.top
            }
            if (width <= 400) assertTrue(tops.distinct().size > 1, "$width: four chips use more than one row: $tops")
        }
    }

    // ---- E4 -------------------------------------------------------------------------------------------------

    /** E4-long-text: a 60-character folder name ellipsizes on one line: the 240 dp column at 1200, the drawer below. */
    @Test
    fun e4LongFolderName() {
        val name = "A very long folder name that keeps going well past sixty chs"
        assertEquals(60, name.length)
        val folders = listOf(FolderWithCount("l", name, "USER", 7))
        @Composable
        fun pane() = FolderPane(folders, FolderFilter.All, {}, { FolderResult.EmptyName }, { _, _ -> FolderResult.EmptyName }, {})
        renderAt("e4LongFolderName", { width ->
            if (width >= 1200) {
                Row { Box(Modifier.width(FOLDER_COLUMN_WIDTH_DP.dp).fillMaxHeight()) { pane() } }
            } else {
                ModalDrawerSheet { pane() }
            }
        }) { width ->
            val text = onNode(hasText(name), useUnmergedTree = true)
            val l = text.layout()
            assertEquals(1, l.lineCount, "$width: one line")
            assertTrue(l.isLineEllipsized(0), "$width: the name ellipsizes")
            val pane = onNodeWithTag(FOLDER_PANE_TAG).bounds()
            val node = text.bounds()
            assertTrue(node.right <= pane.right + 0.5f, "$width: the name leaves the pane (${node.right} > ${pane.right})")
            if (width >= 1200) assertTrue(node.width <= FOLDER_COLUMN_WIDTH_DP + 0.5f, "1200: name node ${node.width} > 240 dp")
            val count = onNode(hasText("7") and hasAnyAncestor(hasTestTag(FOLDER_PANE_TAG)), useUnmergedTree = true).bounds()
            assertTrue(count.right <= pane.right + 0.5f, "$width: the count leaves the pane")
        }
    }

    // ---- E5 -------------------------------------------------------------------------------------------------

    /** E5-long-text: at 400 dp every banner action sits under the body; at 840 and 1200 they are trailing. */
    @Test
    fun e5BannerActionsStack() = inBothLetters { wide ->
        val alert = AppAlert(AlertKind.DROP_LIST, 3)
        val copy = alertCopy(alert)
        assertEquals(2, copy.actions.size, "the two-action banner is under test")
        renderAt("e5BannerActionsStack", { width -> AlertBanners(listOf(alert), { {} }, compact = width < COMPACT) }, wide = wide) { width ->
            val inBanner = hasAnyAncestor(hasTestTag(ALERT_BANNER_TAG))
            val bodyText = onNode(hasText(copy.body) and inBanner, useUnmergedTree = true)
            bodyText.layout().whole("$width: banner body")
            val body = bodyText.bounds()
            assertTrue(body.width >= width / 3f, "$width: the body is squeezed to ${body.width} px")
            for (a in copy.actions) {
                val button = onNode(hasText(a.label) and hasClickAction() and inBanner).bounds()
                if (width < COMPACT) {
                    assertTrue(button.top >= body.bottom, "$width: ${a.label} is not under the body")
                } else {
                    assertTrue(button.left >= body.right, "$width: ${a.label} is not trailing the body")
                }
                assertTrue(button.right <= width + 0.5f, "$width: ${a.label} leaves the frame")
                val l = onNode(hasText(a.label) and inBanner, useUnmergedTree = true).layout()
                assertEquals(1, l.lineCount, "$width: ${a.label} wraps")
                l.whole("$width: ${a.label}")
            }
        }
    }

    // ---- E6 -------------------------------------------------------------------------------------------------

    /** E6-long-text: a long Devanagari + Latin detail Heading takes at most 3 lines with no clipped line box. */
    @Test
    fun e6MixedScriptHeading() = inBothLetters { wide ->
        renderAt("e6MixedScriptHeading", {
            RecordingDetail(row("h", MIXED_HEADING), fixed(PlayerState(PlayerStatus.IDLE, 0, 125_000, 1.0f, null)), DetailActions())
        }, wide = wide) { width ->
            val title = onNodeWithTag(DETAIL_TITLE_TAG, useUnmergedTree = true)
            val l = title.layout()
            assertTrue(l.lineCount in 1..3, "$width: ${l.lineCount} lines")
            if (!l.isLineEllipsized(l.lineCount - 1)) l.whole("$width: heading")
            l.roomyLines("$width: heading")
            title.inkInsideBox("$width: heading")
            if (width <= 400) assertTrue(l.lineCount >= 2, "$width: the long heading is under test (wraps)")
        }
    }

    // ---- E7 -------------------------------------------------------------------------------------------------

    /** E7-long-text: a 64-character account e-mail ellipsizes inside the status row at 400 dp; never leaves the column. */
    @Test
    fun e7LongEmail() {
        val email = "a${"x".repeat(51)}@example.com"
        assertEquals(64, email.length)
        val ui = SettingsUiState(
            plaud = AccountRow(AccountState.CONNECTED, email, "ap-southeast-1"),
            keys = listOf(ProviderKeyRow(Provider.DEEPGRAM, "c0de", KeyStatus(KeyStatusKind.WORKS, noon))),
            isMac = true, nowMs = noon,
        )
        renderAt("e7LongEmail", { SettingsScreen(ui, SettingsActions()) }) { width ->
            val text = onNode(hasText(email, substring = true), useUnmergedTree = true)
            val l = text.layout()
            assertEquals(1, l.lineCount, "$width: one line")
            if (width <= 400) assertTrue(l.isLineEllipsized(0), "$width: the e-mail ellipsizes")
            val column = onNodeWithTag(SETTINGS_COLUMN_TAG).bounds()
            assertTrue(text.bounds().right <= column.right + 0.5f, "$width: the e-mail leaves the column")
            onNode(hasText("Connected"), useUnmergedTree = true).assertExists() // the state word stays visible
        }
    }

    // ---- E9 -------------------------------------------------------------------------------------------------

    /** E9-long-text: the long partial-import line wraps to exactly 2 lines at 400 dp and is never cut. */
    @Test
    fun e9SnackbarWraps() {
        val notice = ImportNotice(
            total = 1250, imported = 1238, alreadyInLibrary = 0, title = null, recordingId = null,
            refused = List(12) { RefusedFile("file$it", "Not a supported audio format (m4a, mp3, wav, ogg, opus).") },
        )
        val message = importMessage(notice)
        assertEquals("Imported 1238 of 1250. 12 couldn't be imported.", message)
        val notices = MutableSharedFlow<ImportNotice>(extraBufferCapacity = 1)
        renderAt("e9SnackbarWraps", { width ->
            LibraryScreen(LibraryUiState(listOf(row("a"))), LibraryActions(), compact = width < COMPACT, importNotices = notices)
        }) { width ->
            assertTrue(notices.tryEmit(notice))
            waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText(message), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            val l = onNode(hasText(message), useUnmergedTree = true).layout()
            l.whole("$width: snackbar line")
            // UI-SPEC E9 pins 2 lines at 400 dp. At the measured 360 dp cover the count depends on the font (2 on macOS,
            // 3 on the Linux runner); what must hold there is that it wraps and stays whole (checked above).
            if (width == 400) assertEquals(2, l.lineCount, "$width: the partial-import line wraps to 2 lines")
            if (width < 400) assertTrue(l.lineCount in 2..3, "$width: the partial-import line wraps to 2 or 3 lines, was ${l.lineCount}")
            onNode(hasText("Show refused files") and hasClickAction()).assertExists()
            val action = onNode(hasText("Show refused files"), useUnmergedTree = true).layout()
            action.whole("$width: snackbar action")
        }
    }

    // ---- E12, E13: the transcript badge ---------------------------------------------------------------------

    /** Every text on the frame but [except] is whole, inside the frame, and touches no other text; [nested] are the two of which one is a part of the other. */
    private fun ComposeUiTest.textsWhole(what: String, width: Int, except: Set<String> = emptySet(), nested: Set<String> = emptySet(), of: SemanticsMatcher? = null): Map<String, Rect> {
        val all = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
        val texts = onAllNodes(if (of == null) all else all and of, useUnmergedTree = true)
        val boxes = List(texts.fetchSemanticsNodes().size) { i ->
            val layout = texts[i].layout()
            val text = layout.layoutInput.text.text
            if (text !in except) {
                layout.whole("$what: '$text'")
                // A word broken in the middle is a cut word too: a line ends at a space or at the end of the text.
                for (l in 0 until layout.lineCount - 1) assertTrue(text[layout.getLineEnd(l) - 1] == ' ', "$what: '$text' breaks inside a word at line $l")
            }
            for (l in 0 until layout.lineCount) assertTrue(layout.getLineRight(l) <= layout.size.width + 0.5f, "$what: '$text' is wider than its place")
            text to texts[i].bounds().also { assertTrue(it.left >= 0f && it.right <= width + 0.5f, "$what: '$text' leaves the frame: $it") }
        }
        for (a in boxes.indices) for (b in a + 1 until boxes.size) {
            if (setOf(boxes[a].first, boxes[b].first) != nested) assertFalse(boxes[a].second.overlaps(boxes[b].second), "$what: '${boxes[a].first}' lies on '${boxes[b].first}'")
        }
        return boxes.toMap()
    }

    /** The badge that says [word]: 16 dp of glyph, 4 dp of gap and its word on one line, none of it squeezed. */
    private fun ComposeUiTest.badgeWhole(what: String, word: String): Rect {
        val badge = onNode(hasTestTag(STATE_BADGE_TAG) and hasContentDescription(word), useUnmergedTree = true)
        val text = onNode(hasText(word) and hasAnyAncestor(hasTestTag(STATE_BADGE_TAG)), useUnmergedTree = true)
        val layout = text.layout()
        assertEquals(1, layout.lineCount, "$what: '$word' on one line")
        layout.whole("$what: '$word'")
        assertEquals(20f + text.bounds().width, badge.bounds().width, 0.5f, "$what: the glyph of '$word' is squeezed")
        return badge.bounds()
    }

    /** E12-overflow, E12-long-text: the state words stay whole; the title gives way first, then the meta line goes on below. */
    @Test
    fun rowAt360() = inBothLetters { wide ->
        for (scale in listOf(1f, 1.3f)) for (dark in themesFor(wide)) for (title in listOf("Hi", LONG_TITLE, MIXED_HEADING)) {
            val base = row("r", title).copy(durationMs = 3_900_000L, transcriptState = TranscriptState.ON_HOLD)
            val rows = mapOf(
                "held" to base, "held-drive" to base.copy(source = SourceKind.DRIVE), "held-gone" to base.copy(remoteGone = true),
                "half" to base.copy(vaultState = VaultState.WAITING_FOR_PLAUD, transcriptState = TranscriptState.TRANSCRIBING, transcriptPct = 40),
            )
            for ((name, model) in rows) {
                val what = "$name x$scale ${if (dark) "dark" else "light"} ${title.length}"
                renderAt(
                    "rowAt360-${what.replace(' ', '-')}", { Surface { RecordingRow(model, selected = true, onClick = {}, onRetry = {}) } },
                    widths = listOf(360), fontScale = scale, dark = dark, wide = wide,
                ) { width ->
                    val texts = textsWhole(what, width, except = setOf(title))
                    val titleBox = onNode(hasText(title), useUnmergedTree = true)
                    assertEquals(1, titleBox.layout().lineCount, "$what: the title is one line")
                    val vault = badgeWhole(what, vaultStateWord(model.vaultState, null))
                    val transcript = badgeWhole(what, transcriptStateWord(model.transcriptState!!, model.transcriptPct))
                    assertTrue(titleBox.bounds().right <= minOf(vault.left, transcript.left), "$what: the title runs under a badge")
                    assertEquals(4f, transcript.top - vault.bottom, 0.5f, "$what: the gap between the badges")
                    assertEquals(1, onNode(hasText("1 h 05 min ·"), useUnmergedTree = true).layout().lineCount, "$what: the duration is not broken in two")
                    if (model.remoteGone) {
                        val duration = texts.getValue("1 h 05 min ·")
                        assertTrue(texts.getValue("Removed from Plaud").top >= duration.bottom + 3.5f, "$what: the meta line goes on below: $texts")
                    }
                }
            }
        }
    }

    /** E13-overflow, E13-long-text: at the two narrowest detail panes the date wraps in its own place, the second badge under it. */
    @Test
    fun detailAt280And312() = inBothLetters { wide ->
        for (scale in listOf(1f, 1.3f)) for (dark in themesFor(wide)) for (state in listOf(TranscriptState.ON_HOLD, TranscriptState.TRANSCRIBING)) {
            val model = row("d", LONG_TITLE).copy(verifiedAtMs = noon, transcriptState = state, transcriptPct = if (state == TranscriptState.TRANSCRIBING) 99 else null)
            val what = "${state.name.lowercase()} x$scale ${if (dark) "dark" else "light"}"
            renderAt(
                "detailAt280And312-${what.replace(' ', '-')}",
                { RecordingDetail(model, fixed(PlayerState(PlayerStatus.IDLE, 0, 125_000, 1.0f, null)), DetailActions()) },
                widths = listOf(280, 312), fontScale = scale, dark = dark, wide = wide,
            ) { width ->
                val vault = badgeWhole("$width $what", "Safe")
                val transcript = badgeWhole("$width $what", transcriptStateWord(state, model.transcriptPct))
                val verified = onNode(hasText("· verified ${SystemDateText.dateTime(noon)}"), useUnmergedTree = true)
                verified.layout().whole("$width $what: the verified date")
                assertTrue(verified.layout().lineCount >= 2, "$width $what: the wrapping date is under test")
                assertEquals(8f, transcript.top - maxOf(vault.bottom, verified.bounds().bottom), 0.5f, "$width $what: the second badge is on its own line under both")
                assertTrue(maxOf(vault.right, verified.bounds().right, transcript.right) <= width - 23.5f, "$width $what: inside the pane's 24 dp padding")
            }
        }
    }

    // ---- the transcript's lines -----------------------------------------------------------------------------

    /**
     * M-05: 60-word lines in each script, said by a voice with a short and one with a long name, at every width the two
     * devices have and every text size up to 2.0. All of it is whole; only the long name may end in "…", so the time, the
     * mark and the text never pay for it, and it is never pressed to nothing.
     */
    @Test
    fun renders280To720() = inBothLetters { wide ->
        val texts = listOf(TranscriptListUiTest.ENGLISH, TranscriptListUiTest.HINDI, TranscriptListUiTest.MIXED)
        val starts = listOf(4_000L, 65_000L, 3_725_000L, 36_000_000L, 72_000_000L, 107_999_000L)
        val lines = starts.mapIndexed { i, ms -> TranscriptLine(i + 1L, ms, ms + 900, if (i % 2 == 0) "s1" else "s2", texts[i % 3], edited = i >= 2) }
        val ui = TranscriptUi.Loaded("r", lines, listOf(SpeakerLabel("s1", SHORT_NAME), SpeakerLabel("s2", LONG_NAME)))
        for (scale in listOf(1f, 1.3f, 2f)) for (dark in themesFor(wide)) {
            val what = "x$scale-${if (dark) "dark" else "light"}"
            renderAt(
                "renders280To720-$what",
                {
                    RecordingDetail(
                        row("r"), fixed(PlayerState(PlayerStatus.PAUSED, 0, 108_000_000L, 1.0f, null)), DetailActions(),
                        transcript = ui, currentLine = 2, transcriptActions = TranscriptActions(onGoTo = { _, _ -> }),
                    )
                },
                widths = listOf(280, 312, 360, 720), fontScale = scale, dark = dark, height = 12_000, wide = wide,
            ) { width ->
                textsWhole("$width $what", width, except = setOf(LONG_NAME))
                fun shown(text: String) = onAllNodes(hasText(text), useUnmergedTree = true)
                for (text in texts) assertEquals(2, shown(text).fetchSemanticsNodes().size, "$width $what: every line is on the frame")
                assertEquals(4, shown("Edited").fetchSemanticsNodes().size, "$width $what: the marks")
                lines.forEachIndexed { i, line ->
                    val name = shown(if (i % 2 == 0) SHORT_NAME else LONG_NAME)[i / 2]
                    val time = shown(formatTime(line.startMs))[0].bounds()
                    val place = "$width $what line $i"
                    assertTrue(name.bounds().right + 7.5f <= time.left, "$place: the name and the time stand apart")
                    val full = name.layout().multiParagraph.intrinsics.maxIntrinsicWidth
                    assertTrue(name.bounds().width >= minOf(full, 48f) - 0.5f, "$place: ${name.bounds().width} px are left of a name of $full px")
                    if (name.layout().isLineEllipsized(0)) assertEquals(LONG_NAME, name.layout().layoutInput.text.text, "$place: a short name is whole")
                    // What belongs together stands together (M-06), also where a big text size takes the header's free room.
                    fun textOf(line: Int) = shown(texts[line % 3])[line / 3].bounds()
                    val mark = if (line.edited) shown("Edited")[i - 2] else null
                    val inside = textOf(i).top - maxOf(time.bottom, mark?.bounds()?.bottom ?: 0f)
                    if (i > 0) assertTrue(name.bounds().top - textOf(i - 1).bottom >= 2 * inside, "$place: $inside px inside, less than twice that above")
                    if (mark != null && mark.bounds().left > time.right) {
                        val header = listOf(name, shown(formatTime(line.startMs))[0], mark)
                        val baselines = header.map { it.bounds().top + it.layout().firstBaseline.roundToInt() } // text is placed on whole pixels
                        assertEquals(1, baselines.distinct().size, "$place: name, time and mark stand on one line: $baselines")
                    }
                }
                if (width <= 360) assertTrue(shown(LONG_NAME)[2].layout().isLineEllipsized(0), "$width $what: the name is what gives way")
            }
        }
    }

    /**
     * E2, E6, E7, E8 (M-05): an edited line of a voice with a long name hours into a recording. Its menu, opened on the lowest
     * line, is whole and on screen; the editor with its error and both buttons is whole too, and in both the name alone gives way.
     */
    @Test
    fun menuAndEditorAt280() = inBothLetters { wide ->
        val lines = List(12) { TranscriptLine(it + 1L, 36_000_000L + it * 1_000L, 36_000_900L + it * 1_000L, "s$it", "Hello there", edited = true) }
        val ui = TranscriptUi.Loaded("r", lines, List(12) { SpeakerLabel("s$it", LONG_NAME) })
        val drafts = MutableStateFlow(emptyMap<String, LineDraft>())
        val actions = TranscriptActions(onGoTo = { _, _ -> }, drafts = drafts, onEdit = { _, _ -> }, onPlayFrom = {}, onUseMachineText = {}, onRenameSpeaker = {})
        val player = fixed(PlayerState(PlayerStatus.PAUSED, 0, 108_000_000L, 1.0f, null))
        fun content(ui: TranscriptUi): @Composable (Int) -> Unit = { RecordingDetail(row("r"), player, DetailActions(), transcript = ui, currentLine = 1, transcriptActions = actions) }
        fun ComposeUiTest.headers(what: String) {
            val buttons = onAllNodes(hasContentDescription("Line options"))
            val n = buttons.fetchSemanticsNodes().size
            assertTrue(n > 1, "$what: lines are on screen")
            repeat(n) { i ->
                val button = buttons[i].bounds()
                assertEquals(48f to 48f, button.width to button.height, "$what: the menu button of line $i")
                val name = onAllNodes(hasText(LONG_NAME), useUnmergedTree = true)[i]
                val time = onAllNodes(hasText("10:00:", substring = true), useUnmergedTree = true)[i]
                val mark = onAllNodes(hasText("Edited"), useUnmergedTree = true)[i]
                time.layout().whole("$what: the time of line $i")
                mark.layout().whole("$what: the mark of line $i")
                for (part in listOf(name, time, mark)) assertTrue(part.bounds().right <= button.left, "$what: line $i runs under its menu button")
            }
        }
        for (scale in listOf(1f, 1.3f)) for (dark in themesFor(wide)) {
            val what = "x$scale-${if (dark) "dark" else "light"}"
            drafts.value = emptyMap()
            renderAt("menuAndEditorAt280-menu-$what", content(ui), { isPopup() }, listOf(280, 312, 360, 720), scale, dark, wide = wide) { width ->
                headers("$width $what")
                val floor = onNode(hasScrollToIndexAction()).bounds().bottom
                val buttons = onAllNodes(hasContentDescription("Line options"))
                val lowest = (0 until buttons.fetchSemanticsNodes().size).last { buttons[it].bounds().bottom <= floor }
                buttons[lowest].performClick()
                waitForIdle()
                val menu = onNode(isPopup()).bounds()
                assertTrue(menu.left >= 0 && menu.top >= 0 && menu.right <= width && menu.bottom <= HEIGHT, "$width $what: the menu is at $menu")
                for (item in listOf("Play from here", "Edit", "Copy text", "Rename speaker", "Use Deepgram's text")) {
                    val text = onNode(hasText(item), useUnmergedTree = true)
                    text.layout().whole("$width $what: '$item'")
                    assertEquals(1, text.layout().lineCount, "$width $what: '$item' on one row")
                    val target = onNode(hasText(item) and hasClickAction()).bounds()
                    assertTrue(target.height >= 48 && target.top >= menu.top && target.bottom <= menu.bottom + 0.5f, "$width $what: '$item' at $target in $menu")
                }
            }

            val refused = "Couldn't save. Your text is still here; try again."
            val typed = List(20) { "word$it" }.joinToString(" ")
            drafts.value = mapOf("r" to LineDraft(2, typed, edited = true, failed = true))
            // The line being edited is the last: one below it would go on under the player, where nobody sees that it meets other texts.
            renderAt("menuAndEditorAt280-editor-$what", content(ui.copy(lines = lines.take(2))), widths = listOf(280, 312, 360, 720), fontScale = scale, dark = dark, wide = wide) { width ->
                headers("$width $what")
                // The node of a field spans all it draws, its error too: these two boxes lie on each other however it is laid out.
                // Where the letters are is asked below.
                val texts = textsWhole("$width $what", width, except = setOf(LONG_NAME, typed), nested = setOf(typed, refused))
                val line = onAllNodes(hasText("Hello there"), useUnmergedTree = true)[0].bounds()
                val field = onNode(hasSetTextAction()).bounds()
                val rows = onNode(hasSetTextAction()).layout()
                val error = texts.getValue(refused)
                val lastRow = field.top + 16f + rows.getLineBottom(rows.lineCount - 1) // 16: the padding of a field above its text
                assertTrue(lastRow <= error.top, "$width $what: the text ends at $lastRow, the error starts at ${error.top}")
                assertEquals(error.bottom, field.bottom, 0.5f, "$width $what: the field's box does not span its error, so the two boxes may not be left out")
                assertEquals(listOf(16f, width - 16f), listOf(field.left, field.right), "$width $what: the editor is as wide as a line's text")
                assertEquals(line.left, field.left, "$width $what: and starts where it does")
                val keep = onNode(hasText("Keep as it was") and hasClickAction()).bounds()
                val save = onNode(hasText("Save") and hasClickAction()).bounds()
                assertEquals(width - 16f, save.right, 0.5f, "$width $what: the buttons stand at the end")
                if (keep.top == save.top) assertEquals(8f, save.left - keep.right, 0.5f, "$width $what: the gap between them")
                else assertTrue(save.top >= keep.bottom, "$width $what: one under the other where they do not fit")
                assertTrue(keep.top >= field.bottom, "$width $what: under the field")
            }
        }
    }

    /**
     * E10 (M-05): every message of the detail is whole, the longest two also with an "Undo" beside them, which none of them has.
     * The snackbar stands between the list, over which "Back to current line" floats, and the player. No line moves for it.
     */
    @Test
    fun snackbarsAt280() = inBothLetters { wide ->
        val lines = List(40) { TranscriptLine(it + 1L, it * 1_000L, it * 1_000L + 900, "s1", "Hello there", edited = false) }
        val ui = TranscriptUi.Loaded("r", lines, listOf(SpeakerLabel("s1", SHORT_NAME)))
        val updated = listOf(12 to 3, 1 to 1, 12 to 0, 0 to 3, 0 to 0).map { (edits, names) -> TranscriptUpdated(edits, names).message }
        assertEquals("Transcript updated. 12 edits and 3 speaker names kept.", updated[0])
        val refused = "Couldn't save. Your text is still here; try again."
        val refusals = listOf(refused, "Couldn't undo. Nothing was changed; try again.", "Couldn't bring back Deepgram's text. Your text is unchanged; try again.")
        val cases = (updated + refusals).map { TranscriptNotice(it) } +
            listOf("Line saved.", "Replaced 41 matches.", "41 lines changed back.", "Deepgram's text is back.", updated[0], refused).map { TranscriptNotice(it, "act") }
        for (scale in listOf(1f, 1.3f)) for (dark in themesFor(wide)) for ((i, notice) in cases.withIndex()) {
            val what = "'${notice.message}'${if (notice.undo != null) " + Undo" else ""} x$scale ${if (dark) "dark" else "light"}"
            val notices = Channel<TranscriptNotice>(1)
            renderAt(
                "snackbarsAt280-$i-x$scale-${if (dark) "dark" else "light"}",
                {
                    val list = rememberLazyListState()
                    RecordingDetail(
                        row("r"), fixed(PlayerState(PlayerStatus.PAUSED, 0, 125_000, 1.0f, null)), DetailActions(), transcript = ui, currentLine = 30,
                        transcriptActions = TranscriptActions(onGoTo = { _, _ -> }, notices = remember { notices.receiveAsFlow() }),
                        follow = remember { FollowState(list, following = false) },
                    )
                },
                widths = listOf(280, 312, 360, 720), fontScale = scale, dark = dark, wide = wide,
            ) { width ->
                fun line() = onAllNodes(hasText("Hello there"), useUnmergedTree = true)[0].bounds()
                fun list() = onNode(hasScrollToIndexAction()).bounds()
                val (line, list) = line() to list()
                notices.trySend(notice)
                waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText(notice.message), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
                val message = onNode(hasText(notice.message), useUnmergedTree = true)
                message.layout().whole("$width $what")
                val back = onNode(hasText("Back to current line") and hasClickAction()).bounds()
                assertTrue(message.bounds().top > back.bottom, "$width $what: the message from ${message.bounds().top}, the way back to ${back.bottom}")
                assertTrue(list().bottom <= message.bounds().top && message.bounds().bottom < list.bottom, "$width $what: between the list and the player")
                assertTrue(back.top >= list().top && back.bottom <= list().bottom, "$width $what: the way back floats over the list")
                assertTrue(message.bounds().left >= 16 && message.bounds().right <= width - 16, "$width $what: inside the frame")
                assertEquals(line to list.top, line() to list().top, "$width $what: no line moves")
                val undo = onAllNodes(hasText("Undo"), useUnmergedTree = true)
                assertEquals(if (notice.undo == null) 0 else 1, undo.fetchSemanticsNodes().size, "$width $what")
                if (notice.undo != null) {
                    undo[0].layout().whole("$width $what: 'Undo'")
                    assertEquals(1, undo[0].layout().lineCount)
                    val (text, button) = message.bounds() to undo[0].bounds()
                    assertTrue(text.right <= button.left || text.bottom <= button.top, "$width $what: $text and $button")
                    assertTrue(button.right <= width - 16 && button.bottom < list.bottom, "$width $what: 'Undo' at $button")
                    val target = onNode(hasText("Undo") and hasClickAction()).fetchSemanticsNode().touchBoundsInRoot
                    assertTrue(target.width >= 48 && target.height >= 48, "$width $what: the target is $target")
                }
            }
        }
    }

    /**
     * E9-overflow, E9-long-text (M-05, M-06): the find bar with the longest count there is, with none, and before anything is typed.
     * In a narrow pane the count's row and the buttons' row wrap; from 600 dp on there are two rows. What was typed scrolls in its
     * field; everything else is whole, and each target has its 48 dp for itself.
     */
    @Test
    fun findBarAt280() = inBothLetters { wide ->
        val lines = List(40) { TranscriptLine(it + 1L, it * 1_000L, it * 1_000L + 900, "s1", "Hello there", edited = false) }
        val phrase = List(12) { "phrase" }.joinToString(" ")
        val most = Found(phrase, true, lines, List(31_000) { Match(39, 0, 5) })
        val cases = mapOf(
            "typed" to FindUi(phrase, phrase, wholeWords = true, found = most, at = 30_999),
            "none" to FindUi(phrase, phrase, found = Found(phrase, false, lines, emptyList())),
            "empty" to FindUi(),
        )
        val replaceWith = "Replace with (empty removes the word)"
        for (scale in listOf(1f, 1.3f)) for (dark in themesFor(wide)) for ((case, find) in cases) {
            val what = "$case x$scale-${if (dark) "dark" else "light"}"
            renderAt(
                "findBarAt280-$case-x$scale-${if (dark) "dark" else "light"}",
                {
                    RecordingDetail(
                        row("r"), fixed(PlayerState(PlayerStatus.PAUSED, 0, 125_000, 1.0f, null)), DetailActions(onRename = {}),
                        transcript = TranscriptUi.Loaded("r", lines, listOf(SpeakerLabel("s1", SHORT_NAME))),
                        transcriptActions = TranscriptActions(onGoTo = { _, _ -> }, find = remember { MutableStateFlow(find) }),
                    )
                },
                widths = listOf(280, 312, 360, 600, 720), fontScale = scale, dark = dark, wide = wide,
            ) { width ->
                val place = "$width $what"
                // The unmerged tree also has what only keeps a place free; that is not placed.
                val placed = SemanticsMatcher("is placed") { it.layoutInfo.isPlaced }
                fun text(of: String) = onNode(hasText(of) and !hasSetTextAction() and placed, useUnmergedTree = true)
                val words = listOf("Find", replaceWith, "Whole words") + when (case) {
                    "typed" -> listOf("31000 of 31000", "Replace", "Replace all 31000")
                    "none" -> listOf("No matches")
                    else -> emptyList()
                }
                val boxes = words.associateWith { word ->
                    val layout = text(word).layout()
                    layout.whole("$place: '$word'")
                    for (l in 0 until layout.lineCount - 1) assertTrue(word[layout.getLineEnd(l) - 1] == ' ', "$place: '$word' breaks inside a word")
                    if (word != replaceWith) assertEquals(1, layout.lineCount, "$place: '$word' on one row")
                    text(word).bounds().also { assertTrue(it.left >= 0 && it.right <= width, "$place: '$word' at $it") }
                }
                for ((a, p) in boxes) for ((b, q) in boxes) if (a < b) assertFalse(p.overlaps(q), "$place: '$a' at $p lies on '$b' at $q")

                val list = onNode(hasScrollToIndexAction()).bounds()
                val fields = onAllNodes(hasSetTextAction())
                assertEquals(2, fields.fetchSemanticsNodes().size)
                val acts = onAllNodes(hasClickAction() and !hasSetTextAction() and !hasAnyAncestor(hasScrollToIndexAction())).fetchSemanticsNodes()
                    .filter { it.boundsInRoot.bottom <= list.top }.map { it.touchBoundsInRoot }
                assertEquals(if (case == "typed") 6 else 2, acts.size, "$place: the buttons that are drawn")
                for (act in acts) assertTrue(act.width >= 48 && act.height >= 48 && act.left >= 0 && act.right <= width, "$place: a target of $act")
                val places = acts + listOf(fields[0].bounds(), fields[1].bounds())
                for (a in places.indices) for (b in a + 1 until places.size) assertFalse(places[a].overlaps(places[b]), "$place: ${places[a]} lies on ${places[b]}")
                for (i in 0..1) assertTrue(fields[i].bounds().width >= 120, "$place: field $i is ${fields[i].bounds().width} wide")
                assertTrue(list.height >= 200, "$place: ${list.height} px are left of the list")

                val close = onNode(hasContentDescription("Close find") and hasClickAction()).bounds()
                val chip = onNode(hasText("Whole words") and hasClickAction()).bounds()
                assertEquals(width - 16f - 4f, close.right, 0.5f, "$place: the cross ends the row of the first field") // 4: its target is that much wider than its state
                assertTrue(close.top < fields[0].bounds().bottom, "$place")
                if (width < 600) {
                    assertTrue(chip.top >= fields[0].bounds().bottom && fields[1].bounds().top >= chip.bottom, "$place: a row of its own")
                } else if (!wide) {
                    assertTrue(chip.top < fields[0].bounds().bottom, "$place: one row")
                }
                if (case == "typed") {
                    val all = onNode(hasText("Replace all 31000") and hasClickAction()).bounds()
                    val one = onNode(hasText("Replace") and hasClickAction()).bounds()
                    if (width < 600) assertTrue(one.top >= fields[1].bounds().bottom, "$place: a row of its own")
                    if (width == 280) assertTrue(all.top >= one.bottom && chip.top >= boxes.getValue("31000 of 31000").bottom, "$place: both rows wrap")
                }
            }
        }
    }

    // ---- the transcript's card -------------------------------------------------------------------------------

    /** The longest texts of the card, one of each glyph; a price of four digits and three-digit part counts. */
    private val longCards = mapOf(
        "lost" to (TranscriptCardModel(CardState.AnswerLost("about US$1234.56", 120, "about US$1234.56"), "x", 228, 349) to false),
        "failed" to (TranscriptCardModel(CardState.Failed(RunFault.DEVICE, "about US$1234.56"), "x", 228, 349) to false),
        "away" to (TranscriptCardModel(CardState.NotHere(null, onMac = true)) to false),
        "again" to (TranscriptCardModel(CardState.Queued(noon, RunFault.PROVIDER, "about US$1234.56"), "x", 228, 349) to true),
        "sent-again" to (TranscriptCardModel(CardState.Transcribing, "x", 228, 349, sentAgain = true) to false),
        "credit" to (TranscriptCardModel(CardState.OnHold(Hold.NO_CREDIT), "x", 0, 1) to true),
        "lost-again" to (TranscriptCardModel(CardState.AnswerLost("about US$1234.56", 120, "about US$1234.56"), "x", 228, 349) to true),
    )

    /** E1-overflow, E1-long-text: sentence, price and button are whole in the narrowest pane; the card grows, its button stays under its text. */
    @Test
    fun cardAt280() = inBothLetters { wide ->
        val line = listOf(TranscriptLine(1L, 0L, 900L, null, "Hello there", edited = false))
        for (scale in listOf(1f, 1.3f)) for (dark in themesFor(wide)) for ((name, case) in longCards) {
            val (card, again) = case
            val what = "$name x$scale ${if (dark) "dark" else "light"}"
            var acts = 0
            renderAt(
                "cardAt280-${what.replace(' ', '-')}",
                {
                    RecordingDetail(
                        row("r"), fixed(PlayerState(PlayerStatus.IDLE, 0, 125_000, 1.0f, null)), DetailActions(),
                        transcript = if (again) TranscriptUi.Loaded("r", line, emptyList()) else TranscriptUi.Empty,
                        transcriptActions = TranscriptActions(onTranscribe = { _, _ -> }, onGoTo = { _, _ -> }, onCardAct = { acts++ }), transcriptCard = card,
                    )
                },
                widths = listOf(280, 312, 360, 720), fontScale = scale, dark = dark, height = 1_400, wide = wide,
            ) { width ->
                val texts = textsWhole("$width $what", width)
                val copy = transcriptCardCopy(card, again, SystemDateText::time)
                val box = onNodeWithTag(TRANSCRIPT_CARD_TAG, useUnmergedTree = true).bounds()
                val headline = assertNotNull(texts[copy.headline], "$width $what: the headline")
                val body = assertNotNull(texts[copy.body], "$width $what: the sentences")
                assertTrue(headline.bottom <= body.top && body.bottom <= box.bottom && headline.top >= box.top, "$width $what: the card grows around its text")
                copy.action?.let { label ->
                    val button = assertNotNull(texts[label], "$width $what: the button")
                    assertTrue(button.top >= body.bottom && button.bottom <= box.bottom, "$width $what: the button stands under the price, in the card")
                    assertEquals(1, onNode(hasText(label), useUnmergedTree = true).layout().lineCount, "$width $what: the button is one line")
                }
                val glyph = onNode(hasAnyAncestor(hasTestTag(TRANSCRIPT_CARD_TAG)) and hasTestTag(glyphTag(copy.glyph)), useUnmergedTree = true).bounds()
                assertEquals(24f to 24f, glyph.width to glyph.height, "$width $what: the glyph")
                copy.action?.let { label ->
                    val target = onNode(hasText(label) and hasClickAction())
                    // Under the text, but for "Retry transcription" at 280 dp and 1.3: in wide letters it has no room there and starts
                    // under the glyph. In a system's own letters it may do either, because that depends on the font.
                    val long = width == 280 && scale == 1.3f && label == "Retry transcription"
                    val under = long && (wide || target.bounds().left < body.left - 0.5f)
                    assertEquals(if (under) glyph.left else body.left, target.bounds().left, 0.5f, "$width $what: where the button starts")
                    assertTrue(target.bounds().right <= box.right - 15.5f, "$width $what: the card's side stays free beside the button")
                    if (under) {
                        target.performTouchInput { click(Offset(4f, height / 2f)) }
                        assertEquals(1, acts, "$width $what: a tap on the part under the glyph acts too")
                    }
                }
                val title = onNodeWithTag(DETAIL_TITLE_TAG, useUnmergedTree = true).bounds()
                assertEquals(title.left, glyph.left, 0.5f, "$width $what: the glyph stands where the title starts")
                if (again) assertTrue(box.bottom < texts.getValue("Hello there").top, "$width $what: the notice is above the text")
            }
        }
    }

    /**
     * The whole detail in the narrowest pane at the largest text size, in letters as wide as the widest system font we may
     * meet ([WideLetters]). On a Mac that is 17 % wider than its own font.
     */
    @Test
    fun wideFontAt280() {
        val texts = listOf(TranscriptListUiTest.ENGLISH, TranscriptListUiTest.HINDI, TranscriptListUiTest.MIXED)
        val lines = texts.mapIndexed { i, text -> TranscriptLine(i + 1L, 107_000_000L + i * 1_000L, 107_000_900L + i * 1_000L, "s1", text, edited = true) }
        val ui = TranscriptUi.Loaded("r", lines, listOf(SpeakerLabel("s1", SHORT_NAME)))
        val model = row("r", WIDE_WORD).copy(verifiedAtMs = noon, remoteGone = true, transcriptState = TranscriptState.TRANSCRIBING, transcriptPct = 99)
        renderAt(
            "wideFontAt280",
            {
                // One space for both weights: more than any font measured needs at weight 400, and this case has always held it.
                WideLetters(oneSpace = true) {
                    RecordingDetail(
                        model, fixed(PlayerState(PlayerStatus.PAUSED, 0, 108_000_000L, 1.0f, null)), DetailActions(),
                        transcript = ui, currentLine = 1, transcriptActions = TranscriptActions(onGoTo = { _, _ -> }),
                    )
                }
            },
            widths = listOf(280), fontScale = 2f, height = 12_000, wide = true,
        ) { width ->
            val title = onNodeWithTag(DETAIL_TITLE_TAG, useUnmergedTree = true)
            val em = title.layout().layoutInput.style.fontSize.value * 2 // px at this text size
            fun word() = title.layout().multiParagraph.intrinsics.minIntrinsicWidth
            assertTrue(word() >= WIDE_EM * em - 1f, "the wide letters are under test: '$WIDE_WORD' is ${word()} px")
            textsWhole("$width wide", width)
            assertEquals(onNode(hasText(texts[0]), useUnmergedTree = true).bounds().left, title.bounds().left, 0.5f, "the title starts where the lines' text does")
        }
    }

    /** Only a word that is saved by it takes the title's side: other titles, and a word no pane could hold, keep 16 dp at both sides. */
    @Test
    fun titleKeepsItsSides() = inBothLetters { wide ->
        for ((name, title) in mapOf("long" to LONG_TITLE, "hopeless" to "Donaudampfschifffahrtsgesellschaft")) {
            renderAt(
                "titleKeepsItsSides-$name",
                { RecordingDetail(row("t", title), fixed(PlayerState(PlayerStatus.IDLE, 0, 125_000, 1.0f, null)), DetailActions()) },
                widths = listOf(280, 312), fontScale = 2f, wide = wide,
            ) { width ->
                val node = onNodeWithTag(DETAIL_TITLE_TAG, useUnmergedTree = true)
                assertEquals(16f, node.bounds().left, 0.5f, "$width $name: the start")
                assertEquals(width - 32, node.layout().layoutInput.constraints.maxWidth, "$width $name: the room between the sides")
                assertTrue(node.layout().lineCount > 1, "$width $name: a wrapping title is under test")
            }
        }
    }

    // ---- the whole phase --------------------------------------------------------------------------------------

    /**
     * M-05 once more, with everything in its place at the same time: the rows in all their states, the filters, the switch,
     * every banner, the detail with its notice, its lines, the open editor or find bar and the player, and each question and menu.
     */
    @Test
    fun allSurfacesFit() {
        var renders = 0
        var texts = 0
        // What only keeps a place free is not placed, and what is typed scrolls in its field: [menuAndEditorAt280] has that.
        val shown = SemanticsMatcher("is placed") { it.layoutInfo.isPlaced } and !hasSetTextAction()
        val long = listOf(TranscriptListUiTest.ENGLISH, TranscriptListUiTest.HINDI, TranscriptListUiTest.MIXED)
        val lines = List(6) { TranscriptLine(it + 1L, 36_000_000L + it * 4_000, 36_003_000L + it * 4_000, if (it % 2 == 0) "s1" else "s2", long[it % 3], edited = it >= 2) }
        val voices = listOf(SpeakerLabel("s1", SHORT_NAME), SpeakerLabel("s2", LONG_NAME))
        inBothLetters { wide ->
            for (scale in listOf(1f, 1.3f, 2f)) for (dark in themesFor(wide)) {
                val at = "x$scale-${if (dark) "dark" else "light"}"
                fun surface(
                    name: String, widths: List<Int>, height: Int = HEIGHT, of: SemanticsMatcher = shown, except: Set<String> = emptySet(), act: ComposeUiTest.() -> Unit = {},
                    content: @Composable (Int) -> Unit,
                ) = renderAt("allSurfacesFit-$name-$at", content, widths = widths, fontScale = scale, dark = dark, height = height, wide = wide) { width ->
                    act()
                    waitForIdle()
                    texts += textsWhole("$width $name $at", width, except, of = of).size.also { assertTrue(it > 0, "$width $name $at: nothing is there") }
                    renders++
                }
                val panes = listOf(280, 312, 360, 720)
                fun screen(set: PhaseScreen.() -> Unit = {}) = PhaseScreen(lines, voices).apply { current = 2 }.apply(set)
                fun PhaseScreen.surface(name: String, of: SemanticsMatcher = shown, height: Int = 14_000, act: ComposeUiTest.() -> Unit = {}) =
                    surface(name, panes, height, of, setOf(LONG_NAME), act) { width -> Detail(width, height) }

                // The text goes up to 2.0 (UI-SPEC), everything else to 1.3.
                screen().surface("text")
                if (scale == 2f) continue

                val lost = TranscriptCardModel(CardState.AnswerLost("about US$1234.56", 120, "about US$1234.56"), "x", 228, 349)
                screen { card = lost; skipSilence = true }.surface("notice")
                screen { search("the") }.surface("find")
                screen { edit(lines[1], failed = true) }.surface("editor")
                screen { ui = TranscriptUi.Empty; card = lost }.surface("card")
                val window = shown and hasAnyAncestor(isPopup() or isDialog())
                screen().surface("recording-menu", window, HEIGHT, act = { onNodeWithContentDescription("Recording options").performClick() })
                screen().surface("line-menu", window, 3_000, act = { onAllNodes(hasContentDescription("Line options"))[0].performClick() })

                val two = listOf(360, 720)
                val rows = VaultState.entries.map { row("$it", SHORT_NAME, it, 42).copy(transcriptState = TranscriptState.ON_HOLD) } +
                    TranscriptState.entries.map { row("$it", LONG_TITLE).copy(transcriptState = it, transcriptPct = 40, remoteGone = true) }
                surface("rows", two, 4_000, except = setOf(LONG_TITLE)) { Surface { Column { for (r in rows) RecordingRow(r, selected = false, onClick = {}, onRetry = {}) } } }
                surface("filters", two, 2_400) { Surface { FilterPanel(LibraryQuery(states = setOf(StateFilter.NEEDS_ATTENTION)), {}) } }
                for (on in listOf(false, true)) surface("switch-$on", two, 2_400) { SettingsScreen(SettingsUiState(AccountRow(AccountState.CONNECTED), emptyList(), isMac = false, nowMs = noon, transcribesNew = on), SettingsActions()) }
                val backlog = Backlog(List(21) { "$it" }, 840 * 60_000L, 844 * 60_000L, 2)
                for (kind in AlertKind.entries) surface("banner-$kind", two) { width -> AlertBanners(listOf(AppAlert(kind, 1238, 12, NoKeyNote.IMPORTS_GO, backlog)), { {} }, compact = width < COMPACT) }
                surface("all-question", two, of = window, act = { onNode(hasText("Transcribe all…") and hasClickAction()).performClick() }) { width ->
                    LibraryScreen(LibraryUiState(emptyList(), alerts = listOf(AppAlert(AlertKind.BACKLOG, 21, backlog = backlog))), LibraryActions(onTranscribeAll = {}), compact = width < COMPACT)
                }
                for ((again, kept) in listOf(false to false, true to false, true to true)) surface("question-again-$again-kept-$kept", two) { TranscribeDialog(108_000_000L, again, { kept }, {}, {}) }
                surface("languages", two, act = { onNode(hasText("Other language…") and hasClickAction()).performClick() }) { TranscribeDialog(108_000_000L, false, { false }, {}, {}) }
                surface("name", two, of = window) { width -> remember { screen { naming.value = SpeakerEntity("s2", "r", 2, LONG_NAME) } }.Detail(width, HEIGHT) }
            }
        }
        println("PROOF M-05: $renders renders of every surface at 280 to 720 dp and text sizes 1.0, 1.3 and for the text 2.0, in both letters: $texts texts whole, 0 cut, 0 out of their frame, 0 on another one pass=yes")
    }

    /**
     * M-10, what a Mac can say about it: the Fold is opened and closed with a draft and the find bar open, and with the list away
     * from the line that is played. That the phone's keyboard leaves the edited line in sight is for the phone: `pass=fold`.
     */
    @Test
    fun foldKeepsWhatIsOpen() = with(TranscriptEditUiTest()) {
        val said = List(60) { (if (it % 2 == 0) "we met ana, number $it" else "the next review, number $it") to "s1" }
        val list = hasScrollToIndexAction() and !hasTestTag("library-list")
        val place = hasText("number", substring = true) and hasClickAction() and hasAnyAncestor(list)
        fun ComposeUiTest.inSight() = onNode(list).fetchSemanticsNode().boundsInRoot.let { pane ->
            onAllNodes(place).fetchSemanticsNodes().filter { it.layoutInfo.isPlaced && it.boundsInRoot.overlaps(pane) }.map { n -> n.config[SemanticsProperties.Text].last { "number" in it.text }.text to n.positionInRoot.y }
        }
        var draft = 0
        var back = 0
        shell(lines = said) { app ->
            onNodeWithContentDescription("Recording options").performClick()
            onNode(hasText("Find and replace") and hasAnyAncestor(isPopup())).performClick()
            onNode(hasSetTextAction() and hasText("Find")).performTextInput("ana")
            until("the count") { count("1 of 30") == 1 }
            repeat(8) { onNode(hasContentDescription("Next match") and hasClickAction()).performClick(); waitForIdle() }
            until("the ninth match") { count("9 of 30") == 1 }
            choose("we met ana, number 16", "Edit")
            val editor = hasSetTextAction() and !hasText("Find") and !hasText("Replace with (empty removes the word)")
            until("the editor") { onAllNodes(editor).fetchSemanticsNodes().isNotEmpty() }
            onNode(editor).performTextReplacement("we met Anna")
            waitForIdle()
            val calls = app.player.calls.toList()
            val before = inSight()
            assertTrue(before.isNotEmpty() && before.none { it.first.endsWith(" 0") }, "control: the list has moved: $before")
            for (width in listOf(752, 360, 752, 360)) {
                app.window(width)
                waitForIdle()
                onNode(editor).assertTextContains("we met Anna")
                onNode(editor).assertIsFocused()
                assertEquals(1, count("9 of 30"), "$width: the find bar and its place")
                val (field, pane) = onNode(editor).bounds() to onNode(list).bounds()
                assertTrue(field.top >= pane.top && field.bottom <= pane.bottom, "$width: the edited line is at $field in $pane")
                assertEquals(calls, app.player.calls.toList(), "$width: the player")
                if (width == 360) assertEquals(before, inSight(), "the list is where it was")
                draft++
            }
        }
        shell(lines = said) { app ->
            onNodeWithContentDescription("Play").performClick() // only what is loaded has a line that is played
            until("the audio") { app.player.loads.size == 1 }
            app.player.state.value = PlayerState(PlayerStatus.PLAYING, 1_000, 180_000, 1f, null)
            waitForIdle()
            // An editor that was open through a fold and is closed again: the list goes on following.
            choose("the next review, number 1", "Edit")
            for (width in listOf(752, 360)) {
                app.window(width)
                waitForIdle()
            }
            onNodeWithText("Keep as it was").performClick()
            waitForIdle()
            app.player.state.value = PlayerState(PlayerStatus.PLAYING, 91_000, 180_000, 1f, null)
            until("line 30, which is played") { inSight().any { it.first.endsWith(" 30") } }
            app.player.state.value = PlayerState(PlayerStatus.PLAYING, 1_000, 180_000, 1f, null)
            until("line 0 again") { inSight().any { it.first.endsWith(" 0") } }
            onNode(list).performTouchInput { repeat(3) { swipeUp() } }
            until("the way back") { count("Back to current line") == 1 }
            waitForIdle()
            val calls = app.player.calls.toList()
            val first = inSight().first().first
            for (width in listOf(752, 360)) {
                app.window(width)
                waitForIdle()
                mainClock.advanceTimeBy(1_000)
                assertEquals(1, count("Back to current line"), "$width: it does not go after the line again by itself")
                assertEquals(first, inSight().first().first, "$width: the first line in sight")
                back++
            }
            onNode(hasText("Back to current line") and hasClickAction()).performClick()
            until("the line played") { inSight().any { it.first.endsWith(" 0") } }
            app.window(752)
            waitForIdle()
            mainClock.advanceTimeBy(1_000)
            assertEquals(0, count("Back to current line"), "it still follows")
            assertEquals(calls, app.player.calls.toList(), "the player")
            back++
        }
        println("PROOF M-10: on the Mac $draft foldings between 360 and 752 dp with a draft and the find bar open and $back away from the line played or after it: text, match and following kept, the list moved by 0 px, 0 calls to the player; the phone's keyboard is for the Fold pass=fold")
    }

    /**
     * M-11, what can be counted and needs no clock: a list of thirty hours looks at the lines near what it shows, on opening and on
     * a jump to its end. The times of D-15 are taken by `TranscriptBudgetTest` and on the phone: `pass=fold`.
     */
    @Test
    fun longListLooksAtWhatItShows() {
        val asked: MutableSet<Int> = java.util.concurrent.ConcurrentHashMap.newKeySet()
        val all = SeededTranscript.lines().mapIndexed { i, l -> TranscriptLine(i + 1L, l.startMs, l.endMs, "s1", l.text, edited = false) }
        val lines = object : AbstractList<TranscriptLine>() {
            override val size get() = all.size
            override fun get(index: Int) = all[index].also { asked += index }
        }
        val s = PhaseScreen(lines)
        inFrame(720, 900, content = { s.Detail(720, 900) }) {
            waitForIdle()
            val opened = asked.size
            asked.clear()
            onNode(hasScrollToIndexAction()).performScrollToIndex(all.size) // the title is item 0
            waitForIdle()
            onNode(hasText(all.last().text) and hasClickAction()).assertExists()
            val jumped = asked.size
            assertTrue(opened in 1..999 && jumped in 1..999, "$opened lines were looked at on opening and $jumped on a jump, of ${all.size}")
            println("PROOF M-11: of ${all.size} lines $opened were looked at on opening and $jumped on a jump to the last; no time was taken here, the times of D-15 are for TranscriptBudgetTest and the Fold pass=fold")
        }
    }

    private companion object {
        const val SHORT_NAME = "Al"
        const val LONG_NAME = "Sample Speaker With Forty Letters In All"
        const val LONG_TITLE = "Weekly planning call with the site team and the client"
        val WIDTHS = listOf(360, 400, 752, 840, 1200) // 360 and 752: the Fold's cover and inner screens as measured
        const val HEIGHT = 900
        const val COMPACT = 600 // UI-SPEC: compact below 600 dp
        const val FRAME = "render-frame"
        const val MIXED_TITLE = "मीटिंग notes — क्लाइंट call"
        const val MIXED_HEADING = "मीटिंग notes — क्लाइंट call के बाद follow-up: बजट, timeline और अगले कदम पर विस्तार से चर्चा"

        // ponytail: Gradle runs jvmTest with the module dir as working dir, so this is shared/build/renders.
        val RENDERS = File("build/renders")
    }
}
