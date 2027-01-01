package com.markxailabs.markora.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.app.TranscriptController
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.db.openVaultDatabase
import com.markxailabs.markora.fakes.SeededTranscript
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.fakes.fixed
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.transcribe.TranscribeRequests
import com.markxailabs.markora.transcript.findAll
import com.markxailabs.markora.ui.TranscriptEditUiTest.Companion.REFUSED
import com.markxailabs.markora.ui.TranscriptEditUiTest.Companion.SNACKBAR_MS
import com.markxailabs.markora.ui.detail.DetailActions
import com.markxailabs.markora.ui.detail.RecordingDetail
import com.markxailabs.markora.ui.library.LocalDateText
import com.markxailabs.markora.ui.library.RecordingRowModel
import com.markxailabs.markora.ui.shell.SystemDateText
import com.markxailabs.markora.ui.transcript.FindUi
import com.markxailabs.markora.ui.transcript.FollowState
import com.markxailabs.markora.ui.transcript.Found
import com.markxailabs.markora.ui.transcript.LineDraft
import com.markxailabs.markora.ui.transcript.SpeakerLabel
import com.markxailabs.markora.ui.transcript.TranscriptActions
import com.markxailabs.markora.ui.transcript.TranscriptLine
import com.markxailabs.markora.ui.transcript.TranscriptUi
import com.markxailabs.markora.ui.transcript.rememberFollowState
import com.markxailabs.markora.vault.VaultState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** One word heard wrong is right everywhere after two taps, and one Undo takes it back (D-16, UI-SPEC Surface 3, E9). */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class FindReplaceUiTest {
    private val app = TranscriptEditUiTest()

    /** 41 lines with one "ana" each, and two without. */
    private val many = List(43) { i -> (if (i == 1 || i == 30) "line $i nobody" else "line $i ana") to "s1" }

    private fun SemanticsNodeInteraction.box(): Rect = getUnclippedBoundsInRoot().let { Rect(it.left.value, it.top.value, it.right.value, it.bottom.value) }
    private fun SemanticsNodeInteraction.layout(): TextLayoutResult =
        mutableListOf<TextLayoutResult>().also { fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(it) }.single()

    private fun ComposeUiTest.find() = onNode(hasSetTextAction() and hasText("Find"))
    private fun ComposeUiTest.by() = onNode(hasSetTextAction() and hasText("Replace with (empty removes the word)"))
    private fun ComposeUiTest.has(button: String) = onAllNodes(hasClickAction() and (hasText(button) or hasContentDescription(button))).fetchSemanticsNodes().isNotEmpty()
    private fun ComposeUiTest.press(button: String) = onNode(hasClickAction() and (hasText(button) or hasContentDescription(button))).performClick()
    private fun ComposeUiTest.waitFor(what: String, check: () -> Boolean) = with(app) { until(what, check) }
    private fun ComposeUiTest.says(count: String) = with(app) { until("'$count'") { count(count) == 1 } }
    private val lines = hasScrollToIndexAction() and !hasTestTag("library-list")
    private fun ComposeUiTest.list() = onNode(lines).box()

    private fun ComposeUiTest.openFind() {
        onNodeWithContentDescription("Recording options").performClick()
        onNode(hasText("Find and replace") and hasAnyAncestor(isPopup())).performClick()
        waitForIdle()
        find().assertIsFocused()
    }

    private fun ComposeUiTest.openFind(query: String, count: String, by: String = "") {
        openFind()
        find().performTextInput(query)
        says(count)
        if (by.isNotEmpty()) by().performTextInput(by)
        waitForIdle()
    }

    /** The bar leaves less of the list on the screen than the other one did, so line [i] is brought there first. */
    private fun ComposeUiTest.openEditor(i: Int, line: String) {
        onNode(lines).performScrollToIndex(1 + i)
        waitForIdle()
        with(app) { choose(line, "Edit") }
        with(app) { until("the editor") { onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size == 3 } }
    }

    // ---- what the bar says ---------------------------------------------------------------------------------

    /** E9-populated: from the last match to the first and back, and nothing moves under the pointer. */
    @Test
    fun countAndWrap() {
        for (width in listOf(360, 1000, 1390)) app.shell(mac = width > 360, width = width, lines = many) {
            openFind("ana", "1 of 41")
            fun places() = listOf("Previous match", "Next match", "Whole words").map { onNode(hasClickAction() and (hasText(it) or hasContentDescription(it))).box() }
            val before = places()
            press("Next match")
            press("Next match")
            says("3 of 41")
            assertEquals(before, places(), "$width")
            repeat(3) { press("Previous match") }
            says("41 of 41")
            assertEquals(before, places(), "$width")
            with(app) { until("the last line") { count("line 42 ana") == 1 } }
            press("Next match")
            says("1 of 41")
            with(app) { until("the first line") { count("line 0 ana") == 1 } }
            find().performImeAction()
            says("2 of 41")
        }
    }

    /** E9-zero: what cannot be done is not drawn, and its row stays as high as it was. */
    @Test
    fun noMatches() {
        for (width in listOf(360, 1390)) app.shell(mac = width > 360, width = width, lines = many) {
            openFind("ana", "1 of 41")
            val top = list().top
            val place = onNodeWithText("Whole words").box()
            for (button in MATCH_BUTTONS) assertTrue(has(button), button)
            find().performTextReplacement("nowhere")
            says("No matches")
            waitForIdle()
            for (button in MATCH_BUTTONS + "Replace all 0") assertTrue(!has(button), "$width: $button")
            assertEquals(top to place, list().top to onNodeWithText("Whole words").box(), "$width: nothing moves")
        }
    }

    /** E9-empty: no count, no button for a match, and the same height. */
    @Test
    fun emptyQuery() {
        for (width in listOf(360, 1390)) app.shell(mac = width > 360, width = width, lines = many) { app ->
            openFind()
            fun nothing(what: String) {
                for (button in MATCH_BUTTONS + "Replace all 0") assertTrue(!has(button), "$width $what: $button")
                val texts = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()
                    .flatMap { it.config[SemanticsProperties.Text] }.map { it.text }
                assertTrue(texts.none { it == "No matches" || Regex("""\d+ of \d+""").matches(it) }, "$width $what: $texts")
            }
            nothing("at first")
            find().performKeyInput { repeat(if (width == 360) 2 else 1) { pressKey(Key.Tab) } } // past the cross, where that ends the first row
            onNodeWithText("Whole words").assertIsFocused() // and none of them is reached with Tab
            find().requestFocus()
            assertTrue(!has("Back") && !has("Recording options"), "$width: the bar takes the place of the other one")
            val top = list().top
            find().performTextInput("ana")
            says("1 of 41")
            assertEquals(top, list().top, "$width")
            find().performTextReplacement("दूसरे") // higher than Latin letters
            says("No matches")
            assertEquals(top, list().top, "$width Hindi")
            find().performTextClearance()
            waitForIdle()
            nothing("cleared")
            assertEquals(top, list().top, "$width")
            assertNull(assertNotNull(app.graph.transcript.actions.find.value).found)
            press("Close find")
            waitForIdle()
            assertTrue(has("Recording options"), "$width: the other one is back")
        }
    }

    // ---- replacing -----------------------------------------------------------------------------------------

    @Test
    fun replaceOneMovesOn() = app.shell(lines = listOf("ana and ana" to "s1", "the next budget" to "s1", "ana, ana" to "s1")) { app ->
        // What takes its place holds the word again: it is not met a second time.
        openFind("ana", "1 of 4", by = "ana maria")
        press("Replace")
        says("2 of 4")
        assertEquals(listOf("ana maria and ana", "the next budget", "ana, ana"), app.stored())
        press("Replace")
        says("3 of 4")
        assertEquals(listOf("ana maria and ana maria", "the next budget", "ana, ana"), app.stored())
        by().performTextClearance()
        press("Replace")
        says("3 of 3")
        assertEquals(", ana", app.stored()[2], "an empty field takes the word away")
        press("Replace")
        says("1 of 2")
        assertEquals(",", app.stored()[2])
    }

    /** One word, 41 places, one tap, and the app says how many. */
    @Test
    fun replaceAllFortyOne() = app.shell(lines = many) { app ->
        openFind("ana", "1 of 41", by = "Anna")
        press("Replace all 41")
        says("Replaced 41 matches.")
        says("No matches")
        assertEquals(many.map { it.first.replace("ana", "Anna") }, app.stored())
        assertEquals(1, app.edits().map { it.hlc }.distinct().size, "it is one act")
    }

    @Test
    fun undoRestoresAll() = app.shell(lines = many) { app ->
        openFind("ana", "1 of 41", by = "Ben")
        press("Replace all 41")
        says("No matches")
        says("Replaced 41 matches.")
        press("Undo")
        says("1 of 41")
        assertEquals(many.map { it.first }, app.stored())
    }

    @Test
    fun oneMatchSingular() = app.shell { app ->
        openFind("ana", "1 of 1", by = "Anna")
        press("Replace all 1")
        says("Replaced 1 match.")
        assertEquals("we met Anna", app.stored()[0])
    }

    /** The prohibition of the plan: what changes is what was counted. Anything else is counted again, and seen first. */
    @Test
    fun countIsWhatChanges() = app.shell(lines = listOf("ana one" to "s1", "ana two" to "s1", "three" to "s1", "ana four" to "s1")) { app ->
        val transcript = app.graph.transcript
        val lines = (transcript.ui.value as TranscriptUi.Loaded).lines
        /** Another save of [text] is under way when the user taps [button]. */
        fun meanwhile(line: Int, text: String, button: String) {
            val disk = CompletableDeferred<Unit>()
            transcript.stampWith { disk.await(); app.graph.nextHlc() }
            val save = CoroutineScope(SupervisorJob()).launch { transcript.saveLine(lines[line].id, text) }
            Thread.sleep(100) // the save has the transcript to itself by now
            press(button)
            waitForIdle()
            disk.complete(Unit)
            waitFor("the save") { save.isCompleted }
        }
        openFind("ana", "1 of 3", by = "Anna")

        meanwhile(1, "nobody two", "Replace all 3")
        says("1 of 2")
        assertEquals(listOf("ana one", "nobody two", "three", "ana four"), app.stored(), "the count was not true any more, so nothing was replaced")

        meanwhile(2, "three ana", "Replace all 2")
        says("Replaced 2 matches.")
        says("1 of 1")
        assertEquals(listOf("Anna one", "nobody two", "three ana", "Anna four"), app.stored(), "the third one was never counted, so it is still there to be seen")
    }

    /** What is typed in an open editor is stored first. Where that is refused, nothing else is done either. */
    @Test
    fun draftComesFirst() = app.shell(lines = listOf("ana one" to "s1", "two" to "s1", "ana three" to "s1")) { app ->
        openFind("ana", "1 of 2", by = "Anna")
        openEditor(1, "two")
        val editor = hasSetTextAction() and !hasText("Find") and !hasText("Replace with (empty removes the word)")
        onNode(editor).performTextReplacement("two and a half")
        app.graph.transcript.stampWith { error("a full disk") }
        press("Replace all 2")
        says(REFUSED)
        assertEquals(listOf("ana one", "two", "ana three"), app.stored())
        onNode(editor).assertTextContains("two and a half")

        app.graph.transcript.stampWith(app.graph::nextHlc)
        press("Replace all 2")
        says("Replaced 2 matches.")
        assertEquals(listOf("Anna one", "two and a half", "Anna three"), app.stored())
    }

    /** E9-error: one transaction, so a refused one changes no line. */
    @Test
    fun refusedReplaceAllChangesNothing() = app.shell(lines = many) { app ->
        openFind("ana", "1 of 41", by = "Anna")
        app.graph.transcript.stampWith { error("a full disk") }
        press("Replace all 41")
        says(REFUSED)
        says("1 of 41")
        assertEquals(many.map { it.first }, app.stored())
        assertEquals(emptyList(), app.edits())
        mainClock.advanceTimeBy(SNACKBAR_MS)
        app.graph.transcript.stampWith(app.graph::nextHlc)
        press("Replace all 41")
        says("Replaced 41 matches.")
    }

    // ---- thirty hours --------------------------------------------------------------------------------------

    /** Lines that note which of them were drawn. */
    private class Drawn(private val all: List<TranscriptLine>) : AbstractList<TranscriptLine>() {
        val asked: MutableSet<Int> = ConcurrentHashMap.newKeySet()
        override val size get() = all.size
        override fun get(index: Int) = all[index].also { asked += index }
    }

    /** E9-loading, T-03-21-2: it counts when the typing stops and not at each letter, and meanwhile the bar is there to be used. */
    @Test
    fun searchOver31000Lines() {
        val db = openVaultDatabase(createTempDirectory("find").resolve("seeded.db"))
        runBlocking { SeededTranscript.writeTo(db) }
        val time = StandardTestDispatcher()
        val scope = CoroutineScope(SupervisorJob() + time)
        val searches = CopyOnWriteArrayList<String>()
        val held = CountDownLatch(1)
        val transcript = TranscriptController(
            db, scope, TranscribeRequests(db, TestClock(), "device-1"),
            search = { lines, query, whole -> searches += query; held.await(); findAll(lines, query, whole) },
        ) { _, _, _ -> }
        fun eventually(what: String, check: () -> Boolean) {
            repeat(1_000) {
                time.scheduler.runCurrent()
                if (check()) return
                Thread.sleep(10)
            }
            throw AssertionError("timed out waiting for: $what")
        }
        try {
            transcript.open(SeededTranscript.RECORDING_ID)
            eventually("the lines") { transcript.ui.value is TranscriptUi.Loaded }
            val opened = transcript.ui.value as TranscriptUi.Loaded
            val drawn = Drawn(opened.lines)
            val n = findAll(opened.lines.map { it.text }, "table", wholeWords = false).size
            assertTrue(n > 1_000, "$n matches")
            val ui = opened.copy(lines = drawn)
            runSkikoComposeUiTest(Size(720f, 900f), Density(1f)) {
                detail({ ui }, transcript.actions, 720, 900)
                openFind()
                for (letter in "table") {
                    find().performTextInput("$letter")
                    waitForIdle()
                    time.scheduler.advanceTimeBy(100)
                    time.scheduler.runCurrent()
                }
                assertEquals(emptyList(), searches, "while the user types, nothing is searched")
                time.scheduler.advanceTimeBy(200)
                eventually("the search") { searches.size == 1 }

                by().performTextInput("desk")
                waitForIdle()
                by().assertTextContains("desk")
                assertEquals("desk", transcript.actions.find.value?.by)
                assertTrue(!has("Next match"), "the count comes when it is ready")
                held.countDown()
                eventually("the count") { transcript.actions.find.value?.found != null }
                says("1 of $n")
                assertEquals(listOf("table"), searches, "five letters, one search")

                waitForIdle()
                drawn.asked.clear()
                press("Previous match")
                says("$n of $n")
                val last = transcript.actions.find.value!!.current!!.line
                with(app) { until("the last match") { onAllNodes(hasText(opened.lines[last].text)).fetchSemanticsNodes().isNotEmpty() } }
                waitForIdle()
                assertEquals(0, drawn.asked.count { it in 1_000..last - 1_000 }, "lines on the way were composed")
                assertTrue(drawn.asked.size < 1_000, "${drawn.asked.size} lines were looked at for one jump")
                assertTrue(onAllNodes(hasClickAction() and hasText("Speaker", substring = true)).fetchSemanticsNodes().size < 20)
            }
        } finally {
            val job = scope.coroutineContext[Job]!!.also { scope.cancel() } // a live query must not meet a closed database
            held.countDown()
            eventually("the end of the controller") { job.isCompleted }
            db.close()
        }
    }

    // ---- the marks -----------------------------------------------------------------------------------------

    private val recording = RecordingRowModel("r", "Site visit", 1_764_000_000_000L, 600_000L, SourceKind.PLAUD, VaultState.SAFE, null, remoteGone = false, folderId = null)
    private var follow: FollowState? = null

    /** The whole detail over [actions], without a shell. */
    private fun ComposeUiTest.detail(ui: () -> TranscriptUi, actions: TranscriptActions, width: Int, height: Int, wide: Boolean = false, dark: Boolean = false) = setContent {
        AppTheme(darkTheme = dark) {
            WideLetters(wide) {
                CompositionLocalProvider(LocalDateText provides SystemDateText) {
                    Box(Modifier.requiredSize(width.dp, height.dp)) {
                        RecordingDetail(
                            recording, fixed(PlayerState(PlayerStatus.PAUSED, 0, 600_000, 1.0f, null)), DetailActions(onRename = {}),
                            transcript = ui(), transcriptActions = actions, follow = rememberFollowState("r").also { follow = it },
                        )
                    }
                }
            }
        }
    }

    private fun lines(vararg texts: String) = texts.mapIndexed { i, text -> TranscriptLine(i + 1L, i * 1_000L, i * 1_000L + 900, "s1", text, edited = false) }
    private fun loaded(lines: List<TranscriptLine>) = TranscriptUi.Loaded("r", lines, listOf(SpeakerLabel("s1", "Speaker 1")))
    private fun FindUi.counted(lines: List<TranscriptLine>) = copy(found = Found(query, wholeWords, lines, findAll(lines.map { it.text }, query, wholeWords)))

    /** M-03: a mark is paint behind the letters. No line moves, grows or breaks at another place, whichever match the user is on. */
    @Test
    fun marksMoveNothing() = inBothLetters { wide ->
        val lines = lines("one", TranscriptListUiTest.ENGLISH, TranscriptListUiTest.HINDI, TranscriptListUiTest.MIXED)
        for ((width, scale) in listOf(280 to 1f, 280 to 1.3f, 360 to 1.3f, 720 to 1f)) runSkikoComposeUiTest(Size(width.toFloat(), 5_000f), Density(1f, scale)) {
            val find = MutableStateFlow<FindUi?>(FindUi())
            detail({ loaded(lines) }, TranscriptActions(onGoTo = { _, _ -> }, find = find), width, 5_000, wide)
            waitForIdle()
            fun places() = lines.map { line ->
                val text = onNodeWithText(line.text, useUnmergedTree = true)
                val l = text.layout()
                text.box() to List(l.lineCount) { row -> Triple(l.getLineEnd(row), l.getLineRight(row), l.getLineBaseline(row)) }
            }
            val without = places()
            assertTrue(without.last().second.size > 3, "the lines wrap, or this proves little")
            for (query in listOf("e", "the", "क", "बैठक")) {
                val counted = FindUi(query).counted(lines)
                val matches = counted.found!!.matches
                assertTrue(matches.isNotEmpty(), query)
                for (at in listOf(0, matches.size / 2, matches.size - 1)) {
                    find.value = counted.copy(at = at)
                    waitForIdle()
                    assertEquals(without, places(), "$width x$scale: '$query' $at moved something")
                }
            }
        }
    }

    /** Two shapes, told apart without a colour: a line under the match, and a closed box around the one the user is on. */
    @Test
    fun marksAreTwoShapes() {
        for ((dark, colors) in listOf(false to LightColors, true to DarkColors)) runSkikoComposeUiTest(Size(360f, 900f), Density(1f)) {
            val lines = lines("ana met ana again")
            val find = MutableStateFlow<FindUi?>(FindUi("ana").counted(lines))
            detail({ loaded(lines) }, TranscriptActions(onGoTo = { _, _ -> }, find = find), 360, 900, dark = dark)
            for (at in 0..1) {
                find.value = find.value!!.copy(at = at)
                waitForIdle()
                val text = onNodeWithText(lines[0].text, useUnmergedTree = true)
                val px = onRoot().captureToImage().toPixelMap()
                find.value!!.found!!.matches.forEachIndexed { i, match ->
                    val word = text.layout().getPathForRange(match.start, match.end).getBounds().translate(text.box().left, text.box().top)
                    val (top, bottom) = text.box().top.toInt() to text.box().bottom.toInt() + 1 // on the edge of the row: half below it, for M-07
                    val middle = word.center.x.toInt()
                    fun column(x: Int) = List(bottom - top) { px[x, top + it] }
                    val what = "dark=$dark, on $at, match $i"
                    if (i == at) {
                        val box = (top until bottom).let { rows -> (word.left.toInt() - 4..word.right.toInt() + 4).filter { x -> rows.all { px[x, it] == colors.onSurface } } }
                        assertEquals(4, box.size, "$what: a side of 2 px at each end: $box")
                        assertTrue(box[1] < word.left + 1 && box[2] > word.right - 1, "$what: outside of the letters: $box, $word")
                        for (y in listOf(top, top + 1, bottom - 2, bottom - 1)) for (x in box.first()..box.last()) assertEquals(colors.onSurface, px[x, y], "$what: closed at ($x, $y)")
                    } else {
                        assertEquals(List(2) { colors.outline }, column(middle).takeLast(2), "$what: 2 px on the edge of the row")
                        assertEquals(colors.surfaceContainerLow, column(middle).first(), "$what: and nothing above")
                        assertTrue(px.ofColor(colors.outline, word.left.toInt()..word.right.toInt(), bottom - 1) >= word.width - 1, "$what: as long as the word")
                    }
                }
            }
        }
    }

    private fun PixelMap.ofColor(c: androidx.compose.ui.graphics.Color, xs: IntRange, y: Int) = xs.count { this[it, y] == c }

    /** M-07: the line under a Hindi word touches no letter and no vowel sign, on any row: where there was ink, there is the same ink. */
    @Test
    fun hindiMarksUntouched() = inBothLetters { wide ->
        for (scale in listOf(1f, 1.3f)) for (width in listOf(280, 360)) runSkikoComposeUiTest(Size(width.toFloat(), 3_000f), Density(1f, scale)) {
            val deepest = "पूरे हुए दृष्टि ड्रू ट्रू द्रू ट्ठू ऊँ रें कू" // signs under signs
            val lines = lines("क", TranscriptListUiTest.HINDI + " " + List(6) { deepest }.joinToString(" "))
            val find = MutableStateFlow<FindUi?>(FindUi())
            detail({ loaded(lines) }, TranscriptActions(onGoTo = { _, _ -> }, find = find), width, 3_000, wide)
            waitForIdle()
            val text = onNodeWithText(lines[1].text, useUnmergedTree = true)
            assertTrue(text.layout().lineCount > 6, "the line wraps")
            val rows = text.box().top.toInt() until text.box().bottom.toInt() + 2
            val without = onRoot().captureToImage().toPixelMap()
            val ground = LightColors.surfaceContainerLow
            for (query in listOf("क", "बैठक", "प", "ू", "दूसरे ड्रॉइंग पूरे हुए")) { // a word, and the parts of a syllable that have no place of their own
                find.value = FindUi(query).counted(lines).let { if (query == "क") it else it.copy(at = -1) } // the match the user is on is in the other line
                waitForIdle()
                val with = onRoot().captureToImage().toPixelMap()
                var marks = 0
                for (y in rows) for (x in 0 until without.width) if (with[x, y] != without[x, y]) {
                    marks++
                    assertEquals(ground, without[x, y], "$width x$scale '$query': ink at ($x, $y) was touched")
                    assertEquals(LightColors.outline, with[x, y], "$width x$scale '$query': ($x, $y) is no line under a word")
                }
                assertTrue(marks > 0, "$width x$scale '$query': there are marks to look at")
            }
        }
    }

    /** A vowel sign belongs to its word, so a word does not end before it. */
    @Test
    fun wholeWordsHindi() = app.shell(lines = listOf("यह काम है" to "s1", "मेरी कामना" to "s1", "काम, काम" to "s1", "कामों में" to "s1")) { app ->
        openFind("काम", "1 of 5", by = "कार्य")
        press("Whole words")
        says("1 of 3")
        press("Replace all 3")
        says("Replaced 3 matches.")
        assertEquals(listOf("यह कार्य है", "मेरी कामना", "कार्य, कार्य", "कामों में"), app.stored())
        says("No matches")
        press("Whole words")
        says("1 of 2")
    }

    // ---- with everything else on the screen ------------------------------------------------------------------

    /** The editor and the bar hold the list still, each for itself: the end of one is not the end of the other. */
    @Test
    fun eachHoldsTheList() = runSkikoComposeUiTest(Size(360f, 900f), Density(1f)) {
        val find = MutableStateFlow<FindUi?>(null)
        val drafts = MutableStateFlow(emptyMap<String, LineDraft>())
        detail({ loaded(lines("one", "two")) }, TranscriptActions(onGoTo = { _, _ -> }, find = find, drafts = drafts, onEdit = { _, _ -> }), 360, 900)
        fun holds(editor: Boolean, bar: Boolean): Boolean {
            drafts.value = if (editor) mapOf("r" to LineDraft(1, "one")) else emptyMap()
            find.value = if (bar) FindUi() else null
            waitForIdle()
            return follow!!.editing
        }
        assertEquals(
            listOf(false, true, true, true, true, true, false),
            listOf(holds(false, false), holds(true, false), holds(true, true), holds(false, true), holds(true, true), holds(true, false), holds(false, false)),
        )
    }

    /** M-10: the bar, what is typed in it and the match stay through a fold and its opening. */
    @Test
    fun findSurvivesFold() = app.shell(lines = many) { app ->
        openFind("ana", "1 of 41", by = "Anna")
        press("Next match")
        for (width in listOf(752, 360)) {
            app.window(width)
            waitForIdle()
            says("2 of 41")
            find().assertTextContains("ana")
            by().assertTextContains("Anna")
        }
    }

    /** Back closes what is innermost: the editor, then the bar, then the recording. */
    @Test
    fun backClosesTheInnermost() = app.shell { app ->
        openFind("ana", "1 of 1")
        openEditor(1, "the next budget review")
        fun fields() = onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size
        for (left in listOf(2, 0)) {
            runOnUiThread { app.back.press() }
            waitFor("$left fields") { fields() == left }
            assertEquals(app.recording, app.graph.library.selected.value, "the recording is still open")
        }
        runOnUiThread { app.back.press() }
        waitForIdle()
        assertNull(app.graph.library.selected.value)
        assertEquals(0, app.back.unheard)
    }

    /** UI-SPEC Surface 3: Escape in a field of the bar closes the bar and nothing else. The editor of a line stays as it is, with its text. */
    @Test
    fun escapeInTheBarLeavesTheEditor() = app.shell(mac = true, width = 1000) { app ->
        for (inTheBar in listOf("Find", "Replace with (empty removes the word)")) {
            openFind()
            if (app.graph.transcript.actions.drafts.value.isEmpty()) {
                openEditor(1, "the next budget review")
                onNode(hasSetTextAction() and hasText("the next budget review")).performTextReplacement("the next review")
            }
            val field = onNode(hasSetTextAction() and hasText(inTheBar))
            field.requestFocus()
            field.performKeyInput { pressKey(Key.Escape) }
            waitForIdle()
            assertEquals(null to listOf("the next review"), app.graph.transcript.actions.let { a -> a.find.value to a.drafts.value.values.map { it.text } }, "Escape in '$inTheBar'")
            onNode(hasSetTextAction()).assertTextContains("the next review")
        }
        assertEquals(0, app.back.sent, "the field took it: it is no Back for anyone else")
        assertEquals(emptyList(), app.edits(), "nothing is stored yet")

        onRoot().performKeyInput { pressKey(Key.Escape) } // no field has the keyboard now
        waitFor("the editor to close") { onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty() }
        assertEquals("the next review", app.stored()[1], "the next one saves")
    }

    /** A bar that is open over another recording would count in the wrong one. */
    @Test
    fun anotherRecordingHasNoBar() = app.shell { app ->
        openFind("ana", "1 of 1")
        runOnUiThread { app.graph.transcript.open("another one") }
        waitForIdle()
        assertNull(app.graph.transcript.actions.find.value)
        assertTrue(onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty())
    }

    private companion object {
        val MATCH_BUTTONS = listOf("Previous match", "Next match", "Replace", "Replace all 41")
    }
}
