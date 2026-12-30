package com.markxailabs.markora.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import com.markxailabs.markora.app.TranscriptController
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.fakes.FakeDeepgram
import com.markxailabs.markora.fakes.fixed
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.transcribe.RunWorld
import com.markxailabs.markora.transcript.SttLanguages
import com.markxailabs.markora.ui.detail.DetailActions
import com.markxailabs.markora.ui.detail.RecordingDetail
import com.markxailabs.markora.ui.library.LocalDateText
import com.markxailabs.markora.ui.library.RecordingRowModel
import com.markxailabs.markora.ui.shell.SystemDateText
import com.markxailabs.markora.ui.transcript.TranscribeDialog
import com.markxailabs.markora.ui.transcript.TranscriptUi
import com.markxailabs.markora.vault.VaultState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** D-02, D-05, D-14: the one dialog that spends money. What it asks for, what it says it costs, and that it stays put. */
@OptIn(ExperimentalTestApi::class)
class TranscribeDialogUiTest {
    /** The dialog alone. Density 1: a dp is a pixel. */
    private class Stage {
        var again by mutableStateOf(false)
        var open by mutableStateOf(true)
        var paid = emptySet<String>()
        val asked = mutableListOf<String>()
    }

    private fun dialog(
        width: Int = 800, height: Int = 840, fontScale: Float = 1f, dark: Boolean = false, wide: Boolean = false, oneSpace: Boolean = false,
        durationMs: Long? = 2_520_000, again: Boolean = false, paid: Set<String> = emptySet(), check: ComposeUiTest.(Stage) -> Unit,
    ) = runSkikoComposeUiTest(Size(width.toFloat(), height.toFloat()), Density(1f, fontScale)) {
        val s = Stage().also { it.again = again; it.paid = paid }
        setContent {
            AppTheme(darkTheme = dark) {
                Letters(wide, oneSpace) {
                    if (s.open) {
                        TranscribeDialog(durationMs, s.again, isPaid = { it in s.paid }, onDismiss = { s.open = false }, onTranscribe = { s.asked += it; s.open = false })
                    }
                }
            }
        }
        waitForIdle()
        check(s)
    }

    private fun ComposeUiTest.radio(label: String) = onNode(hasText(label) and RADIO)
    private fun ComposeUiTest.radios() = onAllNodes(RADIO).fetchSemanticsNodes().map { n -> n.config[SemanticsProperties.Text].joinToString { it.text } }
    private fun ComposeUiTest.isThere(text: String) = onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    /** On a real vault: a transcript that is paid for and stored is named as kept, and taking it sends nothing and queues nothing. */
    @Test
    fun keptResultSendsNothing() = inBothLetters { wide -> with(RunWorld()) {
        launch {
            val recording = import(FakeDeepgram.plaudLike(1, bytes = 100_000))
            val multi = request(recording)
            pass()
            assertRequests(1, "control: paid once")
            val before = assertNotNull(runs.get(multi)).activeHlc
            suspend fun jobs() = db.jobDao().byDedupe("TRANSCRIBE", multi)
            val job = jobs()

            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val transcript = TranscriptController(db, scope, requests) { _, _, _ -> }
            try {
                transcript.open(recording)
                runSkikoComposeUiTest(Size(800f, 840f), Density(1f)) {
                    setContent {
                        AppTheme(darkTheme = false) {
                            WideLetters(wide) {
                                CompositionLocalProvider(LocalDateText provides SystemDateText) {
                                    val ui by transcript.ui.collectAsState()
                                    RecordingDetail(
                                        RecordingRowModel(recording, "Standup", 1_764_000_000_000L, 2_520_000L, SourceKind.PLAUD, VaultState.SAFE, null, remoteGone = false, folderId = null),
                                        fixed(PlayerState(PlayerStatus.IDLE, 0, null, 1f, null)), DetailActions(onRename = {}), transcript = ui, transcriptActions = transcript.actions,
                                    )
                                }
                            }
                        }
                    }
                    waitUntil("the lines", 5_000) { transcript.ui.value is TranscriptUi.Loaded }
                    onNodeWithContentDescription("Recording options").performClick()
                    onNodeWithText("Transcribe again…").performClick()
                    waitUntil("the kept sentence", 5_000) { isThere(KEPT) }
                    assertFalse(onAllNodes(hasText("about US$", substring = true)).fetchSemanticsNodes().isNotEmpty(), "no price beside it")
                    onNodeWithText("Use kept transcript").assertIsDisplayed()

                    radio("Hindi").performClick() // not paid: the price is back
                    onNodeWithText("42 min, about US$0.18. $CHARGE").assertIsDisplayed()
                    onNode(hasText("Transcribe again") and BUTTON).assertExists()
                    radio("Mixed Hindi + English").performClick()

                    onNodeWithText("Use kept transcript").performClick()
                    waitUntil("the request to be answered", 5_000) { runBlocking { runs.get(multi) }?.activeHlc != before }
                }
            } finally {
                assertNotNull(scope.coroutineContext[Job]).cancelAndJoin()
            }
            repeat(2) { pass() }
            assertRequests(1, "the kept one was used")
            assertEquals(1, runs.observeRuns(recording).first().size, "no second run")
            assertEquals(job, jobs(), "and its job was not queued again")
        }
    } }

