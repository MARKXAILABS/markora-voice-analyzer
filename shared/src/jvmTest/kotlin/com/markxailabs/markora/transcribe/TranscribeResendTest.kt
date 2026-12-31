package com.markxailabs.markora.transcribe

import androidx.room3.TransactionScope
import androidx.room3.useReaderConnection
import androidx.room3.useWriterConnection
import androidx.room3.withWriteTransaction
import com.markxailabs.markora.app.AppGraph
import com.markxailabs.markora.core.Hlc
import com.markxailabs.markora.db.JobEntity
import com.markxailabs.markora.db.ProviderRequestEntity
import com.markxailabs.markora.db.RecordingEntity
import com.markxailabs.markora.db.TranscriptChunkEntity
import com.markxailabs.markora.db.TranscriptEntity
import com.markxailabs.markora.db.openVaultDatabase
import com.markxailabs.markora.fakes.FakeDecodeCheck
import com.markxailabs.markora.fakes.FakeDeepgram
import com.markxailabs.markora.fakes.FakeDeepgram.Act
import com.markxailabs.markora.fakes.FakeNet
import com.markxailabs.markora.fakes.FakePlaud
import com.markxailabs.markora.fakes.FakeS3
import com.markxailabs.markora.fakes.InMemorySecretStore
import com.markxailabs.markora.fakes.JvmTestPlatform
import com.markxailabs.markora.fakes.Killed
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.importer.ImportOutcome
import com.markxailabs.markora.importer.ImportSource
import com.markxailabs.markora.importer.Importer
import com.markxailabs.markora.jobs.JobErrorKind
import com.markxailabs.markora.jobs.JobHandler
import com.markxailabs.markora.jobs.JobKind
import com.markxailabs.markora.jobs.JobRunner
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.privacy.SENTINEL_KEY
import com.markxailabs.markora.secrets.SecretKey
import com.markxailabs.markora.settings.ProviderKeys
import com.markxailabs.markora.transcript.Span
import com.markxailabs.markora.transcript.SpanRole
import com.markxailabs.markora.transcript.SttParams
import com.markxailabs.markora.transcript.spansJson
import com.markxailabs.markora.vault.VaultStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** What a test does before (`after` false) and after a write of the run. An Error is a kill, an Exception a failed write. */
internal typealias OnWrite = suspend (step: RunWrite, after: Boolean) -> Unit

/**
 * One device over several lives of its app: the vault folder, the clock and Deepgram stay, everything else is new in each
 * [launch] (the pattern of `VaultCrashTest`). A launch begins with the startup sweep, as `AppGraph` does.
 */
internal class RunWorld {
    val clock = TestClock()
    val deepgram = FakeDeepgram()
    val secrets = InMemorySecretStore()
    val dir: Path = createTempDirectory("transcribe-runs")

