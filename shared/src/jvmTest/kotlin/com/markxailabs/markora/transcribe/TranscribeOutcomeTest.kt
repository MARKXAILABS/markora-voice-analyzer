package com.markxailabs.markora.transcribe

import androidx.room3.useReaderConnection
import com.markxailabs.markora.audio.OggOpusReader
import com.markxailabs.markora.audio.OggOpusWriter
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Hlc
import com.markxailabs.markora.db.JobEntity
import com.markxailabs.markora.db.ProviderRequestEntity
import com.markxailabs.markora.db.TranscriptChunkEntity
import com.markxailabs.markora.db.openVaultDatabase
import com.markxailabs.markora.fakes.FakeDecodeCheck
import com.markxailabs.markora.fakes.FakeDeepgram
import com.markxailabs.markora.fakes.FakeDeepgram.Act
import com.markxailabs.markora.fakes.InMemorySecretStore
import com.markxailabs.markora.fakes.SyntheticOgg
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.importer.ImportOutcome
import com.markxailabs.markora.importer.ImportSource
import com.markxailabs.markora.importer.Importer
import com.markxailabs.markora.jobs.JobErrorKind
import com.markxailabs.markora.jobs.JobHandler
import com.markxailabs.markora.jobs.JobKind
import com.markxailabs.markora.jobs.JobOutcome
import com.markxailabs.markora.jobs.JobRunner
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.privacy.SENTINEL_ANSWER
import com.markxailabs.markora.privacy.SENTINEL_KEY
import com.markxailabs.markora.secrets.SecretKey
import com.markxailabs.markora.secrets.SecretRead
import com.markxailabs.markora.secrets.SecretStore
import com.markxailabs.markora.settings.ProviderKeys
import com.markxailabs.markora.transcript.Span
import com.markxailabs.markora.transcript.SpanRole
import com.markxailabs.markora.transcript.SttPrice
import com.markxailabs.markora.transcript.spansJson
import com.markxailabs.markora.vault.VaultStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Paths
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.io.path.createTempDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** #c-06-http: whatever Deepgram or the network answers, the ledger row and the job have one defined next step (D-06, T-03-39-1 to 4). */
class TranscribeOutcomeTest {
    private class Keychain(private val inner: SecretStore = InMemorySecretStore()) : SecretStore by inner {
        @Volatile var locked = false
        override suspend fun get(key: SecretKey): SecretRead = if (locked) SecretRead.Unavailable else inner.get(key)
    }

    /** One device over several lives of its app, as `RunWorld`, with a small answer limit, a keychain that locks and a gate that counts. */
    private class World {
        val clock = TestClock()
        val deepgram = FakeDeepgram()
        val keychain = Keychain()
        val dir = createTempDirectory("transcribe-outcome")

        /** The disk refuses the SENT mark: the upload breaks before its last block. */
        var sentFails = false
        var gateAsked = 0
        var atGate: suspend () -> Unit = {}

