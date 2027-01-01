package com.markxailabs.markora.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.room3.useReaderConnection
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import com.markxailabs.markora.app.AppGraph
import com.markxailabs.markora.app.LocalPrefs
import com.markxailabs.markora.app.RecordingRoute
import com.markxailabs.markora.app.WakeReason
import com.markxailabs.markora.fakes.FakeDeepgram
import com.markxailabs.markora.fakes.FakeDeepgram.Act
import com.markxailabs.markora.fakes.FakeNet
import com.markxailabs.markora.fakes.FakePlaud
import com.markxailabs.markora.fakes.FakeS3
import com.markxailabs.markora.fakes.JvmTestPlatform
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.fakes.adaptiveInfo
import com.markxailabs.markora.jobs.JobRunner
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.performScrollTo
import androidx.room3.useWriterConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.markxailabs.markora.db.AudioBlobEntity
import com.markxailabs.markora.db.RecordingEntity
import com.markxailabs.markora.db.openVaultDatabase
import java.nio.file.Path
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.db.TranscriptEntity
import com.markxailabs.markora.db.TranscriptSegmentEntity
import com.markxailabs.markora.transcript.PackedWords
import com.markxailabs.markora.transcript.WordBorder
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import com.markxailabs.markora.library.FolderFilter
import com.markxailabs.markora.library.LibraryEngine
import com.markxailabs.markora.library.LibraryQuery
import com.markxailabs.markora.library.StateFilter
import com.markxailabs.markora.library.TranscriptFilter
import com.markxailabs.markora.ui.alerts.ALERT_BANNER_TAG
import com.markxailabs.markora.privacy.SENTINEL_KEY
import com.markxailabs.markora.secrets.SecretKey
import com.markxailabs.markora.ui.transcript.TRANSCRIPT_CARD_TAG
import io.ktor.client.engine.mock.MockEngine
import com.markxailabs.markora.ui.library.LIBRARY_LIST_TAG
import com.markxailabs.markora.ui.library.LibraryActions
import com.markxailabs.markora.ui.library.LibraryScreen
import com.markxailabs.markora.ui.library.LibraryUiState
import com.markxailabs.markora.ui.library.LocalDateText
import com.markxailabs.markora.ui.settings.glyphTag
import com.markxailabs.markora.ui.shell.AdaptiveShell
import com.markxailabs.markora.ui.shell.DETAIL_PANE_TAG
import com.markxailabs.markora.ui.shell.FOLDER_COLUMN_TAG
import com.markxailabs.markora.ui.shell.LIST_PANE_TAG
import com.markxailabs.markora.ui.shell.SystemDateText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Paths
import java.time.YearMonth
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import androidx.compose.ui.test.performSemanticsAction
import com.markxailabs.markora.player.PlayerError
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.vault.VaultState

/**
 * D-25 / E8: the shell at the Fold's measured window sizes (cover 360 x 840, inner 752 x 835; evidence/raw/sc4-render.md),
 * at the sizes assumed before the device was measured (400 and 1000 dp), and in a wide Mac window (1280 dp).
 */
@OptIn(ExperimentalTestApi::class)
class AdaptiveShellUiTest {
    private val window = Size(1400f, 1000f) // density 1: dp == px, and every frame fits inside the root

    private class World(val graph: AppGraph, val scope: CoroutineScope, val platform: JvmTestPlatform, val clock: TestClock)

    /** With [deepgram] a key is saved before the app starts, and Deepgram's address answers as that double says. */
    private fun world(grant: Boolean = true, second: Boolean = false, deepgram: FakeDeepgram? = null, before: (Path) -> Unit = {}): World {
        val clock = TestClock()
        val bytes = Files.readAllBytes(Paths.get(System.getProperty("markora.fixtures")).resolve("opus.ogg"))
        val s3 = FakeS3().apply { put("/audio/f1.ogg", bytes) }
        val plaud = FakePlaud(bearer = TOKEN, s3Host = s3.host)
        plaud.recordings += FakePlaud.Rec("f1", TITLE, 1_763_990_000_000L, 5_006L)
        if (second) {
            s3.put("/audio/f2.ogg", Files.readAllBytes(Paths.get(System.getProperty("markora.fixtures")).resolve("vorbis.ogg")))
            plaud.recordings += FakePlaud.Rec("f2", SECOND, 1_763_993_600_000L, 5_000L)
        }
        val net = FakeNet(plaud, s3)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val platform = JvmTestPlatform(net, TOKEN, clock.now, grant)
        val engine = if (deepgram == null) net.engine else MockEngine { req ->
            (if (req.url.host == "api.deepgram.com") deepgram.engine else net.engine).config.requestHandlers.single()(req)
        }
        if (deepgram != null) runBlocking { platform.secretStore.put(SecretKey.DEEPGRAM_KEY, SENTINEL_KEY) }
        before(platform.dataDir.resolve("vault.db"))
        val graph = AppGraph(platform, engine, scope, clock)
        if (grant) runBlocking { graph.wake(WakeReason.APP_OPEN) }
        return World(graph, scope, platform, clock)
    }

    private fun shellTest(
        width: Int,
        height: Int,
        grant: Boolean = true,
        openSettings: Flow<Unit> = emptyFlow(),
        openRecording: Flow<RecordingRoute> = emptyFlow(),
        second: Boolean = false,
        open: State<Boolean> = mutableStateOf(true),
        deepgram: FakeDeepgram? = null,
        wide: Boolean = false,
        /** The window's width as the user drags it; [width] is only the first one. */
        dragged: State<Int> = mutableStateOf(width),
        /** What the library's file is before the app starts. */
        before: (Path) -> Unit = {},
        block: ComposeUiTest.(World) -> Unit,
    ) =
        runSkikoComposeUiTest(window, Density(1f)) {
            val w = world(grant, second, deepgram, before)
            try {
                setContent {
                    AppTheme(darkTheme = false) {
                        WideLetters(wide) {
                            Box(Modifier.requiredSize(dragged.value.dp, height.dp)) {
                                if (open.value) AdaptiveShell(
                                    w.graph.library, w.graph.settings, w.graph.platform::newPlayer,
                                    windowAdaptiveInfo = adaptiveInfo(dragged.value, height), openSettings = openSettings, openRecording = openRecording,
                                )
                            }
                        }
                    }
                }
                if (grant) waitUntil(timeoutMillis = 5_000) { onAllNodes(rowMatcher).fetchSemanticsNodes().isNotEmpty() }
                block(w)
            } finally {
                w.scope.cancel()
                kotlinx.coroutines.runBlocking { w.scope.coroutineContext[kotlinx.coroutines.Job]?.join() } // a live query must not meet a closed database
                w.graph.db.close()
            }
        }

