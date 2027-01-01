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
import androidx.room3.Room
import androidx.room3.useReaderConnection
import androidx.room3.useWriterConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.HlcStamps
import com.markxailabs.markora.core.Ids
import com.markxailabs.markora.db.AudioBlobEntity
import com.markxailabs.markora.db.NoDeleteTriggers
import com.markxailabs.markora.db.RecordingEntity
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.db.SpeakerEntity
import com.markxailabs.markora.db.TranscriptChunkEntity
import com.markxailabs.markora.db.TranscriptEntity
import com.markxailabs.markora.db.TranscriptSegmentEntity
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.db.VaultDatabaseConstructor
import com.markxailabs.markora.db.openVaultDatabase
import com.markxailabs.markora.fakes.FakeNet
import com.markxailabs.markora.fakes.FakePlaud
import com.markxailabs.markora.fakes.FakePlayer
import com.markxailabs.markora.fakes.FakeS3
import com.markxailabs.markora.fakes.JvmTestPlatform
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.fakes.fixed
import com.markxailabs.markora.jobs.JobKind
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.privacy.ALL_SENTINELS
import com.markxailabs.markora.privacy.SENTINEL_SPEAKER
import com.markxailabs.markora.privacy.SENTINEL_TEXT
import com.markxailabs.markora.transcribe.RequestResult
import com.markxailabs.markora.transcribe.TranscribeRequests
import com.markxailabs.markora.transcribe.writeLines
import com.markxailabs.markora.transcript.CORE_MS
import com.markxailabs.markora.transcript.OVERLAP_MS
import com.markxailabs.markora.transcript.PackedWords
import com.markxailabs.markora.transcript.Span
import com.markxailabs.markora.transcript.SttPrice
import com.markxailabs.markora.transcript.WordBorder
import com.markxailabs.markora.transcript.findAll
import com.markxailabs.markora.transcript.planNext
import com.markxailabs.markora.transcript.spansJson
import com.markxailabs.markora.ui.AppTheme
import com.markxailabs.markora.ui.detail.DetailActions
import com.markxailabs.markora.ui.detail.RecordingDetail
import com.markxailabs.markora.ui.library.LocalDateText
import com.markxailabs.markora.ui.library.RecordingRowModel
import com.markxailabs.markora.ui.shell.SystemDateText
import com.markxailabs.markora.ui.transcript.CardAct
import com.markxailabs.markora.ui.transcript.CardState
import com.markxailabs.markora.ui.transcript.EditResult
import com.markxailabs.markora.ui.transcript.SpeakerLabel
import com.markxailabs.markora.ui.transcript.TranscriptActions
import com.markxailabs.markora.ui.transcript.TranscriptCardModel
import com.markxailabs.markora.ui.transcript.TranscriptNotice
import com.markxailabs.markora.ui.transcript.TranscriptUi
import com.markxailabs.markora.ui.transcript.TranscriptUpdated
import com.markxailabs.markora.ui.transcript.transcriptCardCopy
import com.markxailabs.markora.vault.VaultState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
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
    /**
     * [oneThread]: the database answers on the thread that asks, so after `runCurrent` nothing is on its way any more, and "it was
     * not drawn" needs no waiting. [keeps]: the controller has a place in [dir] for a correction that the database refuses.
     */
    private class World(oneThread: Boolean = false, private val keeps: Boolean = false) {
        val clock = TestClock()
        val dir: Path = createTempDirectory("transcript-controller")
        val db = dir.resolve("vault.db").let { file ->
            if (!oneThread) {
                openVaultDatabase(file)
            } else {
                Room.databaseBuilder<VaultDatabase>(file.toString()) { VaultDatabaseConstructor.initialize() }
                    .setDriver(BundledSQLiteDriver()).setQueryCoroutineContext(Dispatchers.Unconfined).addCallback(NoDeleteTriggers).build()
            }
        }

        /** Called when an act, or the drawing of the card, asks for the time: a test can stop it there and let everything else go on. */
        var inTheAct: () -> Unit = {}
        var inTheDrawing: () -> Unit = {}
        val time = StandardTestDispatcher()
        val escaped = CopyOnWriteArrayList<Throwable>()
        val scope = CoroutineScope(SupervisorJob() + time + CoroutineExceptionHandler { _, e -> escaped += e })
        val player = FakePlayer()
        val loadedId = MutableStateFlow<String?>(null)

        /** "recording@ms", in order. */
        val went = CopyOnWriteArrayList<String>()
        val setup = MutableStateFlow(CardSetup())
        private lateinit var life: Job
        var transcript = controller()
            private set

        private fun controller(): TranscriptController {
            life = SupervisorJob(scope.coroutineContext[Job])
            return TranscriptController(
                db, CoroutineScope(scope.coroutineContext + life), TranscribeRequests(db, { inTheAct(); clock.now }, DEVICE), { inTheDrawing(); clock.now }, setup,
                kept = if (keeps) LocalPrefs(dir) else null,
            ) { id, _, atMs -> went += "$id@$atMs" }
        }

        /** The app is ended where it stands and started again on the same folder; [between] the two lives something else happens. */
        fun restart(between: () -> Unit = {}) {
            life.cancel()
            eventually("the end of this life") { life.isCompleted }
            between()
            transcript = controller()
        }

        fun eventually(what: String, check: () -> Boolean) {
            repeat(500) {
                time.scheduler.runCurrent()
                if (check()) return
                Thread.sleep(10)
            }
            throw AssertionError("timed out waiting for: $what")
        }

        /** A recording whose audio is here. [durationMs], [ext] and [sizeBytes] are the vault's, [listedMs] is the source's. */
        suspend fun recording(
            id: String, durationMs: Long? = 9_000, sourceKind: String = "PLAUD", ext: String = "ogg", sizeBytes: Long = 9, listedMs: Long? = durationMs,
            db: VaultDatabase = this.db,
        ) {
            val sha = id.padEnd(64, '0')
            db.recordingDao().insertIgnore(
                RecordingEntity(
                    id = id, sourceKind = sourceKind, sourceAccountId = null, sourceKey = id, title = "Fixture", userTitle = null,
                    userTitleHlc = null, recordedAtMs = 1, durationMs = listedMs, audioVariant = "AUDIO", audioSha256 = null,
                    duplicateOfId = null, folderId = null, folderHlc = null, sourceUpdatedAtMs = null, sourceSchemaVersion = null,
                    sourceMetaJson = null, plaudContentTypes = null, missedListCount = 0, remoteGoneAtMs = null, discoveredAtMs = 1,
                ),
            )
            db.audioBlobDao().insertIgnore(AudioBlobEntity(sha, id.padEnd(32, '0'), sizeBytes, ext, "audio/$ext", durationMs, "PLAYABLE", 1, "SHA", null, id, null))
            db.recordingDao().setAudio(id, sha)
            db.transcriptDao().insertSpeakers(listOf(SpeakerEntity("$id-s1", id, 1), SpeakerEntity("$id-s2", id, 2, name = SENTINEL_SPEAKER)))
        }

        /** A completed run with one line per text: each starts 2 s after the one before and lasts 1 s, so there is a pause between. */
        suspend fun run(id: String, recordingId: String, activeHlc: String, vararg texts: String, db: VaultDatabase = this.db) {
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
            val job = assertNotNull(scope.coroutineContext[Job]).also { it.cancel() } // a live query must not meet a closed database
            eventually("the end of the controller") { job.isCompleted } // a query on its way ends in several turns, and only this thread gives them
            db.close()
        }
    }

    private fun world(oneThread: Boolean = false, keeps: Boolean = false, block: World.() -> Unit) {
        val w = World(oneThread, keeps)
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

    // ---- the card -------------------------------------------------------------------------------------------

    /** Opens a new recording with one run and gives the run's id. */
    private suspend fun World.asked(
        recording: String, durationMs: Long? = CORE_MS, language: String = "multi", ext: String = "ogg", sizeBytes: Long = 9, listedMs: Long? = durationMs,
    ): String {
        recording(recording, durationMs, ext = ext, sizeBytes = sizeBytes, listedMs = listedMs)
        transcript.open(recording)
        return assertIs<RequestResult.Queued>(TranscribeRequests(db, clock, DEVICE).request(recording, language)).transcriptId
    }

    /** One more part of the plan of a recording. */
    private suspend fun World.plan(run: String, durationMs: Long): TranscriptChunkEntity {
        val parts = db.transcriptDao().parts(run)
        val from = parts.lastOrNull()?.let { Json.decodeFromString<List<Span>>(it.spans).last().srcEndMs } ?: 0
        val spans = planNext(parts.size, from, durationMs, CORE_MS, emptyList())
        return TranscriptChunkEntity(run, parts.size, spansJson(spans), spans.sumOf { it.srcEndMs - it.srcStartMs }, "part-$run-${parts.size}").also { db.transcriptDao().insertPart(it) }
    }

    /** A request for [part] that ends as [end] says; [status] null: nobody answered. */
    private suspend fun World.sent(part: TranscriptChunkEntity, end: String, status: Int? = null, resubmitOf: String? = null): String {
        val dao = db.providerRequestDao()
        val id = Ids.newV7()
        dao.open(id, checkNotNull(db.transcriptDao().get(part.transcriptId)).recordingId, DEVICE, "deepgram", part.payloadKey, part.uploadMs, resubmitOf, clock.now)
        if (end != "UPLOADING" && (end != "FAILED" || status != null)) dao.markSent(id, clock.now)
        when (end) {
            "DONE" -> dao.markDone(id, ByteArray(1), null, 200, clock.now)
            "FAILED" -> dao.markFailed(id, status, "NETWORK", clock.now)
            "LOST" -> dao.markLost(id, clock.now)
        }
        return id
    }

    /** The end of a pass, as the runner writes it. [detail]: this device's own failure. */
    private suspend fun World.jobEnds(run: String, state: String, error: String?, detail: String? = null, done: Long = 0, total: Long = 1) {
        val job = checkNotNull(db.jobDao().byDedupe(JobKind.TRANSCRIBE.name, run))
        assertEquals(1, db.jobDao().claim(job.id, "me", clock.now, clock.now + 60_000))
        db.jobDao().setProgress(job.id, done, total, clock.now)
        if (state != "RUNNING") db.jobDao().finish(job.id, "me", state, 1, if (state == "QUEUED") clock.now + 30_000 else clock.now, error, detail, null, clock.now)
    }

    private fun World.said(): String? = transcript.card.value?.let { transcriptCardCopy(it, again = false, SystemDateText::time).body }
    private fun World.says(sentence: String, why: String) = eventually("$why: '$sentence', not '${said()}'") { said() == sentence }

    /** D-06, #c-10-screen: each cause, count and price of the card comes from the rows. The error word of the job alone names none. */
    @Test
    fun factsComeFromRows() = world {
        val again = "Trying again at ${SystemDateText.time(clock.now + 30_000)}."
        val price = SttPrice.aboutUsd(CORE_MS, "multi")

        runBlocking {
            // While it is tried again: three causes that the job stores with the same or a similar word.
            for ((status, sentence) in listOf(429 to "Deepgram is busy. $again", null to "No connection. $again Each try may cost $price.", 503 to "Deepgram had a problem. $again", 422 to "Deepgram had a problem. $again", 408 to "Deepgram had a problem. $again")) {
                val run = asked("retry-$status")
                sent(plan(run, CORE_MS), "FAILED", status)
                jobEnds(run, "QUEUED", "NETWORK")
                says(sentence, "status $status")
                assertEquals(CardAct.TRY_NOW, transcript.card.value?.act)
            }
            // After the last try.
            val causes = listOf(
                null to "Couldn't reach Deepgram after several tries.", 503 to "Deepgram had a problem several times.", 408 to "Deepgram had a problem several times.",
                404 to "This device couldn't finish the job after several tries.",
            )
            for ((status, sentence) in causes) {
                val run = asked("failed-$status")
                sent(plan(run, CORE_MS), "FAILED", status)
                jobEnds(run, "FAILED", "NETWORK")
                says("$sentence Trying again may cost $price.", "failed with $status")
                assertEquals(CardAct.RETRY, transcript.card.value?.act)
            }
            // This device's own trouble, whatever the last answer was: never a missing connection.
            for (detail in listOf("IllegalStateException", "local")) for (status in listOf(null, 503)) {
                val run = asked("local-$detail-$status")
                sent(plan(run, CORE_MS), "FAILED", status)
                jobEnds(run, "QUEUED", "NETWORK", detail)
                says(again, "$detail after $status, retrying")
                clock.now += 30_000
                jobEnds(run, "FAILED", "NETWORK", detail)
                says("This device couldn't finish the job after several tries. Trying again may cost $price.", "$detail after $status, failed")
                clock.now -= 30_000
            }
            val refused = asked("refused")
            sent(plan(refused, CORE_MS), "FAILED", 415)
            jobEnds(refused, "FAILED", "REJECTED_AUDIO")
            says("Deepgram couldn't read this audio. Trying again may cost $price.", "refused audio")
            val unknown = asked("not-understood")
            sent(plan(unknown, CORE_MS), "DONE")
            jobEnds(unknown, "FAILED", "API_CHANGED", done = 1)
            says("Needs an app update. Your paid result is kept.", "an answer that is not understood")
            val gone = asked("file-gone")
            jobEnds(gone, "FAILED", "VERIFY_FAILED", total = 0)
            says("This device couldn't finish the job after several tries. Trying again may cost $price.", "a file that cannot be read, before any plan")
        }
    }

    /** P-4: another try would be refused again, so the card offers none. It was refused before it had a plan. */
    @Test
    fun tooLongOffersNoTry() = world {
        runBlocking { jobEnds(asked("too-long", 91 * 60_000L), "FAILED", "TOO_LONG", total = 0) }
        eventually("the end of the job") { transcript.card.value?.state.let { it != null && it !is CardState.Queued && it != CardState.Transcribing } }
        assertEquals(CardState.TooLong, transcript.card.value?.state)
        assertEquals(null, transcript.card.value?.act)
    }

    /** P-4: the card names the limit that the file is over. The job stores one word for both, so the vault's row says which. */
    @Test
    fun tooLargeSaysSo() = world {
        fun refused(id: String, lengthMs: Long?, sizeBytes: Long, state: CardState, listedMs: Long? = lengthMs) {
            runBlocking { jobEnds(asked(id, lengthMs, ext = "wav", sizeBytes = sizeBytes, listedMs = listedMs), "FAILED", "TOO_LONG", total = 0) }
            eventually("$id: the end of the job") { transcript.card.value?.state.let { it != null && it !is CardState.Queued && it != CardState.Transcribing } }
            assertEquals(state, transcript.card.value?.state, id)
            assertEquals(null, transcript.card.value?.act, id)
        }
        val large = 2_000_000_001L
        refused("an hour, too large", 60 * 60_000L, large, CardState.TooLarge)
        refused("91 minutes, too large", 91 * 60_000L, large, CardState.TooLong)
        refused("only the job could measure it", null, 9, CardState.TooLong)
        refused("too large, and only listed with a length", null, large, CardState.TooLarge, listedMs = 100 * 60_000L) // the job never asks that one
    }

    /** 33 whole cores, 28 of them answered, the next one lost twice, 4 without a plan. */
    @Test
    fun countsAndPricesComeFromThePlan() = world {
        val whole = 33 * CORE_MS
        val rest = whole - 29 * CORE_MS + 4 * OVERLAP_MS
        runBlocking {
            for ((language, state) in listOf("multi" to "BLOCKED", "hi" to "FAILED")) {
                val run = asked("long-$language", whole, language)
                repeat(28) { sent(plan(run, whole), "DONE") }
                val last = plan(run, whole)
                val lost = SttPrice.aboutUsd(CORE_MS + OVERLAP_MS, language)
                if (state == "BLOCKED") {
                    sent(last, "LOST", resubmitOf = sent(last, "LOST"))
                    jobEnds(run, "BLOCKED", "MAYBE_CHARGED", done = 28, total = 33)
                    says(
                        "28 of 33 parts are done and kept. We can't tell whether Deepgram charged for this. Trying again may cost $lost. " +
                            "The 4 parts not sent yet come after it, ${SttPrice.aboutUsd(rest, language)} more.",
                        "lost twice",
                    )
                    assertEquals(CardAct.TRY_ANYWAY, transcript.card.value?.act)
                } else {
                    sent(last, "FAILED", 503)
                    jobEnds(run, "FAILED", "HTTP_5XX", done = 28, total = 33)
                    says(
                        "Deepgram had a problem several times. 28 of 33 parts are done and kept. Retry does only the rest, " +
                            "${SttPrice.aboutUsd(CORE_MS + OVERLAP_MS + rest, language)}.",
                        "the rest in $language",
                    )
                }
            }
            // The first of them: what is asked for again is the whole recording.
            val first = asked("long-first", whole)
            sent(plan(first, whole), "FAILED", 503)
            jobEnds(first, "FAILED", "HTTP_5XX", total = 33)
            says("Deepgram had a problem several times. Trying again may cost ${SttPrice.aboutUsdOf(whole, "multi")}.", "nothing done yet")
            assertEquals(33, transcript.card.value?.partsTotal)

            val running = asked("long-running", whole)
            repeat(13) { sent(plan(running, whole), "DONE") }
            sent(plan(running, whole), "UPLOADING")
            jobEnds(running, "RUNNING", null, done = 13, total = 33)
            says("13 of 33 parts are done. The transcript appears here when all of them are.", "at work")
        }
    }

    /** P-1 stage 1: the line stands from the loss of the answer until that part is done, and there is nothing to tap. */
    @Test
    fun sentAgainUntilThePartIsDone() = world {
        val line = "Deepgram's first answer didn't arrive, so this part is being sent again."
        val whole = 2 * CORE_MS
        runBlocking {
            for ((end, status) in listOf("LOST" to null, "FAILED" to 504)) {
                val run = asked("again-$end", whole)
                val part = plan(run, whole)
                val first = sent(part, end, status)
                jobEnds(run, "QUEUED", "NETWORK", total = 2)
                eventually("the line after $end, not '${said()}'") { said()?.startsWith("$line ") == true }
                assertNull(transcript.card.value?.act)
                clock.now += 30_000
                val second = sent(part, "UPLOADING", resubmitOf = first)
                jobEnds(run, "RUNNING", null, total = 2)
                says("$line 0 of 2 parts are done. The transcript appears here when all of them are.", "the second upload")
                db.providerRequestDao().markDone(second, ByteArray(1), null, 200, clock.now)
                says("0 of 2 parts are done. The transcript appears here when all of them are.", "the part is done")
                clock.now -= 30_000
            }
            val one = asked("again-alone")
            sent(plan(one, CORE_MS), "LOST")
            jobEnds(one, "QUEUED", "NETWORK")
            eventually("one part is the recording") { said()?.startsWith("Deepgram's first answer didn't arrive, so this recording is being sent again. ") == true }
        }
    }

    /** A hold names what it waits for: the stored status says "refused" only while there is a key that can have been refused. */
    @Test
    fun aHoldNamesItsCause() = world {
        runBlocking {
            val noKey = "Add your Deepgram key in Settings."
            setup.value = CardSetup(hasKey = false)
            jobEnds(asked("no-key"), "BLOCKED", "AUTH")
            says(noKey, "no key")
            setup.value = CardSetup()
            val refused = asked("key-refused")
            sent(plan(refused, CORE_MS), "FAILED", 401)
            jobEnds(refused, "BLOCKED", "AUTH")
            says("Deepgram refused your key. Check it in Settings.", "401")
            setup.value = CardSetup(hasKey = false)
            says(noKey, "the refused key was removed")
            assertEquals(CardAct.OPEN_SETTINGS, transcript.card.value?.act)
            setup.value = CardSetup()
            val broke = asked("no-credit")
            sent(plan(broke, CORE_MS), "FAILED", 402)
            jobEnds(broke, "BLOCKED", "NO_CREDIT")
            says("Your Deepgram credit is used up. Add credit at Deepgram, then try again.", "402")
            assertEquals(CardAct.TRY_NOW, transcript.card.value?.act)
            jobEnds(asked("background"), "WAITING_REMOTE", "REMOTE_NOT_READY")
            says("It continues when the app is open.", "held back by the part gate")
            assertNull(transcript.card.value?.act)
        }
    }

    /** D-04: nobody has asked for a transcript yet. */
    @Test
    fun withoutARunTheCardIsAboutTheRecording() = world {
        val half = SttPrice.aboutUsdOf(1_800_000, "multi")
        runBlocking {
            recording("plaud", 1_800_000)
            recording("mine", 1_800_000, sourceKind = "IMPORT")
            recording("endless", null, sourceKind = "DRIVE")
            run("done", "mine", "1", "Hello there")
        }
        fun of(recording: String, with: CardSetup, state: CardState?) {
            setup.value = with
            transcript.open(recording)
            eventually("$state for $recording, not ${transcript.card.value}") { transcript.card.value?.state == state && transcript.ui.value != TranscriptUi.Loading }
        }
        of("plaud", CardSetup(), CardState.NotTranscribed(1_800_000, half))
        of("plaud", CardSetup(transcribesNew = false), CardState.NotHere(half, onMac = true))
        of("plaud", CardSetup(transcribesNew = false, isMac = false), CardState.NotHere(half, onMac = false))
        of("plaud", CardSetup(hasKey = false), CardState.NeedsKey)
        of("plaud", CardSetup(hasKey = false, transcribesNew = false), CardState.NeedsKey)
        of("endless", CardSetup(), CardState.NotTranscribed(null, null))
        of("endless", CardSetup(transcribesNew = false), CardState.NotHere(null, onMac = true))
        // An import is on this device alone, so no other one can have done it.
        of("mine", CardSetup(transcribesNew = false), CardState.NotTranscribed(1_800_000, half))
        transcript.open(null)
        assertNull(transcript.card.value)
    }

    /** The newest run counts, and only while it is not complete: then its lines say the rest. */
    @Test
    fun theCardGoesWithItsRun() = world {
        val run = runBlocking { asked("r1") }
        eventually("queued") { transcript.card.value?.state == CardState.Queued() }
        assertEquals(run, transcript.card.value?.transcriptId)
        runBlocking { db.transcriptDao().complete(run, clock.now, "1") }
        eventually("the lines") { lines() == emptyList<String>() }
        eventually("no card") { transcript.card.value == null }

        val second = runBlocking { assertIs<RequestResult.Queued>(TranscribeRequests(db, clock, DEVICE).request("r1", "hi")).transcriptId }
        eventually("the notice") { transcript.card.value?.transcriptId == second }
    }

    /** M-08: a full disk takes the act back. The button returns, because nothing was asked for. */
    @Test
    fun anActThatFailsIsStillThere() = world {
        val log = CopyOnWriteArrayList<String>()
        val saved = AppLog.sink
        AppLog.sink = { log += it }
        try {
            val run = runBlocking { asked("r1").also { sent(plan(it, CORE_MS), "FAILED", 400); jobEnds(it, "FAILED", "REJECTED_AUDIO") } }
            eventually("failed") { transcript.card.value?.act == CardAct.RETRY }
            val shown = assertNotNull(transcript.card.value)
            runBlocking { sql("CREATE TRIGGER full BEFORE UPDATE ON job BEGIN SELECT RAISE(ABORT, 'full'); END") }
            val act = assertNotNull(transcript.actions.onCardAct)
            act(shown)
            assertEquals(CardState.Queued(), transcript.card.value?.state, "at once")
            act(shown) // the second tap finds nothing
            eventually("back again") { transcript.card.value == shown }
            assertEquals(1, log.count { "transcript.act" in it }, "$log")
            assertTrue(log.none { run in it || "r1" in it }, "the log names no recording")
        } finally {
            AppLog.sink = saved
        }
    }

    private fun World.yeses() = runBlocking {
        db.useReaderConnection { c -> c.usePrepared("SELECT COUNT(*) FROM provider_request WHERE agreedAtMs IS NOT NULL") { it.step(); it.getInt(0) } }
    }
    private fun World.jobState(run: String) = runBlocking { db.jobDao().byDedupe(JobKind.TRANSCRIBE.name, run) }?.state

    /** r1 is open and its answer was lost twice: the card asks. */
    private fun World.lostTwice(): String {
        val run = runBlocking {
            asked("r1").also { run ->
                val part = plan(run, CORE_MS)
                sent(part, "LOST", resubmitOf = sent(part, "LOST"))
                jobEnds(run, "BLOCKED", "MAYBE_CHARGED")
            }
        }
        time.scheduler.runCurrent()
        assertEquals(CardAct.TRY_ANYWAY, transcript.card.value?.act)
        return run
    }

    /** Taps the button on the card, lets the act end, and does [block] once in between: the yes is stored, the run is not queued yet. */
    private fun World.tapAndStopHalfway(run: String, block: () -> Unit) {
        var stops = 0
        inTheAct = {
            if (stops == 0 && yeses() == 1) {
                stops++
                assertEquals("BLOCKED", jobState(run), "control: halfway")
                block()
            }
        }
        assertNotNull(transcript.actions.onCardAct)(assertNotNull(transcript.card.value))
        time.scheduler.runCurrent()
        assertEquals(1, stops, "control: the act was stopped")
        assertEquals("QUEUED", jobState(run), "control: the act went on")
    }

    /** M-08: "Try again anyway" stores the yes first and queues the run second. Between the two the rows still say what they said before the tap. */
    @Test
    fun theOldRowIsNotDrawnWhileTheActRuns() = world(oneThread = true) {
        val run = lostTwice()
        var heard = 0
        scope.launch { db.transcriptDao().observeRuns("r1").collect { heard++ } }
        time.scheduler.runCurrent()

        val halfway = mutableListOf<CardAct?>()
        var news = 0
        tapAndStopHalfway(run) {
            val before = heard
            time.scheduler.runCurrent()
            news = heard - before
            halfway += transcript.card.value?.act
            setup.value = CardSetup(isMac = false) // the card is drawn for this too
            time.scheduler.runCurrent()
            halfway += transcript.card.value?.act
        }
        assertTrue(news > 0, "control: whoever watches the rows has heard of the yes by then")
        assertEquals(listOf<CardAct?>(null, null), halfway, "the button is back while the act runs")
        assertEquals(TranscriptCardModel(CardState.Queued(), run, partsTotal = 1, sentAgain = true), transcript.card.value, "afterwards the card says what the rows say")
    }

    /** The card was being read when the button was tapped: what it read is older than the act, so it is not drawn after it. */
    @Test
    fun whatWasReadBeforeTheActIsNotDrawnAfterIt() = world(oneThread = true) {
        val run = lostTwice()
        val shown = assertNotNull(transcript.card.value)
        val before = mutableListOf<CardAct?>() // the act on the card, each time it is about to be drawn again
        var tapped = false
        inTheDrawing = {
            if (tapped) {
                before += transcript.card.value?.act
            } else {
                tapped = true
                assertNotNull(transcript.actions.onCardAct)(shown)
                time.scheduler.runCurrent()
                assertEquals("QUEUED", jobState(run), "control: the act is over")
            }
        }
        setup.value = CardSetup(isMac = false)
        time.scheduler.runCurrent()
        assertTrue(before.isNotEmpty(), "control: it was drawn again")
        assertEquals(emptyList(), before.filterNotNull(), "the button came back after the act")
        assertNull(transcript.card.value?.act)
    }

    /** An act holds the card of its own recording alone. Whoever comes back to it meanwhile finds no button there. */
    @Test
    fun anotherRecordingHasItsOwnCardDuringAnAct() = world(oneThread = true) {
        runBlocking { recording("r2", 1_800_000) }
        val run = lostTwice()
        val seen = mutableListOf<CardAct?>()
        tapAndStopHalfway(run) {
            for (recording in listOf("r2", "r1")) {
                transcript.open(recording)
                time.scheduler.runCurrent()
                seen += transcript.card.value?.act
            }
        }
        assertEquals(listOf(CardAct.TRANSCRIBE, null), seen)
        assertEquals(CardState.Queued(), transcript.card.value?.state)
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

    // ---- the draft of a line (D-16) ---------------------------------------------------------------------------

    /** The runs here have "1" and "2" in the place of a stamp, so this counts from the clock alone. */
    private fun World.stamps() = HlcStamps(clock, DEVICE) { null }::next
    private fun World.draft(of: String = "r1") = transcript.actions.drafts.value[of]
    private fun World.edits(of: String = "r1") = runBlocking { db.transcriptDao().edits(of) }
    private fun World.stored(run: String) = runBlocking { db.transcriptDao().lines(run).map { it.text } }

    /** Opens the editor of line [i] of the open recording and types [text] into it. */
    private fun World.type(i: Int, text: String, of: String = "r1") {
        val line = assertIs<TranscriptUi.Loaded>(transcript.ui.value).lines[i]
        assertNotNull(transcript.actions.onEdit, "no editor")(line, null)
        eventually("the editor of line $i") { draft(of)?.lineId == line.id }
        transcript.actions.onDraft(line.id, text, text.length)
        assertEquals(text, draft(of)?.text)
    }

    private fun World.flush() = scope.launch { transcript.flushDraft() }.also { eventually("the end of the flush") { it.isCompleted } }

    /** What the end of the app and the pause of the activity wait for (03-40). */
    @Test
    fun flushSavesTheDraft() = world {
        runBlocking {
            recording("r1")
            run("run-1", "r1", "1", "we met ana", "and then")
        }
        transcript.stampWith(stamps())
        transcript.open("r1")
        eventually("the lines") { lines()?.size == 2 }
        flush()
        assertEquals(emptyList(), edits(), "without a draft nothing is written")

        type(0, "we met Anna")
        val disk = CompletableDeferred<Unit>()
        val next = stamps()
        transcript.stampWith { disk.await(); next() }
        val flush = scope.launch { transcript.flushDraft() }
        eventually("the save") { draft()?.saving == true }
        repeat(20) { time.scheduler.runCurrent(); Thread.sleep(5) }
        assertTrue(flush.isActive, "it came back before the text was stored")
        assertEquals("we met Anna", draft()?.text, "the draft is there until then")
        disk.complete(Unit)
        eventually("the end of the flush") { flush.isCompleted }
        assertEquals(listOf("we met Anna", "and then"), stored("run-1"))
        assertEquals(listOf("we met Anna", "and then"), lines())
        assertNull(draft(), "and the editor is closed")

        transcript.stampWith { error("a full disk") }
        type(1, "and than")
        flush()
        assertEquals("and than" to true, draft()?.let { it.text to it.failed }, "a refused write keeps the draft")
        assertEquals(listOf("we met Anna", "and then"), stored("run-1"))
        transcript.stampWith(next)
        flush()
        assertEquals(listOf("we met Anna", "and than"), stored("run-1"))
        assertNull(draft())
    }

    /** What is typed while the save is under way is no less the user's than what was typed before it. */
    @Test
    fun typingDuringTheSaveIsSavedToo() = world {
        runBlocking {
            recording("r1")
            run("run-1", "r1", "1", "we met ana")
        }
        transcript.open("r1")
        eventually("the lines") { lines()?.size == 1 }
        type(0, "we met Anna")
        val disk = CompletableDeferred<Unit>()
        val next = stamps()
        transcript.stampWith { disk.await(); next() }
        transcript.actions.onSaveDraft()
        eventually("the save") { draft()?.saving == true }
        transcript.actions.onDraft(draft()!!.lineId, "we met Anna today", 17)
        transcript.actions.onDropDraft()
        assertEquals("we met Anna today", draft()?.text, "what is being stored cannot be dropped any more")
        disk.complete(Unit)
        eventually("the end of the save") { draft() == null }
        assertEquals(listOf("we met Anna today"), stored("run-1"))
    }

    /** The editor moves to another line between two frames, and until the next one the field of the line before is still there. What it says is not for the new line. */
    @Test
    fun aLateLetterStaysOutOfTheNextLine() = world {
        runBlocking {
            recording("r1")
            run("run-1", "r1", "1", "we met ana", "and then")
        }
        begin()
        type(0, "we met Anna")
        val before = draft()!!.lineId
        assertNotNull(transcript.actions.onEdit)(assertIs<TranscriptUi.Loaded>(transcript.ui.value).lines[1], null)
        eventually("the editor of the next line") { draft()?.text == "and then" }
        transcript.actions.onDraft(before, "we met Anna!", 12)
        assertEquals("and then", draft()?.text, "the text of another line")
        flush()
        assertEquals(listOf("we met Anna", "and then"), stored("run-1"))
    }

    /** D-12 beside D-16: the lines stay as they are under the user's hands; what was typed goes to the same words in the new run. */
    @Test
    fun aDraftKeepsItsLineThroughANewRun() = world {
        runBlocking {
            recording("r1")
            run("run-1", "r1", "1", "we met ana", "and then")
        }
        transcript.stampWith(stamps())
        transcript.open("r1")
        eventually("the lines") { lines()?.size == 2 }
        val news = CopyOnWriteArrayList<TranscriptUpdated>()
        scope.launch { transcript.updates.collect { news += it } }

        fun land(run: String, hlc: String, vararg texts: String) {
            runBlocking { run(run, "r1", hlc, *texts) }
            repeat(20) { time.scheduler.runCurrent(); Thread.sleep(5) } // longer than a new run needs when nothing holds it
        }
        type(0, "we met Anna")
        land("run-2", "2", "we met ana", "and then what")
        assertEquals(listOf("we met ana", "and then"), lines(), "the line went away under the user's hands")
        assertEquals("we met Anna", draft()?.text)
        assertEquals(emptyList(), news)

        transcript.actions.onSaveDraft()
        eventually("the new run") { news.size == 1 }
        assertNull(draft())
        assertEquals(listOf("we met Anna", "and then what"), lines())
        assertEquals(listOf("we met ana", "and then"), stored("run-1"), "the old run stays as it was")
        assertEquals(1, news.single().edits)

        type(1, "never mind")
        land("run-3", "3", "we met ana", "and then what now")
        assertEquals("and then what", lines()?.last())
        transcript.actions.onDropDraft()
        eventually("the third run") { news.size == 2 }
        assertEquals("and then what now", lines()?.last())
        assertEquals(1, edits().size, "a dropped draft writes nothing")
    }

    /** Back on the phone, and on the Mac an Escape that the editor's own field did not take: both save the draft (UI-SPEC "Keyboard (Mac)"). */
    @Test
    fun backSavesOnBoth() = world {
        runBlocking {
            recording("r1")
            run("run-1", "r1", "1", "we met ana")
        }
        transcript.stampWith(stamps())
        transcript.open("r1")
        eventually("the lines") { lines()?.size == 1 }
        for ((mac, text) in listOf(true to "we met Anna", false to "we met Hanna")) {
            setup.value = CardSetup(isMac = mac)
            type(0, text)
            transcript.actions.onBack()
            eventually("the end of the editor") { draft() == null }
            assertEquals(listOf(text), stored("run-1"), "mac=$mac")
        }
    }

    /** The line of an open editor is undone. Where nothing was typed the editor has nothing to store, so the undo stays; a typed text is the user's, whatever it reads. */
    @Test
    fun anUntouchedEditorStoresNothing() {
        for (way in listOf("saved", "left", "flushed", "typed and typed back")) kept {
            type(0, "we met Anna")
            flush()
            val line = assertIs<TranscriptUi.Loaded>(transcript.ui.value).lines[0]
            assertNotNull(transcript.actions.onEdit)(line, null)
            eventually("the editor") { draft() != null }
            transcript.actions.onDraft(line.id, line.text, 2) // a click into the field moves the caret
            if (way == "typed and typed back") for (text in listOf("we met Anna B", "we met Anna")) transcript.actions.onDraft(line.id, text, text.length)
            scope.launch { transcript.undoLast() }
            eventually("the undo") { lines()?.first() == "we met ana" }
            val before = edits()
            when (way) {
                "left" -> transcript.open(null)
                "flushed" -> flush()
                else -> transcript.actions.onSaveDraft()
            }
            eventually("$way: the end of the editor") { draft() == null }
            if (way == "typed and typed back") {
                assertEquals("we met Anna", stored("run-1")[0], way)
            } else {
                assertEquals("we met ana" to before, stored("run-1")[0] to edits(), "$way: the undo is undone by an editor in which nothing was typed")
            }
        }
        // The flush hangs in the save of another recording and the app is killed. What is kept then is what was typed, so the next start offers nothing else.
        kept {
            runBlocking {
                recording("r2")
                run("run-b", "r2", "1", "another one")
            }
            refused(0, "we met Anna")
            transcript.open("r2")
            eventually("the other lines") { lines() == listOf("another one") }
            eventually("the second refusal") { draft()?.saving == false }
            assertNotNull(transcript.actions.onEdit)(assertIs<TranscriptUi.Loaded>(transcript.ui.value).lines[0], null)
            eventually("the editor") { draft("r2") != null }
            transcript.stampWith { awaitCancellation() }
            scope.launch { transcript.flushDraft() }
            eventually("the save of the first one") { draft()?.saving == true }
            assertEquals(mapOf("r1" to "we met Anna"), onDisk())
        }
    }

    /** Leaving a recording cannot be refused. So a draft that could not be stored waits there, and another recording can be edited meanwhile. */
    @Test
    fun aRefusedDraftWaitsInItsRecording() = world {
        runBlocking {
            for (r in listOf("r1", "r2")) recording(r)
            run("run-1", "r1", "1", "we met ana")
            run("run-b", "r2", "1", "another one")
        }
        transcript.stampWith { error("a full disk") }
        transcript.open("r1")
        eventually("the lines") { lines()?.size == 1 }
        type(0, "we met Anna")
        transcript.open("r2")
        eventually("the refusal") { draft()?.failed == true }
        runBlocking { run("run-2", "r1", "2", "we met ana") }
        eventually("the other lines") { lines() == listOf("another one") }
        type(0, "another two", of = "r2")

        transcript.open("r1")
        eventually("the line it belongs to") { (transcript.ui.value as? TranscriptUi.Loaded)?.lines?.single()?.id == draft()?.lineId }
        assertEquals("we met Anna", draft()?.text)

        transcript.stampWith(stamps())
        flush()
        assertEquals(emptyMap(), transcript.actions.drafts.value, "each of them is stored")
        assertEquals(listOf("we met Anna"), stored("run-2"))
        assertEquals(listOf("another two"), stored("run-b"))
        eventually("the new run") { lines() == listOf("we met Anna") }
    }

    /** "Use Deepgram's text" beside an open draft: what was typed is stored first, so Undo can bring it back. */
    @Test
    fun machineTextAfterTheDraft() = world {
        runBlocking {
            recording("r1")
            run("run-1", "r1", "1", "we met ana")
        }
        transcript.stampWith(stamps())
        transcript.open("r1")
        eventually("the lines") { lines()?.size == 1 }
        type(0, "we met Anna")
        assertNotNull(transcript.actions.onUseMachineText)(assertIs<TranscriptUi.Loaded>(transcript.ui.value).lines[0])
        eventually("both acts") { edits().singleOrNull()?.revokedHlc != null }
        eventually("the machine's text") { lines() == listOf("we met ana") && draft() == null }
        scope.launch { transcript.undoLast() }
        eventually("the user's words") { lines() == listOf("we met Anna") }
    }

    /** "Replace all 2" stands for its count. What is typed or chosen now has none yet, so it changes nothing: the word before is not meant any more. */
    @Test
    fun replaceWaitsForTheCount() = world {
        val before = listOf("ana met anabel", "the bank")
        runBlocking {
            recording("r1")
            run("run-1", "r1", "1", *before.toTypedArray())
        }
        transcript.stampWith(stamps())
        transcript.open("r1")
        eventually("the lines") { lines() == before }
        val bar = transcript.actions
        fun counted(n: Int) {
            time.scheduler.advanceTimeBy(201)
            eventually("$n matches") { bar.find.value?.let { it.found?.query == it.query && it.found.wholeWords == it.wholeWords && it.found.matches.size == n } == true }
        }
        fun tapTooEarly() {
            bar.onReplace(true)
            repeat(20) { time.scheduler.runCurrent(); Thread.sleep(5) }
            assertEquals(before, stored("run-1"))
        }
        assertNotNull(bar.onFind)()
        bar.onReplaceText("Anna")
        bar.onFindText("ana")
        counted(2)
        bar.onFindText("bank")
        tapTooEarly()
        counted(1)
        bar.onFindText("ana")
        counted(2)
        bar.onWholeWords()
        tapTooEarly()
        counted(1)
        bar.onReplace(true)
        eventually("the replace") { lines() == listOf("Anna met anabel", "the bank") }
    }

    /** D-19: Hindi and Mixed have failed, and Hindi is asked for again. The card speaks of Hindi, and at no moment of Mixed. */
    @Test
    fun askedAgainAfterTwoFailures() = world {
        val hindi = runBlocking { asked("r1", language = "hi").also { jobEnds(it, "FAILED", "HTTP_4XX") } }
        clock.now += 1_000
        val mixed = runBlocking {
            assertIs<RequestResult.Queued>(TranscribeRequests(db, clock, DEVICE).request("r1", "multi")).transcriptId.also { jobEnds(it, "FAILED", "HTTP_4XX") }
        }
        eventually("the second failure") { transcript.card.value?.let { it.transcriptId == mixed && it.state is CardState.Failed } == true }

        clock.now += 1_000
        val cards = CopyOnWriteArrayList<TranscriptCardModel?>()
        scope.launch { transcript.card.collect { cards += it } }
        time.scheduler.runCurrent()
        cards.clear()
        assertNotNull(transcript.actions.onTranscribe)("r1", "hi")
        eventually("Hindi is queued") { transcript.card.value.let { it?.transcriptId == hindi && it.state is CardState.Queued } }
        runBlocking { db.jobDao().claim(checkNotNull(db.jobDao().byDedupe(JobKind.TRANSCRIBE.name, hindi)).id, "me", clock.now, clock.now + 60_000) }
        eventually("Hindi is being transcribed") { transcript.card.value.let { it?.transcriptId == hindi && it.state == CardState.Transcribing } }
        assertEquals(listOf("Queued", "Transcribing"), cards.map { it?.state?.let { state -> state::class.simpleName } }.distinct())
    }

    /**
     * UI-SPEC "Undo.": the last change of the text may be far from the screen, or older than a speaker's new name, so "Undo last change"
     * and Cmd+Z say what they did. The "Undo" of that message brings the change back and says nothing more.
     */
    @Test
    fun undoSaysWhatItDid() = world {
        val before = listOf("we met ana", "then ana left", "and so on")
        runBlocking {
            recording("r1")
            run("run-1", "r1", "1", *before.toTypedArray())
        }
        begin()
        val said = CopyOnWriteArrayList<TranscriptNotice>()
        scope.launch { transcript.actions.notices.collect { said += it } }
        fun act(what: suspend () -> EditResult) = scope.launch { assertIs<EditResult.Done>(what()) }.also { eventually("the act") { it.isCompleted } }
        fun undo(only: String?, lines: List<String>) {
            said.clear()
            transcript.actions.onUndo(only)
            eventually("the undo") { lines() == lines }
            repeat(20) { time.scheduler.runCurrent(); Thread.sleep(5) }
        }
        act { transcript.saveLine(assertIs<TranscriptUi.Loaded>(transcript.ui.value).lines[0].id, "we met Anna") }
        act { transcript.renameSpeaker("r1-s1", "Ben") }
        undo(null, before)
        assertEquals(listOf("1 line changed back."), said.map { it.message })
        undo(assertNotNull(said.single().undo), listOf("we met Anna") + before.drop(1))
        assertEquals(emptyList<TranscriptNotice>(), said, "its own Undo says nothing more")

        val now = assertIs<TranscriptUi.Loaded>(transcript.ui.value).lines
        act { transcript.replace(now, findAll(now.map { it.text }, "a", wholeWords = false), "A") }
        undo(null, now.map { it.text })
        assertEquals(listOf("3 lines changed back."), said.map { it.message })
        assertNotNull(said.single().undo)
    }

    /** UI-SPEC "Snackbars": "Your text is still here" is said where a text of the user's stands, and nowhere else. */
    @Test
    fun refusedActsSayWhatIsTrue() = world {
        runBlocking {
            recording("r1")
            run("run-1", "r1", "1", "we met ana", "and then")
        }
        begin()
        val said = CopyOnWriteArrayList<TranscriptNotice>()
        scope.launch { transcript.actions.notices.collect { said += it } }
        type(0, "we met Anna")
        transcript.actions.onSaveDraft()
        eventually("the edit") { said.size == 1 && draft() == null }
        val act = assertNotNull(said.single().undo)
        val bar = transcript.actions
        assertNotNull(bar.onFind)()
        bar.onFindText("then")
        bar.onReplaceText("than")
        time.scheduler.advanceTimeBy(201)
        eventually("the count") { bar.find.value?.found?.matches?.size == 1 }

        fullDisk()
        val line = assertIs<TranscriptUi.Loaded>(transcript.ui.value).lines[0]
        val undo = "Couldn't undo. Nothing was changed; try again."
        for ((what, sentence) in listOf<Pair<() -> Unit, String>>(
            { bar.onUndo(null) } to undo,
            { bar.onUndo(act) } to undo,
            { assertNotNull(bar.onUseMachineText)(line) } to "Couldn't bring back Deepgram's text. Your text is unchanged; try again.",
            { bar.onReplace(true) } to "Couldn't save. Your text is still here; try again.",
        )) {
            said.clear()
            what()
            eventually("a word about it, not ${said.map { it.message }}") { said.isNotEmpty() }
            assertEquals(listOf(sentence to null), said.map { it.message to it.undo })
            assertEquals(listOf("we met Anna", "and then"), lines())
            assertEquals(lines(), stored("run-1"))
        }

        // The draft that is stored first is refused: the editor says so, and no notice comes.
        type(1, "and than")
        said.clear()
        assertNotNull(bar.onUseMachineText)(line)
        eventually("the refusal") { draft()?.failed == true }
        repeat(20) { time.scheduler.runCurrent(); Thread.sleep(5) }
        assertEquals(emptyList<TranscriptNotice>(), said)
    }

    // ---- a correction that could not be stored outlives the app (D-16, T-12) ------------------------------------

    /** One recording with two lines, open, in an app that keeps what the database refuses. */
    private fun kept(block: World.() -> Unit) = world(keeps = true) {
        runBlocking {
            recording("r1")
            run("run-1", "r1", "1", "we met ana", "and then")
        }
        begin()
        block()
    }

    /** [r] is opened in the life that has just begun, and the disk has room. */
    private fun World.begin(r: String = "r1") {
        transcript.stampWith(stamps())
        transcript.open(r)
        eventually("the lines of $r") { (transcript.ui.value as? TranscriptUi.Loaded)?.recordingId == r }
    }

    private fun World.fullDisk() = transcript.stampWith { error("a full disk") }

    private fun World.refused(i: Int, text: String) {
        fullDisk()
        type(i, text)
        transcript.actions.onSaveDraft()
        eventually("the refusal") { draft()?.let { it.failed && !it.saving } == true }
    }

    private fun World.onDisk() = LocalPrefs(dir).keptDrafts().mapValues { it.value.text }

    /** Long enough for an editor that should not open. */
    private fun World.noEditor(why: String) {
        repeat(20) { time.scheduler.runCurrent(); Thread.sleep(5) }
        assertEquals(emptyMap(), transcript.actions.drafts.value, why)
        assertEquals(emptyMap(), onDisk(), why)
    }

    @Test
    fun aRefusedDraftComesBackAfterARestart() {
        for (way in listOf("a line as Deepgram gave it", "a line that was corrected before", "a first file that was only just created")) kept {
            val corrected = way == "a line that was corrected before"
            if (corrected) {
                type(0, "we met Hanna")
                flush()
            }
            val before = lines()!![0]
            refused(0, "we met Anna")
            val line = draft()!!.lineId
            restart {
                runBlocking { run("run-2", "r1", "2", "we met ana", "and then what") }
                if ("created" in way) Files.write(dir.resolve("drafts.properties"), ByteArray(0))
            }
            begin()
            val draft = assertNotNull(draft(), "$way: what was typed is gone")
            assertEquals(listOf<Any?>(line, "we met Anna", corrected, true, false, before), with(draft) { listOf(lineId, text, edited, failed, saving, reads) }, way)
            assertEquals(listOf(before, "and then"), lines(), "$way: the run that the line belongs to")

            flush()
            assertNull(draft(), way)
            assertEquals("we met Anna", stored("run-2")[0], way)
            eventually("the newer run") { lines() == listOf("we met Anna", "and then what") }
            restart()
            begin()
            noEditor(way)
        }
    }

    /** The whole app, as both hosts build it: without the one line that hands the place over, nothing above is true in it. */
    @Test
    fun theGraphKeepsTheDraft() = world {
        val net = FakeNet(FakePlaud(s3Host = "s3.test"), FakeS3("s3.test"))
        val platform = JvmTestPlatform(net, "none", clock.now, grant = false)
        fun life(block: (AppGraph) -> Unit) {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val graph = AppGraph(platform, net.engine, scope, clock)
            try {
                block(graph)
            } finally {
                runBlocking { scope.coroutineContext[Job]!!.cancelAndJoin() } // a live query must not meet a closed database
                graph.db.close()
            }
        }
        fun AppGraph.drafts() = transcript.actions.drafts.value
        fun AppGraph.shows(): TranscriptUi.Loaded {
            transcript.open("r1")
            eventually("the lines") { transcript.ui.value is TranscriptUi.Loaded }
            return assertIs<TranscriptUi.Loaded>(transcript.ui.value)
        }
        life { app ->
            runBlocking {
                recording("r1", db = app.db)
                run("run-1", "r1", app.nextHlc(), "we met ana", db = app.db) // a real stamp: the app counts on from it
            }
            app.transcript.stampWith { error("a full disk") }
            assertNotNull(app.transcript.actions.onEdit)(app.shows().lines[0], null)
            eventually("the editor") { app.drafts().isNotEmpty() }
            app.transcript.actions.onDraft(app.drafts().values.single().lineId, "we met Anna", 11)
            runBlocking { app.transcript.flushDraft() } // the quit
            assertEquals(true, app.drafts()["r1"]?.failed)
        }
        life { app ->
            app.shows()
            assertEquals("we met Anna" to true, app.drafts()["r1"]?.let { it.text to it.failed })
            runBlocking { app.transcript.flushDraft() }
            assertEquals(emptyMap(), app.drafts())
            assertEquals(listOf("we met Anna"), runBlocking { app.db.transcriptDao().lines("run-1").map { it.text } })
        }
        life { app ->
            app.shows()
            assertEquals(emptyMap(), app.drafts())
        }
    }

    /** A quit waits 3 seconds and no longer, and a process can be killed: the text is on the disk before the first save is tried. */
    @Test
    fun aKilledAppKeepsTheDraft() = kept {
        type(0, "we met Anna")
        transcript.stampWith { awaitCancellation() }
        scope.launch { transcript.flushDraft() }
        eventually("the save") { draft()?.saving == true }
        restart()
        begin()
        assertEquals("we met Anna" to true, draft()?.let { it.text to it.failed })
    }

    @Test
    fun storedOrDroppedIsForgotten() {
        for (way in listOf("saved", "kept as it was", "Escape")) kept {
            refused(0, "we met Anna")
            assertEquals(mapOf("r1" to "we met Anna"), onDisk(), "control")
            transcript.stampWith(stamps())
            when (way) {
                "saved" -> transcript.actions.onSaveDraft()
                "Escape" -> transcript.actions.onBack()
                else -> transcript.actions.onDropDraft()
            }
            eventually("the end of the editor") { draft() == null }
            eventually("$way: the text is not kept any more") { onDisk().isEmpty() }
            restart()
            begin()
            noEditor(way)
        }
        // The flush hangs in the save of one recording, and the text of the other one is dropped.
        kept {
            runBlocking {
                recording("r2")
                run("run-b", "r2", "1", "another one")
            }
            refused(0, "we met Anna")
            transcript.open("r2")
            eventually("the other lines") { lines() == listOf("another one") }
            eventually("the second refusal") { draft()?.saving == false }
            type(0, "another two", of = "r2")
            transcript.stampWith { awaitCancellation() }
            scope.launch { transcript.flushDraft() }
            eventually("the save of the first one") { draft()?.saving == true }
            assertEquals(mapOf("r1" to "we met Anna", "r2" to "another two"), onDisk(), "both, before the first save is tried")
            transcript.actions.onDropDraft()
            assertEquals(mapOf("r1" to "we met Anna"), onDisk())
            restart()
            begin("r2")
            assertEquals(setOf("r1"), transcript.actions.drafts.value.keys, "the other one still waits in its recording")
        }
    }

    /** The save had worked and the end of it was missed, or there is no such line: then there is nothing to offer. */
    @Test
    fun aStoredDraftSaysNothing() = kept {
        val line = assertIs<TranscriptUi.Loaded>(transcript.ui.value).lines[1].id
        for ((why, entry) in mapOf(
            "the line reads so already" to KeptDraft(line, " and then ", "and than"),
            "nothing was typed" to KeptDraft(line, "and then", "and then"),
            "no such line" to KeptDraft(9_999, "and then what", "and then"),
        )) {
            restart { LocalPrefs(dir).keepDraft("r1") { entry } }
            begin()
            noEditor(why)
        }
        restart { LocalPrefs(dir).keepDraft("r2") { KeptDraft(line, "and then what", "and then") } }
        begin()
        noEditor("a line of another recording")
    }

    /**
     * C-10 "At the next start": another run landed under the open editor, so the correction went into that one, and the app was killed
     * before the kept text was taken out. The row of the older run never changes; what it reads with today's edits tells that all is well.
     */
    @Test
    fun aDraftStoredInAnotherRunSaysNothing() {
        kept {
            type(0, "we met Anna")
            val line = draft()!!.lineId
            runBlocking { run("run-2", "r1", "2", "we met ana", "and then what") }
            flush()
            assertEquals("we met Anna", stored("run-2")[0])
            restart { LocalPrefs(dir).keepDraft("r1") { KeptDraft(line, "we met Anna", "we met ana") } }
            begin()
            noEditor("it is in the new run")
            assertEquals(listOf("we met Anna", "and then what"), lines())
        }
        // Control: what is undone under the open editor is not newer than its text, also where the editor is on a line of the older run.
        for (heard in listOf("we met ana", "we met Hanna")) kept {
            type(0, "we met Hanna")
            flush()
            type(0, "we met Anna")
            runBlocking {
                run("run-2", "r1", "2", heard, "and then what")
                with(db.transcriptDao()) { writeLines(checkNotNull(get("run-2")), edits("r1")) }
            }
            scope.launch { transcript.undoLast() }
            eventually("$heard: the undo") { edits().single().revokedHlc != null && lines()?.first() == "we met ana" }
            assertEquals("we met Anna" to "we met ana", draft()?.let { it.text to it.reads }, heard)
            fullDisk()
            flush()
            restart()
            begin()
            assertEquals("we met Anna" to true, draft()?.let { it.text to it.failed }, "$heard: what was typed is gone")
        }
    }

    /** What is in the line now was stored after the kept text, so that text has lost, however it came to be there. */
    @Test
    fun aNewerTextWins() {
        kept {
            val line = assertIs<TranscriptUi.Loaded>(transcript.ui.value).lines[0].id
            type(0, "we met Hanna")
            flush()
            for (opens in listOf(true, false)) {
                restart { LocalPrefs(dir).keepDraft("r1") { KeptDraft(line, "we met Anna", "we met ana") } }
                transcript.stampWith(stamps())
                if (opens) begin() else flush()
                noEditor("opened: $opens")
                assertEquals("we met Hanna", stored("run-1")[0])
            }
        }
        // Control: an undo under the open editor makes the line older, not newer.
        for (way in listOf("refused after the undo", "refused before it, and killed after it")) kept {
            type(0, "we met Hanna")
            flush()
            if ("before" in way) refused(0, "we met Anna") else type(0, "we met Anna")
            transcript.stampWith(stamps())
            scope.launch { transcript.undoLast() }
            eventually("the undo") { lines()?.first() == "we met ana" }
            assertEquals("we met Anna" to "we met ana", draft()?.let { it.text to it.reads }, way)
            if ("after the" in way) {
                fullDisk()
                flush()
            }
            restart()
            begin()
            assertEquals("we met Anna" to true, draft()?.let { it.text to it.failed }, way)
        }
    }

    /** A full disk holds neither: then the editor has the text, and says so, for as long as the app lives. */
    @Test
    fun noPlaceAtAllKeepsItWhileTheAppLives() = kept {
        val places = listOf("drafts.properties", "drafts.copy.properties").map { Files.createDirectory(dir.resolve(it)) }
        refused(0, "we met Anna")
        flush()
        assertEquals("we met Anna" to true, draft()?.let { it.text to it.failed })
        assertEquals(emptyMap(), onDisk())
        places.forEach(Files::delete)
        flush()
        assertEquals(mapOf("r1" to "we met Anna"), onDisk(), "tried again as soon as there is room")
        transcript.stampWith(stamps())
        flush()
        assertEquals("we met Anna", stored("run-1")[0])
        noEditor("stored at last")
    }

    /** #c-10-screen: where the rows cannot be read, nobody knows yet what the kept text is worth, so it stays, and the next look decides. */
    @Test
    fun anUnreadableLineLeavesTheTextWaiting() {
        for (next in listOf("opened again", "flushed")) kept {
            refused(0, "we met Anna")
            restart { runBlocking { sql("ALTER TABLE transcript_segment RENAME TO gone") } }
            transcript.stampWith(stamps())
            transcript.open("r1")
            eventually("said so") { transcript.ui.value == TranscriptUi.Unreadable }
            flush()
            transcript.actions.onDropDraft()
            assertEquals(mapOf("r1" to "we met Anna"), onDisk())
            runBlocking { sql("ALTER TABLE gone RENAME TO transcript_segment") }
            if (next == "flushed") {
                flush()
                assertEquals("we met ana" to mapOf("r1" to "we met Anna"), stored("run-1")[0] to onDisk(), "nobody has seen it yet")
            }
            begin()
            assertEquals("we met Anna" to true, draft()?.let { it.text to it.failed }, next)
        }
    }

    /**
     * A text that was dropped while its files could not be written is offered once more (C-10), and nothing more than that: as long as
     * its recording has not been opened in this life, neither a pause nor a quit stores it. It is not lost either. Once seen, it is a draft like any other.
     */
    @Test
    fun anUnseenTextIsNotStored() = kept {
        runBlocking {
            recording("r2")
            run("run-b", "r2", "1", "another one")
        }
        refused(0, "we met Anna")
        for (way in listOf("before anything is opened", "with another one open", "left before its lines were there")) {
            restart()
            transcript.stampWith(stamps())
            if ("another" in way) begin("r2")
            flush()
            if ("left" in way) {
                transcript.open("r1")
                transcript.open("r2")
                eventually("the other lines") { lines() == listOf("another one") }
            }
            repeat(20) { time.scheduler.runCurrent(); Thread.sleep(5) }
            assertEquals("we met ana" to mapOf("r1" to "we met Anna"), stored("run-1")[0] to onDisk(), way)
        }
        begin()
        assertEquals("we met Anna" to true, draft()?.let { it.text to it.failed }, "it is offered")
        flush()
        assertEquals("we met Anna", stored("run-1")[0], "the user has seen it and has let it stand")
        noEditor("stored at last")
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