        inner class Life(scope: CoroutineScope) {
            val db = openVaultDatabase(dir.resolve("vault.db"))
            val runs = db.transcriptDao()
            val ledger = object : Ledger(db, clock, DEVICE) {
                override suspend fun <T> write(step: RunWrite, sql: suspend () -> T): T {
                    if (sentFails && step == RunWrite.SENT) throw IOException("disk full")
                    return sql()
                }
            }
            var wakes = 0
            val requests = TranscribeRequests(db, clock, DEVICE, wake = { wakes++ }, ledger = ledger)
            private val vault = VaultStore(dir, clock)
            private val importer = Importer(vault, db, FakeDecodeCheck(), clock, scope)
            private val gate = PartGate {
                gateAsked++
                atGate()
                true
            }
            private val runner = JobRunner(
                db,
                mapOf(
                    JobKind.TRANSCRIBE to TranscribeJob(
                        db, vault, DeepgramClient(HttpClients(deepgram.engine), ProviderKeys(keychain), ANSWER_LIMIT), ledger,
                        Assembler(db, ledger, clock) { Hlc.next(null, clock.now, DEVICE) }, clock, gate,
                    ),
                ),
                clock,
            )

            suspend fun import(ogg: ByteArray = PLAUD_SHAPE): String =
                assertIs<ImportOutcome.Imported>(importer.import(listOf(ImportSource({ ogg.inputStream() }, "Fixture"))).outcomes.single()).recordingId

            suspend fun request(recording: String, language: String = "multi"): String =
                assertIs<RequestResult.Queued>(requests.request(recording, language)).transcriptId

            suspend fun ask(ogg: ByteArray = PLAUD_SHAPE): String = request(import(ogg))

            /** One pass, [laterMs] after the last thing that happened. */
            suspend fun pass(laterMs: Long = 0) {
                clock.now += laterMs
                runner.runDue()
            }

            suspend fun job(run: String): JobEntity = assertNotNull(db.jobDao().byDedupe(JobKind.TRANSCRIBE.name, run))
            suspend fun state(run: String) = job(run).let { it.state to it.errorKind }

            /** The rows of the ledger, the newest first; at most [limit]. */
            suspend fun rows(limit: Int = 100): List<ProviderRequestEntity> = db.useReaderConnection { c ->
                c.usePrepared("SELECT id FROM provider_request ORDER BY rowid DESC LIMIT $limit") { st -> buildList { while (st.step()) add(st.getText(0)) } }
            }.map { assertNotNull(db.providerRequestDao().get(it)) }

            /** #c-05-ledger, what a request is: counted at Deepgram and in the rows, and the two agree. */
            suspend fun assertRequests(expected: Int, why: String = "") {
                assertEquals(expected to expected, deepgram.requests to rows().count { it.sentAtMs != null }, "requests at Deepgram, rows that were sent. $why")
            }

            /** A row that an earlier pass left SENT, for a part whose plan is made by hand. */
            suspend fun sentByHand(run: String, id: String, resubmitOfId: String? = null) {
                if (resubmitOfId == null) runs.insertPart(TranscriptChunkEntity(run, 0, spansJson(listOf(Span(SpanRole.CORE, 0, 2_003))), 2_002, "key"))
                assertTrue(ledger.open(id, assertNotNull(runs.get(run)).recordingId, "key", 2_002, resubmitOfId))
                ledger.markSent(id, 174)
            }
        }

        fun life(check: suspend Life.() -> Unit) = runBlocking {
            val app = Life(this)
            try {
                app.ledger.sweepAtStartup()
                app.check()
            } finally {
                app.db.close()
            }
        }
    }

    private fun world(check: World.() -> Unit) = World().run {
        runBlocking { keychain.put(SecretKey.DEEPGRAM_KEY, SENTINEL_KEY) }
        check()
    }

    /** What one pass must leave behind. [row] is the row of the table, counted from its top. */
    private class Case(
        val row: Int, val what: String,
        val ledger: String?, val status: Int?, val cost: Long?,
        val job: String, val error: String?, val waitMs: Long, val attempt: Int, val detail: String? = null,
        val rows: Int = 1, val requests: Int = 1,
        val arrange: suspend World.(World.Life, run: String) -> Unit,
    )

    private fun answers(act: Act): suspend World.(World.Life, String) -> Unit = { _, _ -> deepgram.next(act) }
    private fun answers(status: Int, retryAfter: String? = null) = answers(Act.Answer(status, retryAfter = retryAfter))