    private val rowMatcher = hasClickAction() and hasContentDescription(TITLE, substring = true)

    private fun ComposeUiTest.navItem(label: String) = onNode(hasText(label) and hasClickAction(), useUnmergedTree = false)

    private fun ComposeUiTest.width(tag: String): Dp = onNodeWithTag(tag).getUnclippedBoundsInRoot().let { it.right - it.left }

    private fun near(a: Dp, b: Dp) = abs(a.value - b.value) <= 1f

    @Test
    fun coverScreenOnePaneBottomBarAndBack() = onePane(400, 880)

    @Test
    fun measuredCoverOnePaneBottomBarAndBack() = onePane(360, 840)

    private fun onePane(width: Int, height: Int) = shellTest(width, height) {
        val lib = navItem("Library").getUnclippedBoundsInRoot()
        assertTrue(lib.top > 700.dp, "compact: the destinations sit in a bottom bar (Library top = ${lib.top})")
        onNodeWithTag(LIST_PANE_TAG).assertExists()
        onNodeWithTag(DETAIL_PANE_TAG).assertDoesNotExist()
        onNode(rowMatcher).performClick()
        onNodeWithTag(DETAIL_PANE_TAG).assertExists()
        onNodeWithTag(LIST_PANE_TAG).assertDoesNotExist()
        onNodeWithContentDescription("Play").assertExists()
        onNodeWithContentDescription("Back").performClick()
        onNodeWithTag(LIST_PANE_TAG).assertExists()
        onNodeWithTag(DETAIL_PANE_TAG).assertDoesNotExist()
    }

    @Test
    fun innerScreenTwoPanesRailList360() = twoPanes(1000, 800, list = 360.dp)

    /**
     * The 672 dp beside the rail cannot hold a 360 dp list and a detail, so the scaffold halves them. This layout has no
     * fold: the device reported about 334 dp (review P5-WR-02), and the top bar cases below use that narrower width.
     */
    @Test
    fun measuredInnerTwoPanesRail() = twoPanes(752, 835, list = 336.dp)

    private fun twoPanes(width: Int, height: Int, list: Dp) = shellTest(width, height) {
        val lib = navItem("Library").getUnclippedBoundsInRoot()
        assertTrue(lib.left < 120.dp && lib.top < 500.dp, "medium+: the destinations sit in a rail (Library at ${lib.left}, ${lib.top})")
        onNodeWithTag(LIST_PANE_TAG).assertExists()
        onNodeWithTag(DETAIL_PANE_TAG).assertExists()
        assertTrue(near(width(LIST_PANE_TAG), list), "list pane is $list, was ${width(LIST_PANE_TAG)}, detail ${width(DETAIL_PANE_TAG)}")
        onNodeWithText("Select a recording to play it.").assertExists()
        onNode(rowMatcher).performClick()
        onNodeWithTag(LIST_PANE_TAG).assertExists() // the list stays beside the detail
        onNodeWithContentDescription("Play").assertExists()
        onNodeWithContentDescription("Back").assertDoesNotExist()
    }

    @Test
    fun wideMacWindowTwoPanes() = shellTest(1280, 800) {
        onNodeWithTag(LIST_PANE_TAG).assertExists()
        onNodeWithTag(DETAIL_PANE_TAG).assertExists()
        assertTrue(near(width(LIST_PANE_TAG), 360.dp), "list pane is 360 dp, was ${width(LIST_PANE_TAG)}")
        // From 1200 dp the permanent 240 dp folder column (UI-SPEC Shell, assumption 6, 02-13) sits before the list,
        // so "the rest" is now the window minus rail, column and list: the detail runs from the list to the window edge.
        val column = onNodeWithTag(FOLDER_COLUMN_TAG).getUnclippedBoundsInRoot()
        val list = onNodeWithTag(LIST_PANE_TAG).getUnclippedBoundsInRoot()
        val detail = onNodeWithTag(DETAIL_PANE_TAG).getUnclippedBoundsInRoot()
        assertTrue(near(column.right - column.left, 240.dp), "folder column is 240 dp, was ${column.right - column.left}")
        assertTrue(column.right <= list.left && list.right <= detail.left, "column, list, detail in that order")
        assertTrue(near(detail.right, 1280.dp), "the detail takes the rest, up to the window edge (right = ${detail.right})")
        assertTrue(width(DETAIL_PANE_TAG) > 500.dp, "the detail stays wide enough to read, was ${width(DETAIL_PANE_TAG)}")
    }

