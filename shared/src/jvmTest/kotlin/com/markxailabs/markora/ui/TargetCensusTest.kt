package com.markxailabs.markora.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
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
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.app.AlertKind
import com.markxailabs.markora.app.AppAlert
import com.markxailabs.markora.app.Backlog
import com.markxailabs.markora.app.NoKeyNote
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.db.SpeakerEntity
import com.markxailabs.markora.library.LibraryQuery
import com.markxailabs.markora.player.PlayerError
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.transcript.TranscriptState
import com.markxailabs.markora.transcript.findAll
import com.markxailabs.markora.ui.alerts.ALERT_BANNER_TAG
import com.markxailabs.markora.ui.alerts.AlertBanners
import com.markxailabs.markora.ui.alerts.alertCopy
import com.markxailabs.markora.ui.detail.DetailActions
import com.markxailabs.markora.ui.detail.RecordingDetail
import com.markxailabs.markora.ui.detail.STATUS_CARD_TAG
import com.markxailabs.markora.ui.library.FilterPanel
import com.markxailabs.markora.ui.library.LocalDateText
import com.markxailabs.markora.ui.library.RecordingRow
import com.markxailabs.markora.ui.library.RecordingRowModel
import com.markxailabs.markora.ui.shell.DETAIL_PANE_TAG
import com.markxailabs.markora.ui.shell.SystemDateText
import com.markxailabs.markora.ui.transcript.CardState
import com.markxailabs.markora.ui.transcript.FindUi
import com.markxailabs.markora.ui.transcript.FollowState
import com.markxailabs.markora.ui.transcript.Found
import com.markxailabs.markora.ui.transcript.LineDraft
import com.markxailabs.markora.ui.transcript.SpeakerLabel
import com.markxailabs.markora.ui.transcript.TRANSCRIPT_CARD_TAG
import com.markxailabs.markora.ui.transcript.TranscriptActions
import com.markxailabs.markora.ui.transcript.TranscriptCardModel
import com.markxailabs.markora.ui.transcript.TranscriptLine
import com.markxailabs.markora.ui.transcript.TranscriptNotice
import com.markxailabs.markora.ui.transcript.TranscriptUi
import com.markxailabs.markora.ui.transcript.rememberFollowState
import com.markxailabs.markora.vault.VaultState
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import java.io.File
import java.nio.file.Paths
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The line of one measurement of the UI-SPEC ("Measurements owed at execution") with the numbers the tests took. A part is
 * there only after its checks held, so a case that failed or did not run leaves `pass=no`. [last]: what passes here but is
 * not the whole measurement, because its rest needs the phone, ends in `pass=fold`.
 */
internal class Proof(private val id: String, private vararg val parts: String, private val last: String = "yes") {
    private val taken: MutableMap<String, String> = ConcurrentHashMap()

    fun took(part: String, numbers: String) {
        require(part in parts) { part }
        taken[part] = numbers
    }

    fun say() = println("PROOF $id: " + parts.joinToString("; ") { "$it: ${taken[it] ?: "not measured"}" } + " pass=" + if (parts.all { it in taken }) last else "no")
}

