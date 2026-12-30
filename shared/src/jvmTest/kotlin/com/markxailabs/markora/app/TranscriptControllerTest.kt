package com.markxailabs.markora.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.room3.useReaderConnection
import androidx.room3.useWriterConnection
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.db.AudioBlobEntity
import com.markxailabs.markora.db.RecordingEntity
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.db.SpeakerEntity
import com.markxailabs.markora.db.TranscriptEntity
import com.markxailabs.markora.db.TranscriptSegmentEntity
import com.markxailabs.markora.db.openVaultDatabase
import com.markxailabs.markora.fakes.FakePlayer
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.fakes.fixed
import com.markxailabs.markora.jobs.JobKind
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.privacy.ALL_SENTINELS
import com.markxailabs.markora.privacy.SENTINEL_SPEAKER
import com.markxailabs.markora.privacy.SENTINEL_TEXT
import com.markxailabs.markora.transcribe.TranscribeRequests
import com.markxailabs.markora.transcript.PackedWords
import com.markxailabs.markora.transcript.WordBorder
import com.markxailabs.markora.ui.AppTheme
import com.markxailabs.markora.ui.detail.DetailActions
import com.markxailabs.markora.ui.detail.RecordingDetail
import com.markxailabs.markora.ui.library.LocalDateText
import com.markxailabs.markora.ui.library.RecordingRowModel
import com.markxailabs.markora.ui.shell.SystemDateText
import com.markxailabs.markora.ui.transcript.SpeakerLabel
import com.markxailabs.markora.ui.transcript.TranscriptActions
import com.markxailabs.markora.ui.transcript.TranscriptUi
import com.markxailabs.markora.vault.VaultState
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The open transcript (D-15): its lines once per run, the line being played as an index, and where a tap leads. Virtual time. */
@OptIn(ExperimentalTestApi::class)
class TranscriptControllerTest {
    private class World {
        val clock = TestClock()
        val db = openVaultDatabase(createTempDirectory("transcript-controller").resolve("vault.db"))
        val time = StandardTestDispatcher()
        val escaped = CopyOnWriteArrayList<Throwable>()
        val scope = CoroutineScope(SupervisorJob() + time + CoroutineExceptionHandler { _, e -> escaped += e })
        val player = FakePlayer()
        val loadedId = MutableStateFlow<String?>(null)

        /** "recording@ms", in order. */
        val went = CopyOnWriteArrayList<String>()
        val transcript = TranscriptController(db, scope, TranscribeRequests(db, clock, DEVICE)) { id, _, atMs -> went += "$id@$atMs" }

        fun eventually(what: String, check: () -> Boolean) {
            repeat(500) {
                time.scheduler.runCurrent()
                if (check()) return
                Thread.sleep(10)
            }
            throw AssertionError("timed out waiting for: $what")
        }

        /** A recording whose audio is here. */
        suspend fun recording(id: String) {
            val sha = id.padEnd(64, '0')
            db.recordingDao().insertIgnore(
                RecordingEntity(
                    id = id, sourceKind = "PLAUD", sourceAccountId = null, sourceKey = id, title = "Fixture", userTitle = null,
                    userTitleHlc = null, recordedAtMs = 1, durationMs = 9_000, audioVariant = "AUDIO", audioSha256 = null,
                    duplicateOfId = null, folderId = null, folderHlc = null, sourceUpdatedAtMs = null, sourceSchemaVersion = null,
                    sourceMetaJson = null, plaudContentTypes = null, missedListCount = 0, remoteGoneAtMs = null, discoveredAtMs = 1,
                ),
            )
            db.audioBlobDao().insertIgnore(AudioBlobEntity(sha, id.padEnd(32, '0'), 9, "ogg", "audio/ogg", 9_000, "PLAYABLE", 1, "SHA", null, id, null))
            db.recordingDao().setAudio(id, sha)
            db.transcriptDao().insertSpeakers(listOf(SpeakerEntity("$id-s1", id, 1), SpeakerEntity("$id-s2", id, 2, name = SENTINEL_SPEAKER)))
        }