    inner class Launch(
        scope: CoroutineScope, onWrite: OnWrite, wrap: (JobHandler) -> JobHandler, nextHlc: () -> String, gate: PartGate, voiceSamples: Boolean,
    ) {
        val db = openVaultDatabase(dir.resolve("vault.db"))
        val runs = db.transcriptDao()
        val ledger = object : Ledger(db, clock, DEVICE) {
            override suspend fun <T> write(step: RunWrite, sql: suspend () -> T): T {
                onWrite(step, false)
                return sql().also { onWrite(step, true) }
            }
        }
        private val vault = VaultStore(dir, clock)
        val requests = TranscribeRequests(db, clock, DEVICE, ledger = ledger)
        private val importer = Importer(vault, db, FakeDecodeCheck(), clock, scope)
        private val job = TranscribeJob(
            db, vault, DeepgramClient(HttpClients(deepgram.engine), ProviderKeys(secrets)), ledger,
            Assembler(db, ledger, clock, nextHlc), clock, gate, voiceSamples,
        )
        val runner = JobRunner(db, mapOf(JobKind.TRANSCRIBE to wrap(job)), clock)

        suspend fun import(ogg: ByteArray): String =
            assertIs<ImportOutcome.Imported>(importer.import(listOf(ImportSource({ ogg.inputStream() }, "Fixture"))).outcomes.single()).recordingId

        /** A second recording with the audio of [first], as a Plaud file that was also imported by hand. */
        suspend fun duplicateOf(first: String): String {
            val sha = assertNotNull(db.recordingDao().getById(first)).audioSha256
            db.recordingDao().insertIgnore(recording("copy", sha, duplicateOf = first))
            return "copy"
        }

        suspend fun request(recording: String, language: String = "multi"): String =
            assertIs<RequestResult.Queued>(requests.request(recording, language)).transcriptId

        /** Imports the audio of [seed], asks for its transcript and gives the run's id. */
        suspend fun ask(seed: Int = 1): String = request(import(FakeDeepgram.plaudLike(seed)))

        /** One pass, far enough later for every backoff to be over. */
        suspend fun pass() {
            clock.now += JobRunner.MAX_BACKOFF_MS
            runner.runDue()
        }

        suspend fun job(run: String): JobEntity = assertNotNull(db.jobDao().byDedupe(JobKind.TRANSCRIBE.name, run))
        suspend fun state(run: String) = job(run).let { it.state to it.errorKind }

        suspend fun rows(): List<ProviderRequestEntity> = db.useReaderConnection { c ->
            c.usePrepared("SELECT id FROM provider_request ORDER BY rowid") { st -> buildList { while (st.step()) add(st.getText(0)) } }
        }.map { assertNotNull(db.providerRequestDao().get(it)) }

        /** The rows in order: state, status, and the place of the row that each one names. */
        suspend fun history(): List<String> = rows().let { all ->
            all.map { r ->
                r.state + (r.httpStatus?.takeIf { it != 200 } ?: "") + (r.resubmitOfId?.let { id -> "(re ${all.indexOfFirst { it.id == id }})" } ?: "")
            }
        }

        /** #c-05-ledger: a complete upload. Counted at Deepgram and, as rows with `sentAtMs`, in the ledger. */
        suspend fun assertRequests(expected: Int, why: String = "") {
            assertEquals(expected to expected, deepgram.requests to rows().count { it.sentAtMs != null }, "requests at Deepgram, rows that were sent. $why")
        }
    }

    fun launch(
        onWrite: OnWrite = { _, _ -> },
        wrap: (JobHandler) -> JobHandler = { it },
        nextHlc: () -> String = { Hlc.next(null, clock.now, DEVICE) },
        gate: PartGate = PartGate.OPEN,
        voiceSamples: Boolean = false,
        check: suspend Launch.() -> Unit,
    ) = runBlocking {
        secrets.put(SecretKey.DEEPGRAM_KEY, SENTINEL_KEY)
        val app = Launch(this, onWrite, wrap, nextHlc, gate, voiceSamples)
        try {
            app.ledger.sweepAtStartup()
            app.check()
        } finally {
            app.db.close()
        }
    }

    companion object {
        const val DEVICE = "device-1"

        fun recording(id: String, sha: String?, duplicateOf: String? = null) = RecordingEntity(
            id = id, sourceKind = "PLAUD", sourceAccountId = null, sourceKey = id, title = "Fixture", userTitle = null,
            userTitleHlc = null, recordedAtMs = 1, durationMs = 70_000, audioVariant = "AUDIO", audioSha256 = sha,
            duplicateOfId = duplicateOf, folderId = null, folderHlc = null, sourceUpdatedAtMs = null, sourceSchemaVersion = null,
            sourceMetaJson = null, plaudContentTypes = null, missedListCount = 0, remoteGoneAtMs = null, discoveredAtMs = 1,
        )

        suspend fun eventually(what: String, check: suspend () -> Boolean) {
            withTimeoutOrNull(20_000) { while (!check()) delay(5) } ?: throw AssertionError("timed out waiting for: $what")
        }
    }
}