    @Test
    fun languageDialogFilters() = inBothLetters { wide -> dialog(wide = wide) { s ->
        radio("Mixed Hindi + English").assertIsSelected()
        onNodeWithText("42 min, about US$0.22. $CHARGE").assertIsDisplayed()
        onNodeWithText("Other language…").performClick()
        onNodeWithText("Choose a language").assertIsDisplayed()
        onNodeWithText("Choose language").assertIsNotEnabled() // nothing in the list is chosen yet
        val field = onNode(hasSetTextAction())
        field.assert(hasText("Filter languages"))

        field.performTextReplacement("tam")
        assertEquals(listOf("Tamil"), radios())
        onNodeWithText("Choose language").assertIsNotEnabled() // a match is not a choice until it is taken
        field.performTextReplacement(" TAM ")
        assertEquals(listOf("Tamil"), radios())
        field.performTextReplacement("tamm")
        assertEquals(emptyList(), radios())
        onNodeWithText("No language matches").assertIsDisplayed()
        field.performTextReplacement("tam")
        radio("Tamil").performClick()
        radio("Tamil").assertIsSelected()
        field.performTextReplacement("urdu")
        onNodeWithText("Choose language").assertIsNotEnabled() // the choice is out of sight
        field.performTextReplacement("")
        onNodeWithText("No language matches").assertDoesNotExist()
        radio("Tamil").assertIsDisplayed() // the whole list again, with the choice in view
        radio("Tamil").assertIsSelected()
        onNodeWithText("Choose language").assertIsEnabled()
        onNodeWithText("Choose language").performClick()

        // Back on the first one, with the choice and its price.
        onNodeWithText("Transcribe this recording").assertIsDisplayed()
        radio("Other language: Tamil").assertIsSelected()
        radio("Mixed Hindi + English").assertIsNotSelected()
        onNodeWithText("42 min, about US$0.18. $CHARGE").assertIsDisplayed()

        // The list opens where the choice is, and leaving it changes nothing.
        radio("Other language: Tamil").performClick()
        radio("Tamil").assertIsDisplayed()
        radio("Tamil").assertIsSelected()
        radio("Telugu").performClick()
        onNodeWithText("Keep current choice").performClick()
        radio("Other language: Tamil").assertIsSelected()

        // Another row can be taken; the language stays named for the way back.
        radio("English").performClick()
        radio("English").assertIsSelected()
        radio("Other language: Tamil").assertIsNotSelected()
        radio("Other language: Tamil").performClick()
        radio("English").assertIsSelected()
        field.performTextReplacement("tam")
        radio("Tamil").performClick()
        onNodeWithText("Choose language").performClick()
        assertEquals(emptyList(), s.asked)
        onNodeWithText("Transcribe recording").performClick()
        assertEquals(listOf("ta"), s.asked)
    } }

