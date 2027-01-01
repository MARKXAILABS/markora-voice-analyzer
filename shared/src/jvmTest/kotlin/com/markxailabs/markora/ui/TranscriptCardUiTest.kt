package com.markxailabs.markora.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.app.TranscriptController
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.fakes.FakeDeepgram.Act
import com.markxailabs.markora.fakes.FakeDeepgram
import com.markxailabs.markora.fakes.fixed
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.transcribe.RunWorld
import com.markxailabs.markora.transcript.SttPrice
import com.markxailabs.markora.transcript.TranscriptState
import com.markxailabs.markora.ui.detail.DetailActions
import com.markxailabs.markora.ui.detail.RecordingDetail
import com.markxailabs.markora.ui.library.LocalDateText
import com.markxailabs.markora.ui.library.RecordingRowModel
import com.markxailabs.markora.ui.shell.SystemDateText
import com.markxailabs.markora.ui.transcript.CardAct
import com.markxailabs.markora.ui.transcript.CardState
import com.markxailabs.markora.ui.transcript.Hold
import com.markxailabs.markora.ui.transcript.RunFault
import com.markxailabs.markora.ui.transcript.TRANSCRIPT_CARD_TAG
import com.markxailabs.markora.ui.transcript.TranscriptActions
import com.markxailabs.markora.ui.transcript.TranscriptCardModel
import com.markxailabs.markora.ui.transcript.TranscriptLine
import com.markxailabs.markora.ui.transcript.TranscriptUi
import com.markxailabs.markora.ui.transcript.transcriptCardCopy
import com.markxailabs.markora.vault.VaultState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** UI-SPEC Surface 5 (D-06, D-14, D-19): why there is no transcript, what can be done about it, and what that costs. */
@OptIn(ExperimentalTestApi::class)
class TranscriptCardUiTest {
    private val inCard = hasAnyAncestor(hasTestTag(TRANSCRIPT_CARD_TAG))
    private val button = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
    private val row = RecordingRowModel("r", "Standup", 1_764_000_000_000L, HALF_HOUR, SourceKind.PLAUD, VaultState.SAFE, null, remoteGone = false, folderId = null)

    /** The detail with whatever it is told. Density 1: a dp is a pixel. */
    private class Stage(ui: TranscriptUi, card: TranscriptCardModel?) {
        var ui by mutableStateOf(ui)
        var card by mutableStateOf(card)
        var line by mutableStateOf<Int?>(null)
        val acts = mutableListOf<String>()
    }

    private fun detail(
        ui: TranscriptUi, card: TranscriptCardModel?, wide: Boolean = false, model: RecordingRowModel = row, height: Int = 900, width: Int = 600, fontScale: Float = 1f,
        check: ComposeUiTest.(Stage) -> Unit,
    ) = runSkikoComposeUiTest(Size(width.toFloat(), height.toFloat()), Density(1f, fontScale)) {
        val s = Stage(ui, card)
        setContent {
            AppTheme(darkTheme = false) {
                WideLetters(wide) {
                    CompositionLocalProvider(LocalDateText provides SystemDateText) {
                        Box(Modifier.requiredSize(width.dp, height.dp)) {
                            RecordingDetail(
                                model, fixed(PlayerState(PlayerStatus.PAUSED, 0, HALF_HOUR, 1f, null)), DetailActions(onOpenSettings = { s.acts += "settings" }),
                                transcript = s.ui, currentLine = s.line,
                                transcriptActions = TranscriptActions(
                                    onTranscribe = { _, _ -> s.acts += "transcribe" }, onGoTo = { line, _ -> s.acts += "go ${line.id}" },
                                    onCardAct = { s.acts += "${it.act}" },
                                ),
                                transcriptCard = s.card,
                            )
                        }
                    }
                }
            }
        }
        waitForIdle()
        check(s)
    }

