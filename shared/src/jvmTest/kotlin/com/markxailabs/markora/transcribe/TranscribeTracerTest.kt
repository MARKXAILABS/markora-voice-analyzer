package com.markxailabs.markora.transcribe

import androidx.room3.useReaderConnection
import com.markxailabs.markora.audio.OggOpusReader
import com.markxailabs.markora.audio.OggOpusWriter
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Hlc
import com.markxailabs.markora.db.JobEntity
import com.markxailabs.markora.db.ProviderRequestEntity
import com.markxailabs.markora.db.RecordingEntity
import com.markxailabs.markora.db.TranscriptChunkEntity
import com.markxailabs.markora.db.openVaultDatabase
import com.markxailabs.markora.fakes.FakeDecodeCheck
import com.markxailabs.markora.fakes.InMemorySecretStore
import com.markxailabs.markora.fakes.LocalDeepgram
import com.markxailabs.markora.fakes.LocalDeepgram.Reply
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.importer.ImportOutcome
import com.markxailabs.markora.importer.ImportSource
import com.markxailabs.markora.importer.Importer
import com.markxailabs.markora.jobs.JobKind
import com.markxailabs.markora.jobs.JobRunner
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.privacy.SENTINEL_KEY
import com.markxailabs.markora.secrets.SecretKey
import com.markxailabs.markora.settings.ProviderKeys
import com.markxailabs.markora.transcript.PackedWords
import com.markxailabs.markora.transcript.Span
import com.markxailabs.markora.transcript.SpanRole
import com.markxailabs.markora.transcript.SttParams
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
import java.util.zip.GZIPInputStream
import kotlin.io.path.createTempDirectory
import kotlin.io.path.createTempFile
import kotlin.io.path.writeBytes
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * STT-01/STT-02 tracer (D-01, D-03, D-11, D-13): a recording in the vault → one job → the rebuilt Ogg through the real
 * OkHttp engine to [LocalDeepgram] → the raw answer stored → speaker-labelled lines with word times in the database.
 */
class TranscribeTracerTest {
    private val plaudShape = Files.readAllBytes(Paths.get(System.getProperty("markora.fixtures")).resolve("plaud-shape.ogg"))

    private class World(scope: CoroutineScope, gate: PartGate) {
        val clock = TestClock()
        val dir = createTempDirectory("transcribe-tracer")
        val db = openVaultDatabase(dir.resolve("vault.db"))
        val vault = VaultStore(dir, clock)
        val server = LocalDeepgram()
        val secrets = InMemorySecretStore()
        val runs = db.transcriptDao()
        val ledger = Ledger(db, clock, DEVICE)
        private val client = DeepgramClient(HttpClients(server.engine), ProviderKeys(secrets))
        val requests = TranscribeRequests(db, clock, DEVICE, httpVersion = { client.httpVersion })
        private val importer = Importer(vault, db, FakeDecodeCheck(), clock, scope)
        private val assembler = Assembler(db, ledger, clock) { Hlc.next(null, clock.now, DEVICE) }
        private val runner = JobRunner(
            db, mapOf(JobKind.TRANSCRIBE to TranscribeJob(db, vault, client, ledger, assembler, clock, gate)), clock,
        )

        suspend fun import(bytes: ByteArray): String =
            assertIs<ImportOutcome.Imported>(importer.import(listOf(ImportSource({ bytes.inputStream() }, "short"))).outcomes.single()).recordingId

        /** Imports [bytes], asks for its transcript and gives the run's id. */
        suspend fun ask(bytes: ByteArray): String = assertIs<RequestResult.Queued>(requests.request(import(bytes), "multi")).transcriptId

        suspend fun pass() = runner.runDue()
        suspend fun job(run: String): JobEntity = assertNotNull(db.jobDao().byDedupe(JobKind.TRANSCRIBE.name, run))

        suspend fun ledgerRows(): List<ProviderRequestEntity> = db.useReaderConnection { c ->
            c.usePrepared("SELECT id FROM provider_request ORDER BY rowid") { st -> buildList { while (st.step()) add(st.getText(0)) } }
        }.map { assertNotNull(db.providerRequestDao().get(it)) }

        suspend fun count(table: String): Int = db.useReaderConnection { c ->
            c.usePrepared("SELECT COUNT(*) FROM $table") { it.step(); it.getInt(0) }
        }
    }

    private fun world(gate: PartGate = PartGate.OPEN, check: suspend World.() -> Unit) = runBlocking {
        val w = World(this, gate)
        try {
            w.secrets.put(SecretKey.DEEPGRAM_KEY, SENTINEL_KEY)
            w.check()
        } finally {
            w.server.close()
            w.db.close()
        }
    }