    /** Enter right after opening never spends, also when the first dialog comes back from the list. */
    @Test
    fun safeButtonHasFocus() = inBothLetters { wide ->
        for ((again, safe) in mapOf(false to "Don't transcribe", true to "Keep this transcript")) dialog(wide = wide, again = again) { s ->
            onNodeWithText(safe).assertIsFocused()
            onNodeWithText("Other language…").performClick()
            onNodeWithText("Keep current choice").performClick()
            waitForIdle()
            onNodeWithText(safe).assertIsFocused()
            onNodeWithText(safe).performKeyInput { pressKey(Key.Enter) }
            assertEquals(false to emptyList<String>(), s.open to s.asked, "Enter keeps things as they are")
        }
    }

    /** Hindi is paid for here and the others are not, so the sentence and the confirm change with the choice. */
    @Test
    fun buttonsDoNotMove() = inBothLetters { wide ->
        val rows = mutableSetOf<Set<Int>>()
        for (width in listOf(280, 360, 800)) for (scale in listOf(1f, 1.3f)) for (again in listOf(false, true)) for (length in listOf(2_520_000L, null)) {
            dialog(width, fontScale = scale, wide = wide, again = again, durationMs = length, paid = setOf("hi")) {
                val (safe, confirm) = if (again) "Keep this transcript" to "Transcribe again" else "Don't transcribe" to "Transcribe recording"
                val what = "$width dp, scale $scale, again = $again, $length ms"
                val cost = if (length == null) "The length of this recording isn't known, so the cost can't be estimated. $CHARGE" else "42 min, about US$0.22. $CHARGE"
                fun places(confirmNow: String) = listOf(safe, confirmNow).map { onNode(hasText(it) and BUTTON).getUnclippedBoundsInRoot() }
                val before = places(confirm)
                val lines = mutableSetOf(onNodeWithText(cost).layout().lineCount)
                assertTrue(onAllNodes(hasText(KEPT)).fetchSemanticsNodes().isEmpty(), what)

                radio("Hindi").performClick()
                assertEquals(before, places("Use kept transcript"), "$what: kept")
                lines += onNodeWithText(KEPT).layout().lineCount
                radio("English").performClick()
                assertEquals(before, places(confirm), "$what: one language")
                rows += lines
                onNode(hasText(confirm) and BUTTON).performClick() // an unknown length stops nobody
                assertEquals(listOf("en"), it.asked, what)
            }
        }
        assertTrue(rows.any { it.size == 2 }, "control: the sentences differ in rows somewhere, or this proves nothing: $rows")
    }

    /** A phone on its side: the price is whole and in view when the dialog opens, and every row and both buttons can be reached. */
    @Test
    fun aLowWindowShowsThePriceFirst() = inBothLetters { wide ->
        // A test window gives a dialog 320 dp here, a real phone on its side about 540. At 1.3 the letters need 40 dp more height for that.
        for ((height, scale) in listOf(360 to 1f, 400 to 1.3f)) for (oneSpace in oneSpaceFor(wide)) for (again in listOf(false, true)) {
            dialog(840, height, scale, wide = wide, oneSpace = oneSpace, again = again) { s ->
                val what = "scale $scale, one space $oneSpace, again $again"
                val cost = "42 min, about US$0.22. $CHARGE"
                render("low-$scale-$wide-$oneSpace-$again")
                assertEquals(onNodeWithText(cost).getUnclippedBoundsInRoot(), onNodeWithText(cost).getBoundsInRoot(), "$what: the price is whole")
                for (label in listOf("Mixed Hindi + English", "Hindi", "Other language…", "English")) radio(label).performScrollTo().assertIsDisplayed()
                radio("English").performClick()
                for (label in listOf(if (again) "Transcribe again" else "Transcribe recording", if (again) "Keep this transcript" else "Don't transcribe")) {
                    val button = onNode(hasText(label) and BUTTON)
                    assertEquals(button.getUnclippedBoundsInRoot(), button.getBoundsInRoot(), "$what: '$label'")
                }
                onNode(hasText(if (again) "Transcribe again" else "Transcribe recording") and BUTTON).performClick()
                assertEquals(listOf("en"), s.asked, what)
            }
        }
    }