/**
 * D-06, T-02: a part whose answer was lost goes out again by itself exactly once; after a second loss only a tap sends it,
 * and one tap allows one more. What may be sent is read from the ledger's rows, so no restart and no other job resets it.
 */
class TranscribeResendTest {
    /** 03-RESEARCH.md, Pattern 4, "Observed": its eight steps, each in lives of its own. */
    @Test
    fun theWholeSequence() = with(RunWorld()) {
        var run = ""
        var before = 0
        suspend fun RunWorld.Launch.sent(expected: Int, vararg history: String) {
            assertRequests(before + expected)
            before += expected
            assertEquals(history.toList(), history())
        }

        deepgram.next(Act.Kill)
        launch {
            run = ask()
            assertFailsWith<Killed> { pass() }
            sent(1, "SENT")
        }
        deepgram.next(Act.Break())
        launch {
            pass()
            sent(0, "LOST", "FAILED(re 0)")
        }
        deepgram.next(Act.Kill)
        launch {
            assertFailsWith<Killed> { pass() }
            sent(1, "LOST", "FAILED(re 0)", "SENT(re 0)")
        }
        repeat(3) {
            launch {
                repeat(3) { pass() }
                sent(0, "LOST", "FAILED(re 0)", "LOST(re 0)")
                assertEquals("BLOCKED" to "MAYBE_CHARGED", state(run))
            }
        }
        deepgram.next(Act.Kill)
        launch {
            requests.tryAgainAnyway(run)
            assertFailsWith<Killed> { pass() }
            sent(1, "LOST", "FAILED(re 0)", "LOST(re 0)", "SENT(re 2)")
        }
        launch {
            pass()
            sent(0, "LOST", "FAILED(re 0)", "LOST(re 0)", "LOST(re 2)")
            assertEquals("BLOCKED" to "MAYBE_CHARGED", state(run))
        }
        launch {
            requests.tryAgainAnyway(run)
            pass()
            sent(1, "LOST", "FAILED(re 0)", "LOST(re 0)", "LOST(re 2)", "DONE(re 3)")
            assertEquals("DONE" to null, state(run))
        }
        launch {
            pass()
            sent(0, "LOST", "FAILED(re 0)", "LOST(re 0)", "LOST(re 2)", "DONE(re 3)")
            assertEquals(listOf("Hello", "there."), runs.lines(run).map { it.text })
        }
    }

    @Test
    fun lostThenAnswered() = with(RunWorld()) {
        deepgram.next(Act.Drop)
        launch {
            val run = ask()
            pass()
            assertEquals(listOf<Any?>("QUEUED", "NETWORK", 0, null), job(run).let { listOf(it.state, it.errorKind, it.attempt, it.errorDetail) })
            assertEquals(JobRunner.BASE_BACKOFF_MS, job(run).nextRunAtMs - clock.now)
            pass()
            assertRequests(2)
            assertEquals(listOf("LOST", "DONE(re 0)"), history())
            assertEquals("DONE" to null, state(run))
        }
    }

    @Test
    fun brokenUploadIsFree() = with(RunWorld()) {
        deepgram.next(Act.Break(), Act.Break(), Act.Break())
        launch {
            val run = ask()
            repeat(3) { pass() }
            assertRequests(0)
            assertEquals("QUEUED" to 3, job(run).let { it.state to it.attempt }, "the ordinary retry rules")
            pass()
            assertRequests(1)
            assertEquals(listOf("FAILED", "FAILED", "FAILED", "DONE"), history())
            assertEquals("DONE" to null, state(run))
        }
        assertEquals(4, deepgram.uploads.size, "control: the three broken ones reached Deepgram")
        assertTrue(deepgram.uploads.take(3).all { it.bytes in 1_000_000 until it.length - 65_536 })
    }

    @Test
    fun brokenResendKeepsItsLink() = with(RunWorld()) {
        deepgram.next(Act.Drop, Act.Break())
        launch {
            ask()
            repeat(3) { pass() }
            assertRequests(2)
            assertEquals(listOf("LOST", "FAILED(re 0)", "DONE(re 0)"), history())
        }
    }

