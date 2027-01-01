package com.markxailabs.markora.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.app.AppGraph
import com.markxailabs.markora.app.WakeReason
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.db.TranscriptEntity
import com.markxailabs.markora.db.TranscriptSegmentEntity
import com.markxailabs.markora.fakes.FakeNet
import com.markxailabs.markora.fakes.FakePlaud
import com.markxailabs.markora.fakes.FakePlayer
import com.markxailabs.markora.fakes.FakeS3
import com.markxailabs.markora.fakes.JvmTestPlatform
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.fakes.adaptiveInfo
import com.markxailabs.markora.fakes.fixed
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.transcript.PackedWords
import com.markxailabs.markora.transcript.WordBorder
import com.markxailabs.markora.ui.detail.DetailActions
import com.markxailabs.markora.ui.detail.RecordingDetail
import com.markxailabs.markora.ui.library.LocalDateText
import com.markxailabs.markora.ui.library.RecordingRowModel
import com.markxailabs.markora.ui.shell.AdaptiveShell
import com.markxailabs.markora.ui.shell.DETAIL_PANE_TAG
import com.markxailabs.markora.ui.shell.SystemDateText
import com.markxailabs.markora.ui.transcript.FollowState
import com.markxailabs.markora.ui.transcript.TranscriptActions
import com.markxailabs.markora.ui.transcript.TranscriptLine
import com.markxailabs.markora.ui.transcript.TranscriptUi
import com.markxailabs.markora.ui.transcript.rememberFollowState
import com.markxailabs.markora.vault.VaultState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Paths
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** D-15, T-18, UI-SPEC "Follow": the list goes where the voice goes, and never moves text that the user is reading or aiming at. */
@OptIn(ExperimentalTestApi::class)
class TranscriptFollowUiTest {
    private val inDetail = hasAnyAncestor(hasTestTag(DETAIL_PANE_TAG))

    private fun SemanticsNodeInteraction.box(): Rect = getUnclippedBoundsInRoot().let { Rect(it.left.value, it.top.value, it.right.value, it.bottom.value) }

    private fun SemanticsNodeInteraction.layout(): TextLayoutResult =
        mutableListOf<TextLayoutResult>().also { fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(it) }.single()

    private fun ComposeUiTest.buttons() = onAllNodes(hasText(BACK) and hasClickAction()).fetchSemanticsNodes().size

    // ---- the detail alone -----------------------------------------------------------------------------------

    /** The detail with 60 lines of one row, 84 dp each, and everything it is told. Density 1: a dp is a pixel. */
    private class Stage {
        lateinit var follow: FollowState
        var line by mutableStateOf<Int?>(null)
        var row by mutableStateOf(RecordingRowModel("r", "Site visit", 1_764_000_000_000L, 60_000L, SourceKind.PLAUD, VaultState.SAFE, null, remoteGone = false, folderId = null))
        var ui by mutableStateOf<TranscriptUi>(TranscriptUi.Loaded("r", List(60) { TranscriptLine(it + 1L, it * 1_000L, it * 1_000L + 900, null, "Line $it", edited = false) }, emptyList()))
        val acts = mutableListOf<String>()
        var onGo: (Int) -> Unit = {}
    }

    private fun detail(
        width: Int = 360, height: Int = 900, fontScale: Float = 1f, dark: Boolean = false, motionScale: Float = 1f, wide: Boolean = false,
        check: ComposeUiTest.(Stage) -> Unit,
    ) = runSkikoComposeUiTest(
        Size(width.toFloat(), height.toFloat()), Density(1f, fontScale),
        effectContext = object : MotionDurationScale { override val scaleFactor = motionScale },
    ) {
        val s = Stage()
        setContent {
            AppTheme(darkTheme = dark) {
                WideLetters(wide) {
                    CompositionLocalProvider(LocalDateText provides SystemDateText) {
                        Box(Modifier.requiredSize(width.dp, height.dp)) {
                            RecordingDetail(
                                s.row, fixed(PlayerState(PlayerStatus.PLAYING, 0, 60_000, 1.0f, null)),
                                DetailActions(onSeek = { s.acts += "seek" }, onSkip = { s.acts += "skip" }),
                                transcript = s.ui, currentLine = s.line,
                                transcriptActions = TranscriptActions(
                                    onGoTo = { line, _ ->
                                        s.acts += "go ${line.id - 1}"
                                        s.onGo(line.id.toInt() - 1)
                                    },
                                ),
                                follow = rememberFollowState("r").also { s.follow = it },
                            )
                        }
                    }
                }
            }
        }
        waitForIdle()
        check(s)
    }

