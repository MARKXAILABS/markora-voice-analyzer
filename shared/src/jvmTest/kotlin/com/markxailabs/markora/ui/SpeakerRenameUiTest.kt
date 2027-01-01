package com.markxailabs.markora.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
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
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.db.SpeakerEntity
import com.markxailabs.markora.fakes.fixed
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.ui.TranscriptEditUiTest.Companion.FIRST
import com.markxailabs.markora.ui.TranscriptEditUiTest.Companion.REFUSED
import com.markxailabs.markora.ui.TranscriptEditUiTest.Companion.SECOND
import com.markxailabs.markora.ui.detail.DetailActions
import com.markxailabs.markora.ui.detail.RecordingDetail
import com.markxailabs.markora.ui.library.LocalDateText
import com.markxailabs.markora.ui.library.RecordingRowModel
import com.markxailabs.markora.ui.shell.DETAIL_PANE_TAG
import com.markxailabs.markora.ui.shell.SystemDateText
import com.markxailabs.markora.ui.transcript.EditResult
import com.markxailabs.markora.ui.transcript.SpeakerLabel
import com.markxailabs.markora.ui.transcript.TranscriptActions
import com.markxailabs.markora.ui.transcript.TranscriptLine
import com.markxailabs.markora.ui.transcript.TranscriptUi
import com.markxailabs.markora.vault.VaultState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The people who speak get their names on every line at once (D-17, UI-SPEC Surface 4, E11). */
@OptIn(ExperimentalTestApi::class)
class SpeakerRenameUiTest {
    private val app = TranscriptEditUiTest()
    private val two = listOf(FIRST to "s1", SECOND to "s2", "nobody" to null)

    private fun ComposeUiTest.label(name: String) = onNode(hasContentDescription("Rename $name") and hasClickAction())
    private fun ComposeUiTest.field() = onNode(hasSetTextAction() and hasAnyAncestor(isDialog()))
    private fun SemanticsNodeInteraction.box(): Rect = getUnclippedBoundsInRoot().let { Rect(it.left.value, it.top.value, it.right.value, it.bottom.value) }
    private fun SemanticsNodeInteraction.typed() = fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    private fun ComposeUiTest.openDialog(name: String) = with(app) {
        label(name).performClick()
        until("the dialog") { count("Rename $name") == 1 }
    }

    private fun ComposeUiTest.closed() = with(app) { until("the dialog to close") { count("Save name") == 0 } }

    private fun ComposeUiTest.rename(name: String, to: String) {
        openDialog(name)
        field().performTextReplacement(to)
        onNodeWithText("Save name").performClick()
        closed()
    }

    /** E11-empty, E11-partial. The label is a target of its own: it asks for the name and is nothing to the player. */
    @Test
    fun tapLabelOpensDialog() = app.shell(mac = true, width = 1000, lines = two) { shown ->
        with(app) {
            val name = onNodeWithText("Speaker 2", useUnmergedTree = true)
            label("Speaker 2").box().let {
                assertTrue(it.width >= 48 && it.height >= 48, "the target is $it")
                assertEquals(name.box().bottomLeft to name.box().right, it.bottomLeft to it.right, "and lies on the name")
            }
            assertEquals(1, count("Speaker 1"))
            assertEquals(1, count("Speaker 2"), "the line that nobody is known to say has no label")
            for (open in listOf({ name.performTouchInput { click() } }, { choose(SECOND, "Rename speaker") }, { label("Speaker 2").requestFocus(); label("Speaker 2").performKeyInput { pressKey(Key.Enter) } })) {
                open()
                until("the dialog") { count("Rename Speaker 2") == 1 }
                field().assertIsFocused()
                assertEquals("", field().typed(), "there is no name to change yet")
                assertEquals(listOf(1, 1, 1), listOf(count("Name"), count("Leave empty to go back to Speaker 2."), count("Save name")))
                onNodeWithText("Keep name").performClick()
                closed()
            }
            assertEquals(emptyList(), shown.moves())
        }
    }

    @Test
    fun emptyNameGoesBack() = app.shell(lines = two) { shown ->
        with(app) {
            rename("Speaker 2", " Anna  B. ")
            until("the name") { count("Anna B.") == 1 }
            openDialog("Anna B.")
            assertEquals("Anna B.", field().typed())
            assertEquals(1, count("Leave empty to go back to Speaker 2."))
            field().performTextReplacement("  ")
            onNodeWithText("Save name").performClick()
            closed()
            until("the number") { count("Speaker 2") == 1 }
            assertEquals(listOf(null, null), runBlocking { shown.graph.db.transcriptDao().speakers(shown.recording).map { it.name } })
            assertEquals(0, count("Undo"), "its way back is the same dialog")
        }
    }