    /** What must have been uploaded: every packet of [ogg]. */
    private fun wholeUpload(ogg: ByteArray): String {
        val file = createTempFile("whole", ".ogg").also { it.writeBytes(ogg) }
        return sha256(OggOpusReader(file).use { OggOpusWriter(it).rebuild(listOf(Span(SpanRole.CORE, 0, Long.MAX_VALUE))) })
    }

    @Test
    fun shortRecordingEndToEnd() = world {
        server.answer(Reply(body = SPEECH))
        val recording = import(plaudShape)
        val id = assertIs<RequestResult.Queued>(requests.request(recording, "multi")).transcriptId
        assertEquals(0, server.requests.size, "asking alone sends nothing")

        pass()

        val job = job(id)
        assertEquals(listOf("DONE", id, null, 1L, 1L), listOf(job.state, job.resultRef, job.errorDetail, job.progressDone, job.progressTotal))
        val row = ledgerRows().single()
        assertEquals(listOf(recording, DEVICE, "DONE", 200, 2_002L), listOf(row.recordingId, row.deviceId, row.state, row.httpStatus, row.uploadMs))
        assertContentEquals(SPEECH, gunzip(assertNotNull(row.responseGz), 1_000_000), "the stored bytes are the ones that came in")
        val seen = server.requests.single()
        assertEquals("${SttParams.DEFAULT_QUERY}&tag=${row.id}", seen.query)
        assertEquals("audio/ogg", seen.headers["content-type"])
        assertEquals(wholeUpload(plaudShape), seen.sha256, "every packet of the recording, rebuilt")

        val run = assertNotNull(runs.currentRun(recording))
        assertEquals(id, run.id)
        assertEquals(clock.now, run.completedAtMs)
        assertNotNull(run.activeHlc)
        assertEquals(row.payloadKey, runs.parts(id).single().payloadKey)
        val people = runs.speakers(recording).associate { it.id to it.ordinal }
        assertEquals(listOf(1, 2), people.values.sorted())
        val lines = runs.lines(id)
        assertEquals(listOf(0, 1, 2), lines.map { it.idx })
        assertEquals(
            listOf(Triple("Hello, यह", 1, 100L..700L), Triple("test है।", 2, 700L..1_250L), Triple("Bye", null, 1_300L..1_990L)),
            lines.map { Triple(it.text, people[it.speakerId], it.startMs..it.endMs) },
        )
        for (line in lines) {
            val words = PackedWords.decode(assertNotNull(runs.words(line.id)))
            assertEquals(line.text.split(' '), words.map { line.text.substring(it.charStart, it.charEnd) })
            assertTrue(words.all { it.startMs >= line.startMs && it.endMs <= line.endMs }, "a word outside its line")
        }

        pass()
        assertEquals(1, server.requests.size, "a finished run is left alone")
    }

    /** What the proof runner prints of a run (T-03-05-3): numbers and fixed words. A new field has to be named here too. */
    @Test
    fun runFactsHoldNoText() {
        world {
            server.answer(Reply(body = SPEECH))
            val id = ask(plaudShape)
            assertEquals(
                RunFacts(
                    state = "QUEUED", partsDone = 0, partsTotal = 0, uploadMs = 0, reportedMs = null, words = 0, speakers = 0,
                    wallMs = null, expectedMicroUsd = 0, httpStatus = null, httpVersion = null, error = null,
                ),
                requests.facts(id),
            )
            clock.now += 5_000
            pass()
            val facts = assertNotNull(requests.facts(id))
            assertEquals(
                RunFacts(
                    state = "DONE", partsDone = 1, partsTotal = 1, uploadMs = 2_002, reportedMs = 2_003, words = 5, speakers = 2,
                    wallMs = 5_000, expectedMicroUsd = SttPrice.microUsd(2_002, "multi"), httpStatus = 200, httpVersion = "HTTP/1.1", error = null,
                ),
                facts,
            )
            val row = ledgerRows().single()
            for (secret in listOf("Hello", "यह", "test", "short", SENTINEL_KEY, id, row.id, row.recordingId, row.payloadKey, "dg-1")) {
                assertTrue(secret !in facts.toString(), "a run's facts hold text or an id")
            }
            assertNull(requests.facts("nobody"))
        }
        // One named language has its own price, and a refusal shows its status and its error word.
        world {
            server.answer(Reply(status = 400))
            val id = assertIs<RequestResult.Queued>(requests.request(import(plaudShape), "hi")).transcriptId
            pass()
            assertEquals(
                RunFacts(
                    state = "FAILED", partsDone = 0, partsTotal = 1, uploadMs = 2_002, reportedMs = null, words = 0, speakers = 0,
                    wallMs = null, expectedMicroUsd = SttPrice.microUsd(2_002, "hi"), httpStatus = 400, httpVersion = "HTTP/1.1", error = "REJECTED_AUDIO",
                ),
                requests.facts(id),
            )
        }
    }