    @Test
    fun otherJobsLiveRequestUntouched() = with(RunWorld()) {
        val answer = CompletableDeferred<Unit>()
        deepgram.next(Act.Answer(before = { answer.await() }))
        launch {
            val first = import(FakeDeepgram.plaudLike())
            val run = request(first)
            val pass = CoroutineScope(Dispatchers.Default).async { runner.runDue() }
            RunWorld.eventually("the first upload") { deepgram.requests == 1 }

            val copy = request(duplicateOf(first))
            runner.runDue()
            assertEquals(listOf("SENT"), history(), "the live request is not touched")
            assertEquals("WAITING_REMOTE" to 0, job(copy).let { it.state to it.attempt })
            assertRequests(1)

            answer.complete(Unit)
            pass.await()
            assertEquals("DONE" to null, state(run))
            pass()
            assertEquals("DONE" to null, state(copy))
            assertEquals(2, runs.lines(copy).size)
            assertRequests(1)
            assertEquals(listOf(first), rows().map { it.recordingId }, "a kept answer writes no row")
        }
    }

    /** Released together before the first look at the ledger, and, harder, when both have already read "send". */
    @Test
    fun twoJobsDecideTogether() = with(RunWorld()) {
        var meet = Meeting()
        var at = RunWrite.PART to true
        launch(onWrite = { step, after -> if (step to after == at) meet.arrive() }) {
            val first = import(FakeDeepgram.plaudLike(bytes = 100_000))
            val copy = duplicateOf(first)
            var expected = 0
            for (place in listOf(RunWrite.PART to true, RunWrite.UPLOADING to false)) repeat(50) { round ->
                at = place
                meet = Meeting()
                val language = "${place.first}-$round" // other settings, so another payload key for the same audio
                val answer = CompletableDeferred<Unit>()
                deepgram.next(Act.Answer(before = { answer.await() }))
                val both = listOf(request(first, language), request(copy, language))
                val pass = CoroutineScope(Dispatchers.Default).async { runner.runDue() }
                RunWorld.eventually("one of the two waits, $language") { both.any { job(it).state == "WAITING_REMOTE" } }
                answer.complete(Unit)
                pass.await()

                assertRequests(++expected, language)
                assertEquals(expected, rows().size, "one row a round")
                assertEquals(setOf("DONE", "WAITING_REMOTE"), both.map { job(it).state }.toSet())
                clock.now += 30_000
                runner.runDue()
                for (run in both) {
                    assertEquals(listOf<Any?>("DONE", 0, null), job(run).let { listOf(it.state, it.attempt, it.errorDetail) }, "a refused insert would count")
                }
                assertRequests(expected, language)
            }
        }
    }

    private class Meeting {
        private val here = AtomicInteger()
        private val all = CompletableDeferred<Unit>()
        suspend fun arrive() {
            if (here.incrementAndGet() == 2) all.complete(Unit)
            all.await()
        }
    }

    @Test
    fun retryOfAnotherPartDoesNotReset() = with(RunWorld()) {
        deepgram.next(Act.Drop, Act.Drop, Act.Answer(408))
        launch {
            val lost = ask(seed = 1)
            repeat(3) { pass() }
            assertEquals("BLOCKED" to "MAYBE_CHARGED", state(lost))
            val other = ask(seed = 2)
            repeat(2) { pass() }
            assertEquals("DONE" to null, state(other))
            assertRequests(4)

            // Queued again without a yes, its attempts at 0: the rows still say no.
            assertEquals(1, db.jobDao().retryTranscript(lost, clock.now))
            assertEquals(listOf<Any?>("QUEUED", 0, null, clock.now), job(lost).let { listOf(it.state, it.attempt, it.errorKind, it.nextRunAtMs) })
            repeat(3) { pass() }
            assertEquals("BLOCKED" to "MAYBE_CHARGED", state(lost))
            assertRequests(4)
            assertEquals(0, db.jobDao().retryTranscript(other, clock.now), "a finished run is not queued again")
        }
    }