    private val table = listOf(
        Case(1, "broken before SENT", "FAILED", null, null, "QUEUED", "NETWORK", 30_000, 1, requests = 0) { _, _ -> sentFails = true },
        Case(2, "broken after SENT", "LOST", null, 174, "QUEUED", "NETWORK", 30_000, 0, arrange = answers(Act.Drop)),
        Case(3, "429", "FAILED", 429, 174, "QUEUED", "NETWORK", 100_000, 0, arrange = answers(429, retryAfter = "100")),
        Case(4, "408", "FAILED", 408, 174, "QUEUED", "HTTP_4XX", 30_000, 1, arrange = answers(408)),
        Case(4, "422", "FAILED", 422, 174, "QUEUED", "HTTP_4XX", 30_000, 1, arrange = answers(422)),
        Case(5, "500", "FAILED", 500, 174, "QUEUED", "HTTP_5XX", 30_000, 1, arrange = answers(500)),
        Case(5, "503", "FAILED", 503, 174, "QUEUED", "HTTP_5XX", 30_000, 1, arrange = answers(503)),
        Case(6, "504", "FAILED", 504, 174, "QUEUED", "HTTP_5XX", 30_000, 0, arrange = answers(504)),
        Case(7, "401", "FAILED", 401, 174, "BLOCKED", "AUTH", 0, 0, arrange = answers(401)),
        Case(7, "403", "FAILED", 403, 174, "BLOCKED", "AUTH", 0, 0, arrange = answers(403)),
        Case(7, "no key", null, null, null, "BLOCKED", "AUTH", 0, 0, rows = 0, requests = 0) { _, _ -> keychain.remove(SecretKey.DEEPGRAM_KEY) },
        Case(8, "key store unreadable", null, null, null, "QUEUED", "NETWORK", 30_000, 0, "local", rows = 0, requests = 0) { _, _ -> keychain.locked = true },
        Case(9, "402", "FAILED", 402, 174, "BLOCKED", "NO_CREDIT", 0, 0, arrange = answers(402)),
        Case(10, "400", "FAILED", 400, 174, "FAILED", "REJECTED_AUDIO", 0, 1, arrange = answers(400)),
        Case(10, "413", "FAILED", 413, 174, "FAILED", "REJECTED_AUDIO", 0, 1, arrange = answers(413)),
        Case(10, "415", "FAILED", 415, 174, "FAILED", "REJECTED_AUDIO", 0, 1, arrange = answers(415)),
        Case(11, "200", "DONE", 200, 174, "DONE", null, 0, 0, arrange = answers(200)),
        Case(11, "200, malformed", "DONE", 200, 174, "FAILED", "API_CHANGED", 0, 1, arrange = answers(Act.Answer(body = MALFORMED))),
        Case(11, "200, 2 s short", "DONE", 200, 174, "FAILED", "API_CHANGED", 0, 1, arrange = answers(Act.Answer(body = silence(0)))),
        Case(12, "200, too large", "FAILED", 200, 174, "FAILED", "API_CHANGED", 0, 1, arrange = answers(Act.Answer(body = TOO_LARGE))),
        Case(12, "202", "FAILED", 202, 174, "FAILED", "API_CHANGED", 0, 1, arrange = answers(202)),
        Case(13, "302", "FAILED", 302, 174, "QUEUED", "HTTP_4XX", 30_000, 1, arrange = answers(302)),
        Case(13, "404", "FAILED", 404, 174, "QUEUED", "HTTP_4XX", 30_000, 1, arrange = answers(404)),
        Case(13, "409", "FAILED", 409, 174, "QUEUED", "HTTP_4XX", 30_000, 1, arrange = answers(409)),
        Case(14, "Wait", "SENT", null, 174, "WAITING_REMOTE", "REMOTE_NOT_READY", 30_000, 0, requests = 0) { app, run -> app.sentByHand(run, "a") },
        Case(15, "AskUser", "LOST", null, 174, "BLOCKED", "MAYBE_CHARGED", 0, 0, rows = 2, requests = 0) { app, run ->
            app.sentByHand(run, "a")
            app.ledger.markBroken("a")
            app.sentByHand(run, "b", resubmitOfId = "a")
            app.ledger.markBroken("b")
        },
    )

    @Test
    fun everyRowOfTheTable() {
        assertEquals((1..15).toList(), table.map { it.row }.distinct(), "every row of #c-06-http")
        for (c in table) world {
            life {
                val run = ask()
                c.arrange(this@world, this, run)
                pass()
                val row = rows().firstOrNull()
                assertEquals(
                    listOf(c.ledger, c.status, c.cost, c.rows, c.requests),
                    listOf(row?.state, row?.httpStatus, row?.costMicroUsd, rows().size, deepgram.requests),
                    "${c.what}: ledger state, status, estimate, rows, requests",
                )
                assertEquals(row?.sentAtMs != null, row?.costMicroUsd != null, "${c.what}: an estimate belongs to a send")
                val job = job(run)
                assertEquals(
                    listOf(c.job, c.error, c.waitMs, c.attempt, c.detail),
                    listOf(job.state, job.errorKind, job.nextRunAtMs - clock.now, job.attempt, job.errorDetail),
                    "${c.what}: job state, error, wait, attempt, detail",
                )
            }
        }
    }

