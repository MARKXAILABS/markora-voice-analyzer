package com.markxailabs.markora.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.app.AlertKind
import com.markxailabs.markora.app.AppAlert
import com.markxailabs.markora.app.Backlog
import com.markxailabs.markora.app.NoKeyNote
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.library.LibraryQuery
import com.markxailabs.markora.transcript.TranscriptState
import com.markxailabs.markora.transcript.transcriptStateWord
import com.markxailabs.markora.ui.alerts.ALERT_BANNER_TAG
import com.markxailabs.markora.ui.alerts.AlertBanners
import com.markxailabs.markora.ui.alerts.alertCopy
import com.markxailabs.markora.ui.library.FilterPanel
import com.markxailabs.markora.ui.library.RecordingRow
import com.markxailabs.markora.ui.settings.AccountRow
import com.markxailabs.markora.ui.settings.AccountState
import com.markxailabs.markora.ui.settings.SettingsActions
import com.markxailabs.markora.ui.settings.SettingsScreen
import com.markxailabs.markora.ui.settings.SettingsUiState
import com.markxailabs.markora.ui.settings.TRANSCRIBE_SWITCH_TAG
import com.markxailabs.markora.ui.transcript.CardState
import com.markxailabs.markora.ui.transcript.Hold
import com.markxailabs.markora.ui.transcript.RunFault
import com.markxailabs.markora.ui.transcript.TRANSCRIPT_CARD_TAG
import com.markxailabs.markora.ui.transcript.TranscriptCardModel
import com.markxailabs.markora.ui.transcript.TranscriptNotice
import com.markxailabs.markora.ui.transcript.TranscriptUi
import com.markxailabs.markora.vault.VaultState
import org.junit.AfterClass
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What is on the screen, asked of its pixels and not of the colours it was given: M-02, M-03, M-04, M-07. */
@OptIn(ExperimentalTestApi::class)
class RenderedContrastTest {
    private class Measured(val what: String, val ratio: Double)

    private fun SemanticsNodeInteraction.layout(): TextLayoutResult =
        mutableListOf<TextLayoutResult>().also { fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(it) }.single()

    /** M-02's rule: the darkest 3% against the ground, which the 80th percentile is part of; in a dark theme the other way round. */
    private fun PixelMap.contrast(lightOnDark: Boolean, area: Rect = Rect(0f, 0f, width.toFloat(), height.toFloat())): Double {
        val tones = buildList { for (y in area.top.toInt() until area.bottom.toInt()) for (x in area.left.toInt() until area.right.toInt()) add(this@contrast[x, y].luminance().toDouble()) }
            .let { if (lightOnDark) it.sortedDescending() else it.sorted() }
        val (ink, ground) = tones[tones.size * 3 / 100] to tones[tones.size * 80 / 100]
        return (maxOf(ink, ground) + 0.05) / (minOf(ink, ground) + 0.05)
    }