    /** What the card on screen says: headline, body, and its button if it has one. */
    private fun ComposeUiTest.said(): List<String> =
        onAllNodes(inCard and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNodes().map { n -> n.config[SemanticsProperties.Text].joinToString { it.text } }

    private fun ComposeUiTest.cards() = onAllNodes(hasTestTag(TRANSCRIPT_CARD_TAG)).fetchSemanticsNodes().size
    private fun ComposeUiTest.buttons() = onAllNodes(inCard and button).fetchSemanticsNodes().size

    private fun lines(n: Int) = TranscriptUi.Loaded("r", List(n) { TranscriptLine(it + 1L, it * 1_000L, it * 1_000L + 900, null, "Line $it", edited = false) }, emptyList())

    // ---- where it stands ------------------------------------------------------------------------------------

    /** E1-empty, E1-zero-one-many: after the title and the metadata, in place of the list; one line is an ordinary line. */
    @Test
    fun cardTakesThePlaceOfTheList() = inBothLetters { wide ->
        detail(TranscriptUi.Empty, NOT_TRANSCRIBED, wide) { s ->
            assertEquals(1, cards())
            val title = onNodeWithText("Standup").getUnclippedBoundsInRoot()
            val last = onNodeWithText("Safe").getUnclippedBoundsInRoot() // the last line of the metadata
            val card = onNodeWithTag(TRANSCRIPT_CARD_TAG).getUnclippedBoundsInRoot()
            assertTrue(title.bottom <= last.top && last.bottom <= card.top, "title, metadata, card")
            assertTrue(card.top - last.bottom < 40.dp, "nothing between them")
            onNode(inCard and button).performClick()
            waitForIdle()
            onNodeWithText("Transcribe this recording").assertExists()

            s.card = null
            s.ui = lines(0)
            waitForIdle()
            assertEquals(listOf("No speech found", NO_WORDS), said())
            assertEquals(0, buttons())

            s.ui = lines(1)
            waitForIdle()
            assertEquals(0, cards())
            onNode(hasText("Line 0") and hasClickAction()).assertExists()

            s.ui = TranscriptUi.Unreadable
            waitForIdle()
            assertEquals(listOf("Couldn't open this transcript", "It is still stored on this device. Close the recording and open it again."), said())
            s.ui = TranscriptUi.Loading
            waitForIdle()
            assertEquals(0, cards())
        }
    }

    /** No card with nothing behind it: the audio is not here to be sent, or a transcript is there and nobody asked for another. */
    @Test
    fun noCardWhereThereIsNothingToSay() {
        val away = row.copy(vaultState = VaultState.DOWNLOADING)
        val failed = TranscriptCardModel(CardState.Failed(RunFault.PROVIDER, "about US$0.16"), "run")
        for (card in listOf(NOT_TRANSCRIBED, TranscriptCardModel(CardState.NeedsKey), failed)) detail(TranscriptUi.Empty, card, model = away) { assertEquals(0, cards(), "$card") }
        for (card in listOf(NOT_TRANSCRIBED, TranscriptCardModel(CardState.NeedsKey))) detail(lines(2), card) { assertEquals(0, cards(), "$card") }
        detail(TranscriptUi.Empty, failed) { assertEquals(1, cards(), "control") }
    }

    // ---- what it says ---------------------------------------------------------------------------------------

    private class Case(val name: String, val card: TranscriptCardModel, val headline: String, val body: String, val act: CardAct?)

    private fun run(state: CardState, done: Long = 0, total: Long = 1, sentAgain: Boolean = false) = TranscriptCardModel(state, "run", done, total, sentAgain)

    /** One case per row of the table in the UI-SPEC, then P-1 and P-2. */
    private val cases: List<Case> = listOf(
        Case("not transcribed", NOT_TRANSCRIBED, "Not transcribed", "This recording is 30 min, about US$0.16 at Deepgram.", CardAct.TRANSCRIBE),
        Case(
            "not transcribed, unknown length", TranscriptCardModel(CardState.NotTranscribed(null, null)), "Not transcribed", UNKNOWN, CardAct.TRANSCRIBE,
        ),
        Case("no key", TranscriptCardModel(CardState.NeedsKey), "Not transcribed", "Add your Deepgram key in Settings to transcribe this recording.", CardAct.OPEN_SETTINGS),
        Case("switch off, on Android", TranscriptCardModel(CardState.NotHere(HALF_HOUR_PRICE, onMac = false)), "Not transcribed here", "About US$0.16 at Deepgram. $YOUR_MAC", CardAct.TRANSCRIBE),
        Case("switch off, on a Mac", TranscriptCardModel(CardState.NotHere(HALF_HOUR_PRICE, onMac = true)), "Not transcribed here", "About US$0.16 at Deepgram. $OTHER_DEVICE", CardAct.TRANSCRIBE),
        Case("switch off, unknown length", TranscriptCardModel(CardState.NotHere(null, onMac = false)), "Not transcribed here", "$UNKNOWN $YOUR_MAC", CardAct.TRANSCRIBE),
        Case("queued", run(CardState.Queued()), "Transcript queued", "It starts when the recordings before it are done.", null),
        Case("retrying, no connection", run(CardState.Queued(AT, RunFault.NO_CONNECTION)), "Transcript queued", "No connection. Trying again at $TIME.", CardAct.TRY_NOW),
        Case(
            "retrying, a broken upload", run(CardState.Queued(AT, RunFault.NO_CONNECTION, HALF_HOUR_PRICE)), "Transcript queued",
            "No connection. Trying again at $TIME. Each try may cost about US$0.16.", CardAct.TRY_NOW,
        ),
        Case("retrying, busy", run(CardState.Queued(AT, RunFault.BUSY)), "Transcript queued", "Deepgram is busy. Trying again at $TIME.", CardAct.TRY_NOW),
        Case("retrying, a problem", run(CardState.Queued(AT, RunFault.PROVIDER)), "Transcript queued", "Deepgram had a problem. Trying again at $TIME.", CardAct.TRY_NOW),
        Case("retrying, this device", run(CardState.Queued(AT, RunFault.DEVICE)), "Transcript queued", "Trying again at $TIME.", CardAct.TRY_NOW),
        Case("background limit", run(CardState.WaitsForApp), "Transcript queued", "It continues when the app is open.", null),
        Case("transcribing, one part", run(CardState.Transcribing), "Transcribing", APPEARS, null),
        Case("transcribing, several", run(CardState.Transcribing, 13, 33), "Transcribing 39%", "13 of 33 parts are done. The transcript appears here when all of them are.", null),
        Case("transcribing, one of several", run(CardState.Transcribing, 1, 3), "Transcribing 33%", "1 of 3 parts is done. The transcript appears here when all of them are.", null),
        Case("held, no key", run(CardState.OnHold(Hold.NO_KEY)), "Transcript on hold", "Add your Deepgram key in Settings.", CardAct.OPEN_SETTINGS),
        Case("held, key refused", run(CardState.OnHold(Hold.KEY_REFUSED)), "Transcript on hold", "Deepgram refused your key. Check it in Settings.", CardAct.OPEN_SETTINGS),
        Case(
            "held, no credit", run(CardState.OnHold(Hold.NO_CREDIT)), "Transcript on hold",
            "Your Deepgram credit is used up. Add credit at Deepgram, then try again.", CardAct.TRY_NOW,
        ),
        Case(
            "failed, refused audio", run(CardState.Failed(RunFault.REFUSED_AUDIO, HALF_HOUR_PRICE)), "Transcript failed",
            "Deepgram couldn't read this audio. Trying again may cost about US$0.16.", CardAct.RETRY,
        ),
        Case(
            "failed, no connection", run(CardState.Failed(RunFault.NO_CONNECTION, HALF_HOUR_PRICE)), "Transcript failed",
            "Couldn't reach Deepgram after several tries. Trying again may cost about US$0.16.", CardAct.RETRY,
        ),
        Case(
            "failed, a problem", run(CardState.Failed(RunFault.PROVIDER, HALF_HOUR_PRICE)), "Transcript failed",
            "Deepgram had a problem several times. Trying again may cost about US$0.16.", CardAct.RETRY,
        ),
        Case(
            "failed, this device", run(CardState.Failed(RunFault.DEVICE, HALF_HOUR_PRICE)), "Transcript failed",
            "This device couldn't finish the job after several tries. Trying again may cost about US$0.16.", CardAct.RETRY,
        ),
        Case("failed, unknown length", run(CardState.Failed(RunFault.DEVICE, null)), "Transcript failed", "This device couldn't finish the job after several tries. $UNKNOWN", CardAct.RETRY),
        Case(
            "failed, some parts done", run(CardState.Failed(RunFault.PROVIDER, "about US$1.50"), 28, 33), "Transcript failed",
            "Deepgram had a problem several times. 28 of 33 parts are done and kept. Retry does only the rest, about US$1.50.", CardAct.RETRY,
        ),
        Case(
            "failed, one part done", run(CardState.Failed(RunFault.REFUSED_AUDIO, "about US$0.30"), 1, 2), "Transcript failed",
            "Deepgram couldn't read this audio. 1 of 2 parts is done and kept. Retry does only the rest, about US$0.30.", CardAct.RETRY,
        ),
        Case(
            "failed with every part done", run(CardState.Failed(RunFault.DEVICE, null), 1, 1), "Transcript failed",
            "This device couldn't finish the job after several tries. Your paid result is kept.", CardAct.RETRY,
        ),
        Case("answer not understood", run(CardState.NeedsUpdate), "Transcript failed", "Needs an app update. Your paid result is kept.", null),
        Case(
            "sent again, one part", run(CardState.Transcribing, sentAgain = true), "Transcribing",
            "Deepgram's first answer didn't arrive, so this recording is being sent again. $APPEARS", null,
        ),
        Case(
            "sent again, several parts", run(CardState.Queued(AT, RunFault.NO_CONNECTION), 3, 33, sentAgain = true), "Transcript queued",
            "Deepgram's first answer didn't arrive, so this part is being sent again. No connection. Trying again at $TIME.", null,
        ),
        Case("lost again, one part", run(CardState.AnswerLost(HOUR_PRICE, 0, null)), "Deepgram's answer was lost", LOST, CardAct.TRY_ANYWAY),
        Case(
            "lost again, several parts", run(CardState.AnswerLost(HOUR_PRICE, 4, "about US$1.20"), 28, 33), "Deepgram's answer was lost",
            "28 of 33 parts are done and kept. $LOST The 4 parts not sent yet come after it, about US$1.20 more.", CardAct.TRY_ANYWAY,
        ),
        Case(
            "lost again, the first of two", run(CardState.AnswerLost(HOUR_PRICE, 1, "about US$0.30"), 0, 2), "Deepgram's answer was lost",
            "$LOST The 1 part not sent yet comes after it, about US$0.30 more.", CardAct.TRY_ANYWAY,
        ),
    )

    /** Every row of the table, as the card shows it, with the act of its button. P-2 and "Couldn't open" are in [cardTakesThePlaceOfTheList]. */
    @Test
    fun everyStateSaysItsCopy() = inBothLetters { wide ->
        detail(TranscriptUi.Empty, null, wide) { s ->
            for (c in cases) {
                s.card = c.card
                s.acts.clear()
                waitForIdle()
                assertEquals(listOfNotNull(c.headline, c.body, c.act?.label), said(), c.name)
                assertEquals(if (c.act == null) 0 else 1, buttons(), c.name)
                if (c.act == null) continue
                onNode(inCard and button).performClick()
                waitForIdle()
                when (c.act) {
                    CardAct.TRANSCRIBE -> onNodeWithText("Don't transcribe").performClick() // its dialog, which asks once more
                    CardAct.OPEN_SETTINGS -> assertEquals(listOf("settings"), s.acts, c.name)
                    else -> assertEquals(listOf("${c.act}"), s.acts, c.name)
                }
                waitForIdle()
            }
        }
    }

    /** The sentences that are fixed in the UI-SPEC, whole, with the price of a stored upload of 60 minutes. Nothing says that a request was free. */
    @Test
    fun exactFixedWording() {
        fun body(card: TranscriptCardModel) = transcriptCardCopy(card, again = false, SystemDateText::time).body
        assertEquals(
            "We can't tell whether Deepgram charged for this. Trying again may cost about US$0.31.",
            body(run(CardState.AnswerLost(SttPrice.aboutUsd(3_600_000, "multi"), 0, null))),
        )
        assertTrue(body(TranscriptCardModel(CardState.NotHere(null, onMac = false))).endsWith("Your Mac may already have done this; this is a separate charge."))
        assertTrue(body(TranscriptCardModel(CardState.NotHere(null, onMac = true))).endsWith("Your other device may already have done this; this is a separate charge."))
        assertTrue(body(run(CardState.OnHold(Hold.NO_CREDIT))).startsWith("Your Deepgram credit is used up."))
        assertTrue(body(run(CardState.Failed(RunFault.REFUSED_AUDIO, "about US$0.22"))).startsWith("Deepgram couldn't read this audio."))
        assertEquals("Needs an app update. Your paid result is kept.", body(run(CardState.NeedsUpdate)))
        assertTrue("28 of 33 parts are done and kept." in body(run(CardState.Failed(RunFault.PROVIDER, "about US$1.50"), 28, 33)))

        val wrong = Regex("""\bfree\b|not charged|wasn't charged|no charge|verbatim|exact|about about""", RegexOption.IGNORE_CASE)
        for (c in cases) for (again in listOf(false, true)) {
            val copy = transcriptCardCopy(c.card, again, SystemDateText::time)
            assertTrue(copy.headline.isNotBlank() && copy.body.isNotBlank(), c.name)
            assertEquals(null, wrong.find(copy.headline + copy.body)?.value, c.name)
            for (price in Regex("""US\$""").findAll(copy.body)) assertTrue(copy.body.take(price.range.first).endsWith("bout "), "${c.name}: a price without 'about'")
        }
    }

    /** P-4: the file goes nowhere, so the card offers nothing. Over an older transcript it says so in the notice. */
    @Test
    fun tooLongCard() = inBothLetters { wide ->
        val limit = "Files in this format can be up to 90 minutes. Nothing was sent to Deepgram."
        detail(TranscriptUi.Empty, run(CardState.TooLong, total = 0), wide) { s ->
            waitForIdle()
            assertEquals(listOf("This file is too long to transcribe in this format", limit), said())
            assertEquals(0, buttons())
            s.ui = lines(3)
            waitForIdle()
            assertEquals(
                listOf("New transcript failed", "This file is too long to transcribe in this format. $limit The transcript below is unchanged."),
                said(),
            )
            assertEquals(0, buttons())
        }
        assertEquals(TranscriptState.FAILED.glyph, transcriptCardCopy(run(CardState.TooLong), again = false, SystemDateText::time).glyph)
    }

    /** Its headline is the longest of all: in the narrowest pane it goes on in the next line, and nothing of the card is cut. */
    @Test
    fun tooLongCardAt280() = inBothLetters { wide -> wholeAt280(CardState.TooLong, wide) }

    /** P-4: too large, not too long: the same card with the limit that was hit, and whole in the narrowest pane. */
    @Test
    fun tooLargeCard() = inBothLetters { wide ->
        val limit = "Files in this format can be up to 2 GB. Nothing was sent to Deepgram."
        detail(TranscriptUi.Empty, run(CardState.TooLarge, total = 0), wide) { s ->
            waitForIdle()
            assertEquals(listOf("This file is too large to transcribe in this format", limit), said())
            assertEquals(0, buttons())
            s.ui = lines(3)
            waitForIdle()
            assertEquals(
                listOf("New transcript failed", "This file is too large to transcribe in this format. $limit The transcript below is unchanged."),
                said(),
            )
            assertEquals(0, buttons())
        }
        assertEquals(TranscriptState.FAILED.glyph, transcriptCardCopy(run(CardState.TooLarge), again = false, SystemDateText::time).glyph)
        wholeAt280(CardState.TooLarge, wide)
    }

    private fun wholeAt280(state: CardState, wide: Boolean) {
        for (scale in listOf(1f, 1.3f)) for (ui in listOf(TranscriptUi.Empty, lines(1))) {
            detail(ui, run(state, total = 0), wide, height = 1_400, width = 280, fontScale = scale) {
                val what = "x$scale ${if (ui == TranscriptUi.Empty) "card" else "notice"}"
                val card = onNodeWithTag(TRANSCRIPT_CARD_TAG).getUnclippedBoundsInRoot()
                assertTrue(card.left >= 0.dp && card.right <= 280.dp, "$what: the card leaves the pane: $card")
                val texts = onAllNodes(inCard and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
                assertEquals(2, texts.fetchSemanticsNodes().size, what)
                var above = card.top
                for (i in 0..1) {
                    val box = texts[i].getUnclippedBoundsInRoot()
                    assertTrue(box.top >= above && box.bottom <= card.bottom && box.left >= card.left && box.right <= card.right, "$what: text $i is not in its place")
                    above = box.bottom
                    val layout = buildList { assertNotNull(texts[i].fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action)(this) }.single()
                    val text = layout.layoutInput.text.text
                    val last = layout.lineCount - 1
                    assertEquals(text.length, layout.getLineEnd(last, visibleEnd = true), "$what: '$text' is cut")
                    assertTrue(!layout.didOverflowHeight && !layout.isLineEllipsized(last), "$what: '$text' is cut")
                    for (l in 0..last) assertTrue(layout.getLineRight(l) <= layout.size.width + 0.5f, "$what: line $l of '$text' is too wide")
                    for (l in 0 until last) assertEquals(' ', text[layout.getLineEnd(l) - 1], "$what: '$text' breaks inside a word")
                }
            }
        }
    }

    // ---- the notice -----------------------------------------------------------------------------------------

    /** E20: the old lines stay under the notice, and a tap on one still goes to it. */
    @Test
    fun rerunNoticeKeepsTheText() = inBothLetters { wide ->
        val stays = "The transcript below stays until the new one is ready."
        val unchanged = "The transcript below is unchanged."
        val notices = listOf(
            run(CardState.Queued()) to listOf("New transcript queued", "It starts when the recordings before it are done. $stays"),
            run(CardState.Transcribing, 13, 33) to listOf("Transcribing again", "13 of 33 parts are done. The transcript appears here when all of them are. $stays"),
            run(CardState.OnHold(Hold.KEY_REFUSED)) to listOf("New transcript on hold", "Deepgram refused your key. Check it in Settings. $stays", "Open Settings"),
            run(CardState.Failed(RunFault.PROVIDER, "about US$0.16")) to
                listOf("New transcript failed", "Deepgram had a problem several times. Trying again may cost about US$0.16. $unchanged", "Retry transcription"),
            run(CardState.NeedsUpdate) to listOf("New transcript failed", "Needs an app update. Your paid result is kept. $unchanged"),
            run(CardState.AnswerLost(HOUR_PRICE, 0, null)) to listOf("New transcript failed", "Deepgram's answer was lost. $LOST $unchanged", "Try again anyway"),
        )
        detail(lines(3), null, wide) { s ->
            for ((card, expected) in notices) {
                s.card = card
                s.acts.clear()
                waitForIdle()
                assertEquals(expected, said())
                assertEquals(1, cards())
                val first = onNode(hasText("Line 0") and hasClickAction())
                assertTrue(onNodeWithTag(TRANSCRIPT_CARD_TAG).getUnclippedBoundsInRoot().bottom <= first.getUnclippedBoundsInRoot().top, "above the text")
                first.performTouchInput { click(Offset(20f, height - 12f)) }
                waitForIdle()
                assertEquals(listOf("go 1"), s.acts, "$card")
            }
            // A transcript without a word is not "below": then it is the card itself.
            s.ui = lines(0)
            s.card = run(CardState.Queued())
            waitForIdle()
            assertEquals(listOf("Transcript queued", "It starts when the recordings before it are done."), said())
        }
    }

    /** D-15: the notice is one more item above the lines. The list still goes to the line being played, and back to it. */
    @Test
    fun followFindsItsLineUnderTheNotice() {
        for (card in listOf(run(CardState.Queued()), null)) detail(lines(60), card) { s ->
            fun list() = onNode(hasScrollToIndexAction()).getUnclippedBoundsInRoot()
            fun top(i: Int) = onNode(hasText("Line $i") and hasClickAction()).getUnclippedBoundsInRoot().top
            fun assertAQuarterDown(i: Int, why: String) {
                val at = list().top + (list().bottom - list().top) / 4
                assertTrue(abs((top(i) - at).value) <= 1f, "$why, card $card: line $i is at ${top(i)}, not at $at")
            }
            s.line = 40
            waitForIdle()
            assertAQuarterDown(40, "the line being played")

            fun away() = repeat(5) { onNode(hasScrollToIndexAction()).performTouchInput { down(center); repeat(8) { moveBy(Offset(0f, 45f)) }; up() } }
            away()
            waitForIdle()
            onNodeWithText("Back to current line").performClick()
            waitForIdle()
            assertAQuarterDown(40, "back")

            s.card = if (card == null) run(CardState.Queued()) else null // it comes and goes while the list follows
            s.line = 20
            waitForIdle()
            assertAQuarterDown(20, "after the notice changed")

            // The last line of all: with one item too many counted there is no way back to it.
            s.line = 59
            waitForIdle()
            away()
            waitForIdle()
            onNodeWithText("Back to current line").performClick()
            waitForIdle()
            onNode(hasText("Line 59") and hasClickAction()).assertExists()
        }
    }

    // ---- M-08, on a real vault -------------------------------------------------------------------------------

    /** The screen over a real vault, whose controller moves only when [settle] lets it: what a tap does by itself is seen alone. */
    private class Live(private val time: TestDispatcher) {
        fun settle(what: String, check: () -> Boolean) {
            repeat(500) {
                time.scheduler.runCurrent()
                if (check()) return
                Thread.sleep(10)
            }
            throw AssertionError("timed out waiting for: $what")
        }
    }

    private suspend fun RunWorld.Launch.live(world: RunWorld, recording: String, check: ComposeUiTest.(Live) -> Unit) {
        val time = StandardTestDispatcher()
        val scope = CoroutineScope(SupervisorJob() + time)
        val transcript = TranscriptController(db, scope, requests, world.clock) { _, _, _ -> }
        val live = Live(time)
        try {
            transcript.open(recording)
            runSkikoComposeUiTest(Size(600f, 900f), Density(1f)) {
                setContent {
                    AppTheme(darkTheme = false) {
                        CompositionLocalProvider(LocalDateText provides SystemDateText) {
                            val ui by transcript.ui.collectAsState()
                            val card by transcript.card.collectAsState()
                            RecordingDetail(
                                row.copy(id = recording), fixed(PlayerState(PlayerStatus.IDLE, 0, null, 1f, null)), DetailActions(),
                                transcript = ui, transcriptActions = transcript.actions, transcriptCard = card,
                            )
                        }
                    }
                }
                live.settle("the card") { transcript.card.value != null && transcript.ui.value != TranscriptUi.Loading }
                waitForIdle()
                check(live)
            }
        } finally {
            val job = assertNotNull(scope.coroutineContext[Job]).also { it.cancel() } // a live query must not meet a closed database
            live.settle("the end of the controller") { job.isCompleted }
        }
    }

    /** The acts that can spend, each with what Deepgram does before, and the passes until the card offers it: the last one after two losses only asks. */
    private val spending = listOf(
        Triple(CardAct.RETRY, listOf(Act.Answer(400)), 1),
        Triple(CardAct.TRY_ANYWAY, listOf(Act.Drop, Act.Drop), 3),
        Triple(CardAct.TRY_NOW, listOf(Act.Answer(402)), 1),
        Triple(CardAct.TRY_NOW, listOf(Act.Answer(503)), 1),
    )

    private fun RunWorld.stopped(acts: List<Act>, passes: Int, check: suspend RunWorld.Launch.(recording: String) -> Unit) = launch {
        deepgram.next(*acts.toTypedArray())
        val recording = import(FakeDeepgram.plaudLike(1))
        request(recording)
        repeat(passes) { pass() }
        assertRequests(acts.size, "control: the way into the state")
        check(recording)
    }

    /** Before the vault has heard of the tap, the button is gone and the card says queued. */
    @Test
    fun buttonGoneNextFrame() {
        for ((act, way, passes) in spending) with(RunWorld()) {
            stopped(way, passes) { recording ->
                live(this@with, recording) { live ->
                    onNode(inCard and button and hasText(act.label)).performClick()
                    waitForIdle()
                    assertEquals(listOf("Transcript queued", "It starts when the recordings before it are done."), said(), "$act")
                    assertEquals(0, buttons(), "$act")
                    live.settle("the job is due") { runBlocking { runs.observeRuns(recording).first() }.single().let { it.jobState == "QUEUED" && it.nextRunAtMs <= clock.now } }
                    repeat(3) { live.settle("a turn") { true } }
                    waitForIdle()
                    assertEquals(0, buttons(), "$act: nor does the stored row bring it back")
                }
            }
        }
    }

    /** M-08: two taps inside one frame are one run, one job and one request, on every act that spends. */
    @Test
    fun doubleTapOneRun() {
        fun ComposeUiTest.tapTwice(matcher: SemanticsMatcher) {
            val tap = assertNotNull(onNode(matcher).fetchSemanticsNode().config[SemanticsActions.OnClick].action)
            runOnUiThread { repeat(2) { tap() } } // both before the next frame can take the button away
            waitForIdle()
        }
        for ((act, way, passes) in spending) with(RunWorld()) {
            stopped(way, passes) { recording ->
                live(this@with, recording) { live ->
                    tapTwice(inCard and button and hasText(act.label))
                    live.settle("the job is due") { runBlocking { runs.observeRuns(recording).first() }.single().let { it.jobState == "QUEUED" && it.nextRunAtMs <= clock.now } }
                }
                repeat(2) { pass() }
                assertRequests(way.size + 1, "$act")
                assertEquals(1, runs.observeRuns(recording).first().size, "$act: one run")
            }
        }
        with(RunWorld()) {
            launch {
                val recording = import(FakeDeepgram.plaudLike(1))
                live(this@with, recording) { live ->
                    onNode(inCard and button and hasText("Transcribe…")).performClick()
                    waitForIdle()
                    tapTwice(hasText("Transcribe recording"))
                    assertEquals("Transcript queued", said().first(), "the next frame")
                    assertEquals(0, buttons())
                    live.settle("the run") { runBlocking { runs.observeRuns(recording).first() }.isNotEmpty() }
                }
                repeat(2) { pass() }
                assertRequests(1, "transcribe")
                assertEquals(1, runs.observeRuns(recording).first().size)
            }
        }
    }

    private companion object {
        const val HALF_HOUR = 1_800_000L
        const val AT = 1_764_003_600_000L
        val TIME = SystemDateText.time(AT)
        val HALF_HOUR_PRICE = SttPrice.aboutUsdOf(HALF_HOUR, "multi")
        val HOUR_PRICE = SttPrice.aboutUsd(3_600_000, "multi")
        val NOT_TRANSCRIBED = TranscriptCardModel(CardState.NotTranscribed(HALF_HOUR, HALF_HOUR_PRICE))
        const val UNKNOWN = "The length of this recording isn't known, so the cost can't be estimated."
        const val YOUR_MAC = "Your Mac may already have done this; this is a separate charge."
        const val OTHER_DEVICE = "Your other device may already have done this; this is a separate charge."
        const val APPEARS = "The transcript appears here when it's done. You can listen meanwhile."
        const val LOST = "We can't tell whether Deepgram charged for this. Trying again may cost about US$0.31."
        const val NO_WORDS = "There were no words to write down. The audio is kept, and you can still play it."
    }
}