        /** A completed run with one line per text: each starts 2 s after the one before and lasts 1 s, so there is a pause between. */
        suspend fun run(id: String, recordingId: String, activeHlc: String, vararg texts: String) {
            val runs = db.transcriptDao()
            runs.insertRun(
                TranscriptEntity(
                    id = id, recordingId = recordingId, audioSha256 = "ab", deviceId = DEVICE, provider = "deepgram", model = "nova-3",
                    language = "multi", params = id, createdAtMs = clock.now,
                ),
            )
            runs.insertLines(
                texts.mapIndexed { i, text ->
                    val start = FIRST_LINE_MS + i * 2_000L
                    TranscriptSegmentEntity(
                        transcriptId = id, idx = i, startMs = start, endMs = start + 1_000, speakerId = "$recordingId-s${i % 2 + 1}", text = text,
                        words = PackedWords.encode(borders(text, start)),
                    )
                },
            )
            runs.complete(id, clock.now, activeHlc)
        }

        fun lines() = (transcript.ui.value as? TranscriptUi.Loaded)?.lines?.map { it.text }

        fun close() {
            scope.cancel()
            runBlocking { scope.coroutineContext[Job]?.children?.forEach { time.scheduler.runCurrent(); it.join() } } // a live query must not meet a closed database
            db.close()
        }
    }

    private fun world(block: World.() -> Unit) {
        val w = World()
        try {
            w.block()
            assertEquals(emptyList<Throwable>(), w.escaped)
        } finally {
            w.close()
        }
    }

    @Test
    fun opensCurrentRun() = world {
        runBlocking {
            recording("r1")
            recording("r2")
            run("run-1", "r1", "1", "Hello there", SENTINEL_TEXT)
        }
        val seen = CopyOnWriteArrayList<TranscriptUi>()
        scope.launch { transcript.ui.collect { seen += it } }
        time.scheduler.runCurrent()
        seen.clear()

        transcript.open("r1")
        assertEquals(TranscriptUi.Loading, transcript.ui.value, "at once: never the recording before it")
        eventually("the lines") { lines() == listOf("Hello there", SENTINEL_TEXT) }
        time.scheduler.runCurrent()
        assertEquals(listOf("Loading", "Loaded"), seen.map { it::class.simpleName })
        val loaded = assertIs<TranscriptUi.Loaded>(transcript.ui.value)
        assertEquals("r1", loaded.recordingId)
        assertEquals(listOf(SpeakerLabel("r1-s1", "Speaker 1"), SpeakerLabel("r1-s2", SENTINEL_SPEAKER)), loaded.speakers)
        assertEquals(listOf(500L to 1_500L, 2_500L to 3_500L), loaded.lines.map { it.startMs to it.endMs })
        for (v in listOf<Any>(loaded, loaded.lines[1], loaded.speakers[1])) {
            assertTrue(ALL_SENTINELS.none { it in v.toString() }, "${v::class.simpleName} prints what it holds")
        }

        // A later run takes the place of the lines, without an empty moment between the two.
        runBlocking { run("run-2", "r1", "2", "The better run") }
        eventually("the later run") { lines() == listOf("The better run") }
        time.scheduler.runCurrent()
        assertEquals(listOf("Loading", "Loaded", "Loaded"), seen.map { it::class.simpleName })

        // A run with a smaller stamp changes nothing.
        runBlocking { run("run-0", "r1", "0", "An older run") }
        transcript.open("r2")
        assertEquals(TranscriptUi.Loading, transcript.ui.value)
        eventually("no run") { transcript.ui.value == TranscriptUi.Empty }
        transcript.open("r1")
        eventually("the later run again") { lines() == listOf("The better run") }
    }

