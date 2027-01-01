package com.markxailabs.markora.ui

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.markxailabs.markora.app.AlertKind
import com.markxailabs.markora.app.AppAlert
import com.markxailabs.markora.app.Backlog
import com.markxailabs.markora.app.TranscriptController
import com.markxailabs.markora.app.backlogOf
import com.markxailabs.markora.fakes.FakeDeepgram
import com.markxailabs.markora.fakes.FakeDeepgram.Act
import com.markxailabs.markora.fakes.fixed
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.transcribe.RunWorld
import com.markxailabs.markora.transcribe.TranscribeRequests
import com.markxailabs.markora.ui.detail.DetailActions
import com.markxailabs.markora.ui.detail.RecordingDetail
import com.markxailabs.markora.ui.library.LibraryActions
import com.markxailabs.markora.ui.library.LibraryScreen
import com.markxailabs.markora.ui.library.LibraryUiState
import com.markxailabs.markora.ui.transcript.CardState
import com.markxailabs.markora.ui.transcript.TranscriptCardModel
import com.markxailabs.markora.ui.transcript.TranscriptUi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** M-08: money leaves once, however often the button is hit before the next frame takes it away. */
@OptIn(ExperimentalTestApi::class)
class SpendOnceUiTest {
    /** Both taps before the next frame: the second one meets the same button as the first. */
    private fun ComposeUiTest.tapTwice(label: String) {
        val tap = assertNotNull(onNode(hasText(label) and hasClickAction()).fetchSemanticsNode().config[SemanticsActions.OnClick].action)
        runOnUiThread { repeat(2) { tap() } }
        waitForIdle()
    }

    @Test
    fun fourActsSpendOnce() {
        val fired = linkedMapOf<String, Int>()

        // The two that are asked about first: what the question calls.
        val s = PhaseScreen(emptyList()).apply { ui = TranscriptUi.Empty; card = TranscriptCardModel(CardState.NotTranscribed(600_000, "about US$0.05")) }
        inFrame(400, 900, content = { s.Detail(400, 900) }) {
            onNodeWithText("Transcribe…").performClick()
            waitForIdle()
            tapTwice("Transcribe recording")
            assertEquals(listOf("transcribe multi"), s.acts)
            fired["Transcribe recording"] = s.acts.size
        }
        val b = backlogOf(List(21) { "r$it" to 2_100_000L })
        val yes = mutableListOf<Backlog>()
        inFrame(400, 900, content = {
            LibraryScreen(LibraryUiState(emptyList(), alerts = listOf(AppAlert(AlertKind.BACKLOG, 21, backlog = b))), LibraryActions(onTranscribeAll = { yes += it }), compact = true)
        }) {
            onNodeWithText("Transcribe all…").performClick()
            waitForIdle()
            tapTwice("Transcribe 21 recordings")
            assertEquals(listOf(b), yes)
            fired["Transcribe 21 recordings"] = yes.size
        }

        // The two of the card, down to what Deepgram gets: no question is between the tap and the money.
        fired["Retry transcription"] = onTheCard("Retry transcription", listOf(Act.Answer(400)), passes = 1)
        fired["Try again anyway"] = onTheCard("Try again anyway", listOf(Act.Drop, Act.Drop), passes = 3)

        assertEquals(listOf(1, 1, 1, 1), fired.values.toList())
        println("PROOF M-08: two taps in one frame, how often each act was done: ${fired.entries.joinToString { "'${it.key}' ${it.value}" }}; the last two also as requests at Deepgram pass=yes")
    }

    /** A run that stopped the [way] that puts [label] on its card; gives back how often two taps on it woke the lane. */
    private fun onTheCard(label: String, way: List<Act>, passes: Int): Int {
        val woken = AtomicInteger()
        with(RunWorld()) {
            launch {
                deepgram.next(*way.toTypedArray())
                val recording = import(FakeDeepgram.plaudLike(1))
                request(recording)
                repeat(passes) { pass() }
                assertRequests(way.size, "control: the way into the state")

                val time = StandardTestDispatcher()
                val scope = CoroutineScope(SupervisorJob() + time)
                val transcript = TranscriptController(db, scope, TranscribeRequests(db, clock, RunWorld.DEVICE, wake = { woken.incrementAndGet() }, ledger = ledger), clock) { _, _, _ -> }
                fun settle(what: String, check: () -> Boolean) {
                    repeat(500) {
                        time.scheduler.runCurrent()
                        if (check()) return
                        Thread.sleep(10)
                    }
                    throw AssertionError("timed out waiting for: $what")
                }
                try {
                    transcript.open(recording)
                    inFrame(600, 900, content = {
                        val ui by transcript.ui.collectAsState()
                        val card by transcript.card.collectAsState()
                        RecordingDetail(
                            PhaseScreen.recordingRow().copy(id = recording), fixed(PlayerState(PlayerStatus.IDLE, 0, null, 1f, null)), DetailActions(),
                            transcript = ui, transcriptActions = transcript.actions, transcriptCard = card,
                        )
                    }) {
                        settle("the card") { transcript.card.value != null && transcript.ui.value != TranscriptUi.Loading }
                        waitForIdle()
                        tapTwice(label)
                        settle("the lane to be woken") { woken.get() > 0 }
                        repeat(20) { settle("whatever the second tap began") { true }; Thread.sleep(5) }
                    }
                } finally {
                    val job = assertNotNull(scope.coroutineContext[Job]).also { it.cancel() } // a live query must not meet a closed database
                    settle("the end of the controller") { job.isCompleted }
                }
                repeat(2) { pass() }
                assertRequests(way.size + 1, label)
                assertEquals(1, runs.observeRuns(recording).first().size, "$label: one run")
            }
        }
        return woken.get()
    }
}
