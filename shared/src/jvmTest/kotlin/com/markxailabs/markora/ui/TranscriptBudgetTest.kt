package com.markxailabs.markora.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.markxailabs.markora.app.TranscriptController
import com.markxailabs.markora.audio.OggOpusReader
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.db.openVaultDatabase
import com.markxailabs.markora.fakes.FakePlayer
import com.markxailabs.markora.fakes.SeededTranscript
import com.markxailabs.markora.fakes.SyntheticOgg
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.transcribe.TranscribeRequests
import com.markxailabs.markora.transcript.findAll
import com.markxailabs.markora.ui.detail.DetailActions
import com.markxailabs.markora.ui.detail.RecordingDetail
import com.markxailabs.markora.ui.library.LocalDateText
import com.markxailabs.markora.ui.library.RecordingRowModel
import com.markxailabs.markora.ui.shell.SystemDateText
import com.markxailabs.markora.vault.VaultState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import org.junit.FixMethodOrder
import org.junit.runners.MethodSorters
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The budgets of D-15 on the Mac (T-18), and the same thirty hours as two files for the Fold. The times are printed and not
 * asserted: a shared machine is no clock. What is timed is the real detail, controller, database and drawing, on a pane as large
 * as the Mac's; only the player is a stand-in, so the time an engine needs to seek is not in `tap_hour29_ms`.
 */
@OptIn(ExperimentalTestApi::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING) // the times first: so the first run of the five is that of a process that has drawn nothing yet
class TranscriptBudgetTest {
    private class Stage(val transcript: TranscriptController, val player: FakePlayer) {
        var open by mutableStateOf(false)
    }

    private val firstText = hasText(SEEDED[0].text) and hasClickAction()

    private fun ComposeUiTest.isThere(what: SemanticsMatcher) = onAllNodes(what).fetchSemanticsNodes().isNotEmpty()

    /** How long [act] takes until [done], drawn. */
    private fun ComposeUiTest.ms(done: SemanticsMatcher, act: () -> Unit): Long {
        val from = System.nanoTime()
        act()
        waitUntil(timeoutMillis = 30_000) { isThere(done) }
        return (System.nanoTime() - from) / 1_000_000
    }