    private fun ComposeUiTest.list() = onNode(hasScrollToIndexAction()).box()
    private fun ComposeUiTest.line(i: Int) = onNode(hasText("Line $i") and hasClickAction())
    private fun ComposeUiTest.isThere(i: Int) = onAllNodes(hasText("Line $i") and hasClickAction()).fetchSemanticsNodes().isNotEmpty()

    /** Where the list stands, to the pixel. */
    private fun Stage.place() = follow.list.firstVisibleItemIndex to follow.list.firstVisibleItemScrollOffset

    private fun ComposeUiTest.now(s: Stage, line: Int?) {
        s.line = line
        waitForIdle()
    }

    private fun ComposeUiTest.assertAQuarterDown(i: Int, why: String) =
        assertEquals(list().top + list().height / 4, line(i).box().top, 1f, "$why: the header of line $i sits a quarter down")

    /** The user scrolls with a finger: down the text for a [share] of the list's height, up it for a negative one. */
    private fun ComposeUiTest.drag(share: Float) {
        onNode(hasScrollToIndexAction()).performTouchInput {
            val far = height * share
            swipe(Offset(4f, height / 2 + far / 2), Offset(4f, height / 2 - far / 2), 400)
        }
        waitForIdle()
    }

    /** The user reads far away from line 0, which is being played. */
    private fun ComposeUiTest.readElsewhere(s: Stage) {
        now(s, 0)
        repeat(3) { drag(0.9f) }
        assertTrue(!isThere(0), "line 0 is out of sight")
        assertEquals(1, buttons(), "follow is off")
    }

    @Test
    fun movesOnlyWhenNotVisible() {
        detail { s ->
            val start = s.place()
            var i = 0
            while (isThere(i) && line(i).box().bottom <= list().bottom) {
                now(s, i)
                assertEquals(start, s.place(), "line $i was on screen, so nothing moves")
                i++
            }
            assertTrue(i in 4..12 && isThere(i), "line $i is cut by the lower edge, or this proves nothing")
            now(s, i)
            assertAQuarterDown(i, "a line cut by the edge")
            now(s, 40)
            assertAQuarterDown(40, "far ahead")
            now(s, 3)
            assertAQuarterDown(3, "far back")
            now(s, 59)
            assertTrue(line(59).box().bottom <= list().bottom, "the last line cannot sit a quarter down, but it is whole")
            val end = s.place()
            now(s, 58)
            assertEquals(end, s.place(), "the line before it was on screen")
        }
        // The way there: a near move glides for at most 200 ms, a far one jumps, and so does every one where motion is reduced.
        for ((target, motionScale, glides) in listOf(Triple(14, 1f, true), Triple(40, 1f, false), Triple(14, 0f, false))) detail(motionScale = motionScale) { s ->
            now(s, 0)
            mainClock.autoAdvance = false
            val seen = mutableListOf(s.place())
            s.line = target
            repeat(20) { // 320 ms
                mainClock.advanceTimeByFrame()
                seen += s.place()
            }
            val moves = seen.zipWithNext().withIndex().filter { (_, step) -> step.first != step.second }
            val last = moves.last().index - moves.first().index
            assertAQuarterDown(target, "$target, motion x$motionScale")
            if (glides) {
                assertTrue(moves.size in 5..13 && last * 16 <= 200, "a glide of ${moves.size} steps over ${last * 16} ms: $seen")
                val pixels = seen.map { (item, offset) -> if (item == 0) offset else 100_000 * item + offset }
                assertEquals(pixels.sorted(), pixels, "it only goes forward")
            } else {
                assertEquals(1, moves.size, "a jump is one step: $seen")
            }
        }
    }