    @Test
    fun restartDoesNotReset() = with(RunWorld()) {
        deepgram.next(Act.Drop, Act.Drop)
        var run = ""
        launch { run = ask(); pass(); assertRequests(1) }
        launch { pass(); assertRequests(2) }
        repeat(3) {
            launch {
                repeat(2) { pass() }
                assertRequests(2)
                assertEquals("BLOCKED" to "MAYBE_CHARGED", state(run))
            }
        }
        launch {
            requests.tryAgainAnyway(run)
            assertNotNull(rows().last().agreedAtMs, "the yes is stored")
            assertEquals("QUEUED", job(run).state)
        }
        launch { // killed between the tap and the send: the yes is still there, and it is one yes
            requests.tryAgainAnyway(run)
            pass()
            assertRequests(3)
            assertEquals("DONE" to null, state(run))
        }
    }

    @Test
    fun tapAfterLostThen504() = with(RunWorld()) {
        deepgram.next(Act.Drop, Act.Answer(504), Act.Answer(504))
        var run = ""
        launch {
            run = ask()
            repeat(2) { pass() }
            assertRequests(2)
        }
        repeat(3) {
            launch {
                repeat(2) { pass() }
                assertRequests(2)
                assertEquals("BLOCKED" to "MAYBE_CHARGED", state(run))
            }
        }
        launch {
            requests.tryAgainAnyway(run)
            repeat(4) { pass() }
            assertRequests(3)
            assertEquals(listOf("LOST", "FAILED504(re 0)", "FAILED504(re 1)"), history())
            assertEquals("BLOCKED" to "MAYBE_CHARGED", state(run))
        }
        launch { repeat(3) { pass() }; assertRequests(3) }
    }

    @Test
    fun no504Loop() = with(RunWorld()) {
        deepgram.next(Act.Answer(504), Act.Answer(504))
        var run = ""
        launch {
            run = ask()
            pass()
            assertEquals("QUEUED" to 0, job(run).let { it.state to it.attempt }, "treated as a lost answer")
            pass()
            assertRequests(2)
        }
        repeat(3) {
            launch {
                repeat(3) { pass() }
                assertRequests(2)
                assertEquals(listOf("FAILED504", "FAILED504(re 0)"), history())
                assertEquals("BLOCKED" to "MAYBE_CHARGED", state(run))
            }
        }
    }

    /** Newest is the row inserted last. By the clock the lost row would be the newest here, and the part would be paid again. */
    @Test
    fun clockSetBack() = with(RunWorld()) {
        val noon = clock.now
        deepgram.next(Act.Drop)
        launch(onWrite = { step, after -> if (step == RunWrite.DONE && after) throw Killed("the answer is stored, no line is") }) {
            ask()
            clock.now = noon
            db.jobDao().runNow(runner.kinds, noon)
            runner.runDue()
            assertEquals(listOf("LOST"), history())
            clock.now = noon - 3_600_000
            db.jobDao().runNow(runner.kinds, clock.now)
            assertFailsWith<Killed> { runner.runDue() }
        }
        launch {
            assertEquals(listOf("LOST", "DONE(re 0)"), history())
            assertEquals(listOf(noon, noon - 3_600_000), rows().map { it.startedAtMs }, "control")
            pass()
            assertRequests(2, "the answer is used")
            val run = assertNotNull(runs.currentRun(rows().first().recordingId))
            assertEquals("DONE" to null, state(run.id))
        }
    }

