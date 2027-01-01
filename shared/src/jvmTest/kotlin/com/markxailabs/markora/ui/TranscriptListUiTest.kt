package com.markxailabs.markora.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.room3.Room
import androidx.room3.useWriterConnection
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.markxailabs.markora.app.TranscriptController
import com.markxailabs.markora.db.RecordingEntity
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.db.TranscriptEntity
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.db.VaultDatabaseConstructor
import com.markxailabs.markora.db.openVaultDatabase
import com.markxailabs.markora.fakes.SeededTranscript
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.fakes.fixed
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.ui.detail.DetailActions
import com.markxailabs.markora.ui.detail.RecordingDetail
import com.markxailabs.markora.ui.library.LocalDateText
import com.markxailabs.markora.ui.library.RecordingRow
import com.markxailabs.markora.ui.library.RecordingRowModel
import com.markxailabs.markora.ui.shell.SystemDateText
import com.markxailabs.markora.ui.transcript.SpeakerLabel
import com.markxailabs.markora.ui.transcript.TranscriptActions
import com.markxailabs.markora.ui.transcript.TranscriptLine
import com.markxailabs.markora.ui.transcript.TranscriptUi
import com.markxailabs.markora.ui.transcript.transcriptItems
import com.markxailabs.markora.transcribe.TranscribeRequests
import com.markxailabs.markora.vault.VaultState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The reading surface (D-15, UI-SPEC Surface 1): what a line shows, where it stands, and the mark of the line being played. */
@OptIn(ExperimentalTestApi::class)
class TranscriptListUiTest {
    private val recording = RecordingRowModel(
        "r", "Site visit", 1_764_000_000_000L, 108_000_000L, SourceKind.PLAUD, VaultState.SAFE, null, remoteGone = false, folderId = null,
        verifiedAtMs = 1_764_000_100_000L,
    )
    private val went = mutableListOf<Pair<Long, Int?>>()
    private val actions = TranscriptActions(onGoTo = { line, offset -> went += line.id to offset })

    private fun line(id: Long, text: String, startMs: Long = id * 4_000, speaker: String? = "s1", edited: Boolean = false) =
        TranscriptLine(id, startMs, startMs + 3_000, speaker, text, edited)

    private fun loaded(vararg lines: TranscriptLine) =
        TranscriptUi.Loaded("r", lines.toList(), listOf(SpeakerLabel("s1", "Speaker 1"), SpeakerLabel("s2", "Second voice")))

    /** The whole detail at a pane's size, as the app draws it. Density 1: a dp is a pixel. */
    private fun detail(
        ui: () -> TranscriptUi, width: Int = 360, height: Int = 900, fontScale: Float = 1f, row: RecordingRowModel = recording,
        currentLine: () -> Int? = { null }, wide: Boolean = false, check: ComposeUiTest.() -> Unit,
    ) = runSkikoComposeUiTest(Size(width.toFloat(), height.toFloat()), Density(1f, fontScale)) {
        setContent {
            AppTheme(darkTheme = false) {
                WideLetters(wide) {
                    CompositionLocalProvider(LocalDateText provides SystemDateText) {
                        Box(Modifier.requiredSize(width.dp, height.dp)) {
                            RecordingDetail(
                                row, fixed(PlayerState(PlayerStatus.PAUSED, 0, row.durationMs, 1.0f, null)), DetailActions(),
                                transcript = ui(), currentLine = currentLine(), transcriptActions = actions,
                            )
                        }
                    }
                }
            }
        }
        check()
    }

    /** The lines alone, on the ground they have in the detail. */
    @Composable
    private fun Lines(ui: TranscriptUi, currentLine: Int?, width: Int, height: Int, tag: String) =
        Box(Modifier.requiredSize(width.dp, height.dp).background(MaterialTheme.colorScheme.surfaceContainerLow).testTag(tag)) {
            LazyColumn { transcriptItems(ui, currentLine, onTranscribe = null, onGoTo = actions.onGoTo) }
        }

    private fun SemanticsNodeInteraction.box(): Rect = getUnclippedBoundsInRoot().let { Rect(it.left.value, it.top.value, it.right.value, it.bottom.value) }

    private fun SemanticsNodeInteraction.layout(): TextLayoutResult =
        mutableListOf<TextLayoutResult>().also { fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(it) }.single()