    /** T-05. The answer is paid for, so it is kept as it came, whatever it is. */
    @Test
    fun answerStoredBeforeParsing() {
        for (body in listOf(
            "<html>not JSON</html>",
            "{}",
            """{"metadata":{"duration":2.0},"results":{"utterances":[{"words":[{"start":0.1,"end":0.2}]}]}}""", // a word without text
            """{"metadata":{"duration":2.0},"results":{"utterances":[{"words":[{"word":"a","start":1,"end":1e300}]}]}}""",
            // Words, but none in the utterances the lines are made from: it must not pass for "no speech".
            """{"metadata":{"duration":2.0},"results":{"utterances":[],"channels":[{"alternatives":[{"words":[{"word":"a","start":0,"end":1}]}]}]}}""",
            """{"metadata":{"duration":0.0},"results":{"utterances":[]}}""", // covers 2 s less than was sent
        ).map { it.encodeToByteArray() }) world {
            server.answer(Reply(body = body))
            val id = ask(plaudShape)
            pass()

            val row = ledgerRows().single()
            assertEquals("DONE" to 200, row.state to row.httpStatus)
            assertContentEquals(body, gunzip(assertNotNull(row.responseGz), 1_000_000))
            assertEquals("FAILED" to "API_CHANGED", job(id).let { it.state to it.errorKind }, body.decodeToString())
            assertEquals(listOf(0, 0), listOf(count("transcript_segment"), count("speaker")))
            assertNull(runs.get(id)?.completedAtMs)

            clock.now += DAY
            pass()
            assertEquals(1, server.requests.size, "a paid answer is not asked for again")
        }
    }

    @Test
    fun noWordsCompletes() = world {
        server.answer(Reply(body = """{"metadata":{"duration":2.0},"results":{"channels":[{"alternatives":[{"words":[]}]}],"utterances":[]}}""".encodeToByteArray()))
        val id = ask(plaudShape)
        pass()
        assertEquals("DONE", job(id).state)
        assertNotNull(runs.get(id)?.completedAtMs)
        assertEquals(emptyList(), runs.lines(id))
    }

    @Test
    fun notSafeRefused() = world {
        db.recordingDao().insertIgnore(
            RecordingEntity(
                id = "r", sourceKind = "PLAUD", sourceAccountId = null, sourceKey = "r", title = "Fixture", userTitle = null,
                userTitleHlc = null, recordedAtMs = 1, durationMs = 9_000, audioVariant = "AUDIO", audioSha256 = null,
                duplicateOfId = null, folderId = null, folderHlc = null, sourceUpdatedAtMs = null, sourceSchemaVersion = null,
                sourceMetaJson = null, plaudContentTypes = null, missedListCount = 0, remoteGoneAtMs = null, discoveredAtMs = 1,
            ),
        )
        assertEquals(RequestResult.NotSafe, requests.request("r", "multi"))
        assertEquals(RequestResult.Unknown, requests.request("nobody", "multi"))
        pass()
        assertEquals(listOf(0, 0, 0), listOf(count("transcript"), count("job"), count("provider_request")))
        assertEquals(0, server.requests.size)
    }

    /** The vault rounds a length down to whole ms. A last packet that starts within that lost part is audio all the same. */
    @Test
    fun lastPacketIsNeverLost() = world {
        val ogg = endingAt(96_010) // the last packet starts at 2,000.0 ms and the recording ends at 2,000.2 ms
        server.answer(Reply(body = SPEECH))
        ask(ogg)
        pass()
        assertEquals(wholeUpload(ogg), server.requests.single().sha256)
    }