/** The detail with everything this phase put on it, over a small stand-in for the controllers. What is pressed goes to [acts]. */
internal class PhaseScreen(
    val lines: List<TranscriptLine>, speakers: List<SpeakerLabel> = listOf(SpeakerLabel("s1", "Speaker 1"), SpeakerLabel("s2", "Speaker 2")),
) {
    val acts = mutableListOf<String>()
    var ui by mutableStateOf<TranscriptUi>(TranscriptUi.Loaded("r", lines, speakers))
    var card by mutableStateOf<TranscriptCardModel?>(null)
    var current by mutableStateOf<Int?>(null)
    var row by mutableStateOf(recordingRow())
    var skipSilence by mutableStateOf(false)
    val player = MutableStateFlow(PlayerState(PlayerStatus.PAUSED, 0, 600_000, 1f, null))
    val drafts = MutableStateFlow(emptyMap<String, LineDraft>())
    val find = MutableStateFlow<FindUi?>(null)
    val naming = MutableStateFlow<SpeakerEntity?>(null)
    val notices = Channel<TranscriptNotice>(Channel.UNLIMITED)
    lateinit var follow: FollowState

    private val actions = TranscriptActions(
        onTranscribe = { _, language -> acts += "transcribe $language" },
        onGoTo = { line, _ -> acts += "go ${line.id}" },
        onCardAct = { acts += "${it.act}" },
        drafts = drafts,
        onEdit = { line, _ -> acts += "edit ${line.id}"; edit(line) },
        onSaveDraft = { acts += "save" },
        onDropDraft = { acts += "drop" },
        onPlayFrom = { acts += "play ${it.id}" },
        onUseMachineText = { acts += "machine ${it.id}" },
        onRenameSpeaker = { acts += "rename $it"; naming.value = SpeakerEntity(it, "r", 1) },
        naming = naming,
        onEndNaming = { naming.value = null },
        canUndo = MutableStateFlow(true),
        onUndo = { acts += "undo $it" },
        notices = notices.receiveAsFlow(),
        find = find,
        onFind = { find.value = FindUi() },
        onFindStep = { acts += "step $it" },
        onReplace = { acts += "replace $it" },
        onCloseFind = { acts += "close find" },
        onWholeWords = { acts += "whole words" },
    )

    fun edit(line: TranscriptLine, failed: Boolean = false) {
        drafts.value = mapOf("r" to LineDraft(line.id, line.text, edited = line.edited, failed = failed))
    }

    /** The bar with its count, as the controller gives it. */
    fun search(query: String, at: Int = 0) {
        find.value = FindUi(query, query, found = Found(query, false, lines, findAll(lines.map { it.text }, query, false)), at = at)
    }

    @Composable
    fun Detail(width: Int, height: Int) = Box(Modifier.requiredSize(width.dp, height.dp)) {
        RecordingDetail(
            row, player,
            DetailActions(
                onPlayPause = { acts += "play" }, onSeek = { acts += "seek" }, onSkip = { acts += "skip" }, skipSilence = skipSilence,
                onSkipSilence = { acts += "silence" }, onRename = {}, onFileDetails = { null }, onOpenSettings = { acts += "settings" },
                onRetryPlayback = { acts += "retry playback" },
            ),
            onBack = { acts += "back" }, transcript = ui, currentLine = current, transcriptActions = actions, transcriptCard = card,
            follow = rememberFollowState("r").also { follow = it },
        )
    }

    companion object {
        /** A recording as far along as it gets: both badges, a date, a length. */
        fun recordingRow(title: String = "Site visit") = RecordingRowModel(
            "r", title, 1_764_000_000_000L, 600_000L, SourceKind.PLAUD, VaultState.SAFE, null, remoteGone = false, folderId = null,
            verifiedAtMs = 1_764_000_100_000L, transcriptState = TranscriptState.TRANSCRIBED,
        )

        fun line(id: Long, text: String, speaker: String? = "s1", edited: Boolean = false) = TranscriptLine(id, id * 4_000, id * 4_000 + 3_000, speaker, text, edited)

        /** Lines of every kind by turns: a new voice, the same one again, an edited line, one without a voice, one that was cleared. */
        fun mixedLines(n: Int) = List(n) { i ->
            val text = if (i % 7 == 6) "" else listOf("Hello there", TranscriptListUiTest.ENGLISH, TranscriptListUiTest.HINDI, "नमस्ते", TranscriptListUiTest.MIXED)[i % 5] + " $i"
            line(i + 1L, text, listOf("s1", "s1", "s2", null)[i % 4], edited = i % 3 == 2 || i % 7 == 6)
        }
    }
}