    /** After the confirm: one run, "on its way" as long as its job is, and the lines when it is done, whoever wrote them. */
    @Test
    fun aRequestIsOnItsWayUntilTheLinesCome() = world {
        runBlocking { recording("r1") }
        transcript.open("r1")
        eventually("no run") { transcript.ui.value == TranscriptUi.Empty }

        val transcribe = assertNotNull(transcript.actions.onTranscribe)
        transcribe("r1", "multi")
        transcribe("r1", "multi")
        eventually("on its way") { transcript.ui.value == TranscriptUi.Waiting }
        suspend fun jobs() = db.jobDao().due(listOf(JobKind.TRANSCRIBE.name), clock.now)
        val job = runBlocking { jobs() }.single()

        runBlocking { db.jobDao().claim(job.id, "me", clock.now, clock.now + 60_000) }
        time.scheduler.runCurrent()
        assertEquals(TranscriptUi.Waiting, transcript.ui.value, "running is on its way too")
        runBlocking { db.jobDao().finish(job.id, "me", "FAILED", 1, clock.now, "HTTP_4XX", null, null, clock.now) }
        eventually("a job that ended without lines is not on its way") { transcript.ui.value == TranscriptUi.Empty }

        runBlocking { db.transcriptDao().complete(job.dedupeKey, clock.now, "1") }
        eventually("a run without a word") { lines() == emptyList<String>() }
    }

    /** The real screen over this vault. `asked` is what it passed on, so that a second call shows even where the vault absorbs it. */
    private fun World.onScreen(block: ComposeUiTest.(asked: List<String>) -> Unit) = runSkikoComposeUiTest(Size(800f, 900f), Density(1f)) {
        val asked = mutableListOf<String>() // written and read on this test's thread alone
        val real = transcript.actions
        val counted = TranscriptActions(
            onTranscribe = { id, language -> asked += "$id $language"; assertNotNull(real.onTranscribe)(id, language) },
            onGoTo = real.onGoTo, isPaid = real.isPaid,
        )
        setContent {
            AppTheme(darkTheme = false) {
                CompositionLocalProvider(LocalDateText provides SystemDateText) {
                    val ui by transcript.ui.collectAsState()
                    RecordingDetail(
                        RecordingRowModel("r1", "Standup", 1_764_000_000_000L, 9_000L, SourceKind.PLAUD, VaultState.SAFE, null, remoteGone = false, folderId = null),
                        fixed(PlayerState(PlayerStatus.IDLE, 0, null, 1f, null)), DetailActions(onRename = {}), transcript = ui, transcriptActions = counted,
                    )
                }
            }
        }
        block(asked)
    }

    private fun ComposeUiTest.askAgain() {
        onNodeWithContentDescription("Recording options").performClick()
        onNodeWithText("Transcribe again…").performClick()
        onNodeWithText("Hindi").performClick()
    }

    private val confirmAgain = hasText("Transcribe again") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

    /** Counted in the tables: a run without a job, or a job that is not due, shows here too. */
    private suspend fun World.runsAndJobs(): Pair<Int, Int> = db.useReaderConnection { c ->
        c.usePrepared("SELECT (SELECT COUNT(*) FROM transcript), (SELECT COUNT(*) FROM job)") { it.step(); it.getInt(0) to it.getInt(1) }
    }

    /** D-12: a second transcript in another language is a run of its own, and the first one stays on screen until it is there. */
    @Test
    fun secondRunStarts() = world {
        runBlocking {
            recording("r1")
            run("run-1", "r1", "1", "Hello there")
        }
        transcript.open("r1")
        eventually("the lines") { lines() == listOf("Hello there") }
        assertEquals(1 to 0, runBlocking { runsAndJobs() }, "control")
        val seen = CopyOnWriteArrayList<TranscriptUi>()
        scope.launch { transcript.ui.collect { seen += it } }

        onScreen { asked ->
            askAgain()
            assertEquals(1 to 0, runBlocking { runsAndJobs() }, "nothing before the confirm")
            onNode(confirmAgain).performClick()
            assertEquals(listOf("r1 hi"), asked)
            eventually("the second run") { runBlocking { runsAndJobs() } == 2 to 1 }
            repeat(3) { time.scheduler.runCurrent() }
            onNodeWithText("Hello there").assertExists()
        }
        val run = runBlocking { db.transcriptDao().get(db.jobDao().due(listOf(JobKind.TRANSCRIBE.name), clock.now).single().dedupeKey) }
        assertEquals("hi" to null, run?.let { it.language to it.completedAtMs })
        assertEquals(listOf("Loaded"), seen.map { it::class.simpleName }, "the lines never left the screen")
        assertEquals("run-1", runBlocking { db.transcriptDao().currentRun("r1") }?.id)
    }