    /** One line of #c-05-ledger for each case, the cap (03-39) and `Replanned` (03-11) left out. */
    @Test
    fun decisionTable() = with(RunWorld()) {
        class Row(
            val id: String, val state: String, val status: Int? = null, val names: String? = null, val agreed: Boolean = false,
            val at: Long = 1_000, val device: String = RunWorld.DEVICE,
        )
        launch {
            db.recordingDao().insertIgnore(RunWorld.recording("r", null))
            var case = 0

            /** Rows as they lie in the table, in the order they were inserted; ids get the case's number, so they sort by name inside it. */
            suspend fun check(what: String, expected: (id: (String) -> String) -> SendDecision, vararg rows: Row): String {
                val key = "case-${++case}"
                val id = { name: String -> "$key-$name" }
                db.useWriterConnection { c ->
                    for (row in rows) {
                        // A row that arrives as UPLOADING is judged as a live send, so it gets that word a moment later.
                        c.usePrepared(
                            """INSERT INTO provider_request (id, recordingId, deviceId, provider, payloadKey, state, httpStatus, resubmitOfId,
                               agreedAtMs, uploadMs, startedAtMs) VALUES (?, 'r', ?, 'deepgram', ?, 'FAILED', ${row.status}, ?, ${if (row.agreed) 1 else null}, 9000, ${row.at})""",
                        ) { st ->
                            st.bindText(1, id(row.id))
                            st.bindText(2, row.device)
                            st.bindText(3, key)
                            row.names?.let { st.bindText(4, id(it)) } ?: st.bindNull(4)
                            st.step()
                        }
                        c.usePrepared("UPDATE provider_request SET state = '${row.state}' WHERE id = '${id(row.id)}'") { it.step() }
                    }
                }
                assertEquals(expected(id), ledger.decide(key), what)
                return key
            }

            check("no row", { SendDecision.Send(null) })
            check("paid", { SendDecision.UseAnswer(it("a")) }, Row("a", "DONE", 200))
            check("paid, and older than a lost one by its clock", { SendDecision.UseAnswer(it("a")) }, Row("a", "DONE", 200, at = 1), Row("b", "LOST", names = "a", at = 2))
            check("paid, inserted last with an older clock", { SendDecision.UseAnswer(it("b")) }, Row("a", "LOST", at = 2), Row("b", "DONE", 200, names = "a", at = 1))
            check("paid beside a newer upload", { SendDecision.UseAnswer(it("a")) }, Row("a", "DONE", 200), Row("b", "UPLOADING"))
            check("uploading", { SendDecision.Wait }, Row("a", "UPLOADING"))
            check("sent", { SendDecision.Wait }, Row("a", "SENT"))
            check("one uploading, an older one sent", { SendDecision.Wait }, Row("a", "SENT"), Row("b", "UPLOADING"))
            check("sent beside a newer failure", { SendDecision.Wait }, Row("a", "SENT"), Row("b", "FAILED", 503))
            check("lost once", { SendDecision.Send(it("a")) }, Row("a", "LOST"))
            check("timed out once", { SendDecision.Send(it("a")) }, Row("a", "FAILED", 504))
            check("lost twice", { SendDecision.AskUser(it("b")) }, Row("a", "LOST"), Row("b", "LOST", names = "a"))
            check("lost, then timed out", { SendDecision.AskUser(it("b")) }, Row("a", "LOST"), Row("b", "FAILED", 504, names = "a"))
            check("the same with a yes", { SendDecision.Send(it("b")) }, Row("a", "LOST"), Row("b", "LOST", names = "a", agreed = true))
            check("timed out twice, with a yes", { SendDecision.Send(it("b")) }, Row("a", "FAILED", 504), Row("b", "FAILED", 504, names = "a", agreed = true))
            check(
                "a yes is for one send", { SendDecision.AskUser(it("c")) },
                Row("a", "LOST"), Row("b", "LOST", names = "a", agreed = true), Row("c", "LOST", names = "b"),
            )
            for (status in listOf(null, 400, 401, 402, 408, 429, 500, 503)) {
                check("failed with $status", { SendDecision.Send(null) }, Row("a", "FAILED", status))
                check("a re-send failed with $status", { SendDecision.Send(it("a")) }, Row("a", "LOST"), Row("b", "FAILED", status, names = "a"))
            }
            for (status in listOf(200, 206)) {
                check("an answer that could not be kept", { SendDecision.GiveUp(JobErrorKind.API_CHANGED) }, Row("a", "FAILED", status))
                check(
                    "also after a yes and as a re-send", { SendDecision.GiveUp(JobErrorKind.API_CHANGED) },
                    Row("a", "LOST"), Row("b", "FAILED", status, names = "a", agreed = true),
                )
            }
            check("equal start times, the ids in the other order", { SendDecision.AskUser(it("a")) }, Row("b", "LOST"), Row("a", "LOST", names = "b"))
            check("equal start times", { SendDecision.AskUser(it("b")) }, Row("a", "LOST"), Row("b", "LOST", names = "a"))
            check("inserted last with the older clock", { SendDecision.Send(it("a")) }, Row("a", "LOST", at = 9), Row("b", "FAILED", 503, names = "a", at = 3))
            check("lost twice, the clock set back in between", { SendDecision.AskUser(it("b")) }, Row("a", "LOST", at = 9), Row("b", "LOST", names = "a", at = 3))
            check("another device's rows", { SendDecision.Send(null) }, Row("a", "DONE", 200, device = "device-2"), Row("b", "SENT", device = "device-2"))

            // A late error proves nothing about the charge: the row stays lost, and the bound stays with it.
            val key = check("lost twice, before the late error", { SendDecision.AskUser(it("b")) }, Row("a", "LOST"), Row("b", "LOST", names = "a"))
            ledger.markFailed("$key-b", 503, JobErrorKind.HTTP_5XX)
            assertEquals(SendDecision.AskUser("$key-b"), ledger.decide(key))
        }
    }