    /** T-03-39-1: a status that Deepgram or a gateway adds later has its row too. The expected ends are written here, not taken from the source. */
    @Test
    fun everyStatusHasARow() = world {
        val named = mapOf(
            200 to "DONE DONE null",
            400 to "FAILED FAILED REJECTED_AUDIO", 413 to "FAILED FAILED REJECTED_AUDIO", 415 to "FAILED FAILED REJECTED_AUDIO",
            401 to "FAILED BLOCKED AUTH", 403 to "FAILED BLOCKED AUTH", 402 to "FAILED BLOCKED NO_CREDIT", 429 to "FAILED QUEUED NETWORK",
        )
        val seen = LinkedHashMap<Int, String>()
        life {
            val sha = assertNotNull(assertNotNull(db.recordingDao().getById(import())).audioSha256)
            for (status in 200..599) {
                // The clock stands still, so no earlier run is due again. Another language is another payload key for the same audio.
                db.recordingDao().insertIgnore(RunWorld.recording("r$status", sha))
                val run = request("r$status", "language-$status")
                deepgram.next(Act.Answer(status))
                pass()
                val row = rows(limit = 1).single()
                assertEquals(listOf<Any?>("r$status", status), listOf(row.recordingId, row.httpStatus))
                val job = job(run)
                assertNull(job.errorDetail, "$status reached the job as an unexpected throw")
                seen[status] = "${row.state} ${job.state} ${job.errorKind}"
                assertEquals(
                    named[status] ?: when (status) {
                        in 200..299 -> "FAILED FAILED API_CHANGED"
                        in 500..599 -> "FAILED QUEUED HTTP_5XX"
                        else -> "FAILED QUEUED HTTP_4XX"
                    },
                    seen[status], "status $status",
                )
            }
            assertEquals(400, deepgram.requests)
            assertEquals(400, rows(limit = 1_000).size)
            assertEquals(emptyList(), rows(limit = 1_000).filter { it.state == "UPLOADING" || it.state == "SENT" })
        }
        val paid = "FAILED FAILED API_CHANGED"
        val unnamed = "FAILED QUEUED HTTP_4XX"
        val server = "FAILED QUEUED HTTP_5XX"
        assertEquals(
            mapOf(
                204 to paid, 206 to paid, 302 to unnamed, 404 to unnamed, 409 to unnamed, 418 to unnamed,
                501 to server, 505 to server, 520 to server, 524 to server,
            ),
            seen.filterKeys { it in setOf(204, 206, 302, 404, 409, 418, 501, 505, 520, 524) },
        )
    }

    /** D-05, #c-08-requests. 2,002 ms are 173.51 and 143.48 micro-US$ before rounding. */
    @Test
    fun costByLanguage() = world {
        life {
            val recording = import()
            for (language in listOf("multi", "hi")) {
                request(recording, language)
                pass()
            }
            assertEquals(listOf<Pair<Long, Long?>>(2_002L to 174L, 2_002L to 143L), rows().reversed().map { it.uploadMs to it.costMicroUsd })
            assertRequests(2)
        }
        assertEquals(312_000 to 258_000, SttPrice.microUsd(3_600_000, "multi").toInt() to SttPrice.microUsd(3_600_000, "hi").toInt())
    }

    /** T-03-39-2: a server may ask for quiet, but neither for a hammering nor for ever. */
    @Test
    fun retryAfterIsClamped() {
        for ((header, waitMs) in listOf(
            "0" to 30_000L, "-5" to 30_000L, "31" to 31_000L, "86400" to 21_600_000L,
            "soon" to 30_000L, "Wed, 21 Oct 2026 07:28:00 GMT" to 30_000L, null to 30_000L,
        )) world {
            deepgram.next(Act.Answer(429, retryAfter = header))
            life {
                val run = ask()
                pass()
                assertEquals(listOf<Any?>("QUEUED", 0, waitMs), job(run).let { listOf(it.state, it.attempt, it.nextRunAtMs - clock.now) }, "Retry-After: $header")
            }
        }
    }

    /** An answer that is paid for ends the run for good: neither the user's Retry nor a relaunch asks for it again. */
    private fun World.staysAsItIs(run: String, ledger: String, status: Int) {
        life {
            requests.retry(run)
            assertEquals("QUEUED", job(run).state)
            pass()
            assertEquals("FAILED" to "API_CHANGED", state(run))
            assertRequests(1, "after the user's Retry")
        }
        life {
            requests.retry(run)
            repeat(2) { pass(DAY) }
            assertEquals("FAILED" to "API_CHANGED", state(run))
            assertRequests(1, "after a relaunch")
            assertEquals(ledger to status, rows().single().let { it.state to it.httpStatus })
        }
    }