    @Test
    fun twoSpeakersOneName() = app.shell(lines = two) {
        with(app) {
            rename("Speaker 1", "Anna")
            rename("Speaker 2", "Anna")
            until("both names") { count("Anna") == 2 }
        }
    }

    /** E11-error. */
    @Test
    fun refusedRenameSaysSo() = app.shell(lines = two) { shown ->
        with(app) {
            shown.graph.transcript.stampWith { error("a full disk") }
            openDialog("Speaker 1")
            field().performTextReplacement("Anna")
            onNodeWithText("Save name").performClick()
            until("the refusal") { count(REFUSED) == 1 }
            field().assertTextContains("Anna")
            assertEquals(1, count("Speaker 1"))

            shown.graph.transcript.stampWith(shown.graph::nextHlc)
            onNodeWithText("Save name").performClick()
            closed()
            until("the name") { count("Anna") == 1 }
        }
    }

    /** E11-loading: both taps come before the next frame, and the first is still being stored. */
    @Test
    fun doubleSaveNameIsOne() = app.shell(lines = two) { shown ->
        with(app) {
            val asked = AtomicInteger()
            val disk = CompletableDeferred<Unit>()
            shown.graph.transcript.stampWith { asked.incrementAndGet(); disk.await(); shown.graph.nextHlc() }
            openDialog("Speaker 1")
            field().performTextReplacement("Anna")
            val save = assertNotNull(onNodeWithText("Save name").fetchSemanticsNode().config[SemanticsActions.OnClick].action)
            runOnUiThread { repeat(2) { save() } }
            until("the write") { asked.get() > 0 }
            onNodeWithText("Save name").performClick()
            waitForIdle()
            disk.complete(Unit)
            closed()
            until("the name") { count("Anna") == 1 }
            assertEquals(1, asked.get())
        }
    }

    /** D-17: every label at once, and the text stays under the eyes. */
    @Test
    fun renameKeepsScroll() = app.shell(lines = List(60) { "Line $it" to if (it % 2 == 0) "s1" else "s2" }) {
        with(app) {
            onNode(hasScrollToIndexAction() and hasAnyAncestor(hasTestTag(DETAIL_PANE_TAG))).performScrollToIndex(30)
            waitForIdle()
            fun places() = onAllNodes(hasText("Line ", substring = true), useUnmergedTree = true).fetchSemanticsNodes()
                .associate { it.config[SemanticsProperties.Text].single().text to it.positionInRoot }
            val before = places()
            val labels = count("Speaker 1")
            assertTrue(before.size > 5 && labels > 2 && "Line 1" !in before, "$before")
            onAllNodes(hasContentDescription("Rename Speaker 1"))[1].performClick()
            until("the dialog") { count("Rename Speaker 1") == 1 }
            field().performTextReplacement("Anna")
            onNodeWithText("Save name").performClick()
            closed()
            until("the names") { count("Anna") == labels }
            assertEquals(0, count("Speaker 1"))
            assertEquals(before, places())
        }
    }

    /** What is being typed in a line has nothing to do with who says it. */
    @Test
    fun renameLeavesTheEditor() = app.shell(lines = two) { shown ->
        with(app) {
            edit(FIRST, "we met Anna")
            openDialog("Speaker 1")
            field().performTextReplacement("Ben")
            onNodeWithText("Save name").performClick()
            closed()
            until("the name") { count("Ben") == 1 }
            onNode(hasSetTextAction()).assertTextContains("we met Anna")
            assertEquals(listOf(FIRST, SECOND, "nobody"), shown.stored(), "and nothing is stored by it")
            onNodeWithText("Save").performClick()
            until("the save") { shown.stored()[0] == "we met Anna" }
        }
    }

    /** Folding builds the screen anew. */
    @Test
    fun dialogSurvivesFold() = app.shell(lines = two) { shown ->
        with(app) {
            openDialog("Speaker 2")
            for (width in listOf(752, 360)) {
                shown.window(width)
                waitForIdle()
                assertEquals(1, count("Rename Speaker 2"), "$width")
            }
        }
    }