/** [content] in the app's theme at a pane's size. Density 1: a dp is a pixel. */
@OptIn(ExperimentalTestApi::class)
internal fun inFrame(
    width: Int, height: Int, fontScale: Float = 1f, dark: Boolean = false, wide: Boolean = false, content: @Composable () -> Unit, check: ComposeUiTest.() -> Unit,
) = runSkikoComposeUiTest(Size(width.toFloat(), height.toFloat()), Density(1f, fontScale)) {
    setContent {
        AppTheme(darkTheme = dark) {
            WideLetters(wide) { CompositionLocalProvider(LocalDateText provides SystemDateText, content = content) }
        }
    }
    waitForIdle()
    check()
}

internal val repository: File = Paths.get(System.getProperty("markora.fixtures")).parent.parent.toFile()

/** What the two apps are built from, by file name and without its comments. */
internal val productSources: Map<String, String> by lazy {
    val comments = Regex("""/\*.*?\*/|(?<!:)//[^\n]*""", RegexOption.DOT_MATCHES_ALL)
    val files = listOf("shared", "androidApp", "desktopApp").flatMap { File(repository, "$it/src").listFiles().orEmpty().toList() }
        .filter { it.name.endsWith("Main") || it.name == "main" }
        .flatMap { dir -> dir.walkTopDown().filter { it.extension == "kt" }.map { it.name to it.readText().replace(comments, "") }.toList() }
    files.toMap().also { assertEquals(files.size, it.size, "two files of one name: one of them would not be looked at") }
}

internal fun SemanticsNodeInteraction.box(): Rect = getUnclippedBoundsInRoot().let { Rect(it.left.value, it.top.value, it.right.value, it.bottom.value) }

/** Where a finger can be put down (M-06), what the shared controls reached (M-09). */
@OptIn(ExperimentalTestApi::class)
class TargetCensusTest {
    // ---- M-06 -----------------------------------------------------------------------------------------------

    private class Target(val node: SemanticsNode, val name: String, val inList: Boolean, val box: Rect) {
        fun isInside(other: Target) = generateSequence(node.parent) { it.parent }.any { it.id == other.node.id }
        override fun toString() = "'$name' at $box"
    }