    @Test
    fun userScrollStopsFollow() {
        val ways = mapOf<String, ComposeUiTest.() -> Unit>(
            "a finger" to { drag(0.3f) },
            "the wheel" to {
                onNode(hasScrollToIndexAction()).performMouseInput {
                    moveTo(center)
                    scroll(4f)
                }
            },
            // The first root: the tooltip of a menu button that has the focus is a second one.
            // 24: the pane is one stop and a line two, the line and its menu button. Lines 0 to 5 are whole on screen, and the 12th Tab is only on line 5.
            "the Tab key" to { repeat(24) { onAllNodes(isRoot()).onFirst().performKeyInput { pressKey(Key.Tab) } } },
        )
        for ((how, scroll) in ways) detail { s ->
            now(s, 2)
            val start = s.place()
            scroll()
            waitForIdle()
            val read = s.place()
            assertTrue(read != start, "$how scrolls")
            for (line in listOf(3, 30, 59, 0)) {
                now(s, line)
                assertEquals(read, s.place(), "after $how the list stays where it is, also when line $line is played")
            }
        }
        // A finger takes the text away in the middle of a glide too.
        detail { s ->
            now(s, 0)
            mainClock.autoAdvance = false
            s.line = 14
            repeat(5) { mainClock.advanceTimeByFrame() }
            onNode(hasScrollToIndexAction()).performTouchInput {
                down(Offset(4f, 600f))
                repeat(5) { moveBy(Offset(0f, 40f)) }
                up()
            }
            mainClock.autoAdvance = true
            waitForIdle()
            val read = s.place()
            now(s, 40)
            assertEquals(read, s.place())
        }
    }

    @Test
    fun backButtonResumes() = detail { s ->
        readElsewhere(s)
        onNodeWithText(BACK).performClick()
        waitForIdle()
        assertTrue(line(0).box().top >= list().top, "line 0 is back")
        assertEquals(0, buttons(), "nothing to come back to")
        now(s, 30)
        assertAQuarterDown(30, "it follows again")

        drag(-0.9f)
        assertEquals(1, buttons())
        onNodeWithText(BACK).performClick()
        waitForIdle()
        assertAQuarterDown(30, "from the other side, to the very same line")
        assertEquals(emptyList(), s.acts, "the way back is no move of the player")
    }