    @Test
    fun malformed200() = world {
        var run = ""
        deepgram.next(Act.Answer(body = MALFORMED))
        life {
            run = ask()
            pass()
            assertEquals("FAILED" to "API_CHANGED", state(run))
            assertContentEquals(MALFORMED, gunzip(assertNotNull(rows().single().responseGz), ANSWER_LIMIT), "kept as it came")
        }
        staysAsItIs(run, "DONE", 200)
    }

    @Test
    fun shortAudio200() {
        for ((missingMs, state) in listOf(2_000L to "DONE", 2_001L to "FAILED")) world {
            var run = ""
            life {
                run = ask(FakeDeepgram.plaudLike(bytes = 300_000))
                deepgram.next(Act.Answer(body = silence(LONGER_MS - missingMs)))
                pass()
                val row = rows().single()
                assertEquals(LONGER_MS, row.uploadMs, "control")
                assertEquals("DONE" to state, row.state to job(run).state, "$missingMs ms are missing")
                assertNotNull(row.responseGz)
            }
            if (state == "FAILED") staysAsItIs(run, "DONE", 200)
        }
    }

    /** [ogg], in which [gapMs] are missing after the page that ends at [afterMs]: from there on its pages say that much more. */
    private fun withGap(ogg: ByteArray, afterMs: Long, gapMs: Long): ByteArray = ogg.copyOf().also { out ->
        val page = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        var at = 0
        while (at < out.size) {
            val lacing = out[at + 26].toInt() and 0xFF
            val end = at + 27 + lacing + (0 until lacing).sumOf { out[at + 27 + it].toInt() and 0xFF }
            val granule = page.getLong(at + 6)
            if (granule >= afterMs * 48) {
                page.putLong(at + 6, granule + gapMs * 48).putInt(at + 22, 0)
                page.putInt(at + 22, OggOpusReader.crc(0, out.copyOfRange(at, end)))
            }
            at = end
        }
    }

    private fun synthetic(ms: Long): ByteArray = Files.readAllBytes(SyntheticOgg.write(createTempDirectory("with-gap"), ms))

    /**
     * MO-CR-01, #c-04-spans: 3 s are missing inside a recording of 15 s. Deepgram says how long the file is that it got, and hears a word
     * at the start of the packet 250, which the recording has at 8.0 s. The paid answer is shown, and the word stands there.
     */
    @Test
    fun missingAudioInside() = world {
        val ogg = withGap(synthetic(12_000), afterMs = 5_000, gapMs = 3_000)
        val source = Files.write(dir.resolve("source.ogg"), ogg)
        val sent = OggOpusReader(source).use { OggOpusWriter(it).rebuild(listOf(Span(SpanRole.CORE, 0, 15_000))) }
        var samples = 0L
        var wordMs = -1L
        OggOpusReader(Files.write(dir.resolve("sent.ogg"), sent)).use { r ->
            for (packet in r.packets().map { it.data }) {
                if (packet.size > 1 && SyntheticOgg.numberOf(packet) == 250) wordMs = samples / 48
                samples += OggOpusReader.opusPacketSamples(packet)
            }
        }
        val word = """{"word":"after","start":${wordMs / 1000.0},"end":${(wordMs + 300) / 1000.0},"speaker":0}"""
        deepgram.next(Act.Answer(body = """{"metadata":{"duration":${samples / 48_000.0}},"results":{"utterances":[{"words":[$word]}]}}""".encodeToByteArray()))
        life {
            val run = ask(ogg)
            pass()
            assertEquals(MessageDigest.getInstance("SHA-256").digest(sent).toHexString(), deepgram.uploads.single().sha256, "control: the same file was sent")
            assertEquals("DONE" to null, state(run), "an answer over ${samples / 48} ms")
            assertEquals(listOf(8_000L to "after"), runs.lines(run).map { it.startMs to it.text })
            assertEquals(15_000L to 15_000L, samples / 48 to rows().single().uploadMs, "as long as it is priced")
            assertRequests(1)
        }
    }