    /** The detail of the seeded recording, which is opened when [Stage.open] is set. */
    private fun detail(check: ComposeUiTest.(Stage) -> Unit) {
        val db = openVaultDatabase(Files.copy(vault, createTempDirectory("budget").resolve("vault.db"))) // Room turns write-ahead logging on again
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val player = FakePlayer(PlayerState(PlayerStatus.PAUSED, 0, SeededTranscript.DURATION_MS, 1f, null))
            val transcript = TranscriptController(db, scope, TranscribeRequests(db, TestClock(), "device-1")) { _, _, atMs ->
                player.state.update { it.copy(positionMs = atMs) }
            }
            transcript.attach(player, MutableStateFlow(SeededTranscript.RECORDING_ID))
            val stage = Stage(transcript, player)
            val row = RecordingRowModel(
                SeededTranscript.RECORDING_ID, "Thirty hours", 1_764_000_000_000L, SeededTranscript.DURATION_MS, SourceKind.PLAUD, VaultState.SAFE, null,
                remoteGone = false, folderId = null,
            )
            runSkikoComposeUiTest(Size(1_600f, 1_800f), Density(2f)) {
                setContent {
                    AppTheme(darkTheme = false) {
                        CompositionLocalProvider(LocalDateText provides SystemDateText) {
                            if (stage.open) {
                                val ui by transcript.ui.collectAsState()
                                val line by transcript.currentLine.collectAsState()
                                RecordingDetail(
                                    row, player.state, DetailActions(onRename = {}), Modifier.fillMaxSize(), transcript = ui, currentLine = line,
                                    transcriptActions = transcript.actions,
                                )
                            }
                        }
                    }
                }
                waitForIdle()
                check(stage)
            }
        } finally {
            scope.cancel()
            runBlocking { scope.coroutineContext[Job]?.join() } // a live query must not meet a closed database
            db.close()
        }
    }

    private fun Stage.show() {
        transcript.open(SeededTranscript.RECORDING_ID)
        open = true
    }

    private fun print(name: String, runs: List<Long>, target: Int? = null) {
        val median = runs.sorted()[runs.size / 2]
        println("$name of each run: ${runs.joinToString(" ")}")
        println("PROOF $name: $median worst=${runs.max()}" + if (target == null) "" else " target=$target met=${if (median <= target) "yes" else "no"}")
    }

    @Test
    fun budgetsPrinted() {
        val (opens, taps, finds) = List(3) { mutableListOf<Long>() }
        val words = findAll(SEEDED.map { it.text }, WORD, wholeWords = false).size
        assertTrue(words > 1_000, "$words places to find, or the search has nothing to do")
        repeat(5) {
            detail { stage ->
                opens += ms(firstText) { stage.show() }

                // To the hour and the tap together, until the tapped line has the mark.
                val line = hasText(SEEDED[HOUR_29].text) and hasClickAction()
                taps += ms(line and hasStateDescription("Current line")) {
                    onNode(hasScrollToIndexAction()).performScrollToIndex(1 + HOUR_29) // the title is the first item
                    onNode(line).performClick()
                }
                assertTrue(stage.player.state.value.positionMs >= 29 * 3_600_000L, "the player was sent there")

                stage.transcript.actions.onFind!!()
                waitForIdle()
                finds += ms(hasText("1 of $words")) { onNode(hasSetTextAction() and hasText("Find")).performTextInput(WORD) }
            }
        }
        print("first_text_ms", opens, target = 500)
        print("tap_hour29_ms", taps, target = 300)
        print("find_ms", finds) // with the 200 ms that the bar waits for another letter
    }

    @OptIn(InternalComposeTracingApi::class)
    private class Composed : CompositionTracer {
        val names = CopyOnWriteArrayList<String>()
        override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
            names += info
        }

        override fun traceEventEnd() = Unit
        override fun isTraceInProgress() = true
        fun of(part: String) = names.filter { part in it }
    }

    @OptIn(InternalComposeTracingApi::class)
    @Test
    fun zeroLineRecompositions() = detail { stage ->
        fun marked(i: Int) = isThere(hasText(SEEDED[i].text) and hasStateDescription("Current line"))
        fun at(ms: Long) {
            stage.player.state.update { it.copy(status = PlayerStatus.PLAYING, positionMs = ms) }
            waitForIdle()
        }
        stage.show()
        waitUntil(timeoutMillis = 30_000) { isThere(firstText) }
        val start = SEEDED[HOUR_29].startMs
        at(start)
        waitUntil(timeoutMillis = 5_000) { marked(HOUR_29) }
        waitForIdle()

        val composed = Composed()
        Composer.setTracer(composed)
        try {
            for (tick in 1..100) at(start + tick * 30) // a line lasts about 3,480 ms
            val lines = composed.of("ui.transcript.")
            assertTrue(composed.of("ui.player.PlayerBar ").isNotEmpty(), "the ticks reached the screen")
            println("PROOF line_recompositions: ${lines.size} target=0 met=${if (lines.isEmpty()) "yes" else "no"}")
            assertEquals(emptyMap(), lines.groupingBy { it }.eachCount(), "drawn again by a mere tick")
            assertTrue(marked(HOUR_29), "all of it was inside one line")

            at(SEEDED[HOUR_29 + 1].startMs)
            waitUntil(timeoutMillis = 5_000) { marked(HOUR_29 + 1) }
            assertTrue(composed.of("ui.transcript.TranscriptLineItem").isNotEmpty(), "the count works: another line is drawn again")
        } finally {
            Composer.setTracer(null)
        }
    }

    /** 03-24 puts these two into the app's cache folder. Gradle runs jvmTest in the module's folder, so this is `shared/build/perf`. */
    @Test
    fun writesTheFoldFiles() {
        val perf = Files.createDirectories(Path.of("build/perf"))
        val db = Files.copy(vault, perf.resolve("vault.db"), REPLACE_EXISTING)
        assertEquals(listOf(2L, SeededTranscript.LINES.toLong()), ask(db, "PRAGMA user_version", "SELECT COUNT(*) FROM transcript_segment"))
        assertEquals(emptyList(), listOf("vault.db-wal", "vault.db-shm", "vault.db-journal").filter { Files.exists(perf.resolve(it)) }, "one file holds it all")
        // Byte 18 of the header: 1 is a rollback journal, 2 write-ahead logging, and that one wants to write beside the file even to read it.
        assertEquals(1, Files.newInputStream(db).use { it.readNBytes(19) }[18].toInt(), "the journal it was left with")

        val audio = perf.resolve("audio-30h.ogg")
        // 18 packets of 20 ms to a page, as Plaud has them: as many pages as a real file, which is what an index costs.
        Files.move(SyntheticOgg.write(perf, SeededTranscript.DURATION_MS, segments = 18), audio, REPLACE_EXISTING)
        OggOpusReader(audio).use {
            assertEquals(SeededTranscript.DURATION_MS * 48, it.lastGranule - it.startGranule - it.preSkip, "thirty hours")
            assertTrue(!it.truncated && it.pages.size in 295_000..305_000, "${it.pages.size} pages")
        }
    }

    private companion object {
        val SEEDED = SeededTranscript.lines()
        val HOUR_29 = SEEDED.indexOfFirst { it.startMs >= 29 * 3_600_000L }
        const val WORD = "table"

        fun ask(file: Path, vararg questions: String): List<Long> = BundledSQLiteDriver().open(file.toString()).use { c ->
            questions.map { sql -> c.prepare(sql).use { it.step(); it.getLong(0) } }
        }

        /** The seeded database, closed. It leaves write-ahead logging, so it is one file also for a reader that may not write beside it. */
        val vault: Path by lazy {
            val file = createTempDirectory("budget").resolve("vault.db")
            openVaultDatabase(file).let { db ->
                runBlocking { SeededTranscript.writeTo(db) }
                db.close()
            }
            BundledSQLiteDriver().open(file.toString()).use { c ->
                c.prepare("PRAGMA journal_mode=DELETE").use { it.step(); check(it.getText(0) == "delete") { it.getText(0) } }
            }
            file
        }
    }
}