    /** M-08: leaving the dialog is part of the act, so the second tap of one frame finds nothing to call. */
    @Test
    fun doubleTapOneRun() {
        fun ComposeUiTest.tapTwice(confirm: SemanticsMatcher) {
            val tap = assertNotNull(onNode(confirm).fetchSemanticsNode().config[SemanticsActions.OnClick].action)
            runOnUiThread { repeat(2) { tap() } } // both before the next frame can take the button away
        }
        world {
            runBlocking { recording("r1") }
            transcript.open("r1")
            eventually("no run") { transcript.ui.value == TranscriptUi.Empty }
            onScreen { asked ->
                onNodeWithText("Transcribe…").performClick()
                tapTwice(hasText("Transcribe recording"))
                assertEquals(listOf("r1 multi"), asked)
                eventually("the run") { runBlocking { runsAndJobs() }.first > 0 }
                repeat(3) { time.scheduler.runCurrent() }
                assertEquals(1 to 1, runBlocking { runsAndJobs() })
            }
        }
        world {
            runBlocking {
                recording("r1")
                run("run-1", "r1", "1", "Hello there")
            }
            transcript.open("r1")
            eventually("the lines") { lines() != null }
            onScreen { asked ->
                askAgain()
                tapTwice(confirmAgain)
                assertEquals(listOf("r1 hi"), asked)
                eventually("the second run") { runBlocking { runsAndJobs() }.first > 1 }
                repeat(3) { time.scheduler.runCurrent() }
                assertEquals(2 to 1, runBlocking { runsAndJobs() })
            }
        }
    }

    /** A price is shown when the vault cannot say whether a language is paid for: never a promise that nothing is sent. */
    @Test
    fun paidIsNotGuessed() = world {
        runBlocking {
            recording("r1")
            assertEquals(false, transcript.actions.isPaid("r1", "multi"))
            sql("ALTER TABLE provider_request RENAME TO gone")
            assertEquals(false, transcript.actions.isPaid("r1", "multi"))
        }
    }

    /** A database that cannot be read is not "no transcript": that would offer to pay for one that is there. */
    @Test
    fun anUnreadableTranscriptIsNotAnEmptyOne() = world {
        val log = CopyOnWriteArrayList<String>()
        val saved = AppLog.sink
        AppLog.sink = { log += it }
        try {
            runBlocking {
                recording("r1")
                run("run-1", "r1", "1", SENTINEL_TEXT)
                sql("ALTER TABLE transcript_segment RENAME TO gone")
            }
            transcript.open("r1")
            eventually("said so") { transcript.ui.value == TranscriptUi.Unreadable }
            assertEquals(1, log.count { "transcript.open" in it })
            assertTrue(log.none { line -> "run-1" in line || "r1" in line || ALL_SENTINELS.any { it in line } }, "the log names no recording and no text")

            runBlocking { sql("ALTER TABLE gone RENAME TO transcript_segment") }
            transcript.open("r1") // "Close the recording and open it again."
            eventually("the lines") { lines() == listOf(SENTINEL_TEXT) }
        } finally {
            AppLog.sink = saved
        }
    }