    /** #c-04-spans: a file of which more than nine tenths are missing is refused before anything is sent. */
    @Test
    fun almostAllMissing() {
        for ((gapMs, error) in listOf(108_000L to null, 108_020L to "VERIFY_FAILED")) world {
            life {
                val run = ask(withGap(synthetic(12_000), afterMs = 5_000, gapMs = gapMs))
                pass()
                assertEquals((if (error == null) "DONE" else "FAILED") to error, state(run), "$gapMs ms are missing")
                val sent = if (error == null) 1 else 0
                assertEquals(listOf(sent, sent, sent), listOf(rows().size, deepgram.uploads.size, gateAsked), "$gapMs ms are missing: rows, uploads, gate")
            }
        }
    }

    @Test
    fun hugeAnswer() = world {
        var run = ""
        deepgram.next(Act.Answer(body = TOO_LARGE))
        life {
            run = ask()
            pass()
            assertEquals("FAILED" to "API_CHANGED", state(run))
            val row = rows().single()
            assertEquals("FAILED" to 200, row.state to row.httpStatus)
            assertNull(row.responseGz)
        }
        staysAsItIs(run, "FAILED", 200)
    }

    /** D-26: a locked keychain is this device's trouble and ends by itself; a missing key needs the user. */
    @Test
    fun lockedKeychainIsNotNoKey() {
        world {
            keychain.locked = true
            life {
                val run = ask()
                repeat(3) {
                    pass(30_000)
                    assertEquals(
                        listOf<Any?>("QUEUED", "NETWORK", 0, "local", 30_000L),
                        job(run).let { listOf(it.state, it.errorKind, it.attempt, it.errorDetail, it.nextRunAtMs - clock.now) },
                    )
                }
                assertEquals(listOf(0, 0, 0), listOf(rows().size, deepgram.requests, gateAsked), "no row, no request, and nothing counted as spent")
                keychain.locked = false
                pass(30_000)
                assertEquals("DONE" to null, state(run))
                assertRequests(1)
                assertEquals(1, gateAsked)
            }
        }
        // None, and one that cannot be an HTTP header: nothing can be sent with it.
        for (key in listOf(null, "a\u200Bb")) world {
            life {
                if (key == null) keychain.remove(SecretKey.DEEPGRAM_KEY) else keychain.put(SecretKey.DEEPGRAM_KEY, key)
                val run = ask()
                pass()
                assertEquals(listOf<Any?>("BLOCKED", "AUTH", null), job(run).let { listOf(it.state, it.errorKind, it.errorDetail) })
                assertEquals(0 to 0, rows().size to deepgram.requests)
            }
        }
    }

    /** The key was there when the job looked and is gone when the request reads it: the row that is open by then is ended. */
    @Test
    fun keyGoneAfterTheLook() {
        for ((lock, end) in listOf(true to listOf("QUEUED", "NETWORK", "local"), false to listOf("BLOCKED", "AUTH", null))) world {
            atGate = { if (lock) keychain.locked = true else keychain.remove(SecretKey.DEEPGRAM_KEY) }
            life {
                val run = ask()
                pass()
                assertEquals(end, job(run).let { listOf(it.state, it.errorKind, it.errorDetail) })
                assertEquals(listOf("FAILED" to null), rows().map { it.state to it.sentAtMs })
                assertEquals(0, deepgram.requests)
            }
        }
    }

    /** #c-07-lane: a run of many parts that gets on must not end because of the failures between them. */
    @Test
    fun progressRestartsBackoff() = world {
        life {
            val run = ask()
            var outcome = JobOutcome.Retry(JobErrorKind.HTTP_5XX)
            val runner = JobRunner(db, mapOf(JobKind.TRANSCRIBE to JobHandler { outcome }), clock)
            suspend fun next(): List<Any?> {
                clock.now += JobRunner.MAX_BACKOFF_MS
                runner.runDue()
                return job(run).let { listOf(it.state, it.attempt, it.nextRunAtMs - clock.now) }
            }
            repeat(9) { next() }
            assertEquals(listOf<Any?>("QUEUED", 10, 15_360_000L), next(), "control: one more would be the last")
            outcome = JobOutcome.Retry(JobErrorKind.HTTP_5XX, madeProgress = true)
            repeat(2) { assertEquals(listOf<Any?>("QUEUED", 1, 30_000L), next()) }
            outcome = JobOutcome.Retry(JobErrorKind.HTTP_5XX)
            assertEquals(listOf<Any?>("QUEUED", 2, 60_000L), next())
        }
    }