    @Test
    fun wordTapSliderAndSkipResume() {
        val ways = mapOf<String, ComposeUiTest.() -> Unit>(
            "seek" to { onNodeWithContentDescription("Seek").performSemanticsAction(SemanticsActions.SetProgress) { it(30_000f) } },
            "skip" to { onNodeWithText("+15 s").performClick() },
        )
        for ((act, move) in ways) detail { s ->
            readElsewhere(s)
            val read = s.place()
            mainClock.autoAdvance = false
            move()
            mainClock.advanceTimeBy(150) // an engine takes a moment to get there
            assertEquals(listOf(act), s.acts)
            assertEquals(read, s.place(), "$act: the line of before is not worth a move")
            s.line = 45
            mainClock.autoAdvance = true
            waitForIdle()
            assertAQuarterDown(45, act)
            now(s, 20)
            assertAQuarterDown(20, "$act: and it goes on following")
        }
        // A short move can end in the line it began in.
        detail { s ->
            readElsewhere(s)
            onNodeWithText("+15 s").performClick()
            mainClock.advanceTimeBy(1_000)
            waitForIdle()
            assertTrue(isThere(0), "the line being played is in sight again")
        }
        // A tapped word is in sight already: it stays under the finger, whole line or not, and from there the list follows.
        for (mouse in listOf(false, true)) for (engine in listOf("quick", "slow")) detail { s ->
            val what = "mouse=$mouse, a $engine engine"
            readElsewhere(s)
            val cut = s.follow.list.layoutInfo.visibleItemsInfo.last().index - 1
            assertTrue(line(cut).box().bottom > list().bottom, "line $cut is cut by the lower edge")
            val read = s.place()
            val at = Offset(30f, (line(cut).box().top + list().bottom) / 2 - list().top)
            if (engine == "quick") s.onGo = { s.line = it }
            onNode(hasScrollToIndexAction()).run { if (mouse) performMouseInput { click(at) } else performTouchInput { click(at) } }
            waitForIdle()
            mainClock.advanceTimeBy(1_000)
            assertEquals(listOf("go $cut"), s.acts)
            assertEquals(read, s.place(), "$what: the text that was aimed at moved")
            now(s, cut)
            assertEquals(read, s.place(), "$what: it moved when its turn came")
            now(s, cut + 1)
            assertAQuarterDown(cut + 1, "$what: the next line is followed")
        }
    }

    @Test
    fun buttonOnlyWhenNeeded() {
        detail { s ->
            now(s, 40)
            assertEquals(0, buttons(), "it follows")
            drag(0.9f)
            drag(0.9f)
            assertTrue(!isThere(40))
            assertEquals(1, buttons(), "off, and out of sight")
            now(s, null)
            assertEquals(0, buttons(), "no line is being played")
            now(s, 40)
            assertEquals(1, buttons())

            s.follow.editing = true
            waitForIdle()
            assertEquals(0, buttons(), "the editor or the find bar is open")
            s.follow.editing = false
            waitForIdle()
            assertEquals(1, buttons())

            val loaded = s.ui
            for (other in listOf(TranscriptUi.Loading, TranscriptUi.Empty, TranscriptUi.Waiting, TranscriptUi.Unreadable)) {
                s.ui = other
                waitForIdle()
                assertEquals(0, buttons(), "$other: there are no lines")
            }
            s.ui = loaded
            val here = s.row
            for (state in listOf(VaultState.CANT_PLAY_HERE, VaultState.MISSING)) {
                s.row = here.copy(vaultState = state)
                waitForIdle()
                assertEquals(0, buttons(), "$state: nothing is played here")
            }
        }
        // Slowly past the current line, from below it to above it and back: it goes when the line comes and comes when the line goes.
        detail { s ->
            readElsewhere(s)
            now(s, 40)
            val shown = mutableListOf(true)
            val inSight = mutableListOf(false)
            for (step in List(400) { 5f } + List(400) { -5f }) {
                runOnIdle { s.follow.list.dispatchRawDelta(step) }
                waitForIdle()
                val box = if (isThere(40)) line(40).box() else null
                inSight += box != null && box.bottom > list().top && box.top < list().bottom
                shown += buttons() == 1
            }
            assertEquals(inSight.map { !it }, shown, "drawn exactly while no part of the line is in sight")
            assertTrue(shown.zipWithNext().count { (a, b) -> a != b } >= 2, "the line went by")
        }
    }