    /** Every text on [node]'s part of the screen, or only those [of] it. [inverse]: it stands on the inverse ground of a snackbar. */
    private fun ComposeUiTest.texts(into: MutableList<Measured>, what: String, dark: Boolean, within: SemanticsMatcher, inverse: Boolean = false) {
        val found = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult) and (within or hasAnyAncestor(within)), useUnmergedTree = true)
        val n = found.fetchSemanticsNodes().size
        assertTrue(n > 0, "$what: nothing to measure")
        repeat(n) { i ->
            val node = found[i]
            val info = node.fetchSemanticsNode()
            if (!info.layoutInfo.isPlaced || info.boundsInRoot.isEmpty || node.layout().layoutInput.text.isBlank()) return@repeat
            into += Measured("$what '${node.layout().layoutInput.text.text.take(30)}' ${if (dark) "dark" else "light"}", node.captureToImage().toPixelMap().contrast(dark != inverse))
        }
    }

    /** Every surface of the phase that has words, [measure]d in both themes. */
    private fun everywhere(measure: ComposeUiTest.(what: String, dark: Boolean, within: SemanticsMatcher, inverse: Boolean) -> Unit) {
        val whole = isRoot()
        for (dark in listOf(false, true)) {
            // Badges, all seventeen of them, as a row and as the detail draw them.
            val rows = VaultState.entries.map { PhaseScreen.recordingRow().copy(vaultState = it, progressPct = 42, transcriptState = null) } +
                TranscriptState.entries.map { PhaseScreen.recordingRow().copy(transcriptState = it, transcriptPct = 40) }
            inFrame(400, 2_400, dark = dark, content = { Surface { Column { for (r in rows) RecordingRow(r, selected = false, onClick = {}, onRetry = {}) } } }) { measure("row", dark, whole, false) }

            val lines = PhaseScreen.mixedLines(12)
            val s = PhaseScreen(lines).apply { current = 1 }
            inFrame(400, 3_000, dark = dark, content = { s.Detail(400, 3_000) }) { measure("detail", dark, whole, false) }

            s.search("Hello")
            s.edit(lines[1], failed = true)
            s.notices.trySend(TranscriptNotice("Line saved.", "act"))
            inFrame(400, 3_000, dark = dark, content = { s.Detail(400, 3_000) }) {
                waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Line saved.")).fetchSemanticsNodes().isNotEmpty() }
                mainClock.advanceTimeBy(500) // it has come up whole
                for (part in listOf("Find", "1 of 3", "Whole words", "Replace", "Replace all 3", "Couldn't save. Your text is still here; try again.", "Save", "Keep as it was", "Skip silence")) measure("with find and editor", dark, hasText(part), false)
                for (part in listOf("Line saved.", "Undo")) measure("snackbar", dark, hasText(part), true)
            }

            for (state in cards) for (again in listOf(false, true)) {
                val c = PhaseScreen(if (again) lines.take(2) else emptyList()).apply { card = TranscriptCardModel(state, "run", 3, 8); if (!again) ui = TranscriptUi.Empty }
                inFrame(400, 1_400, dark = dark, content = { c.Detail(400, 1_400) }) { measure("${state::class.simpleName}${if (again) " again" else ""}", dark, hasTestTag(TRANSCRIPT_CARD_TAG), false) }
            }

            for (kind in AlertKind.entries) {
                val alert = AppAlert(kind, 2, 1, NoKeyNote.ON_HOLD, Backlog(listOf("a"), 60_000, 60_000, 0))
                inFrame(400, 600, dark = dark, content = { AlertBanners(listOf(alert), { {} }, compact = true) }) { measure("$kind", dark, hasTestTag(ALERT_BANNER_TAG), false) }
            }
            for (on in listOf(false, true)) inFrame(400, 1_600, dark = dark, content = { SettingsScreen(settings.copy(transcribesNew = on), SettingsActions()) }) {
                measure("settings", dark, whole, false)
            }
        }
    }

    private val cards = listOf(
        CardState.NotTranscribed(600_000, "about US$0.05"), CardState.Queued(), CardState.Transcribing, CardState.OnHold(Hold.NO_CREDIT), CardState.Failed(RunFault.PROVIDER, "about US$0.05"),
        CardState.AnswerLost("about US$0.05", 4, "about US$0.05"),
    )
    private val settings = SettingsUiState(AccountRow(AccountState.CONNECTED), emptyList(), isMac = true, nowMs = 1)

    /** M-02: badge words, line text, time, "Edited", speaker label, card and banner text; and the words of every other surface this phase added. */
    @Test
    fun textAtLeast45() {
        val all = mutableListOf<Measured>()
        everywhere { what, dark, within, inverse -> texts(all, what, dark, within, inverse) }
        for (must in TranscriptState.entries.map { transcriptStateWord(it, 40) } + listOf("Hello there", "0:08", "Edited", "Speaker 1", "Text removed", "Safe", "about US", "Transcripts are on hold", "Undo")) {
            assertEquals(2, all.filter { must in it.what }.map { it.what.endsWith(" dark") }.distinct().size, "'$must' was not measured in both themes")
        }
        val misses = all.filter { it.ratio < 4.5 }
        assertTrue(misses.isEmpty(), "under 4.5:1: " + misses.joinToString("\n") { "${it.what}: %.2f".format(it.ratio) })
        contrast.took("text", "%d texts, lowest %.2f:1 of 4.5".format(all.size, all.minOf { it.ratio }))
    }

    /** M-02: badge glyphs, rail, find underline and box, chip and button borders, switch outline and thumb. */
    @Test
    fun marksAtLeast30() {
        val all = mutableListOf<Measured>()
        fun ComposeUiTest.mark(what: String, dark: Boolean, area: Rect) {
            assertTrue(area.width >= 2 && area.height >= 2, "$what: $area")
            all += Measured("$what ${if (dark) "dark" else "light"}", onAllNodes(isRoot())[0].captureToImage().toPixelMap().contrast(dark, area))
        }
        // The upper edge of what has a border, at its middle: one pixel of it among nine of what it has to stand off from.
        fun ComposeUiTest.borders(what: String, dark: Boolean, of: SemanticsMatcher) {
            val found = onAllNodes(hasClickAction() and hasText("", substring = true) and !hasSetTextAction() and of).fetchSemanticsNodes().filter { it.layoutInfo.isPlaced && !it.boundsInRoot.isEmpty }
            assertTrue(found.isNotEmpty(), "$what: no button")
            for (n in found) {
                val b = n.boundsInRoot
                val drawn = Rect(b.center.x - 8, b.top - 2, b.center.x + 8, b.top + 6)
                mark("$what '${n.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }?.take(30)}'", dark, drawn)
            }
        }
        for (dark in listOf(false, true)) {
            val rows = VaultState.entries.map { PhaseScreen.recordingRow().copy(vaultState = it, progressPct = 42, transcriptState = null) } +
                TranscriptState.entries.map { PhaseScreen.recordingRow().copy(vaultState = VaultState.SAFE, transcriptState = it, transcriptPct = 40) }
            inFrame(400, 2_400, dark = dark, content = { Surface { Column { for (r in rows) RecordingRow(r, selected = false, onClick = {}, onRetry = {}) } } }) {
                val badges = onAllNodes(hasTestTag(STATE_BADGE_TAG), useUnmergedTree = true).fetchSemanticsNodes()
                assertEquals(rows.size + TranscriptState.entries.size, badges.size)
                for (b in badges) b.boundsInRoot.let { mark("glyph ${b.config[SemanticsProperties.ContentDescription]}", dark, Rect(it.left, it.center.y - 8, it.left + 16, it.center.y + 8)) }
            }

            val s = PhaseScreen(PhaseScreen.mixedLines(12)).apply { current = 1; skipSilence = dark; search("Hello") }
            inFrame(720, 2_400, dark = dark, content = { s.Detail(720, 2_400) }) {
                val line = onNode(hasText(s.lines[1].text) and hasClickAction()).box()
                mark("rail", dark, Rect(line.left, line.top + 4, line.left + 12, line.bottom - 4))
                // The match on "0" is boxed, the other one underlined: a strip over its lower edge, and one over the box's side.
                for ((i, name) in listOf(0 to "find box", 5 to "find underline")) {
                    val text = onNode(hasText(s.lines[i].text), useUnmergedTree = true)
                    val word = text.layout().getPathForRange(0, 5).getBounds().translate(text.box().left, text.box().top)
                    val area = if (i == 0) Rect(word.left - 6, text.box().top + 2, word.left, text.box().top + 20) else Rect(word.left + 2, text.box().bottom - 1, word.right - 2, text.box().bottom + 5)
                    mark(name, dark, area)
                }
                borders("detail", dark, !hasAnyAncestor(androidx.compose.ui.test.hasScrollToIndexAction()))
                s.find.value = null
                s.edit(s.lines[0])
                waitForIdle()
                borders("editor", dark, hasText("Save") or hasText("Keep as it was"))
            }
            for (state in cards.filter { TranscriptCardModel(it, "run").act != null }) {
                val c = PhaseScreen(emptyList()).apply { card = TranscriptCardModel(state, "run", 3, 8); ui = TranscriptUi.Empty }
                inFrame(400, 1_400, dark = dark, content = { c.Detail(400, 1_400) }) { borders("card", dark, hasAnyAncestor(hasTestTag(TRANSCRIPT_CARD_TAG))) }
            }
            for (kind in AlertKind.entries) {
                val alert = AppAlert(kind, 2, 1, NoKeyNote.ON_HOLD, Backlog(listOf("a"), 60_000, 60_000, 0))
                if (alertCopy(alert).actions.isNotEmpty()) inFrame(400, 600, dark = dark, content = { AlertBanners(listOf(alert), { {} }, compact = true) }) {
                    borders("$kind", dark, hasAnyAncestor(hasTestTag(ALERT_BANNER_TAG)))
                }
            }
            inFrame(400, 1_600, dark = dark, content = { Surface { FilterPanel(LibraryQuery(sources = setOf(SourceKind.PLAUD)), {}) } }) {
                borders("chosen chip", dark, isSelected() and hasText("Plaud"))
                borders("chip", dark, hasText(TRANSCRIPT_FAILED))
            }
            for (on in listOf(false, true)) inFrame(400, 1_600, dark = dark, content = { SettingsScreen(settings.copy(transcribesNew = on), SettingsActions()) }) {
                val b = onAllNodes(hasTestTag(TRANSCRIBE_SWITCH_TAG), useUnmergedTree = true).fetchSemanticsNodes().single().boundsInRoot
                mark("switch outline on=$on", dark, Rect(b.center.x - 4, b.top - 4, b.center.x + 4, b.top + 6))
                // The thumb against the track around it. On, it is the light one of the two, so the strip starts at the track.
                val (left, right) = if (on) b.right - 32 to b.right - 24 else b.left + 2 to b.left + 14
                mark("switch thumb on=$on", dark != on, Rect(left, b.center.y - 4, right, b.center.y + 4))
            }
        }
        for (must in listOf("glyph", "rail", "find box", "find underline", "Skip silence", "Whole words", "chosen chip", "chip", "Replace", "Save", "card", "switch outline on=true", "switch outline on=false", "switch thumb on=true", "switch thumb on=false")) {
            assertTrue(all.any { must in it.what }, "'$must' was not measured")
        }
        val misses = all.filter { it.ratio < 3.0 }
        assertTrue(misses.isEmpty(), "under 3:1: " + misses.joinToString("\n") { "${it.what}: %.2f".format(it.ratio) })
        contrast.took("marks", "%d marks, lowest %.2f:1 of 3".format(all.size, all.minOf { it.ratio }))
    }

    // ---- M-03 -----------------------------------------------------------------------------------------------

    /** Where every text of the detail and every control of the player stands, and where its rows break. */
    private fun ComposeUiTest.places(): List<List<Float>> {
        val texts = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
        // What keeps its room without being drawn has no place to compare. The chip's own label turns to weight 600 within
        // the room the chip keeps for it (S-3), so of the chip it is the box that is compared, below.
        val of = texts.fetchSemanticsNodes().indices.filter { texts[it].fetchSemanticsNode().layoutInfo.isPlaced && texts[it].layout().layoutInput.text.text != "Skip silence" }.map { i ->
            val l = texts[i].layout()
            texts[i].box().let { listOf(it.left, it.top, it.right, it.bottom) } + (0 until l.lineCount).flatMap { row -> listOf(l.getLineEnd(row).toFloat(), l.getLineRight(row), l.getLineBaseline(row)) }
        }
        return of + onAllNodes(hasClickAction()).fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }.map { n -> n.boundsInRoot.let { listOf(it.left, it.top, it.right, it.bottom) } }
    }

    /** M-03: the rail, the marks of the find bar and "Skip silence" are drawn over what is there. Nothing gives way to them. */
    @Test
    fun marksMoveNothing() {
        var most = 0f
        var looks = 0
        inBothLetters { wide ->
            for ((width, scale) in listOf(280 to 1f, 360 to 1.3f, 720 to 1f)) {
                val s = PhaseScreen(PhaseScreen.mixedLines(10)).apply { search("no such word") }
                inFrame(width, 6_000, scale, wide = wide, content = { s.Detail(width, 6_000) }) {
                    fun compare(what: String, before: List<List<Float>>) {
                        waitForIdle()
                        val after = places()
                        assertEquals(before.map { it.size }, after.map { it.size }, "$width x$scale: $what changed what is there")
                        val moved = before.zip(after).maxOf { (a, b) -> a.zip(b).maxOf { (x, y) -> abs(x - y) } }
                        assertEquals(0f, moved, "$width x$scale: $what moved something")
                        most = maxOf(most, moved)
                        looks++
                    }
                    val still = places()
                    for (line in listOf(0, 1, 4)) { s.current = line; compare("the rail on line $line", still) }
                    s.skipSilence = true
                    compare("Skip silence", still)
                    s.search("the") // the bar itself says and offers more now, so only the lines are compared: with the marks and without
                    waitForIdle()
                    val matches = s.find.value!!.found!!.matches.size
                    assertTrue(matches > 2, "control: $matches matches")
                    for (at in listOf(1, matches - 1)) {
                        s.find.value = s.find.value!!.copy(at = at)
                        waitForIdle()
                        compareLines(s, "$width x$scale: match $at of $matches") { most = maxOf(most, it); looks++ }
                    }
                }
            }
        }
        println("PROOF M-03: $looks comparisons with the rail, the find marks and Skip silence on and off, most that anything moved: $most px pass=yes")
    }

    private fun ComposeUiTest.lineTexts(s: PhaseScreen) = s.lines.filter { it.text.isNotBlank() }.map { line -> onNode(hasText(line.text), useUnmergedTree = true).let { t -> t.box() to t.layout().lineCount } }

    private fun ComposeUiTest.compareLines(s: PhaseScreen, what: String, tell: (Float) -> Unit) {
        val marked = lineTexts(s)
        val open = s.find.value!!
        s.find.value = open.copy(found = null)
        waitForIdle()
        val plain = lineTexts(s)
        s.find.value = open
        waitForIdle()
        val moved = marked.zip(plain).maxOf { (a, b) -> if (a.second != b.second) Float.MAX_VALUE else maxOf(abs(a.first.left - b.first.left), abs(a.first.top - b.first.top), abs(a.first.right - b.first.right), abs(a.first.bottom - b.first.bottom)) }
        assertEquals(0f, moved, "$what moved a line")
        tell(moved)
    }

    // ---- M-04 -----------------------------------------------------------------------------------------------

    /** How many pixels of [c] there are from each edge inwards, at the middle of that edge: left, top, right, bottom. */
    private fun PixelMap.edges(c: Color) = listOf(
        (0 until width).takeWhile { this[it, height / 2] == c }.size, (0 until height).takeWhile { this[width / 2, it] == c }.size,
        (0 until width).takeWhile { this[width - 1 - it, height / 2] == c }.size, (0 until height).takeWhile { this[width / 2, height - 1 - it] == c }.size,
    )

    /** M-04: the open recording, the line being played, and that line with the keyboard's focus, in one frame. */
    @Test
    fun threeMarks() {
        var said = ""
        for (dark in listOf(false, true)) {
            val (a, b) = List(2) { PhaseScreen(listOf(PhaseScreen.line(1, TranscriptListUiTest.ENGLISH))).apply { current = 0 } }
            inFrame(400, 1_800, dark = dark, content = {
                Column {
                    Box(Modifier.testTag("row")) { RecordingRow(a.row, selected = true, onClick = {}, onRetry = {}) }
                    Box(Modifier.testTag("played")) { a.Detail(400, 800) }
                    Box(Modifier.testTag("focused")) { b.Detail(400, 800) }
                }
            }) {
                fun line(place: String) = onNode(hasText(TranscriptListUiTest.ENGLISH) and hasClickAction() and hasAnyAncestor(hasTestTag(place)))
                repeat(40) { if (onAllNodes(androidx.compose.ui.test.isFocused() and hasText(TranscriptListUiTest.ENGLISH) and hasAnyAncestor(hasTestTag("focused"))).fetchSemanticsNodes().isEmpty()) onAllNodes(isRoot())[0].performKeyInput { pressKey(Key.Tab) } } // a hint beside a button is a root too
                waitForIdle()
                line("focused").assertIsFocused()
                val rail = (if (dark) DarkColors else LightColors).primary
                val marks = listOf(onNode(hasClickAction() and hasAnyAncestor(hasTestTag("row"))), line("played"), line("focused")).map { it.captureToImage().toPixelMap().edges(rail) }
                assertEquals(listOf(listOf(2, 0, 0, 0), listOf(4, 0, 0, 0), listOf(4, 2, 2, 2)), marks, "dark=$dark: left, top, right, bottom")
                said = "open recording ${marks[0][0]} dp, line being played ${marks[1][0]} dp, with focus ${marks[2][0]} dp and a ring of ${marks[2].drop(1)} dp at the other sides"
            }
        }
        println("PROOF M-04: $said, both themes pass=yes")
    }

    // ---- M-07 -----------------------------------------------------------------------------------------------

    /** M-07, in this Mac's letters: what the list draws of a Hindi line is what is drawn where nothing can clip it, and no mark lies on a letter. */
    @Test
    fun hindiLettersWhole() {
        var letters = 0
        var different = 0
        var underlined = 0
        var struck = 0
        val deep = TranscriptListUiTest.HINDI + " " + List(4) { "पूरे हुए दृष्टि ड्रू ट्रू द्रू ट्ठू ऊँ रें कू" }.joinToString(" ")
        inBothLetters { wide ->
            for (scale in listOf(1f, 1.3f, 2f)) for (width in listOf(280, 360)) {
                val s = PhaseScreen(listOf(PhaseScreen.line(1, "क"), PhaseScreen.line(2, deep), PhaseScreen.line(3, "तीन")))
                var style by mutableStateOf<TextStyle?>(null)
                inFrame(width, 9_000, scale, wide = wide, content = {
                    Column(Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow)) {
                        s.Detail(width, 5_000)
                        style?.let { Text(deep, Modifier.padding(horizontal = 16.dp, vertical = 40.dp).width((width - 32).dp).testTag("free"), style = it) }
                    }
                }) {
                    s.find.value = com.markxailabs.markora.ui.transcript.FindUi()
                    val drawn = onNode(hasText(deep) and !hasTestTag("free"), useUnmergedTree = true)
                    assertTrue(drawn.layout().lineCount > 4, "the line wraps")
                    style = drawn.layout().layoutInput.style
                    waitForIdle()
                    val (list, free) = drawn.box() to onNode(hasTestTag("free"), useUnmergedTree = true).box()
                    assertEquals(list.size, free.size, "$width x$scale: the same text")
                    val ground = LightColors.surfaceContainerLow
                    val plain = onRoot().captureToImage().toPixelMap()
                    val room = -4 until list.height.toInt() + 4
                    for (y in room) for (x in 0 until width) {
                        val whole = plain[x, free.top.toInt() + y]
                        if (whole != ground) letters++
                        if (whole != plain[x, list.top.toInt() + y]) different++
                    }
                    for (query in listOf("क", "प", "ू")) {
                        s.search(query)
                        s.find.value = s.find.value!!.copy(at = -1) // all of them underlined
                        waitForIdle()
                        // The bar offers more with a match, in the place it kept for it, so the line stays where it was.
                        assertEquals(list, drawn.box())
                        val marked = onRoot().captureToImage().toPixelMap()
                        for (y in room) for (x in 0 until width) {
                            val (before, after) = plain[x, list.top.toInt() + y] to marked[x, list.top.toInt() + y]
                            if (before != after) { if (before == ground) underlined++ else struck++ }
                        }
                    }
                }
            }
        }
        assertTrue(letters > 1_000 && underlined > 1_000, "control: $letters pixels of letters, $underlined of lines under them")
        assertEquals(0 to 0, different to struck, "pixels of a letter that are not as in the free text, and that a mark lies on")
        println("PROOF M-07: the Mac's letters only, Android is not measured: $letters letter pixels, $different different from the unclipped text, $struck touched by $underlined pixels of underline pass=yes")
    }

    companion object {
        private const val TRANSCRIPT_FAILED = "Transcript failed"
        private val contrast = Proof("M-02", "text", "marks")

        @AfterClass
        @JvmStatic
        fun say() = contrast.say()
    }
}