    /** Six passes, a day apart: far more than any part may use. */
    private suspend fun World.Life.keepTrying() = repeat(6) { pass(DAY) }

    private fun World.next(vararg statuses: Int) = deepgram.next(*statuses.map { Act.Answer(it) }.toTypedArray())

    /** T-03-39-1: counted from the rows, so no restart and no fresh attempt count gives a part more; the user's Retry gives it three again. */
    @Test
    fun fiveHundredsStopAtThree() {
        for (three in listOf(listOf(503, 503, 503), listOf(520, 520, 520), listOf(500, 520, 503))) world {
            var run = ""
            next(*three.toIntArray(), *three.toIntArray())
            life {
                run = ask()
                keepTrying()
                assertRequests(3, "$three")
                assertEquals("FAILED" to "HTTP_5XX", state(run))
                assertEquals(1, db.jobDao().retryTranscript(run, clock.now), "queued again, but not by the user's Retry")
                keepTrying()
                assertRequests(3, "$three")
            }
            life {
                keepTrying()
                assertRequests(3, "$three, after a relaunch")
                repeat(2) { requests.retry(run) } // two taps are one yes
                assertEquals("QUEUED" to null, state(run))
                keepTrying()
                assertRequests(6, "$three, after the user's Retry")
                assertEquals("FAILED" to "HTTP_5XX", state(run))
                assertEquals(three + three, rows().reversed().map { it.httpStatus })
                assertEquals(listOf(2), rows().reversed().mapIndexedNotNull { i, r -> i.takeIf { r.agreedAtMs != null } }, "the yes is on the third row")
            }
            life {
                requests.retry(run)
                keepTrying()
                assertRequests(7)
                assertEquals("DONE" to null, state(run))
            }
        }
    }

    @Test
    fun unknownStatusStopsAtThree() {
        // The cap has one count for both default rows and ends with the word of the newest; a 408 has a row of its own.
        for ((statuses, end) in listOf(
            listOf(404, 404, 404) to "HTTP_4XX", listOf(404, 503, 302) to "HTTP_4XX", listOf(302, 404, 520) to "HTTP_5XX",
            listOf(404, 408, 404, 404) to "HTTP_4XX",
        )) world {
            var run = ""
            next(*statuses.toIntArray())
            life {
                run = ask()
                keepTrying()
                assertRequests(statuses.size, "$statuses")
                assertEquals("FAILED" to end, state(run), "$statuses")
            }
            life {
                keepTrying()
                assertRequests(statuses.size, "$statuses, after a relaunch")
            }
        }
    }

    /** The lost answer before the three refusals may have been charged, so the send after the user's Retry still names it. */
    @Test
    fun retryAfterTheCapKeepsTheLink() = world {
        deepgram.next(Act.Drop)
        next(503, 503, 503)
        life {
            val run = ask()
            keepTrying()
            assertRequests(4)
            assertEquals("FAILED" to "HTTP_5XX", state(run))
            requests.retry(run)
            keepTrying()
            assertRequests(5)
            val all = rows().reversed()
            assertEquals(listOf(null) + List(4) { all.first().id }, all.map { it.resubmitOfId })
            assertEquals("DONE" to null, state(run))
        }
    }

    /** The user's Retry is a yes to more refusals, never to a second charge: that one has its own words and its own tap. */
    @Test
    fun retryIsNoYesToASecondCharge() = world {
        deepgram.next(Act.Drop, Act.Drop)
        life {
            val run = ask()
            keepTrying()
            requests.retry(run)
            keepTrying()
            assertRequests(2)
            assertEquals("BLOCKED" to "MAYBE_CHARGED", state(run))
            assertEquals(emptyList(), rows().filter { it.agreedAtMs != null })
        }
    }