    private enum class Step { LOST, STATUS_504, STATUS_503, BROKEN, ANSWERED, TAP }

    /**
     * D-02 and D-06 together, on a database opened as the app opens it: what `decide` allows, the triggers accept, in every
     * sequence of up to six steps, and no sequence is charged more than twice plus once for each tap. A refused insert is a
     * defect of the source or of the SQL, never of this case. The tree is walked inside one transaction, and each step is
     * rolled back to its savepoint: no row can be removed in another way.
     */
    @Test
    fun everyAllowedSendIsAccepted() {
        for (newKeyAfter504 in listOf(false, true)) with(RunWorld()) {
            launch {
                val dao = db.providerRequestDao()
                db.recordingDao().insertIgnore(RunWorld.recording("r", null))
                var whole = 0
                var sends = 0
                val path = ArrayDeque<Step>()

                /** The payload key after [step], or null when it changed nothing. */
                suspend fun take(step: Step, key: String): String? {
                    val newest = dao.submissions(RunWorld.DEVICE, key).firstOrNull()
                    val timedOut = newest?.httpStatus == 504
                    if (step == Step.TAP) {
                        val open = newest != null && (newest.state == "LOST" || timedOut) && newest.agreedAtMs == null
                        if (open) ledger.agree(newest.id, clock.now)
                        return key.takeIf { open }
                    }
                    val send = ledger.decide(key) as? SendDecision.Send ?: return null
                    val id = "x${path.size}"
                    val to = if (newKeyAfter504 && timedOut) "$key'" else key
                    sends++
                    // After a 504 the part will be planned again under another key, in the transaction that decided it (03-11).
                    if (to == key) assertTrue(ledger.open(id, "r", key, 9_000, send.resubmitOfId), "$path")
                    else dao.open(id, "r", RunWorld.DEVICE, Ledger.PROVIDER, to, 9_000, send.resubmitOfId, clock.now)
                    if (step != Step.BROKEN) ledger.markSent(id)
                    when (step) {
                        Step.LOST, Step.BROKEN -> assertEquals(step == Step.LOST, ledger.markBroken(id))
                        Step.STATUS_504 -> ledger.markFailed(id, 504, JobErrorKind.HTTP_5XX)
                        Step.STATUS_503 -> ledger.markFailed(id, 503, JobErrorKind.HTTP_5XX)
                        else -> ledger.markDone(id, byteArrayOf(1), 200)
                    }
                    return to
                }

                suspend fun charged(): Int = db.useReaderConnection { c ->
                    c.usePrepared("SELECT COUNT(*) FROM provider_request WHERE state IN ('LOST', 'DONE') OR httpStatus = 504") { it.step(); it.getInt(0) }
                }

                suspend fun TransactionScope<Unit>.walk(key: String) {
                    if (path.size == 6) {
                        whole++
                        return
                    }
                    for (step in Step.entries) withNestedTransaction {
                        path += step
                        val next = try {
                            take(step, key)
                        } catch (e: Exception) {
                            throw AssertionError("refused after $path: ${e.message}", e)
                        }
                        if (next != null) {
                            assertTrue(charged() <= 2 + path.count { it == Step.TAP }, "charged too often: $path")
                            walk(next)
                        }
                        path.removeLast()
                        rollback(Unit)
                    }
                }

                db.withWriteTransaction { walk("key") }
                println("everyAllowedSendIsAccepted: new key after a 504 = $newKeyAfter504, $whole sequences of six steps, $sends sends accepted")
                assertTrue(whole >= 1_000, "only $whole sequences reached six steps")
                assertEquals(0, rows().size, "control: every step was rolled back")
            }
        }
    }