    private fun SemanticsNode.says() =
        (config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }).joinToString(" ").take(40)

    /**
     * Where a finger reaches it: what Compose adds around a control that is drawn smaller, and the control itself otherwise.
     * Not the node's own touch bounds where it is as big as that: at the edge of a list they stand for what is no longer on screen.
     */
    private fun SemanticsNode.reach(): Rect = Rect(positionInRoot, Size(size.width.toFloat(), size.height.toFloat())).let { drawn ->
        if (drawn.width >= 48 && drawn.height >= 48) drawn else touchBoundsInRoot
    }

    /** Everything that takes a press, with the part of it that is on screen: what has scrolled under the edge of the list takes none there. */
    private fun ComposeUiTest.targets(): List<Target> {
        val list = onNode(hasScrollToIndexAction()).box()
        fun of(nodes: List<SemanticsNode>) = nodes.map { n ->
            val inList = generateSequence(n.parent) { it.parent }.any { SemanticsActions.ScrollToIndex in it.config }
            Target(n, n.says(), inList, n.reach().let { if (inList) it.intersect(list) else it })
        }
        val presses = onAllNodes(hasClickAction() or hasSetTextAction()).fetchSemanticsNodes()
        val slides = onAllNodes(hasContentDescription("Seek")).fetchSemanticsNodes()
        // A list keeps items that it has laid out and not placed: they are in the tree, but not on screen.
        return of((presses + slides).distinctBy { it.id }.filter { it.layoutInfo.isPlaced }).filter { !it.box.isEmpty }
    }

    private class Census(var targets: Int = 0, var smallest: Float = Float.MAX_VALUE, var exempt: Int = 0, var nested: Int = 0, val seen: MutableSet<String> = sortedSetOf())

    /** Sizes and overlaps of every target that is on screen now. */
    private fun ComposeUiTest.count(what: String, into: Census) {
        val list = onNode(hasScrollToIndexAction()).box()
        val all = targets()
        into.targets += all.size
        for (t in all) {
            // The slider has no click action, so its node does not tell how far a finger reaches: 44 dp are drawn. [slider] puts it down there.
            val whole = t.node.reach().let { if (t.name == "Seek") Rect(it.left, it.center.y - 24, it.right, it.center.y + 24) else it }
            // A target that is cut by the edge of the list is measured at another position, where it is whole.
            if (t.inList && (whole.top < list.top || whole.bottom > list.bottom)) continue
            // Compose lets every control reach 48 dp, so that alone could never fail. What counts is the room it holds for itself,
            // its collar included: where that is less, its reach lies on what stands next to it.
            val held = t.node.layoutInfo.let { if (t.name == "Seek") whole.size else Size(it.width.toFloat(), it.height.toFloat()) }
            val (across, down) = minOf(whole.width, held.width) to minOf(whole.height, held.height)
            assertTrue(across >= 48 && down >= 48, "$what: '${t.name}' is $across x $down")
            into.smallest = minOf(into.smallest, across, down)
            into.seen += t.name
        }
        for (i in all.indices) for (j in i + 1 until all.size) {
            val (a, b) = all[i] to all[j]
            if (!a.box.overlaps(b.box)) continue
            if (a.isInside(b) || b.isInside(a)) { into.nested++; continue }
            val floats = listOf(a, b).filter { it.name in FLOATING }
            val exempt = floats.size == 1 && (if (floats[0] === a) b else a).inList
            assertTrue(exempt, "$what: $a lies on $b")
            into.exempt++
        }
    }

    /** A tap at [at] of [target] does [act], and nothing else. */
    private fun ComposeUiTest.reachesOnly(what: String, s: PhaseScreen, act: List<String>, target: SemanticsNodeInteraction, at: Offset? = null) {
        s.acts.clear()
        target.performTouchInput { click(at ?: center) }
        waitForIdle()
        assertEquals(act, s.acts, "$what: the tap")
    }

    private val backToLine = hasText(BACK) and hasClickAction()

    /** M-06, with every control of the detail on screen that can be there together, at three places of the list. */
    @Test
    fun targetsAndGroups() {
        val census = Census()
        inBothLetters { wide ->
            for (width in listOf(280, 360, 720)) for (scale in listOf(1f, 1.3f)) for (card in listOf(null, LOST)) {
                val what = "$width x$scale ${if (wide) "wide" else ""} ${if (card == null) "" else "notice"}"
                floating(what, census, width, scale, wide, card)
                editing("$what, editing", census, width, scale, wide, card)
            }
            for (width in listOf(280, 312, 360, 720)) alone("$width card", census, width, wide)
        }
        for (name in listOf("Recording options", "Back", "Line options", "Rename Speaker 1", "Play", "Seek", "Skip silence", "Previous match", "Next match", "Close find", "Whole words",
            "Replace", "Save", "Keep as it was", "Try again anyway", BACK, "Undo")) assertTrue(census.seen.any { name in it }, "'$name' was never whole on screen: ${census.seen}")
        assertTrue(census.nested > 0 && census.exempt > 0, "control: both kinds of overlap are under test")
        println(
            "PROOF M-06: ${census.targets} sightings of a target at 3 scroll positions and more, smallest side ${census.smallest} dp, 0 overlaps; not counted: " +
                "${census.exempt} times one of the 2 floating controls over an item of the list, ${census.nested} times a target inside its line; ${groups()} pass=yes",
        )
    }

    private fun floating(what: String, census: Census, width: Int, scale: Float, wide: Boolean, card: TranscriptCardModel?) {
        val s = PhaseScreen(PhaseScreen.mixedLines(40)).apply { this.card = card }
        inFrame(width, HEIGHT, scale, wide = wide, content = { s.Detail(width, HEIGHT) }) {
            val last = (if (card == null) 1 else 2) + s.lines.size - 1
            runOnIdle { s.follow.left() }
            s.notices.trySend(TranscriptNotice("Line saved.", "act"))
            waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Undo")).fetchSemanticsNodes().isNotEmpty() }
            for ((where, item) in listOf("top" to 0, "middle" to last / 2, "end" to last)) {
                s.current = if (where == "top") s.lines.lastIndex else 0
                onNode(hasScrollToIndexAction()).performScrollToIndex(item)
                if (where == "end") onNode(hasScrollToIndexAction()).performTouchInput { repeat(3) { down(center); moveBy(Offset(0f, -200f)); up() } }
                runOnIdle { s.follow.left() } // as after a scroll of the user's own
                waitForIdle()
                assertEquals(1, onAllNodes(backToLine).fetchSemanticsNodes().size, "$what $where: the way back is there")
                count("$what $where", census)
            }
            // The end of the list: both let the last line out from under them.
            val end = onNode(hasContentDescription("Line options") and hasAnyAncestor(hasText(s.lines.last().text))).box()
            val lastLine = onNode(hasText(s.lines.last().text) and hasClickAction()).box()
            assertTrue(lastLine.bottom <= onNode(backToLine).box().top && end.bottom <= onNode(hasText("Undo") and hasClickAction()).box().top, "$what: the last line clears both")

            // A tap on what floats, with a line under it, reaches nothing under it.
            onNode(hasScrollToIndexAction()).performScrollToIndex(last / 2)
            runOnIdle { s.follow.left() }
            waitForIdle()
            val back = onNode(backToLine)
            assertTrue(targets().any { it.inList && it.box.overlaps(back.box()) }, "$what: control: something lies under the way back")
            reachesOnly("$what: the way back", s, emptyList(), back)
            assertEquals(0, onAllNodes(backToLine).fetchSemanticsNodes().size, "$what: and it went back")
            reachesOnly("$what: Undo", s, listOf("undo act"), onNode(hasText("Undo") and hasClickAction()))

            // The slider is 48 dp high for a finger, and no less.
            val slider = onNode(hasContentDescription("Seek"))
            for (y in listOf(-1.5f, slider.box().height + 1.5f)) reachesOnly("$what: the slider at $y", s, listOf("seek"), slider, Offset(slider.box().width / 2, y))

            // What is inside a line is a target of its own.
            onNode(hasScrollToIndexAction()).performScrollToIndex(if (card == null) 1 else 2)
            waitForIdle()
            reachesOnly("$what: the line", s, listOf("go 1"), onNode(hasText(s.lines[0].text) and hasClickAction()), Offset(4f, 4f))
            reachesOnly("$what: the menu", s, emptyList(), onNode(hasContentDescription("Line options") and hasAnyAncestor(hasText(s.lines[0].text))))
            reachesOnly("$what: an item of the menu", s, listOf("play 1"), onNode(hasText("Play from here") and hasAnyAncestor(isPopup())))
            reachesOnly("$what: the name", s, listOf("rename s1"), onAllNodes(hasContentDescription("Rename Speaker 1") and hasClickAction())[0])
            onNodeWithText("Keep name").performClick()
            waitForIdle()
            if (card != null) {
                onNode(hasScrollToIndexAction()).performScrollToIndex(1)
                waitForIdle()
                val act = onNodeWithText("Try again anyway")
                // Where it does not fit it is cut by the edge, or the way back lies on it, as it may: a scroll frees it from both.
                val list = onNode(hasScrollToIndexAction()).box()
                if (act.box().bottom > list.bottom) act.performScrollTo()
                waitForIdle()
                onAllNodes(backToLine).fetchSemanticsNodes().singleOrNull()?.takeIf { it.boundsInRoot.overlaps(act.box()) }?.let { over ->
                    runOnIdle { s.follow.list.dispatchRawDelta(act.box().bottom - over.boundsInRoot.top) }
                    waitForIdle()
                }
                count("$what: at the notice", census)
                reachesOnly("$what: the notice", s, listOf("TRY_ANYWAY"), act)
            }
        }
    }

    /** An open editor whose save was refused, under the find bar, with the snackbar. The list stands still, so there is no way back on screen. */
    private fun editing(what: String, census: Census, width: Int, scale: Float, wide: Boolean, card: TranscriptCardModel?) {
        val s = PhaseScreen(PhaseScreen.mixedLines(40)).apply { this.card = card }
        inFrame(width, 1_200, scale, wide = wide, content = { s.Detail(width, 1_200) }) {
            val before = if (card == null) 1 else 2
            s.search("Hello")
            s.notices.trySend(TranscriptNotice("Line saved.", "act"))
            waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Undo")).fetchSemanticsNodes().isNotEmpty() }
            for (i in listOf(0, s.lines.size / 2, s.lines.lastIndex)) {
                onNode(hasScrollToIndexAction()).performScrollToIndex(before + i)
                s.edit(s.lines[i], failed = true)
                waitForIdle()
                assertEquals(1, onAllNodes(hasText("Save") and hasClickAction()).fetchSemanticsNodes().size, "$what: the editor of line $i is open")
                count("$what line $i", census)
            }
            // The last line has 60 words: in the narrowest pane its editor is higher than what is left of the list, so its buttons are scrolled to.
            for ((label, act) in listOf("Save" to "save", "Keep as it was" to "drop")) {
                val button = onNode(hasText(label) and hasClickAction()).performScrollTo()
                waitForIdle()
                count("$what: at '$label'", census)
                reachesOnly("$what: '$label'", s, listOf(act), button)
            }
        }
    }

    /** The card in the place of the text, and the card in the place of the player. */
    private fun alone(what: String, census: Census, width: Int, wide: Boolean) {
        val s = PhaseScreen(emptyList()).apply { ui = TranscriptUi.Empty; card = LOST }
        inFrame(width, HEIGHT, 1.3f, wide = wide, content = { s.Detail(width, HEIGHT) }) {
            count(what, census)
            val act = onNodeWithText("Try again anyway").performScrollTo() // the longest card is higher than the narrowest pane
            waitForIdle()
            count("$what, at its button", census)
            reachesOnly(what, s, listOf("TRY_ANYWAY"), act)
            s.player.value = s.player.value.copy(status = PlayerStatus.ERROR, error = PlayerError.DECODE_FAILED)
            waitForIdle()
            count(what, census)
            reachesOnly(what, s, listOf("retry playback"), onNodeWithText("Retry playback"))
        }
    }

    /** What belongs together stands together: the painted room between two lines against that inside one. The smallest of all is named. */
    private fun groups(): String {
        var least = Float.MAX_VALUE
        var at = ""
        for (wide in listOf(false, true)) for (width in listOf(280, 360, 720)) for (scale in listOf(1f, 1.3f, 2f)) {
            val lines = List(8) { PhaseScreen.line(it + 1L, "word $it", listOf("s1", "s1", "s2", null)[it % 4], edited = it % 2 == 1) }
            val s = PhaseScreen(lines)
            inFrame(width, 3_000, scale, wide = wide, content = { s.Detail(width, 3_000) }) {
                fun text(of: String) = onNode(hasText(of), useUnmergedTree = true).box()
                for (i in 1 until lines.size) {
                    val line = onNode(hasText(lines[i].text) and hasClickAction()).fetchSemanticsNode()
                    // What the header says, from the unmerged texts that lie in this line above its words.
                    val header = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()
                        .filter { it.boundsInRoot.top >= line.boundsInRoot.top && it.boundsInRoot.bottom <= text(lines[i].text).top + 0.5f }
                    assertTrue(header.isNotEmpty(), "$width x$scale: line $i has a header")
                    val inside = text(lines[i].text).top - header.maxOf { it.boundsInRoot.bottom }
                    val between = header.minOf { it.boundsInRoot.top } - text(lines[i - 1].text).bottom
                    assertTrue(between >= 2 * inside && inside >= 0, "$width x$scale: $between between lines ${i - 1} and $i, $inside inside one")
                    val ratio = between / inside.coerceAtLeast(1f)
                    if (ratio < least) { least = ratio; at = "${between.toInt()} dp between lines and ${inside.toInt()} dp inside at the closest" }
                }
            }
        }
        return at
    }

    // ---- M-09 -----------------------------------------------------------------------------------------------

    private fun ratio(a: Color, b: Color) = (maxOf(a.luminance(), b.luminance()) + 0.05f) / (minOf(a.luminance(), b.luminance()) + 0.05f)

    /** Of a control with round corners: the ground around it, its border, and what it is filled with beside its border. */
    private fun PixelMap.parts(): Triple<Color, Color, Color> {
        val ground = this[0, 0]
        val left = (0 until width).first { this[it, height / 2] != ground }
        return Triple(ground, this[left, height / 2], this[left + 3, height / 2])
    }

    /** How often each file calls [name], without the place where it is declared. */
    private fun calls(name: String): Map<String, Int> = productSources.mapValues { (_, code) -> Regex("""(?<!fun )(?<!fun Modifier\.)\b$name\s*\(""").findAll(code).count() }.filterValues { it > 0 }

    /** S-1 to S-6, each where it is drawn. The numbers asked for are those of the UI-SPEC; a place that is new or gone fails here by name. */
    @Test
    fun sharedFixesCounted() {
        // S-1: two badges in two places.
        val s = PhaseScreen(PhaseScreen.mixedLines(12)).apply { current = 1 }
        var badges = 0
        inFrame(800, HEIGHT, content = { Column { RecordingRow(s.row, selected = true, onClick = {}, onRetry = {}); s.Detail(800, 700) } }) {
            badges = onAllNodes(hasTestTag(STATE_BADGE_TAG), useUnmergedTree = true).fetchSemanticsNodes().size
        }
        assertEquals(4, badges, "S-1: places of a badge")
        assertEquals(setOf("VaultStateBadge.kt", "TranscriptStateBadge.kt"), calls("StateBadge").keys, "S-1: who draws one")

        // S-2.
        assertEquals(mapOf("TranscriptLineItem.kt" to 1), calls("currentLineRail"), "S-2")

        // S-4: every banner that asks for something has a border that stands out, in both themes.
        val asking = AlertKind.entries.map { AppAlert(it, 2, 1, NoKeyNote.ON_HOLD, Backlog(listOf("a"), 60_000, 60_000, 0)) }.filter { alertCopy(it).run { actionNeeded && actions.isNotEmpty() } }
        assertEquals(11, asking.size, "S-4: banners that need an act and have one: ${asking.map { it.kind }}")
        var worst = Float.MAX_VALUE
        for (dark in listOf(false, true)) for (alert in asking) inFrame(700, 400, dark = dark, content = { AlertBanners(listOf(alert), { {} }) }) {
            for (action in alertCopy(alert).actions) {
                val (ground, border) = onNode(hasText(action.label) and hasClickAction() and hasAnyAncestor(hasTestTag(ALERT_BANNER_TAG))).captureToImage().toPixelMap().parts()
                val r = ratio(border, ground)
                assertTrue(r >= 3, "S-4: ${alert.kind} '${action.label}' dark=$dark: $r")
                worst = minOf(worst, r)
            }
        }

        // S-3: a chip is a border and never a fill. Each of the three sites is rendered with a chip that is on.
        assertEquals(mapOf("FilterSheet.kt" to 1, "FindBar.kt" to 1, "PlayerBar.kt" to 1), calls("QuietFilterChip"), "S-3: sites")
        assertEquals(mapOf("AppTheme.kt" to 1), calls("FilterChip"), "S-3: a bare chip")
        var chips = 0
        fun ComposeUiTest.chip(label: String) {
            val (around, border, inside) = onNode(hasText(label) and hasClickAction()).captureToImage().toPixelMap().parts()
            assertEquals(around, inside, "S-3: '$label' is filled")
            assertTrue(ratio(border, around) >= 3, "S-3: the border of '$label': ${ratio(border, around)}")
            chips++
        }
        s.skipSilence = true
        s.search("Hello")
        s.find.value = s.find.value!!.copy(wholeWords = true)
        inFrame(800, HEIGHT, content = { s.Detail(800, HEIGHT) }) { chip("Skip silence"); chip("Whole words") }
        inFrame(400, 1_400, content = { Surface { FilterPanel(LibraryQuery(sources = setOf(SourceKind.PLAUD)), {}) } }) { chip("Plaud") }
        assertEquals(3, chips)

        // S-5: the same card says why there is no text, what a second run does, and why nothing plays.
        var cards = 0
        for ((ui, error) in listOf(TranscriptUi.Empty to null, s.ui to null, s.ui to PlayerError.DECODE_FAILED)) {
            s.find.value = null
            s.ui = ui
            s.card = if (error == null) LOST else null
            s.player.value = PlayerState(if (error == null) PlayerStatus.PAUSED else PlayerStatus.ERROR, 0, 600_000, 1f, error)
            inFrame(400, HEIGHT, content = { s.Detail(400, HEIGHT) }) {
                val px = onNodeWithTag(if (error == null) TRANSCRIPT_CARD_TAG else STATUS_CARD_TAG).captureToImage().toPixelMap()
                assertEquals(LightColors.surfaceContainerHighest, px[4, 4], "S-5: the ground of the card")
                cards++
            }
        }
        assertEquals(3, cards)
        assertEquals(mapOf("TranscriptCard.kt" to 1, "RecordingDetail.kt" to 1), calls("StatusCard"), "S-5: the card and the notice are one call, the player's place the other")

        // S-6.
        assertEquals(mapOf("LibraryScreen.kt" to 1, "RecordingDetail.kt" to 1), calls("QuietSnackbarHost"), "S-6: hosts")
        assertEquals(setOf("AppTheme.kt"), calls("SnackbarHost").keys + calls("Snackbar").keys, "S-6: a bare host")

        val (labels, moved) = renamed()
        println(
            "PROOF M-09: $badges badge places, 1 rail call site, ${asking.size} banners with a border of at least %.2f:1, $chips chip sites and 0 bare chips, $cards cards, 2 snackbar hosts; ".format(worst) +
                "a rename changed $labels of $labels visible labels and moved the text by $moved px pass=yes",
        )
    }

    /** One name for every label of that voice, in the real app; gives how many were on screen and how far the text moved. */
    private fun renamed(): Pair<Int, Float> {
        val app = TranscriptEditUiTest()
        var said = 0
        var most = 0f
        app.shell(lines = List(60) { "Line $it" to if (it % 2 == 0) "s1" else "s2" }) {
            with(app) {
                onNode(hasScrollToIndexAction() and hasAnyAncestor(hasTestTag(DETAIL_PANE_TAG))).performScrollToIndex(30)
                waitForIdle()
                fun places() = onAllNodes(hasText("Line ", substring = true), useUnmergedTree = true).fetchSemanticsNodes()
                    .associate { it.config[SemanticsProperties.Text].single().text to it.positionInRoot.y }
                val before = places()
                said = count("Speaker 1")
                assertTrue(said > 2 && before.size > 5, "control: $said labels, ${before.size} lines")
                onAllNodes(hasContentDescription("Rename Speaker 1"))[1].performClick()
                until("the dialog") { count("Rename Speaker 1") == 1 }
                onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextReplacement("Anna")
                onNodeWithText("Save name").performClick()
                until("the names") { count("Anna") == said && count("Save name") == 0 }
                assertEquals(0, count("Speaker 1"))
                val after = places()
                assertEquals(before.keys, after.keys)
                most = before.maxOf { (line, y) -> abs(after.getValue(line) - y) }
                assertEquals(0f, most, "the text moved")
            }
        }
        return said to most
    }

    private companion object {
        const val HEIGHT = 900
        const val BACK = "Back to current line"

        /** The two controls of M-06 that may lie over the items of the list. */
        val FLOATING = setOf(BACK, "Undo")
        val LOST = TranscriptCardModel(CardState.AnswerLost("about US$1.20", 4, "about US$1.20"), "run", 3, 8)
    }
}