    @Test
    fun buttonCoversOnlyTheList() = inBothLetters { wide ->
        for (width in listOf(280, 360, 720)) for (scale in listOf(1f, 1.3f, 2f)) for (dark in themesFor(wide)) detail(width, fontScale = scale, dark = dark, wide = wide) { s ->
            val what = "$width x$scale dark=$dark"
            val list = list()
            readElsewhere(s)
            assertEquals(list, list(), "$what: it floats, so the list keeps its height")
            val button = onNode(hasText(BACK) and hasClickAction())
            val box = button.box()
            assertEquals(list.bottom - 16, box.bottom, 0.5f, "$what: 16 dp above the player bar")
            assertEquals(width / 2f, box.center.x, 0.5f, "$what: centred")
            assertTrue(box.height >= 48 && box.width >= 48 && box.left >= 16 && box.right <= width - 16, "$what: $box")
            if (scale <= 1.3f) assertEquals(1, onNodeWithText(BACK, useUnmergedTree = true).layout().lineCount, "$what: the label is on one row")

            // Its own ground, over whatever text lies under it: inside the border, beside the label, at half its height.
            val ground = (if (dark) DarkColors else LightColors).surfaceContainerHigh
            val px = button.captureToImage().toPixelMap()
            assertEquals(listOf(ground, ground), listOf(px[8, px.height / 2], px[px.width - 9, px.height / 2]), "$what: the ground")

            onNode(hasScrollToIndexAction()).performScrollToIndex(60)
            repeat(3) { drag(0.9f) }
            assertEquals(1, buttons())
            assertTrue(line(59).box().bottom <= box.top, "$what: the last line ends at ${line(59).box().bottom}, the button begins at ${box.top}")

            // A tap on it is a tap on nothing else.
            button.performClick()
            waitForIdle()
            assertEquals(emptyList(), s.acts, "$what: the tap reached something else")
            assertTrue(isThere(0), "$what: and it did what it says")
        }
    }

    @Test
    fun pausedWhileTouching() {
        val holds = mapOf<String, Pair<ComposeUiTest.(Stage) -> Unit, ComposeUiTest.(Stage) -> Unit>>(
            "a finger" to Pair(
                { onNode(hasScrollToIndexAction()).performTouchInput { down(Offset(40f, 40f)) } },
                { onNode(hasScrollToIndexAction()).performTouchInput { up() } },
            ),
            "a mouse button" to Pair(
                { onNode(hasScrollToIndexAction()).performMouseInput { moveTo(Offset(40f, 40f)); press() } },
                { onNode(hasScrollToIndexAction()).performMouseInput { release() } },
            ),
            "the line menu" to Pair({ s -> s.follow.menuOpen = true }, { s -> s.follow.menuOpen = false }),
            "the editor or the find bar" to Pair({ s -> s.follow.editing = true }, { s -> s.follow.editing = false }),
        )
        for ((what, hold) in holds) detail { s ->
            val (press, release) = hold
            now(s, 0)
            val start = s.place()
            press(s)
            waitForIdle()
            for (line in listOf(1, 20, 40)) {
                now(s, line)
                mainClock.advanceTimeBy(2_000)
                assertEquals(start, s.place(), "$what holds the list still while line $line is played")
            }
            release(s)
            waitForIdle()
            assertAQuarterDown(40, "$what let go")
        }
        // In the middle of a glide the list stops under the finger, and goes the rest of the way after it.
        detail { s ->
            now(s, 0)
            mainClock.autoAdvance = false
            s.line = 14
            repeat(5) { mainClock.advanceTimeByFrame() }
            onNode(hasScrollToIndexAction()).performTouchInput { down(Offset(4f, 400f)) }
            repeat(2) { mainClock.advanceTimeByFrame() }
            val held = s.place()
            assertTrue(held != 0 to 0, "it was on its way")
            mainClock.advanceTimeBy(1_000)
            assertEquals(held, s.place(), "it moved under the finger")
            onNode(hasScrollToIndexAction()).performTouchInput { up() }
            mainClock.autoAdvance = true
            waitForIdle()
            assertEquals(emptyList(), s.acts, "a finger that stops the list is no tap")
            assertAQuarterDown(14, "after the finger")
        }
    }

    // ---- through the shell ----------------------------------------------------------------------------------

    /** Every composable that ran, by the name the compiler gives it. A skipped one is not in it. */
    @OptIn(InternalComposeTracingApi::class)
    private class Composed : CompositionTracer {
        val names = CopyOnWriteArrayList<String>()
        override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
            names += info
        }