    /**
     * P3-WR-20 (reviewer's note): the bar of a recording that is not the loaded one shows its own idle time, so its
     * slider and skips must not move the other recording, which is still playing.
     */
    @Test
    fun theBarOfAnotherRecordingNeverMovesTheOnePlaying() = shellTest(1000, 800, second = true) { w ->
        val other = hasClickAction() and hasContentDescription(SECOND, substring = true)
        waitUntil(timeoutMillis = 5_000) { onAllNodes(other).fetchSemanticsNodes().isNotEmpty() }
        onNode(rowMatcher).performClick()
        onNodeWithContentDescription("Play").performClick()
        val player = w.platform.players.single()
        waitUntil(timeoutMillis = 5_000) { player.loads.size == 1 }
        player.state.value = PlayerState(PlayerStatus.PLAYING, 2_000, 5_006, 1.0f, null)
        waitForIdle()
        fun moves() = player.calls.filter { it.startsWith("seekTo") || it.startsWith("skipBy") }

        onNode(other).performClick()
        onNodeWithContentDescription("Play").assertExists() // this one is not playing
        onNodeWithContentDescription("Seek").performSemanticsAction(SemanticsActions.SetProgress) { it(4_000f) }
        onNodeWithText("+15 s").performClick()
        onNodeWithText("−15 s").performClick()
        assertEquals(emptyList(), moves(), "the recording that is still playing was moved")

        onNode(rowMatcher).performClick() // back on the one that plays: the same controls act
        onNodeWithContentDescription("Seek").performSemanticsAction(SemanticsActions.SetProgress) { it(4_000f) }
        onNodeWithText("−15 s").performClick()
        assertEquals(listOf("seekTo(4000)", "skipBy(-15000)"), moves())
    }

    /** P3-WR-20: Settings is a look elsewhere, not a stop: one player for the shell, still playing on the way back. */
    @Test
    fun openingSettingsKeepsThePlayerAndItsPlace() = shellTest(1000, 800) { w ->
        onNode(rowMatcher).performClick()
        onNodeWithContentDescription("Play").performClick()
        val player = w.platform.players.single()
        waitUntil(timeoutMillis = 5_000) { player.loads.size == 1 }
        player.state.value = PlayerState(PlayerStatus.PLAYING, 2_000, 5_006, 1.0f, null)
        waitForIdle()
        navItem("Settings").performClick()
        waitForIdle()
        assertTrue("close" !in player.calls, "opening Settings closed the player")
        navItem("Library").performClick()
        waitForIdle()
        assertEquals(1, w.platform.players.size, "a second player was made")
        onNodeWithContentDescription("Pause").performClick()
        assertEquals("pause", player.calls.last())
    }

    /** D-18: a tap reaches the player once and is kept on this device; the next tap undoes both. No card, no chip (E30-error). */
    @Test
    fun chipReachesPlayerAndSetting() = shellTest(1000, 800) { w ->
        val player = w.platform.players.single()
        fun skips() = player.calls.filter { it.startsWith("setSkipSilence") }
        fun stored() = LocalPrefs(w.platform.dataDir).skipSilence // what the next start reads
        onNode(rowMatcher).performClick()
        val chip = onNodeWithText("Skip silence")
        chip.assertIsNotSelected()
        assertEquals(listOf("setSkipSilence(false)"), skips())
        assertEquals(false, stored())

        chip.performClick()
        waitUntil(timeoutMillis = 5_000) { skips().size == 2 }
        chip.assertIsSelected()
        assertEquals(true, stored())

        chip.performClick()
        waitUntil(timeoutMillis = 5_000) { skips().size == 3 }
        chip.assertIsNotSelected()
        assertEquals(false, stored())

        // It is one setting for the player, not one for each recording: loading and playing ask for nothing more.
        onNodeWithContentDescription("Play").performClick()
        waitUntil(timeoutMillis = 5_000) { player.loads.size == 1 }
        waitForIdle()
        assertEquals(listOf("setSkipSilence(false)", "setSkipSilence(true)", "setSkipSilence(false)"), skips())

        player.state.value = PlayerState(PlayerStatus.ERROR, 0, null, 1.0f, PlayerError.DECODE_FAILED)
        waitForIdle()
        onNodeWithText("Retry playback").assertExists()
        chip.assertDoesNotExist()
    }

    /** Android's service keeps the last value it was sent, so each new player is told the saved one, "off" too, and then each change. */
    @Test
    fun appliedToANewPlayer() {
        val open = mutableStateOf(true)
        shellTest(1000, 800, open = open) { w ->
            fun skips() = w.platform.players.map { p -> p.calls.filter { it.startsWith("setSkipSilence") }.map { it.substringAfter('(').removeSuffix(")") } }
            fun becomes(vararg each: List<String>) {
                waitUntil(timeoutMillis = 5_000) { skips() == each.toList() }
                waitForIdle()
                assertEquals(each.toList(), skips())
            }
            fun reopen() {
                open.value = false
                waitForIdle()
                open.value = true
                waitForIdle()
            }
            becomes(listOf("false"))
            w.graph.library.setSkipSilence(true)
            becomes(listOf("false", "true"))
            reopen()
            becomes(listOf("false", "true"), listOf("true"))
            w.graph.library.setSkipSilence(false)
            becomes(listOf("false", "true"), listOf("true", "false"))
            reopen()
            becomes(listOf("false", "true"), listOf("true", "false"), listOf("false"))
        }
    }

    /** The one recording gets a transcript of [count] lines, "Line 0" and on, each [lineMs] long. */
    private fun World.lines(count: Int, lineMs: Long) = runBlocking {
        val runs = graph.db.transcriptDao()
        runs.insertRun(
            TranscriptEntity("run", graph.library.rows.value.single().id, "ab", graph.prefs.deviceId, "deepgram", "nova-3", "multi", "p", createdAtMs = clock.now),
        )
        runs.insertLines(List(count) { i ->
            TranscriptSegmentEntity(
                transcriptId = "run", idx = i, startMs = i * lineMs, endMs = (i + 1) * lineMs, speakerId = null, text = "Line $i",
                words = PackedWords.encode(listOf(WordBorder(0, "Line $i".length, i * lineMs, (i + 1) * lineMs))),
            )
        })
        runs.complete("run", nowMs = clock.now, activeHlc = "")
    }

