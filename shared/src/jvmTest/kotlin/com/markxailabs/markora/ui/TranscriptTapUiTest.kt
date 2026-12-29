package com.markxailabs.markora.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.app.AppGraph
import com.markxailabs.markora.app.WakeReason
import com.markxailabs.markora.db.SpeakerEntity
import com.markxailabs.markora.db.TranscriptEntity
import com.markxailabs.markora.db.TranscriptSegmentEntity
import com.markxailabs.markora.fakes.FakeNet
import com.markxailabs.markora.fakes.FakePlaud
import com.markxailabs.markora.fakes.FakePlayer
import com.markxailabs.markora.fakes.FakeS3
import com.markxailabs.markora.fakes.JvmTestPlatform
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.fakes.adaptiveInfo
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.transcript.PackedWords
import com.markxailabs.markora.transcript.WordBorder
import com.markxailabs.markora.ui.shell.AdaptiveShell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Paths
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * T-15, D-15: a tap on a word goes to that word and starts no sound. The whole way: the shell, the text as it is laid out,
 * the packed words in the database, the library, the player.
 */
@OptIn(ExperimentalTestApi::class)
class TranscriptTapUiTest {
    @Test
    fun tapEnglish() = tapsWords("The next review of the budget is on Tuesday so please send your notes before Monday noon and copy the whole team on it")

    @Test
    fun tapHindi() = tapsWords("कल की बैठक में हमने तय किया कि नई योजना अगले महीने शुरू होगी और सभी लोग अपनी रिपोर्ट शुक्रवार तक भेज देंगे ताकि काम समय पर पूरा हो सके")

    @Test
    fun tapMixed() = tapsWords("मेरा phone number वही है लेकिन office का address बदल गया है so please नया address save कर लो before the next delivery क्योंकि courier कल आएगा")

    /** A tap on a word of the first row and on one of a wrapped row, each near its first and its last letter. */
    private fun tapsWords(text: String) = shellWith(FILLER, text) { player ->
        val node = onNodeWithText(text, useUnmergedTree = true)
        val layout = mutableListOf<TextLayoutResult>().also { node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(it) }.single()
        val words = borders(text, LINE_MS)
        fun wordIn(row: Int) = words.filter { layout.getLineForOffset(it.charStart) == row }[1]
        assertTrue(layout.lineCount >= 2, "the text wraps, or this proves nothing")

        val expected = mutableListOf<String>()
        for (word in listOf(wordIn(0), wordIn(1))) {
            val first = layout.getBoundingBox(word.charStart)
            val last = layout.getBoundingBox(word.charEnd - 1)
            for (at in listOf(Offset(first.left + 1, first.center.y), Offset(last.center.x - 1, last.center.y))) {
                node.performTouchInput { click(at) }
                expected += "seekTo(${word.startMs})"
                waitUntil(timeoutMillis = 5_000) { player.moves().size == expected.size }
                player.state.value = PlayerState(PlayerStatus.PAUSED, word.startMs, 5_006, 1.0f, null) // where a real engine stands now
                waitForIdle()
            }
        }
        assertEquals(expected, player.moves())
        assertEquals(1, player.loads.size, "loaded once, by the first tap")
        assertTrue("play" !in player.calls, "a tap started sound: ${player.calls}")
        onNode(hasStateDescription("Current line")).assertExists()
    }

    /** Beside the words the line itself is the target; and after a mouse click the keys still belong to the player. */
    @Test
    fun besideTheWordsIsTheLinesStart() = shellWith("First words", "Second words") { player ->
        onNodeWithText("0:03", useUnmergedTree = true).performMouseInput { click() }
        waitUntil(timeoutMillis = 5_000) { player.moves().size == 1 }
        assertEquals(listOf("seekTo($LINE_MS)"), player.moves())

        player.state.value = PlayerState(PlayerStatus.PLAYING, LINE_MS, 5_006, 1.0f, null)
        waitForIdle()
        onNodeWithText("First words", useUnmergedTree = true).performMouseInput { click(Offset(2f, 10f)) }
        waitUntil(timeoutMillis = 5_000) { player.moves().size == 2 }
        assertEquals("seekTo(0)", player.moves().last())
        assertTrue("pause" !in player.calls && "play" !in player.calls, "what plays keeps playing")
        waitForIdle()
        onRoot().performKeyInput { pressKey(Key.Spacebar) }
        assertEquals("pause", player.calls.last(), "Space is still play and pause")
    }