    /** The Fold's cover, and the narrowest pane there is (M-05), with letters as wide as the widest system font, and the longest name there is. */
    @Test
    fun dialogsAt360() = inBothLetters { wide ->
        val longest = SttLanguages.ALL.maxBy { it.name.length }.name
        for (scale in listOf(1f, 1.3f)) for (dark in themesFor(wide)) for (oneSpace in oneSpaceFor(wide)) for (w in listOf(280, 360)) {
            val h = 840
            dialog(w, h, scale, dark, wide, oneSpace, again = true, paid = setOf("hi")) { s ->
                val what = "$w x $h, scale $scale, dark $dark, one space $oneSpace"
                fun reach(label: String) {
                    radio(label).performScrollTo().assertIsDisplayed()
                    val box = radio(label).getUnclippedBoundsInRoot()
                    assertTrue(box.bottom.value - box.top.value >= 48f, "$what: '$label' is ${box.bottom - box.top} high")
                }
                onNodeWithText("Other language…").performScrollTo().performClick()
                render("list-$w-$scale-$dark-$wide-$oneSpace")
                textsWhole("$what, list", w, h)
                val field = onNode(hasSetTextAction())
                field.performTextReplacement("tamm")
                textsWhole("$what, no match", w, h, of = setOf("No language matches", "Keep current choice", "Choose language", "Choose a language"))
                field.performTextReplacement("")
                onNode(hasScrollToIndexAction()).performScrollToNode(hasText(longest))
                radio(longest).assertIsDisplayed()
                radio(longest).performClick()
                textsWhole("$what, list", w, h, of = setOf(longest, "Keep current choice", "Choose language", "Choose a language"))
                onNodeWithText("Choose language").performClick()

                for (label in listOf("Mixed Hindi + English", "Hindi", "English", "Other language: $longest")) reach(label)
                radio("Hindi").performScrollTo().performClick()
                textsWhole("$what, kept", w, h, of = setOf(KEPT, "Keep this transcript", "Use kept transcript"))
                radio("Other language: $longest").performScrollTo()
                render("dialog-$w-$scale-$dark-$wide-$oneSpace")
                textsWhole(what, w, h, of = setOf(KEPT, "Transcribe again", "Keep this transcript", "Other language: $longest"))
                radio("English").performScrollTo().performClick()
                textsWhole(what, w, h, of = setOf("42 min, about US$0.18. $CHARGE", "Keep this transcript"))
                onNode(hasText("Transcribe again") and BUTTON).performClick()
                assertEquals(listOf("en"), s.asked, what)
            }
        }
    }

    /** Both titles, every kind of price and both buttons as the dialog opens, from the narrowest pane to the widest a dialog gets. */
    @Test
    fun titlesPricesAndButtonsAreWhole() = inBothLetters { wide ->
        val prices = mapOf(
            2_520_000L to "42 min, about US$0.22. $CHARGE",
            108_000_000L to "30 h 00 min, about US$9.70. $CHARGE",
            null to "The length of this recording isn't known, so the cost can't be estimated. $CHARGE",
        )
        val rows = mutableSetOf<Int>()
        // A dialog is never wider than 560 dp: on a Mac the price takes one row there with Android's small text, 0.85, and two at 1.0.
        for (w in listOf(280, 360, 800)) for (scale in listOf(0.85f, 1f, 1.3f)) for (oneSpace in oneSpaceFor(wide)) for (again in listOf(false, true)) for ((length, price) in prices) {
            dialog(w, 840, scale, wide = wide, oneSpace = oneSpace, durationMs = length, again = again) { s ->
                val what = "$w dp, scale $scale, one space $oneSpace, again $again, $length ms"
                val title = if (again) "Transcribe again" else "Transcribe this recording"
                val (safe, confirm) = if (again) "Keep this transcript" to "Transcribe again" else "Don't transcribe" to "Transcribe recording"
                textsWhole(what, w, 840)
                textsWhole(what, w, 840, of = setOf(title, price, safe, confirm))
                for (node in listOf(onNodeWithText(price), onNode(hasText(safe) and BUTTON), onNode(hasText(confirm) and BUTTON))) {
                    assertEquals(node.getUnclippedBoundsInRoot(), node.getBoundsInRoot(), "$what: in view")
                }
                rows += onNodeWithText(price).layout().lineCount
                onNode(hasText(confirm) and BUTTON).performClick()
                assertEquals(listOf("multi"), s.asked, what)
            }
        }
        assertTrue(2 in rows && rows.max() > 2, "control: a price on two rows and on more is under test: $rows") // one row depends on the system's font
    }