    /**
     * PL-CR-02: Android's service plays on while there is no screen (a fold, a rotation, Back). The next screen has a player of
     * its own on that service: it shows and steers what plays, and loads nothing. The Mac's next player has nothing loaded, so
     * there Play is a new load, as before. Two screens in a row, the first gone before its player was connected, change nothing.
     */
    @Test
    fun aNewShellJoinsWhatIsPlaying() = inBothLetters { wide ->
        for (playsOn in listOf(true, false)) {
            val open = mutableStateOf(true)
            shellTest(1000, 800, open = open, wide = wide) { w ->
                fun playing(atMs: Long) = PlayerState(PlayerStatus.PLAYING, atMs, 90_000, 1.0f, null)
                fun marked(line: Int) = onAllNodes(hasStateDescription("Current line") and hasText("Line $line")).fetchSemanticsNodes().size
                w.lines(count = 3, lineMs = 30_000)
                onNode(rowMatcher).performClick()
                onNodeWithContentDescription("Play").performClick()
                val first = w.platform.players.single()
                waitUntil(timeoutMillis = 5_000) { first.loads.size == 1 }
                first.state.value = playing(31_000)
                waitUntil("control: line 1 is marked", 5_000) { marked(1) == 1 }

                repeat(2) {
                    open.value = false
                    waitForIdle()
                    open.value = true
                    waitForIdle()
                }
                assertEquals(3, w.platform.players.size)
                val last = w.platform.players.last()
                if (playsOn) {
                    last.state.value = playing(65_000)
                    waitUntil("the button of what plays is \"Pause\"", 5_000) { onAllNodes(hasContentDescription("Pause")).fetchSemanticsNodes().size == 1 }
                    assertEquals(1, onAllNodes(hasText("1:05")).fetchSemanticsNodes().size, "its time")
                    waitUntil("line 2 is marked", 5_000) { marked(2) == 1 }
                    onNodeWithContentDescription("Pause").performClick()
                    assertEquals("pause", last.calls.last())
                    assertEquals(emptyList(), last.loads, "it was loaded again")
                } else {
                    assertEquals(0, marked(1) + marked(2), "nothing plays")
                    onNodeWithContentDescription("Play").performClick()
                    waitUntil("Play loads it into the new player", 5_000) { last.loads.size == 1 }
                }
            }
        }
    }

    /**
     * SC-WR-03: the folder column comes and goes at 1200 dp while the user drags the window's edge. That takes nothing away: the
     * place in the text, whether it follows, and the name that is being typed in either dialog stay.
     */
    @Test
    fun aDraggedEdgeKeepsPlaceAndDialogs() = inBothLetters { wide ->
        val width = mutableStateOf(1100)
        shellTest(1100, 900, wide = wide, dragged = width) { w ->
            fun across(check: (Int) -> Unit) = listOf(1300, 1100).forEach { to ->
                width.value = to
                waitForIdle()
                assertEquals(to >= 1200, onAllNodes(hasTestTag(FOLDER_COLUMN_TAG)).fetchSemanticsNodes().isNotEmpty(), "control: the column at $to")
                check(to)
            }
            val player = w.platform.players.single()
            fun at(line: Int) {
                player.state.value = PlayerState(PlayerStatus.PLAYING, line * 1_000L, 500_000, 1.0f, null)
                waitUntil("line $line is marked", 5_000) { onAllNodes(hasStateDescription("Current line") and hasText("Line $line")).fetchSemanticsNodes().size == 1 }
                waitForIdle()
            }
            val list = hasScrollToIndexAction() and hasAnyAncestor(hasTestTag(DETAIL_PANE_TAG))
            fun places() = onNode(list).fetchSemanticsNode().positionInRoot.y.let { top ->
                (250..360).mapNotNull { i -> onAllNodes(hasText("Line $i") and hasClickAction()).fetchSemanticsNodes().singleOrNull()?.let { i to it.positionInRoot.y - top } }
            }.take(4) // what is below the lower edge is made ready at the list's own pace
            fun back() = onAllNodes(hasText("Back to current line") and hasClickAction()).fetchSemanticsNodes().size

            w.lines(count = 500, lineMs = 1_000)
            onNode(rowMatcher).performClick()
            onNodeWithContentDescription("Play").performClick()
            waitUntil(timeoutMillis = 5_000) { player.loads.size == 1 }
            at(300)
            val following = places()
            assertTrue(following.size > 3 && back() == 0, "control: it follows at line 300: $following")
            across { assertEquals(following to 0, places() to back(), "$it: the place while it follows") }
            at(340)
            assertTrue(places().any { it.first == 340 }, "it still follows")

            onNode(list).performTouchInput { swipeDown(startY = height * 0.1f, endY = height * 0.9f) }
            waitForIdle()
            onNode(list).performTouchInput { swipeDown(startY = height * 0.1f, endY = height * 0.9f) }
            waitForIdle()
            val reading = places()
            assertTrue(reading.size > 3 && back() == 1, "control: the user reads elsewhere: $reading")
            across { assertEquals(reading to 1, places() to back(), "$it: the place while the user reads") }

            onNodeWithContentDescription("Recording options").performClick()
            onNodeWithText("Rename").performClick()
            onNode(hasSetTextAction()).performTextReplacement("Half a name")
            across { assertEquals(1, onAllNodes(hasSetTextAction() and hasText("Half a name")).fetchSemanticsNodes().size, "$it: the title being typed") }
            onNodeWithText("Keep title").performClick()

            onNodeWithContentDescription("Folders").performClick()
            onNodeWithText("Add folder").performClick()
            onNode(hasSetTextAction()).performTextReplacement("Half a folder")
            across { assertEquals(1, onAllNodes(hasSetTextAction() and hasText("Half a folder")).fetchSemanticsNodes().size, "$it: the folder's name being typed") }
            onNodeWithText("Don't create folder").performClick()
            onNodeWithText("Add folder").assertIsDisplayed() // the drawer is open, as it was before the edge moved
            onNode(hasText("Unfiled") and hasClickAction()).performClick()
            waitForIdle()
            onNodeWithText("Add folder").assertIsNotDisplayed() // and it still closes
        }
    }