    private fun FakePlayer.moves() = calls.filter { it.startsWith("seekTo") }

    /** The shell with one recording open that has a transcript of [lines]: the first from 0:00, the second from 0:03. */
    private fun shellWith(vararg lines: String, block: ComposeUiTest.(FakePlayer) -> Unit) = runSkikoComposeUiTest(Size(1400f, 1000f), Density(1f)) {
        val clock = TestClock()
        val s3 = FakeS3().apply { put("/audio/f1.ogg", Files.readAllBytes(Paths.get(System.getProperty("markora.fixtures")).resolve("opus.ogg"))) }
        val plaud = FakePlaud(bearer = TOKEN, s3Host = s3.host)
        plaud.recordings += FakePlaud.Rec("f1", TITLE, 1_763_990_000_000L, 5_006L)
        val net = FakeNet(plaud, s3)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val platform = JvmTestPlatform(net, TOKEN, clock.now)
        val graph = AppGraph(platform, net.engine, scope, clock)
        try {
            runBlocking {
                graph.wake(WakeReason.APP_OPEN)
                val recording = graph.db.recordingDao().safeRecordingIds().single()
                val runs = graph.db.transcriptDao()
                runs.insertSpeakers(listOf(SpeakerEntity("s1", recording, 1)))
                runs.insertRun(
                    TranscriptEntity(
                        id = "run", recordingId = recording, audioSha256 = "ab", deviceId = "device-1", provider = "deepgram", model = "nova-3",
                        language = "multi", params = "p", createdAtMs = clock.now,
                    ),
                )
                runs.insertLines(
                    lines.mapIndexed { i, text ->
                        val start = i * LINE_MS
                        TranscriptSegmentEntity(
                            transcriptId = "run", idx = i, startMs = start, endMs = start + LINE_MS, speakerId = "s1", text = text,
                            words = PackedWords.encode(borders(text, start)),
                        )
                    },
                )
                runs.complete("run", clock.now, "1")
            }
            setContent {
                AppTheme(darkTheme = false) {
                    Box(Modifier.requiredSize(1000.dp, 900.dp)) {
                        AdaptiveShell(graph.library, graph.settings, platform::newPlayer, windowAdaptiveInfo = adaptiveInfo(1000, 900))
                    }
                }
            }
            val row = hasClickAction() and hasContentDescription(TITLE, substring = true)
            waitUntil(timeoutMillis = 5_000) { onAllNodes(row).fetchSemanticsNodes().isNotEmpty() }
            onNode(row).performClick()
            waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText(lines.last()), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            onNodeWithContentDescription("Play").assertExists()
            block(platform.players.single())
        } finally {
            scope.cancel()
            runBlocking { scope.coroutineContext[Job]?.join() } // a live query must not meet a closed database
            graph.db.close()
        }
    }

    private companion object {
        const val TITLE = "Fixture recording one"
        const val FILLER = "First"
        const val LINE_MS = 3_000L
        const val TOKEN = "at_tap_fixture_0001" // pragma: allowlist secret gitleaks:allow (synthetic test bearer)

        /** One word per space-separated token, 10 ms apart. */
        fun borders(text: String, startMs: Long): List<WordBorder> {
            var at = 0
            return text.split(' ').mapIndexed { i, w ->
                WordBorder(at, at + w.length, startMs + i * 10, startMs + i * 10 + 9).also { at += w.length + 1 }
            }
        }
    }
}