    private fun ComposeUiTest.text(of: String) = onNodeWithText(of, useUnmergedTree = true)
    private fun ComposeUiTest.count(of: String) = onAllNodesWithText(of, useUnmergedTree = true).fetchSemanticsNodes().size

    /** The whole line that says [of]: the merged node, which is also its target. */
    private fun ComposeUiTest.lineOf(of: String) = onNode(hasText(of) and hasClickAction())

    // ---- what a line says -----------------------------------------------------------------------------------

    @Test
    fun speakerOnlyWhenItChanges() = detail({ loaded(line(1, "one"), line(2, "two"), line(3, "three", speaker = "s2"), line(4, "four")) }) {
        assertEquals(listOf(2, 1), listOf(count("Speaker 1"), count("Second voice")), "once per turn, and again when the voice comes back")
        for ((of, speaker) in listOf("one" to "Speaker 1", "three" to "Second voice", "four" to "Speaker 1")) lineOf(of).assert(hasText(speaker))
        lineOf("two").assert(!hasText("Speaker 1"))
    }

    @Test
    fun missingSpeakerHasNoLabel() = detail({ loaded(line(1, "one"), line(2, "two", speaker = null), line(3, "three"), line(4, "four", speaker = "gone")) }) {
        assertEquals(2, count("Speaker 1"), "the voice after a line without one is named again")
        for (of in listOf("two" to "0:08", "four" to "0:16")) {
            val said = lineOf(of.first).fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text }
            assertEquals(listOf(of.second, of.first), said, "a time and a text, no empty label")
            assertEquals(text(of.first).box().left, text(of.second).box().left, "the time stands where a name would")
        }
    }

    @Test
    fun timeOnEveryLine() {
        val times = listOf(0L to "0:00", 4_999L to "0:04", 65_000L to "1:05", 3_725_000L to "1:02:05", 107_999_000L to "29:59:59")
        detail({ loaded(*times.mapIndexed { i, (ms, _) -> line(i + 1L, "line $i", startMs = ms) }.toTypedArray()) }) {
            times.forEachIndexed { i, (_, shown) -> lineOf("line $i").assert(hasText(shown)) }
        }
    }

    /** UI-SPEC "Anatomy of a line": 16 | 48 of header, 4, the text, 8 | 16, at most 720 wide and centred, nothing between two lines. */
    @Test
    fun anatomy() = inBothLetters { wide ->
        for (width in listOf(280, 360, 720, 1000)) detail({ loaded(line(1, "one", edited = true), line(2, "two"), line(3, ENGLISH)) }, width, wide = wide) {
            val one = lineOf("one").box()
            val two = lineOf("two").box()
            assertEquals(minOf(width, 720).toFloat(), one.width, "$width: the column")
            assertEquals((width - one.width) / 2, one.left, "$width: centred")
            assertEquals(listOf(84f, 84f), listOf(one.height, two.height), "$width: 48 + 4 + 24 + 8")
            assertEquals(one.bottom, two.top, "$width: one line begins where the other ends")
            val words = text("two").box()
            assertEquals(listOf(one.left + 16, two.top + 52, two.bottom - 8), listOf(words.left, words.top, words.bottom), "$width: the text")
            assertTrue(text(ENGLISH).box().right <= one.right - 16, "$width: 16 dp at the end too")

            // The header stands on its bottom edge, so its empty upper part is the gap between two turns (M-06).
            val time = text("0:08").box()
            assertTrue(time.bottom in two.top + 47..two.top + 48, "$width: the time ends at ${time.bottom - two.top} of 48")
            val inside = words.top - time.bottom
            val between = time.top - text("one").box().bottom
            assertTrue(between >= 2 * inside, "$width: $between px between lines, $inside px inside one")

            // The edited mark, then the 48 dp that the menu button will take: no name, time or mark ever stands there.
            assertEquals(listOf("Speaker 1", "0:04", "Edited", "one"), lineOf("one").fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text })
            for (of in listOf("Speaker 1", "0:04", "Edited")) assertTrue(text(of).box().right <= one.right - 16 - 48, "$width: '$of' stands in the menu's place")
        }
    }

    // ---- the line being played ------------------------------------------------------------------------------

    /** M-03: every text of every line stands where it stood and breaks where it broke, whichever line has the rail. */
    @Test
    fun railMovesNothing() = inBothLetters { wide ->
        val lines = loaded(line(1, "one"), line(2, ENGLISH, speaker = "s2"), line(3, HINDI, edited = true), line(4, MIXED))
        for ((width, scale) in listOf(280 to 1f, 280 to 2f, 360 to 1.3f, 720 to 1f)) {
            var current by mutableStateOf<Int?>(null)
            detail({ lines }, width, height = 7_000, scale, currentLine = { current }, wide = wide) {
                fun places(): List<Any> {
                    val lineBoxes = lines.lines.map { lineOf(it.text).box() }
                    val texts = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
                    return lineBoxes + List(texts.fetchSemanticsNodes().size) { i ->
                        val l = texts[i].layout()
                        texts[i].box() to List(l.lineCount) { row -> Triple(l.getLineEnd(row), l.getLineRight(row), l.getLineBaseline(row)) }
                    }
                }
                val without = places()
                assertTrue(text(MIXED).layout().lineCount > 3, "the lines wrap, or this proves little")
                for (i in lines.lines.indices) {
                    current = i
                    waitForIdle()
                    lineOf(lines.lines[i].text).assert(hasStateDescription("Current line"))
                    assertEquals(without, places(), "$width x$scale: the rail on line $i moved something")
                }
            }
        }
    }

    @Test
    fun railIsStated() {
        var current by mutableStateOf<Int?>(null)
        detail({ loaded(line(1, "one"), line(2, "two"), line(3, "three")) }, currentLine = { current }) {
            fun stated() = onAllNodes(hasStateDescription("Current line"), useUnmergedTree = true).fetchSemanticsNodes().size
            assertEquals(0, stated(), "before the first line, and while another recording is loaded, there is no index and no mark")
            for ((i, of) in listOf("one", "two", "three").withIndex()) {
                current = i
                waitForIdle()
                assertEquals(1, stated(), "never two")
                lineOf(of).assert(hasStateDescription("Current line"))
                assertEquals(4, lineOf(of).pixels().leftEdge(LightColors.primary), "what is stated is also drawn")
            }
            assertTrue(onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)).fetchSemanticsNodes().isEmpty(), "a screen reader stays quiet")
            current = null
            waitForIdle()
            assertEquals(0, stated())
            assertEquals(0, lineOf("three").pixels().leftEdge(LightColors.primary))
        }
    }

    private fun SemanticsNodeInteraction.pixels(): PixelMap = captureToImage().toPixelMap()

    /** How many pixels of [c] there are from an edge inwards, in the middle of that edge. */
    private fun PixelMap.leftEdge(c: Color) = (0 until width).takeWhile { this[it, height / 2] == c }.size
    private fun PixelMap.edges(c: Color) = listOf(
        leftEdge(c), (0 until height).takeWhile { this[width / 2, it] == c }.size,
        (0 until width).takeWhile { this[width - 1 - it, height / 2] == c }.size, (0 until height).takeWhile { this[width / 2, height - 1 - it] == c }.size,
    )

    /** M-04: the open recording, the line being played and that line with the keyboard's focus, told apart by shape alone. */
    @Test
    fun threeMarksInOneFrame() {
        for ((dark, colors) in listOf(false to LightColors, true to DarkColors)) runSkikoComposeUiTest(Size(360f, 1_000f), Density(1f)) {
            val ui = loaded(line(1, ENGLISH.take(200)))
            setContent {
                AppTheme(darkTheme = dark) {
                    CompositionLocalProvider(LocalDateText provides SystemDateText) {
                        Column(Modifier.background(MaterialTheme.colorScheme.surface)) {
                            Box(Modifier.testTag("row")) { RecordingRow(recording, selected = true, onClick = {}, onRetry = {}) }
                            Lines(ui, 0, 360, 400, "current")
                            Lines(ui, 0, 360, 400, "focused")
                        }
                    }
                }
            }
            fun mark(place: String) = onNode(hasClickAction() and hasAnyAncestor(hasTestTag(place)))
            repeat(3) { onRoot().performKeyInput { pressKey(Key.Tab) } }
            waitForIdle()
            mark("current").assertIsNotFocused()
            mark("focused").assertIsFocused()

            assertEquals(listOf(2, 0, 0, 0), mark("row").pixels().edges(colors.primary), "dark=$dark: the open recording")
            val current = mark("current").pixels()
            assertEquals(listOf(4, 0, 0, 0), current.edges(colors.primary), "dark=$dark: the line being played")
            assertTrue(current.height > 84 + 24, "the line wraps")
            for (y in 0 until current.height) assertEquals(
                List(5) { it < 4 }, List(5) { current[it, y] == colors.primary }, "dark=$dark: the rail runs the whole height, at $y of ${current.height}",
            )
            assertEquals(listOf(4, 2, 2, 2), mark("focused").pixels().edges(colors.primary), "dark=$dark: rail and a closed ring")
        }
    }

    // ---- nothing is cut -------------------------------------------------------------------------------------

    /**
     * M-07: the wrapped Hindi line as the list draws it, between two others, against the same text with free room around it.
     * Pixel by pixel the same, from the header above it to the line below; and nothing of it reaches further.
     */
    @Test
    fun hindiMarksNotClipped() = inBothLetters { wide ->
        for (scale in listOf(1f, 2f)) runSkikoComposeUiTest(Size(280f, 5_000f), Density(1f, scale)) {
            var style by mutableStateOf<TextStyle?>(null)
            setContent {
                AppTheme(darkTheme = false) {
                    WideLetters(wide) {
                        Column(Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow).testTag("frame")) {
                            Lines(loaded(line(1, "एक"), line(2, HINDI), line(3, "तीन")), null, 280, 3_000, "list")
                            style?.let { Text(HINDI, Modifier.padding(horizontal = 16.dp, vertical = 40.dp).width(248.dp).testTag("free"), style = it) }
                        }
                    }
                }
            }
            val drawn = onNode(hasText(HINDI) and hasAnyAncestor(hasTestTag("list")), useUnmergedTree = true)
            assertTrue(drawn.layout().lineCount > 3, "the line wraps")
            style = drawn.layout().layoutInput.style
            waitForIdle()
            val list = drawn.box()
            val free = onNodeWithTag("free", useUnmergedTree = true).box()
            assertEquals(list.height, free.height, "the same text")
            val px = onNodeWithTag("frame").pixels()
            val ground = LightColors.surfaceContainerLow
            fun rowOf(box: Rect, y: Int) = List(280) { x -> px[x, box.top.toInt() + y] }
            for (y in -4 until list.height.toInt() + 8) assertEquals(rowOf(free, y), rowOf(list, y), "x$scale: row $y of the text is not whole")
            val around = (-40 until -4) + (free.height.toInt() + 8 until free.height.toInt() + 40)
            assertTrue(around.all { y -> rowOf(free, y).all { it == ground } }, "x$scale: a mark reaches past the room a line has")
            assertTrue((0 until list.height.toInt()).any { y -> rowOf(list, y).any { it != ground } }, "x$scale: there is ink to compare")
        }
    }

    /** M-06, over every target of the detail: 48 dp both ways, and none lies on another unless it is inside it. */
    @Test
    fun targetsAre48() = inBothLetters { wide ->
        for (width in listOf(280, 312, 360, 720)) for (scale in listOf(1f, 2f)) detail({ loaded(line(1, "a"), line(2, "b", edited = true), line(3, "c")) }, width, height = 1_000, fontScale = scale, wide = wide) {
            assertTrue(listOf("a", "b").all { of -> onAllNodes(hasText(of) and hasClickAction()).fetchSemanticsNodes().size == 1 }, "lines are on screen")
            val targets = onAllNodes(hasClickAction()).fetchSemanticsNodes().map { it.touchBoundsInRoot to it.config.getOrNull(SemanticsProperties.Text).toString() }
            for ((box, what) in targets) assertTrue(box.width >= 48 && box.height >= 48, "$width x$scale: $what is ${box.width} x ${box.height}")
            for (a in targets.indices) for (b in a + 1 until targets.size) {
                val (p, q) = targets[a].first to targets[b].first
                val shared = p.intersect(q)
                assertTrue(shared.isEmpty || shared == p || shared == q, "$width x$scale: ${targets[a]} lies on ${targets[b]}")
            }
        }
    }

    // ---- where the audio cannot play ------------------------------------------------------------------------

    private fun SemanticsNodeInteraction.hasHand(): Boolean =
        fetchSemanticsNode().layoutInfo.getModifierInfo().any { "PointerHoverIcon" in it.modifier.toString() }

    /** E2-error, E3-error, E4-error: the text to read, and nothing that promises to play it. */
    @Test
    fun unplayableIsPlainText() {
        for (state in listOf(VaultState.SAFE, VaultState.CANT_PLAY_HERE, VaultState.MISSING)) {
            went.clear()
            detail({ loaded(line(1, "one"), line(2, "two")) }, row = recording.copy(vaultState = state), currentLine = { 1 }) {
                val plays = state == VaultState.SAFE
                for (of in listOf("one", "two", "0:04", "0:08", "Speaker 1")) assertEquals(1, count(of), "$state: '$of' is there to read")
                assertEquals(if (plays) 2 else 0, onAllNodes(hasClickAction() and (hasText("one") or hasText("two"))).fetchSemanticsNodes().size, "$state: targets")
                val whole = onNode(hasText("one") and hasText("0:04")) // one node to read, target or not
                assertEquals(plays, whole.hasHand(), "$state: the hand pointer")
                assertEquals(if (plays) 1 else 0, onAllNodes(hasStateDescription("Current line")).fetchSemanticsNodes().size, "$state: the rail")
                text("one").performTouchInput { click(Offset(2f, 10f)) }
                waitForIdle()
                assertEquals(if (plays) listOf<Pair<Long, Int?>>(1L to 0) else emptyList(), went, "$state: the tap")
            }
        }
    }

    // ---- thirty hours ---------------------------------------------------------------------------------------

    /** A database driver that writes down every run of a statement and counts the blobs that are read through it. */
    private class ReadingDriver(private val real: SQLiteDriver = BundledSQLiteDriver()) : SQLiteDriver by real {
        val statements = CopyOnWriteArrayList<String>()
        val blobs = AtomicInteger()

        override fun open(fileName: String): SQLiteConnection {
            val connection = real.open(fileName)
            return object : SQLiteConnection by connection {
                override fun prepare(sql: String): SQLiteStatement {
                    val statement = connection.prepare(sql)
                    return object : SQLiteStatement by statement {
                        private var fresh = true // a prepared statement is kept and run again

                        override fun step(): Boolean {
                            if (fresh) statements += sql
                            fresh = false
                            return statement.step()
                        }

                        override fun reset() {
                            fresh = true
                            statement.reset()
                        }

                        override fun getBlob(index: Int) = statement.getBlob(index).also { blobs.incrementAndGet() }
                    }
                }
            }
        }
    }

    private fun waitFor(what: String, check: () -> Boolean) {
        repeat(1_000) {
            if (check()) return
            Thread.sleep(10)
        }
        throw AssertionError("timed out waiting for: $what")
    }

    /** D-15: 30 hours are opened by one read of the lines alone. The words stay in the database until a line is tapped. */
    @Test
    fun seededThirtyHours() {
        val file = createTempDirectory("seeded").resolve("seeded.db")
        openVaultDatabase(file).let { db ->
            runBlocking { SeededTranscript.writeTo(db) }
            db.close()
        }
        val driver = ReadingDriver()
        val db = Room.databaseBuilder<VaultDatabase>(file.toString()) { VaultDatabaseConstructor.initialize() }
            .setDriver(driver).setQueryCoroutineContext(Dispatchers.IO).build()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val transcript = TranscriptController(db, scope, TranscribeRequests(db, TestClock(), "device-1")) { _, _, _ -> }
            transcript.open(SeededTranscript.RECORDING_ID)
            waitFor("the lines") { transcript.ui.value is TranscriptUi.Loaded }
            val opened = transcript.ui.value as TranscriptUi.Loaded
            val written = SeededTranscript.lines()
            assertEquals(31_000, opened.lines.size)
            assertEquals(written.map { it.text }, opened.lines.map { it.text }, "every line, in order")
            assertEquals(written.map { it.startMs }, opened.lines.map { it.startMs })
            assertTrue(opened.lines.last().endMs in 107_990_000..108_000_000, "it lasts 30 hours")
            assertEquals(8, opened.lines.mapNotNull { it.speakerId }.distinct().size)
            assertEquals(List(8) { "Speaker ${it + 1}" }, opened.speakers.map { it.name })

            // Another run begins: which run is the current one is asked again, the lines are not watched and not read again.
            val runs = db.transcriptDao()
            fun asked() = driver.statements.count { "onItsWay" in it }
            val before = asked()
            runBlocking { runs.insertRun(TranscriptEntity("another", SeededTranscript.RECORDING_ID, "ab", "device-1", "deepgram", "nova-3", "hi", "p", createdAtMs = 3)) }
            waitFor("the question to be asked again") { asked() > before }
            Thread.sleep(200)
            fun lineReads() = driver.statements.filter { it.startsWith("SELECT") && "transcript_segment" in it }
            assertEquals(1, lineReads().size, "one read: ${lineReads()}")
            assertEquals(0, driver.blobs.get(), "no word blob is read")

            assertTrue(runBlocking { runs.words(opened.lines[30_000].id) }!!.isNotEmpty())
            assertEquals(1, driver.blobs.get(), "the count works: this one is a blob")
        } finally {
            scope.cancel()
            runBlocking { scope.coroutineContext[Job]?.join() } // a live query must not meet a closed database
            db.close()
        }
    }

    /** The list hands a line to the screen only by asking for it here, so what was never asked for was never composed. */
    private class AskedLines(private val all: List<TranscriptLine>) : AbstractList<TranscriptLine>() {
        val asked = sortedSetOf<Int>()
        override val size get() = all.size
        override fun get(index: Int) = all[index].also { asked += index }
    }

    @Test
    fun jumpToHour29() {
        val lines = AskedLines(SeededTranscript.lines().map { TranscriptLine(it.idx + 1L, it.startMs, it.endMs, it.speakerId, it.text, edited = false) })
        val hour29 = SeededTranscript.lines().indexOfFirst { it.startMs >= 29 * 3_600_000L }
        val ui = TranscriptUi.Loaded("r", lines, List(8) { SpeakerLabel("${SeededTranscript.RECORDING_ID}-s${it + 1}", "Speaker ${it + 1}") })
        detail({ ui }, currentLine = { hour29 }) {
            val rows = hasClickAction() and hasAnyAncestor(hasScrollToIndexAction())
            fun onScreen() = onAllNodes(rows).fetchSemanticsNodes().size
            assertTrue(onScreen() in 3..20, "${onScreen()} lines at the start")

            onNode(hasScrollToIndexAction()).performScrollToIndex(1 + hour29) // the title is the first item
            waitForIdle()
            val here = onNode(hasStateDescription("Current line"))
            here.assert(hasText("29:00:0", substring = true) and hasText(SeededTranscript.lines()[hour29].text))
            val list = onNode(hasScrollToIndexAction()).box()
            assertEquals(list.top + 24, here.box().top, "it stands at the top of the list, under the list's own 24 dp")
            assertTrue(onScreen() in 3..20, "${onScreen()} lines after the jump")
            val between = lines.asked.count { it in 1_000..hour29 - 1_000 }
            assertEquals(0, between, "$between lines on the way were composed")
        }
    }

    // ---- loading, failure and the smallest cases -------------------------------------------------------------

    @Test
    fun loadingAfter300ms() {
        val spinner = SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo.Indeterminate) // the player's slider has a range
        var ui by mutableStateOf<TranscriptUi>(TranscriptUi.Loading)
        detail({ ui }) {
            mainClock.autoAdvance = false
            // The detail was drawn with the clock running; a second opening is timed from its first frame.
            ui = loaded(line(1, "one"))
            mainClock.advanceTimeBy(100)
            ui = TranscriptUi.Loading
            mainClock.advanceTimeByFrame()
            mainClock.advanceTimeBy(280)
            assertEquals(0, count("Loading transcript…"), "nothing before 300 ms")
            assertEquals(0, onAllNodes(spinner, useUnmergedTree = true).fetchSemanticsNodes().size)
            mainClock.advanceTimeBy(60)
            val word = text("Loading transcript…").box()
            val turning = onNode(spinner, useUnmergedTree = true).box()
            assertEquals(Size(16f, 16f), turning.size, "the spinner")
            assertTrue(turning.right <= word.left && turning.center.y in word.top..word.bottom, "side by side: $turning, $word")
            assertEquals(16f, turning.left, "where the lines will stand")

            ui = loaded(line(1, "one"))
            mainClock.advanceTimeBy(100)
            assertEquals(listOf(0, 1), listOf(count("Loading transcript…"), count("one")), "gone with the first line")
        }
    }

    /** Through the real read: a table that is not there, and the detail on what the controller makes of it. */
    @Test
    fun unreadableShowsCard() {
        val db = openVaultDatabase(createTempDirectory("unreadable").resolve("vault.db"))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            runBlocking {
                db.recordingDao().insertIgnore(
                    RecordingEntity(
                        id = "r", sourceKind = "IMPORT", sourceAccountId = null, sourceKey = "r", title = "Fixture", userTitle = null,
                        userTitleHlc = null, recordedAtMs = 1, durationMs = 9_000, audioVariant = "AUDIO", audioSha256 = null,
                        duplicateOfId = null, folderId = null, folderHlc = null, sourceUpdatedAtMs = null, sourceSchemaVersion = null,
                        sourceMetaJson = null, plaudContentTypes = null, missedListCount = 0, remoteGoneAtMs = null, discoveredAtMs = 1,
                    ),
                )
                db.transcriptDao().insertRun(TranscriptEntity("run", "r", "ab", "device-1", "deepgram", "nova-3", "multi", "p", createdAtMs = 1))
                db.transcriptDao().complete("run", 2, "1")
                db.useWriterConnection { c -> c.usePrepared("ALTER TABLE transcript_segment RENAME TO gone") { it.step() } }
            }
            val transcript = TranscriptController(db, scope, TranscribeRequests(db, TestClock(), "device-1")) { _, _, _ -> }
            transcript.open("r")
            waitFor("an answer") { transcript.ui.value != TranscriptUi.Loading }
            inBothLetters { wide ->
                for (width in listOf(280, 360, 720)) detail({ transcript.ui.value }, width, wide = wide) {
                    val headline = text("Couldn't open this transcript").box()
                    val body = text("It is still stored on this device. Close the recording and open it again.")
                    assertTrue(body.box().top >= headline.bottom && body.box().right <= width - 16, "$width: the body stands under the headline")
                    assertEquals(0, onAllNodes(hasText("Transcribe…")).fetchSemanticsNodes().size, "$width: nothing is offered that costs money")
                }
            }
        } finally {
            scope.cancel()
            runBlocking { scope.coroutineContext[Job]?.join() }
            db.close()
        }
    }

    @Test
    fun oneLineTranscript() = detail({ loaded(line(1, "one", startMs = 0)) }, currentLine = { 0 }) {
        lineOf("one").assert(hasText("Speaker 1") and hasText("0:00") and hasStateDescription("Current line"))
        assertEquals(84f, lineOf("one").box().height)
        text("one").performTouchInput { click(Offset(2f, 10f)) }
        assertEquals(listOf<Pair<Long, Int?>>(1L to 0), went)
    }

    /** The user cleared the line: its place, its time and its mark stay, and a tap still goes to its start. */
    @Test
    fun removedTextLine() = detail({ loaded(line(1, "one"), line(2, "", edited = true), line(3, "three")) }, currentLine = { 1 }) {
        val removed = lineOf("Text removed")
        removed.assert(hasText("0:08") and hasText("Edited") and hasStateDescription("Current line"))
        assertEquals(84f, removed.box().height, "the same item as every line")
        assertEquals(LightColors.onSurfaceVariant, text("Text removed").layout().layoutInput.style.color, "not the voice's words")
        assertEquals(1, count("Text removed"))
        text("Text removed").performTouchInput { click(Offset(40f, 10f)) }
        waitForIdle()
        assertEquals(listOf<Pair<Long, Int?>>(2L to null), went, "there is no word to go to")
    }

    internal companion object {
        /** Sentences made up for these tests, repeated to the longest line there is (60 words). */
        private fun words60(of: String) = generateSequence { of.split(' ') }.flatten().take(60).joinToString(" ")

        val ENGLISH = words60("The next review of the budget is on Tuesday so please send your notes before Monday noon and copy the whole team on it")
        val HINDI = words60("कल की बैठक में हमने तय किया कि नई योजना अगले महीने शुरू होगी, दूसरे ड्रॉइंग पूरे हुए और कृपया सभी वर्कर्स अपनी रिपोर्ट शुक्रवार तक भेज दें")
        val MIXED = words60("मेरा phone number वही है लेकिन office का address बदल गया है so please नया address save कर लो before the next delivery")
    }
}