    /** Every text in the window (or each of [of]) is laid out whole, breaks no word, and lies inside the window. */
    private fun ComposeUiTest.textsWhole(what: String, width: Int, height: Int, of: Set<String>? = null) {
        val texts = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
        val found = mutableSetOf<String>()
        for (i in texts.fetchSemanticsNodes().indices) {
            val layout = texts[i].layout()
            val text = layout.layoutInput.text.text
            if (of != null && text !in of) continue
            found += text
            assertFalse(layout.didOverflowHeight, "$what: '$text' overflows its height")
            assertEquals(text.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true), "$what: '$text' is cut")
            for (l in 0 until layout.lineCount) assertTrue(layout.getLineRight(l) <= layout.size.width + 0.5f, "$what: '$text' is wider than its place")
            for (l in 0 until layout.lineCount - 1) assertTrue(text[layout.getLineEnd(l) - 1] == ' ', "$what: '$text' breaks inside a word")
            if (of == null) continue
            val box = texts[i].getUnclippedBoundsInRoot()
            assertTrue(box.left.value >= 0 && box.right.value <= width && box.top.value >= 0 && box.bottom.value <= height, "$what: '$text' leaves the window: $box")
        }
        assertEquals(of ?: found, found, what)
    }

    private fun ComposeUiTest.render(name: String) {
        val out = File("build/renders/transcribe-$name.png") // for a person to look at
        out.parentFile.mkdirs()
        val roots = onAllNodes(isRoot())
        ImageIO.write(roots[roots.fetchSemanticsNodes().size - 1].captureToImage().toAwtImage(), "png", out)
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.layout(): TextLayoutResult =
        mutableListOf<TextLayoutResult>().also { fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(it) }.single()

    /**
     * [WideLetters]. In the ordinary run the system's letters, with the default family by name, because without it a test is told
     * the layout of another, narrower font.
     */
    @Composable
    private fun Letters(wide: Boolean, oneSpace: Boolean, content: @Composable () -> Unit) {
        if (wide) return WideLetters(oneSpace = oneSpace, content = content)
        fun TextStyle.named() = copy(fontFamily = FontFamily.Default)
        val t = AppTypography
        MaterialTheme(
            MaterialTheme.colorScheme,
            typography = t.copy(
                headlineSmall = t.headlineSmall.named(), titleSmall = t.titleSmall.named(), labelLarge = t.labelLarge.named(),
                bodyLarge = t.bodyLarge.named(), bodyMedium = t.bodyMedium.named(), bodySmall = t.bodySmall.named(),
            ),
            content = content,
        )
    }

    /** The wide run twice: also with the space of weight 600 at weight 400. A chosen row makes its style bold by itself and needs that space. */
    private fun oneSpaceFor(wide: Boolean) = if (wide) listOf(false, true) else listOf(false)

    private companion object {
        const val CHARGE = "Your Deepgram account is charged, or its free credit is used."
        const val KEPT = "Already transcribed with this setting. The kept result is used and nothing is sent to Deepgram."
        val RADIO = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
        val BUTTON = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
    }
}