    /** E11-long-text (M-05): the title wraps, the field scrolls; the hint and the refusal are whole. A long name in the header: `menuAndEditorAt280`. */
    @Test
    fun longNameFits() = inBothLetters { wide ->
        for (scale in listOf(1f, 1.3f)) for (width in listOf(280, 312, 360, 720)) runSkikoComposeUiTest(Size(width.toFloat(), 800f), Density(1f, scale)) {
            val what = "$width x$scale"
            val actions = TranscriptActions(
                onRenameSpeaker = {}, naming = MutableStateFlow(SpeakerEntity("s1", "r", 12, LONG_NAME)), onSaveName = { _, _ -> EditResult.Refused },
            )
            setContent {
                AppTheme(darkTheme = false) {
                    WideLetters(wide) {
                        CompositionLocalProvider(LocalDateText provides SystemDateText) {
                            Box(Modifier.requiredSize(width.dp, 800.dp)) {
                                RecordingDetail(
                                    RecordingRowModel("r", "Site visit", 1_764_000_000_000L, 600_000L, SourceKind.PLAUD, VaultState.SAFE, null, remoteGone = false, folderId = null),
                                    fixed(PlayerState(PlayerStatus.PAUSED, 0, 600_000, 1.0f, null)), DetailActions(),
                                    transcript = TranscriptUi.Loaded("r", listOf(TranscriptLine(1, 0, 900, "s1", "one", edited = false)), listOf(SpeakerLabel("s1", LONG_NAME))),
                                    transcriptActions = actions,
                                )
                            }
                        }
                    }
                }
            }
            waitForIdle()
            fun part(text: String) = onNode(hasText(text) and hasAnyAncestor(isDialog()), useUnmergedTree = true)
            fun whole(text: String): Rect {
                val layout = part(text).layout()
                val last = layout.lineCount - 1
                assertFalse(layout.didOverflowHeight || layout.isLineEllipsized(last) || layout.getLineEnd(last, visibleEnd = true) < text.length, "$what: '$text' is cut")
                return part(text).box().also { assertTrue(it.left >= 0 && it.right <= width && it.top >= 0 && it.bottom <= 800, "$what: '$text' at $it") }
            }
            val title = whole("Rename $LONG_NAME")
            val (keep, save) = whole("Keep name") to whole("Save name")
            val hint = whole("Leave empty to go back to Speaker 12.")
            assertTrue(title.bottom <= field().box().top && hint.bottom <= minOf(keep.top, save.top), "$what: one below the other")
            assertEquals(LONG_NAME, field().typed())
            assertEquals(1, field().layout().lineCount, "$what: the name scrolls in one line")

            onNodeWithText("Save name").performClick()
            waitForIdle()
            assertTrue(whole(REFUSED).bottom <= minOf(whole("Keep name").top, whole("Save name").top), "$what: the refusal stands over the buttons")
            assertEquals(LONG_NAME, field().typed(), "$what: the name is still there")
            val out = File("build/renders/longNameFits-x$scale${if (wide) "-wide" else ""}-$width.png")
            out.parentFile.mkdirs()
            ImageIO.write(onNode(isDialog()).captureToImage().toAwtImage(), "png", out)
        }
    }

    /** The name is a target of 48 dp, and no line is higher for it: also where "Edited" stands on a second row of the header. */
    @Test
    fun targetMakesNoLineHigher() = inBothLetters { wide ->
        for (scale in listOf(1f, 1.3f, 2f)) for (name in listOf("Al", LONG_NAME)) runSkikoComposeUiTest(Size(280f, 800f), Density(1f, scale)) {
            var onName by mutableStateOf<((String) -> Unit)?>(null)
            val line = TranscriptLine(1, 36_000_000L, 36_000_900L, "s1", "one", edited = true)
            setContent {
                AppTheme(darkTheme = false) {
                    WideLetters(wide) {
                        CompositionLocalProvider(LocalDateText provides SystemDateText) {
                            Box(Modifier.requiredSize(280.dp, 800.dp)) {
                                RecordingDetail(
                                    RecordingRowModel("r", "Site visit", 1_764_000_000_000L, 600_000L, SourceKind.PLAUD, VaultState.SAFE, null, remoteGone = false, folderId = null),
                                    fixed(PlayerState(PlayerStatus.PAUSED, 0, 600_000, 1.0f, null)), DetailActions(),
                                    transcript = TranscriptUi.Loaded("r", listOf(line), listOf(SpeakerLabel("s1", name))),
                                    transcriptActions = TranscriptActions(onGoTo = { _, _ -> }, onEdit = { _, _ -> }, onRenameSpeaker = onName),
                                )
                            }
                        }
                    }
                }
            }
            waitForIdle()
            fun text() = onNodeWithText("one", useUnmergedTree = true).box() // under the header
            val before = text()
            onName = {}
            waitForIdle()
            val target = label(name).box()
            val what = "'$name' x$scale"
            assertTrue(target.width >= 48 && target.height >= 48, "$what: $target")
            assertTrue(onNodeWithText("10:00:00", useUnmergedTree = true).box().left >= target.right + 7.5f, "$what: the time is not under it")
            assertEquals(before, text(), what)
        }
    }

    private fun SemanticsNodeInteraction.layout() =
        mutableListOf<TextLayoutResult>().also { fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(it) }.single()

    private companion object {
        const val LONG_NAME = "Sample Speaker With Forty Letters In All"
    }
}