    /** What a dead app left behind is settled before the first pass, and only then: a later wake touches no live request. */
    @Test
    fun theAppSweepsOnceBeforeItsFirstPass() = runBlocking {
        val clock = TestClock()
        val deepgram = FakeDeepgram()
        val platform = JvmTestPlatform(FakeS3().let { FakeNet(FakePlaud(bearer = "unused", s3Host = it.host), it) }, "unused", clock.now, grant = false)
        platform.secretStore.put(SecretKey.DEEPGRAM_KEY, SENTINEL_KEY)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val graph = AppGraph(platform, deepgram.engine, scope, clock)
        try {
            val device = graph.prefs.deviceId
            val dao = graph.db.providerRequestDao()
            val ogg = FakeDeepgram.plaudLike()
            val imported = graph.importer.import(listOf(ImportSource({ ogg.inputStream() }, "Fixture"))).outcomes.single()
            val recording = assertIs<ImportOutcome.Imported>(imported).recordingId
            val sha = assertNotNull(assertNotNull(graph.db.recordingDao().getById(recording)).audioSha256)
            val spans = listOf(Span(SpanRole.CORE, 0, 70_000))
            val key = payloadKey(sha, spans, SttParams.DEFAULT_QUERY)
            graph.db.transcriptDao().insertRun(TranscriptEntity("t", recording, sha, device, "deepgram", "nova-3", "multi", SttParams.DEFAULT_QUERY, clock.now))
            graph.db.transcriptDao().insertPart(TranscriptChunkEntity("t", 0, spansJson(spans), 70_000, key))
            graph.db.jobDao().enqueueTranscript("t", recording, clock.now)
            val job = assertNotNull(graph.db.jobDao().byDedupe(JobKind.TRANSCRIBE.name, "t"))
            assertEquals(1, graph.db.jobDao().claim(job.id, "dead", clock.now, clock.now + 300_000))
            dao.open("dead", recording, device, "deepgram", key, 70_000, null, clock.now)
            dao.markSent("dead", clock.now)

            graph.wakeTranscribe()
            assertEquals("DONE", graph.db.jobDao().get(job.id)?.state, "the dead process's lease is not waited for")
            assertEquals("LOST", dao.get("dead")?.state)
            assertEquals(1, deepgram.requests)

            dao.open("live", recording, device, "deepgram", "another part", 70_000, null, clock.now)
            graph.wakeTranscribe()
            assertEquals("UPLOADING", dao.get("live")?.state)
        } finally {
            scope.coroutineContext[Job]!!.cancelAndJoin()
            graph.db.close()
        }
    }
}