        override fun traceEventEnd() = Unit
        override fun isTraceInProgress() = true
        fun of(vararg parts: String) = names.filter { n -> parts.any { it in n } }
    }

    /** T-18: the position changes many times a second. Only the bar that shows it is drawn again. */
    @OptIn(InternalComposeTracingApi::class)
    @Test
    fun noRecompositionOnTicks() = shell(lineMs = 200_000) { player, _ ->
        fun at(ms: Long) {
            player.state.value = PlayerState(PlayerStatus.PLAYING, ms, 60 * 200_000L, 1.0f, null)
            waitForIdle()
        }
        play(player)
        at(200_000)
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasStateDescription("Current line") and hasText("Line 1")).fetchSemanticsNodes().size == 1 }

        val composed = Composed()
        Composer.setTracer(composed)
        try {
            for (tick in 1..100) {
                at(200_000 + tick * 1_000L)
                assertEquals(1, onAllNodes(hasText(clock(200 + tick))).fetchSemanticsNodes().size, "the bar shows tick $tick")
            }
            val rest = composed.of("RecordingDetail", "ui.transcript", "LazyColumn", "LazyList", "LibraryPanes", "LibraryScreen", "RecordingRow", "AdaptiveShell")
            assertEquals(emptyMap(), rest.groupingBy { it }.eachCount(), "drawn again by a mere tick")
            assertEquals(100, composed.of("ui.player.PlayerBar ").size, "the bar, once per tick")

            // The count works: a new current line does draw lines again.
            at(400_000)
            waitUntil(timeoutMillis = 5_000) { onAllNodes(hasStateDescription("Current line") and hasText("Line 2")).fetchSemanticsNodes().size == 1 }
            assertTrue(composed.of("ui.transcript.TranscriptLineItem").isNotEmpty())
        } finally {
            Composer.setTracer(null)
        }
    }

    /** M-10: unfolding and folding is no scroll. The text stays where it was, and so does what the list was doing. */
    @Test
    fun foldKeepsPlace() = shell(lineMs = 1_000) { player, window ->
        fun at(line: Int) {
            player.state.value = PlayerState(PlayerStatus.PLAYING, line * 1_000L, 60_000, 1.0f, null)
            waitForIdle()
        }
        fun list() = onNode(hasScrollToIndexAction() and inDetail)
        fun marked() = onNode(hasStateDescription("Current line"))
        fun comes(line: Int) {
            waitUntil(timeoutMillis = 5_000) { onAllNodes(hasStateDescription("Current line") and hasText("Line $line")).fetchSemanticsNodes().size == 1 }
            waitForIdle()
        }
        fun places() = (0 until 60).mapNotNull { i ->
            onAllNodes(hasText("Line $i") and hasClickAction()).fetchSemanticsNodes().singleOrNull()?.let { i to it.positionInRoot.y - list().box().top }
        }
        fun fold(width: Int) {
            window(width)
            waitForIdle()
        }
        play(player)
        at(30)
        comes(30)
        assertEquals(list().box().height / 4, marked().box().top - list().box().top, 1f, "it follows on the cover screen")

        // Follow is on: the same lines at the same places, and the next line out of sight is still followed.
        val before = places()
        for (width in listOf(752, 360)) {
            fold(width)
            assertEquals(before.take(4), places().take(4), "$width: the list moved")
            marked().assert(hasText("Line 30"))
            assertEquals(0, buttons(), "$width: it still follows")
        }
        fold(752)
        at(50)
        comes(50)

        // Follow is off: it stays off, and the way back stays there.
        list().performTouchInput { swipeDown(startY = height * 0.1f, endY = height * 0.9f) } // towards the start of the text
        waitForIdle()
        list().performTouchInput { swipeDown(startY = height * 0.1f, endY = height * 0.9f) }
        waitForIdle()
        assertEquals(1, buttons(), "the user reads elsewhere")
        val away = places()
        for (width in listOf(360, 752)) {
            fold(width)
            assertEquals(away.take(4), places().take(4), "$width: the list moved")
            assertEquals(1, buttons(), "$width: it still does not follow")
        }
        // A look at Settings takes the detail off the screen altogether.
        for (place in listOf("Settings", "Library")) onNode(hasText(place) and hasClickAction()).performClick()
        waitForIdle()
        assertEquals(away.take(4), places().take(4), "after Settings the list moved")
        assertEquals(1, buttons(), "after Settings it follows again")

        onNodeWithText(BACK).performClick()
        comes(50)
        at(5)
        comes(5)
    }

    private fun clock(seconds: Int) = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"

    private fun ComposeUiTest.play(player: FakePlayer) {
        onNodeWithContentDescription("Play").performClick()
        waitUntil(timeoutMillis = 5_000) { player.loads.size == 1 }
        waitForIdle()
    }

    /** The shell with one recording open that has 60 lines of one row, "Line 0" to "Line 59", each [lineMs] long. 360 dp wide until the test says otherwise. */
    private fun shell(lineMs: Long, block: ComposeUiTest.(FakePlayer, window: (Int) -> Unit) -> Unit) = runSkikoComposeUiTest(Size(1400f, 1000f), Density(1f)) {
        val clock = TestClock()
        val s3 = FakeS3().apply { put("/audio/f1.ogg", Files.readAllBytes(Paths.get(System.getProperty("markora.fixtures")).resolve("opus.ogg"))) }
        val plaud = FakePlaud(bearer = TOKEN, s3Host = s3.host)
        plaud.recordings += FakePlaud.Rec("f1", TITLE, 1_763_990_000_000L, 5_006L)
        val net = FakeNet(plaud, s3)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val platform = JvmTestPlatform(net, TOKEN, clock.now)
        val graph = AppGraph(platform, net.engine, scope, clock)
        var width by mutableStateOf(360)
        try {
            runBlocking {
                graph.wake(WakeReason.APP_OPEN)
                val recording = graph.db.recordingDao().safeRecordingIds().single()
                val runs = graph.db.transcriptDao()
                runs.insertRun(
                    TranscriptEntity(
                        id = "run", recordingId = recording, audioSha256 = "ab", deviceId = "device-1", provider = "deepgram", model = "nova-3",
                        language = "multi", params = "p", createdAtMs = clock.now,
                    ),
                )
                runs.insertLines(
                    List(60) { i ->
                        val start = i * lineMs
                        TranscriptSegmentEntity(
                            transcriptId = "run", idx = i, startMs = start, endMs = start + lineMs, speakerId = null, text = "Line $i",
                            words = PackedWords.encode(listOf(WordBorder(0, 4, start, start + 1), WordBorder(5, "Line $i".length, start + 2, start + 3))),
                        )
                    },
                )
                runs.complete("run", clock.now, "1")
            }
            setContent {
                AppTheme(darkTheme = false) {
                    Box(Modifier.requiredSize(width.dp, 840.dp)) {
                        AdaptiveShell(graph.library, graph.settings, platform::newPlayer, windowAdaptiveInfo = adaptiveInfo(width, 840))
                    }
                }
            }
            val row = hasClickAction() and hasContentDescription(TITLE, substring = true)
            waitUntil(timeoutMillis = 5_000) { onAllNodes(row).fetchSemanticsNodes().isNotEmpty() }
            onNode(row).performClick()
            waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Line 0"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            block(platform.players.single()) { width = it }
        } finally {
            scope.cancel()
            runBlocking { scope.coroutineContext[Job]?.join() } // a live query must not meet a closed database
            graph.db.close()
        }
    }

    private companion object {
        const val BACK = "Back to current line"
        const val TITLE = "Fixture recording one"
        const val TOKEN = "at_follow_fixture_0001" // pragma: allowlist secret gitleaks:allow (synthetic test bearer)
    }
}