    @Test
    fun currentLineIsDistinct() = world {
        runBlocking {
            recording("r1")
            run("run-1", "r1", "1", "one", "two", "three")
        }
        fun at(ms: Long, status: PlayerStatus = PlayerStatus.PLAYING) {
            player.state.value = PlayerState(status, ms, 9_000, 1.0f, null)
            time.scheduler.runCurrent()
        }
        val seen = CopyOnWriteArrayList<Int?>()
        scope.launch { transcript.currentLine.collect { seen += it } }
        transcript.attach(player, loadedId)
        loadedId.value = "r1"
        transcript.open("r1")
        eventually("the lines") { lines()?.size == 3 }

        at(FIRST_LINE_MS - 1)
        assertNull(transcript.currentLine.value, "before the first line")
        repeat(100) { at(FIRST_LINE_MS + it * 10) }
        assertEquals(listOf(null, 0), seen, "100 positions inside one line are one emission")
        at(FIRST_LINE_MS + 1_999)
        assertEquals(0, transcript.currentLine.value, "a pause belongs to the line before it")
        at(FIRST_LINE_MS + 2_000)
        at(8_999)
        assertEquals(listOf(null, 0, 1, 2), seen)
        at(600, PlayerStatus.PAUSED)
        assertEquals(0, transcript.currentLine.value, "paused has a place too")
        at(0, PlayerStatus.LOADING)
        assertNull(transcript.currentLine.value, "nowhere yet")

        at(600)
        assertEquals(0, transcript.currentLine.value)
        loadedId.value = "another"
        time.scheduler.runCurrent()
        assertNull(transcript.currentLine.value, "another recording is loaded")
    }

    @Test
    fun wordAtOffset() = world {
        val texts = listOf("English" to "Hello, world again", "Devanagari" to "नमस्ते दुनिया फिर", "mixed" to "मेरा phone number है")
        for ((what, text) in texts) {
            val words = borders(text, 0)
            assertEquals(text.split(' ').size, words.size)
            for ((i, w) in words.withIndex()) {
                for (offset in w.charStart until w.charEnd) assertEquals(w, wordAt(words, offset), "$what: inside word $i")
                assertEquals(w, wordAt(words, w.charEnd), "$what: the space after word $i")
            }
            val late = words.map { it.copy(charStart = it.charStart + 3, charEnd = it.charEnd + 3) }
            assertEquals(late.first(), wordAt(late, 0), "$what: before the first word")
            assertEquals(words.last(), wordAt(words, text.length + 9), "$what: past the last word")
        }
        assertNull(wordAt(emptyList(), 0))

        // The whole way of a tap: the line's packed words, then the place in the recording.
        runBlocking {
            recording("r1")
            run("run-1", "r1", "1", texts[0].second, texts[2].second)
        }
        transcript.open("r1")
        eventually("the lines") { lines()?.size == 2 }
        val lines = assertIs<TranscriptUi.Loaded>(transcript.ui.value).lines
        val go = assertNotNull(transcript.actions.onGoTo)
        go(lines[0], 8)
        time.scheduler.runCurrent()
        assertEquals(emptyList<String>(), went, "no player yet: nowhere to go")
        transcript.attach(player, loadedId)
        go(lines[0], 8)
        eventually("the second word") { went.size == 1 }
        go(lines[1], lines[1].text.indexOf("number"))
        eventually("the third word of the second line") { went.size == 2 }
        go(lines[1], null)
        eventually("beside the words: the line's start") { went.size == 3 }
        assertEquals(listOf("r1@${FIRST_LINE_MS + 100}", "r1@${FIRST_LINE_MS + 2_200}", "r1@${FIRST_LINE_MS + 2_000}"), went)
    }

    private suspend fun World.sql(statement: String) = db.useWriterConnection { c -> c.usePrepared(statement) { it.step() } }

    private companion object {
        const val DEVICE = "device-1"
        const val FIRST_LINE_MS = 500L

        /** One word per space-separated token, 100 ms apart. */
        fun borders(text: String, startMs: Long): List<WordBorder> {
            var at = 0
            return text.split(' ').mapIndexed { i, w ->
                WordBorder(at, at + w.length, startMs + i * 100, startMs + i * 100 + 90).also { at += w.length + 1 }
            }
        }
    }
}