    @Test
    fun brokenUploadsDoNotUseTheCap() = world {
        deepgram.next(Act.Break(), Act.Answer(503), Act.Break(), Act.Answer(503))
        life {
            val run = ask(FakeDeepgram.plaudLike())
            keepTrying()
            assertRequests(3)
            assertEquals(
                listOf("FAILED" to null, "FAILED" to 503, "FAILED" to null, "FAILED" to 503, "DONE" to 200),
                rows().reversed().map { it.state to it.httpStatus },
            )
            assertEquals("DONE" to null, state(run))
        }
    }

    /** T-03-39-4: each hold ends with its own cause, and with nothing else. */
    @Test
    fun keySavedWakes() = world {
        life {
            suspend fun held(seed: Int, vararg acts: Act): String {
                deepgram.next(*acts)
                return ask(FakeDeepgram.plaudLike(seed, bytes = 100_000)).also { repeat(acts.size) { pass(DAY) } }
            }
            val key = held(1, Act.Answer(401))
            val credit = held(2, Act.Answer(402))
            val charged = held(3, Act.Drop, Act.Drop).also { pass(DAY) }
            val later = held(4, Act.Answer(408))
            val laterAt = clock.now + 30_000
            suspend fun check(why: String, expected: List<Pair<String, String?>>) =
                assertEquals(expected, listOf(key, credit, charged).map { state(it) }, why)
            val held = listOf("BLOCKED" to "AUTH", "BLOCKED" to "NO_CREDIT", "BLOCKED" to "MAYBE_CHARGED")
            val creditFree = listOf(held[0], "QUEUED" to null, held[2])
            check("control", held)
            assertRequests(5)

            wakes = 0
            requests.appOpened()
            assertEquals(1, wakes)
            check("the app was opened", creditFree)
            assertEquals(clock.now to laterAt, job(credit).nextRunAtMs to job(later).nextRunAtMs)
            deepgram.next(Act.Answer(402))
            pass()
            check("still no credit", held)

            requests.tryNow()
            assertEquals(2, wakes)
            check("Try now", creditFree)
            assertEquals(listOf(clock.now, clock.now), listOf(credit, later).map { job(it).nextRunAtMs })

            requests.keyChanged()
            assertEquals(3, wakes)
            check("a key was saved", listOf("QUEUED" to null, "QUEUED" to null, held[2]))
            pass()
            check("both go on, the third still waits", listOf("DONE" to null, "DONE" to null, held[2]))
            assertRequests(9)
        }
    }

    /** T-03-39-3: an error body can echo the key or the audio's text, so it is never read. */
    @Test
    fun errorBodyNeverRead() {
        val logged = CopyOnWriteArrayList<String>()
        val savedSink = AppLog.sink
        AppLog.sink = { logged += it }
        try {
            for (status in listOf(302, 400, 401, 402, 404, 408, 429, 500, 504)) world {
                deepgram.next(Act.Answer(status, body = "{\"err_msg\":\"$SENTINEL_ANSWER\"}".encodeToByteArray()))
                life {
                    ask()
                    pass()
                    assertEquals("FAILED" to status, rows().single().let { it.state to it.httpStatus })
                }
                val stored = dir.listDirectoryEntries("vault.db*").joinToString("") { String(Files.readAllBytes(it), Charsets.ISO_8859_1) }
                assertTrue(DEVICE in stored, "control: the database was read")
                assertTrue(SENTINEL_ANSWER !in stored, "status $status: its body is in the database")
            }
        } finally {
            AppLog.sink = savedSink
        }
        assertEquals(9, logged.count { it.startsWith("stt.part ") }, "control")
        assertEquals(emptyList(), logged.filter { SENTINEL_ANSWER in it })
    }

    private companion object {
        const val DEVICE = "device-1"
        const val DAY = 86_400_000L
        const val ANSWER_LIMIT = 10_000L

        /** The length of `plaudLike(bytes = 300_000)`. */
        const val LONGER_MS = 5_000L
        val PLAUD_SHAPE: ByteArray = Files.readAllBytes(Paths.get(System.getProperty("markora.fixtures")).resolve("plaud-shape.ogg"))
        val MALFORMED = "<html>not JSON</html>".encodeToByteArray()
        val TOO_LARGE = ByteArray(ANSWER_LIMIT.toInt() + 1)

        /** A good answer in which nobody speaks, over [ms] of audio. */
        fun silence(ms: Long) = """{"metadata":{"duration":${ms / 1000.0}},"results":{"utterances":[]}}""".encodeToByteArray()
    }
}