    /** D-06, #c-05-ledger: an answer that may have been charged goes out once more by itself, then only the user can allow another. */
    @Test
    fun twoSendsWhenTheAnswerIsLost() {
        for ((reply, ledger) in listOf(
            Reply(dropAfterBody = true) to ("LOST" to null),
            Reply(status = 504) to ("FAILED" to 504),
        )) world {
            server.answer(reply)
            val id = ask(plaudShape)
            pass()
            repeat(4) {
                clock.now += DAY
                pass()
            }
            assertEquals(listOf(true, true), server.requests.map { it.complete }, "$ledger")
            val rows = ledgerRows()
            assertEquals(listOf(ledger, ledger), rows.map { it.state to it.httpStatus })
            assertEquals(listOf(null, rows[0].id), rows.map { it.resubmitOfId }, "$ledger")
            assertEquals("BLOCKED" to "MAYBE_CHARGED", job(id).let { it.state to it.errorKind }, "$ledger")
        }
    }

    /**
     * #c-06-http through the real engine: what follows an answer by itself, in exact counts. One send each, but for the two
     * rows that name another number: a 5xx and a status the table does not name go out three times in all.
     */
    @Test
    fun oneSendWhateverTheAnswer() {
        class Row(val reply: Reply, val ledger: String, val status: Int?, val job: String, val error: String, val requests: Int = 1)
        for (r in listOf(
            Row(Reply(status = 503), "FAILED", 503, "FAILED", "HTTP_5XX", requests = 3),
            Row(Reply(status = 400), "FAILED", 400, "FAILED", "REJECTED_AUDIO"),
            Row(Reply(status = 402), "FAILED", 402, "BLOCKED", "NO_CREDIT"),
            Row(Reply(status = 404), "FAILED", 404, "FAILED", "HTTP_4XX", requests = 3),
            Row(Reply(status = 202), "FAILED", 202, "FAILED", "API_CHANGED"),
            Row(Reply(status = 401), "FAILED", 401, "BLOCKED", "AUTH"),
        )) world {
            server.answer(r.reply)
            val id = ask(plaudShape)
            pass()
            repeat(5) {
                clock.now += DAY
                pass()
            }
            assertEquals(r.requests,server.requests.size, "status ${r.status}")
            assertEquals(List(r.requests) { r.ledger to r.status }, ledgerRows().map { it.state to it.httpStatus })
            assertEquals(r.job to r.error, job(id).let { it.state to it.errorKind }, "status ${r.status}")
        }
    }

    /** What was refused before any charge goes out again by itself, at the time the server names. */
    @Test
    fun refusedIsTriedAgain() = world {
        server.answer(Reply(status = 429, retryAfter = "100"), Reply(status = 408), Reply(body = SPEECH))
        val id = ask(plaudShape)
        pass()
        assertEquals(listOf<Any>("QUEUED", 0, clock.now + 100_000), job(id).let { listOf(it.state, it.attempt, it.nextRunAtMs) })
        clock.now += 100_000
        pass()
        assertEquals("QUEUED" to "HTTP_4XX", job(id).let { it.state to it.errorKind })
        clock.now += JobRunner.BASE_BACKOFF_MS
        pass()
        assertEquals("DONE", job(id).state)
        assertEquals(listOf("FAILED" to 429, "FAILED" to 408, "DONE" to 200), ledgerRows().map { it.state to it.httpStatus })
        assertEquals(3, server.requests.size)
    }

    @Test
    fun nothingLeavesWithoutKeyAudioOrLeave() {
        world {
            secrets.remove(SecretKey.DEEPGRAM_KEY)
            val id = ask(plaudShape)
            pass()
            assertEquals("BLOCKED" to "AUTH", job(id).let { it.state to it.errorKind })
            assertEquals(0, count("provider_request") + server.requests.size, "no key, no row")
        }
        world {
            val id = ask(Files.readAllBytes(Paths.get(System.getProperty("markora.fixtures")).resolve("cbr.mp3")))
            pass()
            assertEquals("FAILED" to "VERIFY_FAILED", job(id).let { it.state to it.errorKind }, "the same file fails the same way")
            assertEquals(0, count("provider_request") + server.requests.size)
        }
        world(gate = { false }) {
            val id = ask(plaudShape)
            pass()
            assertEquals(listOf<Any>("WAITING_REMOTE", 0, clock.now + 30_000), job(id).let { listOf(it.state, it.attempt, it.nextRunAtMs) })
            assertEquals(0, count("provider_request") + server.requests.size)
        }
    }