    /** D-15: another part of the app opens a recording at a moment: it is shown, loaded, moved and left silent, once. */
    @Test
    fun routeOpensAtMoment() {
        val routes = MutableSharedFlow<RecordingRoute>(extraBufferCapacity = 1)
        shellTest(1000, 800, second = true, openRecording = routes) { w ->
            val library = w.graph.library
            waitUntil(timeoutMillis = 5_000) { library.rows.value.count { it.vaultState == VaultState.SAFE } == 2 }
            val (first, second) = listOf(TITLE, SECOND).map { t -> library.rows.value.single { it.title == t }.id }
            val player = w.platform.players.single()
            fun seeks() = player.calls.filter { it.startsWith("seekTo") }

            assertTrue(routes.tryEmit(RecordingRoute(first, atMs = 65_000)))
            waitUntil(timeoutMillis = 5_000) { seeks().size == 1 }
            assertEquals(first, library.selected.value)
            assertEquals(first, library.loadedId.value)
            assertEquals(listOf("seekTo(65000)"), seeks())
            player.state.value = PlayerState(PlayerStatus.PAUSED, 65_000, 5_006, 1.0f, null)
            waitForIdle()
            onNodeWithContentDescription("Play").assertExists()

            // The same kind of route again, with another recording: the new arguments count, not the ones before.
            assertTrue(routes.tryEmit(RecordingRoute(second, atMs = 2_000)))
            waitUntil(timeoutMillis = 5_000) { seeks().size == 2 }
            assertEquals(second, library.selected.value)
            assertEquals("seekTo(2000)", seeks().last())

            // A look at Settings and back is not a new request: the user's own choice since then stays.
            onNode(rowMatcher).performClick()
            navItem("Settings").performClick()
            waitForIdle()
            navItem("Library").performClick()
            waitForIdle()
            assertEquals(first, library.selected.value)
            assertEquals(2, seeks().size)
            assertTrue("play" !in player.calls, "opening at a moment started sound: ${player.calls}")
        }
    }