    /** A killed app leaves its row SENT: the audio may be paid, so nobody sends it again, and an answer that is there is used. */
    @Test
    fun whatIsUnderWayOrPaidIsNotSent() = world {
        val id = ask(plaudShape)
        val recording = assertNotNull(runs.get(id)).recordingId
        runs.insertPart(TranscriptChunkEntity(id, 0, spansJson(listOf(Span(SpanRole.CORE, 0, 2_003))), uploadMs = 2_002, payloadKey = "key"))
        val dao = db.providerRequestDao()
        dao.open("q", recording, DEVICE, "deepgram", "key", uploadMs = 2_002, resubmitOfId = null, nowMs = clock.now)
        dao.markSent("q", clock.now)
        pass()
        assertEquals("WAITING_REMOTE" to 0, job(id).let { it.state to it.attempt })

        dao.markDone("q", gzip(SPEECH), null, 200, clock.now)
        clock.now += 30_000
        pass()
        assertEquals("DONE", job(id).state)
        assertEquals(3, runs.lines(id).size)
        assertEquals(1 to 0, count("provider_request") to server.requests.size)
    }

    /** T-03-28-3: a parser quotes what it could not read, so a careless log line would hold a transcript. */
    @Test
    fun logsNoTextKeyOrId() {
        val logged = CopyOnWriteArrayList<String>()
        val savedSink = AppLog.sink
        AppLog.sink = { logged += it }
        try {
            for (body in listOf(SPEECH, "Hello, not JSON".encodeToByteArray())) world {
                server.answer(Reply(body = body))
                val run = ask(plaudShape)
                pass()
                val row = ledgerRows().single()
                for (secret in listOf("Hello", "यह", SENTINEL_KEY, run, row.id, row.recordingId, row.payloadKey, "api.deepgram.com")) {
                    assertEquals(emptyList(), logged.filter { secret in it })
                }
            }
        } finally {
            AppLog.sink = savedSink
        }
        assertEquals(2, logged.count { it.startsWith("stt.lines ") }, "control: both ends were logged: $logged")
        assertEquals(2, logged.count { it.startsWith("stt.part ") })
    }

    /** The stored bytes are a real gzip file, and one that is damaged, cut or larger than allowed is an [IOException]. */
    @Test
    fun storedAnswerIsGzip() {
        for (content in listOf(ByteArray(0), SPEECH, ByteArray(1_000_000) { (it * it).toByte() })) {
            val stored = gzip(content)
            assertContentEquals(content, GZIPInputStream(stored.inputStream()).readBytes())
            assertContentEquals(content, gunzip(stored, content.size.toLong()))
            for (bad in listOf(ByteArray(0), stored.copyOf(stored.size - 9), stored.copyOf().also { it[stored.size - 1]++ }, stored.copyOf().also { it[0]++ })) {
                assertFailsWith<IOException> { gunzip(bad, 2_000_000) }
            }
        }
        assertFailsWith<IOException> { gunzip(gzip(SPEECH), SPEECH.size - 1L) }
    }

    /** The same recording with its last page ending at [granule], so that the length is not a whole number of ms. */
    private fun endingAt(granule: Long): ByteArray {
        val ogg = plaudShape.copyOf()
        val page = OggOpusReader(createTempFile("shape", ".ogg").also { it.writeBytes(ogg) }).use { it.pages.last() }
        val at = page.offset.toInt()
        val end = page.dataOffset.toInt() + page.lacing.sum()
        val view = ByteBuffer.wrap(ogg).order(ByteOrder.LITTLE_ENDIAN)
        view.putLong(at + 6, granule).putInt(at + 22, 0)
        view.putInt(at + 22, OggOpusReader.crc(0, ogg.copyOfRange(at, end)))
        return ogg
    }

    private fun sha256(b: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(b).toHexString()

    private companion object {
        const val DEVICE = "device-1"
        const val DAY = 86_400_000L

        /** In Deepgram's shape: an utterance that mixes two speakers, keys the app does not know, a word without a label. */
        val SPEECH = """
            {"metadata":{"request_id":"dg-1","duration":2.0025,"channels":1,"models":["m"]},
             "results":{"channels":[{"alternatives":[{"transcript":"x","words":[{"word":"hello","start":0.1,"end":0.4}]}]}],
             "utterances":[
              {"start":0.1,"end":1.25,"speaker":0,"id":"u1","words":[
               {"word":"hello","punctuated_word":"Hello,","start":0.1,"end":0.4,"confidence":0.9,"speaker":0},
               {"word":"यह","punctuated_word":"यह","start":0.4,"end":0.7,"speaker":0},
               {"word":"test","punctuated_word":"test","start":0.7,"end":0.9996,"speaker":1},
               {"word":"है","punctuated_word":"है।","start":1.0,"end":1.25,"speaker":1}]},
              {"start":1.3,"end":1.99,"words":[{"word":"Bye","start":1.3,"end":1.99}]}]}}
        """.trimIndent().encodeToByteArray()
    }
}