    /** D-14 through the real shell: the confirm queues one run for the open recording; nothing before it does. */
    @Test
    fun transcribeInTheShellQueuesOneRun() = shellTest(1000, 800, deepgram = FakeDeepgram()) { w ->
        val runs = "SELECT COUNT(*) FROM transcript WHERE language = 'multi'"
        fun count() = runBlocking { w.graph.db.useReaderConnection { c -> c.usePrepared(runs) { it.step(); it.getInt(0) } } }
        onNode(rowMatcher).performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Transcribe…")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Transcribe…").performClick()
        assertEquals(0, count())
        onNodeWithText("Transcribe recording").performClick()
        waitUntil(timeoutMillis = 5_000) { count() == 1 }
    }

    /** The button [label] on the banner that says [headline]. */
    private fun bannerButton(headline: String, label: String) =
        hasText(label) and hasClickAction() and hasAnyAncestor(hasTestTag(ALERT_BANNER_TAG) and hasAnyDescendant(hasText(headline)))

    private fun ComposeUiTest.awaitBanner(headline: String, there: Boolean = true) = waitUntil("the banner '$headline': $there", 10_000) {
        onAllNodes(hasText(headline) and hasAnyAncestor(hasTestTag(ALERT_BANNER_TAG))).fetchSemanticsNodes().isNotEmpty() == there
    }

    /** E27: two banners have a button with the same words, and each opens its own rows, whatever was filtered before. */
    @Test
    fun failedBannerOpensItsFilter() = shellTest(1000, 800) { w ->
        val (library, db) = w.graph.library to w.graph.db
        val device = w.graph.prefs.deviceId
        runBlocking {
            val f1 = checkNotNull(db.recordingDao().getById(library.rows.value.single().id))
            suspend fun listed(id: String) = db.recordingDao().insertIgnore(f1.copy(id = id, sourceKey = id, title = id, audioSha256 = null))
            repeat(4) { i ->
                val sha = "$i".repeat(64)
                listed("failed$i")
                db.audioBlobDao().insertIgnore(AudioBlobEntity(sha, "$i".repeat(32), 9, "ogg", "audio/ogg", 60_000, "PLAYABLE", 1, "TEST", null, "failed$i", null))
                db.recordingDao().setAudio("failed$i", sha)
                db.transcriptDao().insertRun(TranscriptEntity("run$i", "failed$i", sha, device, "deepgram", "nova-3", "multi", "p", createdAtMs = 1))
                db.jobDao().enqueueTranscript("run$i", "failed$i", 1)
            }
            listed("damaged")
            db.jobDao().enqueue("DOWNLOAD_AUDIO", "damaged", 1)
            db.useWriterConnection { c ->
                c.usePrepared("UPDATE job SET state = 'FAILED', errorKind = 'HTTP_5XX' WHERE recordingId <> '${f1.id}'") { it.step() }
            }
        }
        fun rows() = library.visible.value.rows.map { it.id }.toSet()
        val show = "Show affected recordings"
        awaitBanner("4 transcripts failed")
        val hiding = LibraryQuery(sources = setOf(SourceKind.DRIVE), states = setOf(StateFilter.NOT_YET_SAFE), folder = FolderFilter.Unfiled)

        library.setQuery(hiding)
        onNode(bannerButton("4 transcripts failed", show)).performScrollTo().performClick()
        assertEquals(LibraryQuery(transcripts = setOf(TranscriptFilter.FAILED)), library.query.value)
        waitUntil("the 4 rows", 5_000) { rows() == (0..3).map { "failed$it" }.toSet() }
        waitForIdle()
        val drawn = onAllNodes(hasClickAction() and hasContentDescription("Transcript failed", substring = true) and hasAnyAncestor(hasTestTag(LIBRARY_LIST_TAG)))
        assertEquals(4, drawn.fetchSemanticsNodes().size, "on the screen")

        library.setQuery(hiding)
        onNode(bannerButton("1 recording needs attention", show)).performScrollTo().performClick()
        assertEquals(LibraryQuery(states = setOf(StateFilter.NEEDS_ATTENTION)), library.query.value)
        waitUntil("the other one", 5_000) { rows() == setOf("damaged") }
    }

    /** D-05 through the real app: an old recording waits behind the question, "Not now" sends nothing, and one yes sends it once. */
    @Test
    fun askAllInTheShell() {
        for (answer in listOf("Not now", "Transcribe all…")) {
            val deepgram = FakeDeepgram()
            shellTest(1000, 800, deepgram = deepgram) { w ->
                waitUntil("its audio is here", 5_000) { w.graph.library.rows.value.single().vaultState == VaultState.SAFE }
                w.graph.settings.setTranscribeNew(true)
                val headline = "1 recording isn't transcribed."
                awaitBanner(headline)
                onNode(bannerButton(headline, answer)).performScrollTo().performClick()
                if (answer == "Transcribe all…") {
                    waitForIdle()
                    assertEquals("", w.jobs(), "nothing before the yes")
                    onNodeWithText("Transcribe 1 recording").performClick()
                    waitUntil("the transcript", 10_000) { w.jobs() == "DONE" }
                }
                awaitBanner(headline, there = false)
                assertEquals(if (answer == "Not now") 0 else 1, deepgram.requests, answer)
            }
        }
    }

    /** E25, E26 through the real app: "Open Settings" opens it, and "Try now" asks Deepgram once more. */
    @Test
    fun holdBannersAct() {
        shellTest(1000, 800) { w ->
            w.graph.settings.setTranscribeNew(true)
            awaitBanner("Add your Deepgram key to transcribe")
            onNode(bannerButton("Add your Deepgram key to transcribe", "Open Settings")).performScrollTo().performClick()
            waitUntil("Settings", 5_000) { onAllNodes(hasText("Provider keys")).fetchSemanticsNodes().isNotEmpty() }
        }
        val deepgram = FakeDeepgram().apply { next(Act.Answer(402)) }
        shellTest(1000, 800, deepgram = deepgram) { w ->
            askInTheShell()
            awaitBanner("Your Deepgram credit is used up")
            assertEquals(1, deepgram.requests)
            onNode(bannerButton("Your Deepgram credit is used up", "Try now")).performScrollTo().performClick()
            waitUntil("the transcript", 10_000) { w.jobs() == "DONE" }
            awaitBanner("Your Deepgram credit is used up", there = false)
            assertEquals(2, deepgram.requests)
        }
    }

    private val cardButton = hasAnyAncestor(hasTestTag(TRANSCRIPT_CARD_TAG)) and hasClickAction()

    private fun ComposeUiTest.awaitCard(text: String) =
        waitUntil("the card says '$text'", 10_000) { onAllNodes(hasAnyAncestor(hasTestTag(TRANSCRIPT_CARD_TAG)) and hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    /** Taps the one button on the card, which must say [label]. */
    private fun ComposeUiTest.tapCard(label: String) {
        awaitCard(label)
        onNode(cardButton).assert(hasText(label)).performClick()
    }

    /**
     * Every row of the card with a button, in the real app: Settings opens, the dialog opens, or exactly one request goes out.
     * The way into each state is the app's own, by what Deepgram answers.
     */
    @Test
    fun everyCardButtonActs() {
        for ((width, height) in listOf(1280 to 900, 360 to 840)) {
            shellTest(width, height) { // no key
                onNode(rowMatcher).performClick()
                tapCard("Open Settings")
                waitUntil("Settings", 5_000) { onAllNodes(hasText("Provider keys")).fetchSemanticsNodes().isNotEmpty() }
                onNodeWithTag(glyphTag(Glyphs.SettingsFilled), useUnmergedTree = true).assertExists()
            }
            shellTest(width, height, deepgram = FakeDeepgram().apply { next(Act.Answer(401)) }) { // the key is refused
                askInTheShell()
                awaitCard("Deepgram refused your key. Check it in Settings.")
                tapCard("Open Settings")
                waitUntil("Settings", 5_000) { onAllNodes(hasText("Provider keys")).fetchSemanticsNodes().isNotEmpty() }
            }
        }

        val sends = listOf(
            Triple("Try now", "Your Deepgram credit is used up. Add credit at Deepgram, then try again.", listOf(Act.Answer(402))),
            Triple("Try now", null, listOf(Act.Answer(503))), // its sentence holds a clock time
            Triple("Retry transcription", null, listOf(Act.Answer(400))),
            Triple("Try again anyway", null, listOf(Act.Drop, Act.Drop)),
        )
        for ((label, sentence, answers) in sends) {
            val deepgram = FakeDeepgram().apply { next(*answers.toTypedArray()) }
            shellTest(1280, 900, deepgram = deepgram) { w ->
                askInTheShell()
                if (label == "Try again anyway") repeat(answers.size) { i -> // the app's own next pass; the one after the second loss only asks
                    waitUntil("try ${i + 1}", 10_000) { deepgram.requests == i + 1 }
                    awaitCard("Transcript queued")
                    waitUntil("the backoff", 10_000) { w.jobs() == "QUEUED" }
                    w.clock.now += JobRunner.MAX_BACKOFF_MS
                    runBlocking { w.graph.wakeTranscribe() }
                }
                awaitCard(label)
                sentence?.let { awaitCard(it) }
                assertEquals(answers.size, deepgram.requests, "control: '$label' is there after ${answers.size} requests")
                tapCard(label)
                waitUntil("the transcript after '$label'", 10_000) { w.jobs() == "DONE" }
                assertEquals(answers.size + 1, deepgram.requests, "'$label' sends once")
                waitUntil("the card goes", 5_000) { onAllNodes(hasTestTag(TRANSCRIPT_CARD_TAG)).fetchSemanticsNodes().isEmpty() }
            }
        }
    }

    /** Opens the recording and says yes to its transcript. */
    private fun ComposeUiTest.askInTheShell() {
        onNode(rowMatcher).performClick()
        tapCard("Transcribe…")
        onNodeWithText("Transcribe recording").performClick()
    }

    private fun World.jobs(): String = runBlocking {
        graph.db.useReaderConnection { c -> c.usePrepared("SELECT state FROM job WHERE kind = 'TRANSCRIBE'") { st -> buildList { while (st.step()) add(st.getText(0)) } } }
    }.joinToString()

    /** SELECTED language on the destinations: filled glyph (+ weight 600) on the current one only. */
    @Test
    fun navLabelsAndFilledGlyphOnTheSelectedDestination() {
        for ((w, h) in listOf(1000 to 800, 752 to 835, 360 to 840)) destinations(w, h)
    }

    private fun destinations(width: Int, height: Int) = shellTest(width, height) {
        navItem("Library").assertExists()
        navItem("Settings").assertExists()
        onNodeWithTag(glyphTag(Glyphs.LibraryMusicFilled), useUnmergedTree = true).assertExists()
        onNodeWithTag(glyphTag(Glyphs.Settings), useUnmergedTree = true).assertExists()
        onNodeWithTag(glyphTag(Glyphs.SettingsFilled), useUnmergedTree = true).assertDoesNotExist()
        navItem("Settings").performClick()
        onNodeWithText("Provider keys").assertExists()
        onNodeWithTag(glyphTag(Glyphs.SettingsFilled), useUnmergedTree = true).assertExists()
        onNodeWithTag(glyphTag(Glyphs.LibraryMusic), useUnmergedTree = true).assertExists()
        onNodeWithTag(glyphTag(Glyphs.LibraryMusicFilled), useUnmergedTree = true).assertDoesNotExist()
        navItem("Library").performClick()
        onNode(rowMatcher).assertExists()
    }

    /** E8-error (02-11): a host request (the Mac tray's "Reconnect…") shows Settings, once per emission. */
    @Test
    fun openSettingsRequestShowsSettings() {
        val requests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        shellTest(1000, 800, openSettings = requests) {
            onNodeWithText("Provider keys").assertDoesNotExist()
            assertTrue(requests.tryEmit(Unit))
            waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Provider keys")).fetchSemanticsNodes().isNotEmpty() }
            onNodeWithTag(glyphTag(Glyphs.SettingsFilled), useUnmergedTree = true).assertExists()
            navItem("Library").performClick()
            onNodeWithText("Provider keys").assertDoesNotExist()
            assertTrue(requests.tryEmit(Unit))
            waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Provider keys")).fetchSemanticsNodes().isNotEmpty() }
        }
    }

    /**
     * ED-WR-02, UI-SPEC "The switch of Surface 9, when it could not be stored": it says what the next start would do, for as long as
     * that is something else than what the switch shows, and the helper is back once the files have it.
     */
    @Test
    fun aSwitchThatCouldNotBeStoredSaysSo() = inBothLetters { wide ->
        for ((width, height) in listOf(360 to 840, 1280 to 800)) shellTest(width, height, wide = wide) { w ->
            fun says(what: String, text: String) = waitUntil("$width, $what: $text", 5_000) { onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }
            fun tap() = onNode(hasText("Transcribe new recordings on this device") and hasClickAction()).performScrollTo().performClick()
            fun writable(yes: Boolean) = listOf("prefs.properties", "prefs.copy.properties").forEach { assertTrue(w.platform.dataDir.resolve(it).toFile().setWritable(yes)) }
            val helper = "New recordings go to Deepgram as soon as their audio is safe."
            val refused = "Couldn't save this yet. If the app closes now, it turns"
            navItem("Settings").performClick()
            says("as it is", helper)

            writable(false)
            tap()
            says("a yes that is not stored", "$refused off again.")
            assertTrue(onAllNodes(hasText(helper, substring = true)).fetchSemanticsNodes().isEmpty(), "$width: in place of the helper")
            tap()
            says("the next start has it off, too", helper)

            writable(true)
            tap()
            says("stored", helper)
            writable(false)
            tap()
            says("a no that is not stored", "$refused on again.")
            writable(true)
            w.graph.prefs.calendarOpen = true // any setting that is stored takes this one with it
            says("stored with another one", helper)
            assertEquals(false, LocalPrefs(w.platform.dataDir).transcribeNew)
        }
    }

    /** E8-loading: the shell draws at once, before any sync; the pane shows its own empty state. */
    @Test
    fun shellRendersBeforeAnyData() {
        for ((w, h) in listOf(400 to 880, 360 to 840, 752 to 835)) beforeAnyData(w, h)
    }

    private fun beforeAnyData(width: Int, height: Int) = shellTest(width, height, grant = false) {
        navItem("Library").assertExists()
        onNodeWithText("No recordings yet").assertExists()
        onNodeWithText("Import").assertExists()
    }

    /**
     * ST-WR-03, UI-SPEC "Library that cannot be opened": the screen says that, never "No recordings yet", and "Try again" brings
     * the rows once the library opens. The one here is of a version this app does not know; it must not be replaced by an empty one.
     */
    @Test
    fun aLibraryThatCannotBeOpenedSaysSo() = inBothLetters { wide ->
        for ((width, height) in listOf(360 to 840, 1280 to 800)) {
            fun version(file: Path, n: Int) = BundledSQLiteDriver().open(file.toString()).use {
                it.execSQL("PRAGMA busy_timeout = 5000") // the app may be at its own attempt just now
                it.execSQL("PRAGMA user_version = $n")
            }
            fun library(file: Path) = openVaultDatabase(file).let { db ->
                val row = RecordingEntity(
                    id = "r1", sourceKind = "IMPORT", sourceAccountId = null, sourceKey = "r1", title = TITLE, userTitle = null, userTitleHlc = null,
                    recordedAtMs = 1, durationMs = 5_006, audioVariant = "AUDIO", audioSha256 = null, duplicateOfId = null, folderId = null, folderHlc = null,
                    sourceUpdatedAtMs = null, sourceSchemaVersion = null, sourceMetaJson = null, plaudContentTypes = null, missedListCount = 0,
                    remoteGoneAtMs = null, discoveredAtMs = 1,
                )
                runBlocking { db.recordingDao().insertIgnore(row) }
                db.close()
                version(file, 99)
            }
            shellTest(width, height, grant = false, wide = wide, before = ::library) { w ->
                fun says(text: String) = onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
                waitUntil("the screen says it", 5_000) { says("Couldn't open your recordings") }
                assertTrue(says("They are still on this device. If it is full, free some space, then try again."))
                assertTrue(!says("No recordings yet"))

                onNodeWithText("Try again").performClick() // not yet
                waitForIdle()
                Thread.sleep(200)
                waitForIdle()
                assertTrue(says("Couldn't open your recordings") && !says("No recordings yet"), "after a try that failed")

                version(w.platform.dataDir.resolve("vault.db"), 2)
                onNodeWithText("Try again").performClick()
                waitUntil("the recording is there", 5_000) { onAllNodes(rowMatcher).fetchSemanticsNodes().isNotEmpty() }
                assertTrue(!says("Couldn't open your recordings"))
            }
        }
    }

    /** E8-overflow: on the cover screen Filters collapses to glyph + count, Import keeps its word, the title ellipsizes. */
    @Test
    fun coverTopBarCollapsesFiltersKeepsImport() = runSkikoComposeUiTest(window, Density(1f)) {
        val long = "A folder name long enough to push every action off a four-hundred dp top bar"
        setContent {
            AppTheme(darkTheme = false) {
                CompositionLocalProvider(LocalDateText provides SystemDateText) {
                    Box(Modifier.requiredSize(400.dp, 880.dp)) {
                        LibraryScreen(LibraryUiState(emptyList(), title = long, filterCount = 2), LibraryActions(onFilters = {}), compact = true)
                    }
                }
            }
        }
        onNodeWithContentDescription("Filters · 2").assertExists()
        onNodeWithText("Filters · 2").assertDoesNotExist()
        onNodeWithText("· 2", useUnmergedTree = true).assertExists()
        onNodeWithText("Import").assertExists()
        val out = mutableListOf<TextLayoutResult>()
        onNode(hasText(long), useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(out)
        assertTrue(out.single().lineCount == 1 && out.single().isLineEllipsized(0), "the title ellipsizes first")
        val import = onNodeWithText("Import").getUnclippedBoundsInRoot()
        assertTrue(import.right <= 400.dp, "Import stays on screen at 400 dp (right = ${import.right})")
    }

    /** Fold inner screen: a 334 dp list pane in a medium (not compact) window still shows the view name. */
    @Test
    fun narrowListPaneKeepsTheTitle() = realTopBarKeepsTheTitle(334.dp, compact = false, filterCount = 0)

    @Test
    fun narrowListPaneWithFiltersKeepsTheTitle() = realTopBarKeepsTheTitle(334.dp, compact = false, filterCount = 2)

    /** Fold cover screen, 360 dp. */
    @Test
    fun coverScreenKeepsTheTitle() = realTopBarKeepsTheTitle(360.dp, compact = true, filterCount = 0)

    @Test
    fun coverScreenWithFiltersKeepsTheTitle() = realTopBarKeepsTheTitle(360.dp, compact = true, filterCount = 2)

    /**
     * P5-WR-01: the bar with every button the shell gives it (folders, calendar, Filters, Import). E8: Import keeps
     * its word, the title keeps a readable width, and nothing overlaps or leaves the pane.
     */
    private fun realTopBarKeepsTheTitle(width: Dp, compact: Boolean, filterCount: Int) = runSkikoComposeUiTest(window, Density(1f)) {
        val month = LibraryEngine(TestClock()).monthGrid(YearMonth.of(2026, 12), emptyMap(), null)
        setContent {
            AppTheme(darkTheme = false) {
                CompositionLocalProvider(LocalDateText provides SystemDateText) {
                    Box(Modifier.requiredSize(width, 835.dp)) {
                        LibraryScreen(
                            LibraryUiState(emptyList(), title = "All recordings", filterCount = filterCount, calendar = month),
                            LibraryActions(onFilters = {}, onFolders = {}),
                            compact = compact,
                        )
                    }
                }
            }
        }
        onNodeWithText("Filters").assertDoesNotExist()
        val filters = if (filterCount > 0) "Filters · $filterCount" else "Filters"
        val title = onNode(hasText("All recordings"), useUnmergedTree = true).getUnclippedBoundsInRoot()
        val row = listOf(
            "Folders" to onNodeWithContentDescription("Folders").getUnclippedBoundsInRoot(),
            "title" to title,
            "calendar" to onNodeWithContentDescription("Show calendar").getUnclippedBoundsInRoot(),
            "Filters" to onNodeWithContentDescription(filters).getUnclippedBoundsInRoot(),
            "Import" to onNodeWithText("Import").getUnclippedBoundsInRoot(),
        )
        val layout = row.joinToString { (name, b) -> "$name ${b.left}..${b.right}" }
        assertTrue(title.right - title.left >= 48.dp, "the title keeps room (width = ${title.right - title.left}): $layout")
        for ((a, b) in row.zipWithNext()) assertTrue(a.second.right <= b.second.left, "${a.first} overlaps ${b.first}: $layout")
        assertTrue(row.last().second.right <= width, "Import leaves the pane: $layout")
    }

    private companion object {
        const val TITLE = "Fixture recording one"
        const val SECOND = "Another fixture"
        const val TOKEN = "at_shell_fixture_0001" // pragma: allowlist secret gitleaks:allow (synthetic test bearer)
    }
}
