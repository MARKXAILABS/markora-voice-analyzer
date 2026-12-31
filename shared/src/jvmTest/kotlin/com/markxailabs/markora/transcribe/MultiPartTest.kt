package com.markxailabs.markora.transcribe

import androidx.room3.useWriterConnection
import com.markxailabs.markora.app.AppGraph
import com.markxailabs.markora.app.LocalPrefs
import com.markxailabs.markora.app.PlatformServices
import com.markxailabs.markora.app.PrefKey
import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.db.TranscriptChunkEntity
import com.markxailabs.markora.fakes.FakeDeepgram
import com.markxailabs.markora.fakes.FakeDeepgram.Act
import com.markxailabs.markora.fakes.FakeNet
import com.markxailabs.markora.fakes.FakePlaud
import com.markxailabs.markora.fakes.FakeS3
import com.markxailabs.markora.fakes.JvmTestPlatform
import com.markxailabs.markora.fakes.Killed
import com.markxailabs.markora.fakes.SyntheticOgg
import com.markxailabs.markora.transcript.CORE_MS
import com.markxailabs.markora.transcript.MAX_SAMPLES
import com.markxailabs.markora.transcript.MIN_LAST_CORE_MS
import com.markxailabs.markora.transcript.OVERLAP_MS
import com.markxailabs.markora.transcript.PartWords
import com.markxailabs.markora.transcript.Span
import com.markxailabs.markora.transcript.SpanRole
import com.markxailabs.markora.transcript.SttParams
import com.markxailabs.markora.transcript.SttPrice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Paths
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * D-07, T-03-11-2: a long recording goes up part by part, a finished part is never paid for again, and a part that took
 * Deepgram too long is planned once more with half its length. Every length comes from [CORE_MS], so each count is the same
 * at both core lengths. How a run of several parts ends once all are answered is 03-13's `severalPartsEndDone`, not this class's.
 */
class MultiPartTest {
    private val dir = createTempDirectory("multi-part")
    private val core = CORE_MS
    private val half = CORE_MS / 2
    private val quarter = CORE_MS / 4

    private fun audio(durationMs: Long, seed: Int = 1): ByteArray = Files.readAllBytes(SyntheticOgg.write(dir, durationMs, seed))

    private fun RunWorld.next(vararg statuses: Int) = deepgram.next(*statuses.map { Act.Answer(it) }.toTypedArray())

    private fun TranscriptChunkEntity.spans(): List<Span> = Json.decodeFromString(spans)

    /** The new audio of each part, which must follow on without a gap from 0. */
    private suspend fun RunWorld.Launch.cores(run: String): List<Long> {
        var at = 0L
        return runs.parts(run).mapIndexed { i, part ->
            val spans = part.spans()
            assertEquals(i, part.idx)
            assertEquals(if (i == 0) listOf() else listOf(Span(SpanRole.OVERLAP, maxOf(0, at - OVERLAP_MS), at)), spans.dropLast(1), "part $i")
            assertEquals(SpanRole.CORE to at, spans.last().let { it.role to it.srcStartMs }, "part $i follows on")
            assertEquals(spans.sumOf { it.srcEndMs - it.srcStartMs }, part.uploadMs, "part $i")
            at = spans.last().srcEndMs
            spans.last().let { it.srcEndMs - it.srcStartMs }
        }
    }

    private suspend fun RunWorld.Launch.progress(run: String) = job(run).let { it.progressDone to it.progressTotal }

    /** Each part has a paid answer, and nothing was sent for a key that is no part's but the ones that timed out. */
    private suspend fun RunWorld.Launch.assertAllAnswered(run: String) {
        val paid = rows().filter { it.state == "DONE" }.map { it.payloadKey }
        assertEquals(emptyList(), runs.parts(run).map { it.payloadKey } - paid.toSet(), "parts without an answer")
        assertEquals(paid.distinct(), paid, "no part was answered twice")
    }

    @Test
    fun threePartsInOrder() = with(RunWorld()) {
        val seen = CopyOnWriteArrayList<List<Any?>>()
        launch {
            val run = request(import(audio(2 * core + half)))
            deepgram.next(*Array(3) { Act.Answer(before = { seen += listOf(progress(run), runs.parts(run).size, history()) }) })
            pass()
            assertEquals(
                listOf<List<Any?>>(
                    listOf(0L to 3L, 1, listOf("SENT")),
                    listOf(1L to 3L, 2, listOf("DONE", "SENT")),
                    listOf(2L to 3L, 3, listOf("DONE", "DONE", "SENT")),
                ),
                seen.toList(), "at each request: the progress, the parts that have their row, the requests",
            )
            assertRequests(3)
            assertEquals(3L to 3L, progress(run))
            assertEquals(listOf(core, core, half), cores(run))
            assertEquals(runs.parts(run).map { it.payloadKey to it.uploadMs }, rows().map { it.payloadKey to it.uploadMs }, "sent in this order")
            assertEquals(3, deepgram.uploads.map { it.sha256 }.distinct().size)
            assertAllAnswered(run)
        }
    }

    @Test
    fun killBetweenParts() = with(RunWorld()) {
        var run = ""
        launch(onWrite = { step, after -> if (step == RunWrite.DONE && after) throw Killed("part 1 is stored") }) {
            run = request(import(audio(2 * core + half)))
            assertFailsWith<Killed> { pass() }
            assertRequests(1)
        }
        launch {
            assertEquals(listOf("DONE"), history())
            pass()
            assertRequests(3)
            assertEquals(listOf("DONE", "DONE", "DONE"), history())
            assertEquals(listOf(core, core, half), cores(run))
            assertAllAnswered(run)
        }
    }

    @Test
    fun gateBetweenParts() = with(RunWorld()) {
        val allowed = AtomicInteger(1)
        val asked = CopyOnWriteArrayList<Long>()
        launch(gate = { asked += it; allowed.getAndDecrement() > 0 }) {
            val run = request(import(audio(2 * core + half)))
            pass()
            assertRequests(1)
            assertEquals(listOf<Any?>("WAITING_REMOTE", 0, clock.now + 30_000), job(run).let { listOf(it.state, it.attempt, it.nextRunAtMs) })
            assertEquals(listOf("DONE"), history(), "part 1 is kept, and no row stands for a part that did not start")
            assertEquals(1L to 3L, progress(run))

            allowed.set(2)
            pass()
            assertRequests(3)
            assertEquals(listOf(core, core + OVERLAP_MS, core + OVERLAP_MS, half + OVERLAP_MS), asked.toList(), "asked with what would be sent")
            assertAllAnswered(run)
        }
    }

    @Test
    fun timeoutReplansOnce() = with(RunWorld()) {
        next(200, 504)
        launch {
            val recording = import(audio(3 * core))
            val run = request(recording)
            pass()
            assertEquals(listOf<Any?>("QUEUED", "HTTP_5XX"), job(run).let { listOf(it.state, it.errorKind) })
            assertEquals(1L to 3L, progress(run))
            assertEquals(listOf(core, core), cores(run))
            val before = runs.parts(run)[1]

            val atHalf = CopyOnWriteArrayList<Any>()
            deepgram.next(Act.Answer(before = { atHalf += progress(run) }))
            pass()
            assertRequests(5)
            assertEquals(listOf(core, half, core, half), cores(run))
            assertEquals(listOf<Any>(1L to 4L), atHalf.toList(), "the total grows with the re-plan, not after it")
            assertEquals(4L to 4L, progress(run))
            assertEquals(listOf("DONE", "FAILED504", "DONE(re 1)", "DONE", "DONE"), history())
            val replanned = rows()[2]
            assertEquals(listOf(recording, runs.parts(run)[1].payloadKey, half + OVERLAP_MS), listOf(replanned.recordingId, replanned.payloadKey, replanned.uploadMs))
            assertNotEquals(before.payloadKey, replanned.payloadKey)
            assertAllAnswered(run)
        }
    }

    @Test
    fun timeoutOfAShortLastPart() = with(RunWorld()) {
        next(200, 200, 504)
        launch {
            val run = request(import(audio(2 * core + half)))
            pass()
            assertEquals(2L to 3L, progress(run))
            pass()
            assertRequests(5)
            assertEquals(listOf(core, core, quarter, half - quarter), cores(run))
            assertEquals(4L to 4L, progress(run))
            assertEquals(listOf("DONE", "DONE", "FAILED504", "DONE(re 2)", "DONE"), history())
            assertAllAnswered(run)
        }
    }

    @Test
    fun timeoutTwiceAsks() = with(RunWorld()) {
        next(504, 504)
        var run = ""
        launch {
            run = request(import(audio(core)))
            repeat(2) { pass() }
            assertRequests(2)
            assertEquals(listOf(half), cores(run))
        }
        repeat(3) {
            launch {
                repeat(3) { pass() }
                assertRequests(2, "relaunch $it")
                assertEquals("BLOCKED" to "MAYBE_CHARGED", state(run))
            }
        }
        launch {
            requests.tryAgainAnyway(run)
            pass()
            assertRequests(4)
            assertEquals(listOf(quarter, core - quarter), cores(run))
            assertEquals(listOf("FAILED504", "FAILED504(re 0)", "DONE(re 1)", "DONE"), history())
            assertAllAnswered(run)
        }
    }

    /** The plan and the row that allows it are one fact: a new plan without a link would be a third send that nobody counts. */
    @Test
    fun killInsideReplan() {
        val plans = LinkedHashSet<String>()
        for (at in listOf(RunWrite.UPLOADING to false, RunWrite.PART to true, RunWrite.UPLOADING to true)) with(RunWorld()) {
            next(504)
            var run = ""
            launch {
                run = request(import(audio(core)))
                pass()
                assertRequests(1)
            }
            launch(onWrite = { step, after -> if (step to after == at) throw Killed("$at") }) {
                assertFailsWith<Killed> { pass() }
            }
            launch {
                val key = runs.parts(run).single().payloadKey
                plans += when (cores(run)) {
                    listOf(core) -> "old".also { assertEquals(listOf("FAILED504"), history(), "$at") }
                    listOf(half) -> "new".also {
                        assertEquals(listOf("FAILED504", "FAILED(re 0)"), history(), "$at")
                        assertEquals(key, rows().last().payloadKey, "$at")
                    }
                    else -> throw AssertionError("$at: ${cores(run)}")
                }
                pass()
                assertRequests(3, "$at")
                assertEquals(listOf(half, half), cores(run), "$at")
                assertAllAnswered(run)
            }
        }
        assertEquals(setOf("old", "new"), plans, "control: both sides of the commit")
    }

    private suspend fun RunWorld.Launch.assertSameParts(first: String, second: String) {
        assertEquals(runs.parts(first).map { listOf(it.idx, it.spans, it.uploadMs, it.payloadKey) }, runs.parts(second).map { listOf(it.idx, it.spans, it.uploadMs, it.payloadKey) })
        assertEquals(progress(first), progress(second))
        assertAllAnswered(second)
    }

    @Test
    fun duplicateFollowsTheReplan() {
        // It starts when everything of the first is answered.
        with(RunWorld()) {
            next(504)
            launch {
                val recording = import(audio(core))
                val first = request(recording)
                repeat(2) { pass() }
                assertRequests(3)
                val copy = duplicateOf(recording)
                val second = request(copy)
                pass()
                assertRequests(3, "the second recording sends nothing")
                assertSameParts(first, second)
                val cost = rows().groupBy({ it.recordingId }, { it.costMicroUsd ?: 0 }).mapValues { it.value.sum() }
                assertEquals(mapOf(recording to listOf(core, half, half + OVERLAP_MS).sumOf { SttPrice.microUsd(it, "multi") }), cost, "and costs nothing")
            }
        }
        // It starts while the half part is on its way.
        with(RunWorld()) {
            next(504)
            val answer = CompletableDeferred<Unit>()
            launch {
                val recording = import(audio(core))
                val first = request(recording)
                pass()
                deepgram.next(Act.Answer(before = { answer.await() }))
                clock.now += 3_600_000
                val pass = CoroutineScope(Dispatchers.Default).async { runner.runDue() }
                RunWorld.eventually("the half part") { deepgram.requests == 2 }
                val second = request(duplicateOf(recording))
                runner.runDue()
                assertEquals("WAITING_REMOTE" to 0, job(second).let { it.state to it.attempt })
                assertRequests(2)
                answer.complete(Unit)
                pass.await()
                pass()
                assertRequests(3)
                assertSameParts(first, second)
            }
        }
        // It starts while the first one waits for the tap, and one tap is enough for both.
        with(RunWorld()) {
            next(504, 504)
            launch {
                val recording = import(audio(core))
                val first = request(recording)
                repeat(3) { pass() }
                val second = request(duplicateOf(recording))
                repeat(3) { pass() }
                assertRequests(2)
                assertEquals(List(2) { "BLOCKED" to "MAYBE_CHARGED" }, listOf(first, second).map { state(it) })
                requests.tryAgainAnyway(second)
                pass()
                assertRequests(4)
                requests.tryAgainAnyway(first)
                pass()
                assertRequests(4, "the first follows the second now")
                assertSameParts(first, second)
            }
        }
        // It starts when the first one is through after two timeouts: two links to follow.
        with(RunWorld()) {
            next(504, 504)
            launch {
                val recording = import(audio(core))
                val first = request(recording)
                repeat(3) { pass() }
                requests.tryAgainAnyway(first)
                pass()
                assertRequests(4)
                val old = rows().first().payloadKey
                assertEquals(SendDecision.Replanned(runs.parts(first).first().payloadKey), ledger.decide(old))
                val second = request(duplicateOf(recording))
                pass()
                assertRequests(4)
                assertSameParts(first, second)
                assertEquals(listOf(quarter, core - quarter), cores(second))
            }
        }
    }

    /** #c-06-http: what a run asks for was decided when the user asked. The settings of today do not reach into it. */
    @Test
    fun paramsComeFromTheRun() = with(RunWorld()) {
        next(200, 503, 504)
        launch {
            val recording = import(audio(2 * core + half))
            val run = request(recording)
            val stored = SttParams.query("multi") + "&zz=1"
            db.useWriterConnection { c -> c.usePrepared("UPDATE transcript SET params = '$stored' WHERE id = '$run'") { it.step() } }
            repeat(3) { pass() }
            assertRequests(5)
            assertEquals(listOf(core, half, core), cores(run))
            assertEquals(listOf("DONE", "FAILED503", "FAILED504", "DONE(re 2)", "DONE"), history())
            assertEquals(rows().map { "$stored&tag=${it.id}" }, deepgram.uploads.map { it.query })

            val sha = assertNotNull(runs.get(run)).audioSha256
            val timedOut = listOf(Span(SpanRole.OVERLAP, core - OVERLAP_MS, core), Span(SpanRole.CORE, core, 2 * core))
            val keys = runs.parts(run).map { payloadKey(sha, it.spans(), stored) }
            assertEquals(keys, runs.parts(run).map { it.payloadKey })
            val long = payloadKey(sha, timedOut, stored)
            assertEquals(listOf(keys[0], long, long, keys[1], keys[2]), rows().map { it.payloadKey })
        }
    }

    @Test
    fun onePartAtATime() = with(RunWorld()) {
        val inFlight = CopyOnWriteArrayList<Map<String, Int>>()
        launch {
            val recordings = listOf(1, 2).map { import(audio(2 * core + half, seed = it)) }
            val asked = recordings.map { request(it) }
            deepgram.next(
                *Array(6) { n ->
                    Act.Answer(before = {
                        if (n < 2) RunWorld.eventually("both recordings are on their way") { deepgram.requests >= 2 }
                        inFlight += rows().filter { it.state in setOf("UPLOADING", "SENT") }.groupingBy { it.recordingId }.eachCount()
                    })
                },
            )
            pass()
            assertRequests(6)
            for (run in asked) assertAllAnswered(run)
            assertEquals(6, inFlight.size)
            assertTrue(inFlight.any { it.size == 2 }, "control: side by side, $inFlight")
            assertTrue(inFlight.all { counts -> counts.values.all { it == 1 } }, "$inFlight")
        }
    }

    /** #c-07-lane: failures from before a part that was finished no longer count. */
    @Test
    fun aFinishedPartRestartsTheAttempts() = with(RunWorld()) {
        next(408, 408, 408, 200, 408, 408)
        launch {
            val run = request(import(audio(2 * core + half)))
            assertEquals(listOf(1, 2, 3, 1, 2), List(5) { pass(); job(run).attempt })
            assertEquals(1L to 3L, progress(run))
        }
    }

    /** It is Opus, so it does not go up as it is; and it cannot be cut, because it has more channels than the reader knows. */
    @Test
    fun opusThatCannotBeReadSendsNothing() = with(RunWorld()) {
        launch {
            val run = request(import(SyntheticOgg.unreadable(audio(10_000))))
            repeat(2) { pass() }
            assertEquals("FAILED" to "VERIFY_FAILED", state(run))
            assertEquals(0 to 0, deepgram.uploads.size to rows().size)
        }
    }

    /**
     * S-3 (D-08): voice samples missed the bar, so no part is sent with one, although each overlap here lacks twelve of the thirteen
     * voices. The role itself stays in the span format, because stored plans and payload keys name it.
     */
    @Test
    fun noSamplesAreSent() = with(RunWorld()) {
        val length = 4 * core + half
        deepgram.said = FakeDeepgram.talk(length) { at, _ -> if (at % core > core - OVERLAP_MS - 10_000) 0 else (at / 30_000 % 12).toInt() + 1 }
        launch {
            val run = request(import(Files.readAllBytes(SyntheticOgg.write(dir, length, frame = 2_880))))
            pass()
            assertEquals("DONE" to null, state(run))
            assertRequests(5)
            assertEquals(
                listOf(listOf(SpanRole.CORE)) + List(4) { listOf(SpanRole.OVERLAP, SpanRole.CORE) },
                runs.parts(run).map { part -> part.spans().map { it.role } },
            )
            assertEquals(listOf(core, core, core, core, half), cores(run))
        }
    }

    /** D-08: the clips tell who is who and are never read as text. Twelve of them, the overlap and a full core are 60 minutes. */
    @Test
    fun samplesNeverShown() = with(RunWorld()) {
        val length = 3 * core + MIN_LAST_CORE_MS / 2 // a joined last part
        // Person 0 alone has the word in the overlaps; twelve others take turns of half a minute.
        val said = FakeDeepgram.talk(length) { at, _ -> if (at % core > core - OVERLAP_MS - 10_000) 0 else (at / 30_000 % 12).toInt() + 1 }
        deepgram.said = said
        launch(voiceSamples = true) {
            val run = request(import(Files.readAllBytes(SyntheticOgg.write(dir, length, frame = 2_880))))
            pass()
            assertEquals("DONE" to null, state(run))
            assertRequests(3)
            val parts = runs.parts(run)
            assertEquals(
                listOf(emptyList(), List(MAX_SAMPLES) { SpanRole.SAMPLE } + SpanRole.OVERLAP, List(MAX_SAMPLES) { SpanRole.SAMPLE } + SpanRole.OVERLAP),
                parts.map { part -> part.spans().map { it.role } - SpanRole.CORE },
            )
            assertEquals(parts[1].spans().filter { it.role == SpanRole.SAMPLE }, parts[2].spans().filter { it.role == SpanRole.SAMPLE }, "chosen once")
            assertEquals(3_600_000, parts[1].uploadMs)
            assertTrue(parts[2].uploadMs in 3_600_001..3_900_000, "${parts[2].uploadMs}")
            for (part in parts.drop(1)) {
                val answer = DeepgramAnswer.parse(gunzip(assertNotNull(ledger.answer(part.payloadKey)), DeepgramClient.MAX_ANSWER_BYTES))
                assertTrue(PartWords(part.spans(), answer.utterances).sampleWords > 200, "control: the answer holds the words of the samples")
            }

            val shown = shown(run)
            assertEquals(said.map { it.text }, shown.map { it.text }, "every word once, and no word of a sample")
            val people = said.zip(shown).groupBy({ it.first.person }, { it.second.ordinal }).mapValues { it.value.toSet() }
            assertEquals(List(13) { 1 }, people.values.map { it.size }, "with the clips nobody gets a second number: $people")
        }
    }

    /**
     * The switch goes from [AppGraph.create] to the plan. Part 1 is answered here against the fake; then the graph that the hosts
     * get opens the same folder. It has the real engine, but no key and a gate that says no, so it plans part 2 and sends nothing.
     */
    @Test
    fun switchReachesTheJob() {
        suspend fun rolesOfPart2(create: (PlatformServices, CoroutineScope, Clock, PartGate) -> AppGraph): List<SpanRole> {
            val world = RunWorld()
            var run = ""
            world.deepgram.said = FakeDeepgram.talk(core + half) { at, _ -> if (at < core - OVERLAP_MS - 60_000) 1 else 0 }
            withContext(Dispatchers.IO) {
                world.launch(onWrite = { step, after -> if (step == RunWrite.DONE && after) throw Killed("part 1 is stored") }) {
                    run = request(import(Files.readAllBytes(SyntheticOgg.write(dir, core + half, frame = 2_880))))
                    assertFailsWith<Killed> { pass() }
                    assertEquals(1, runs.parts(run).size)
                }
            }
            LocalPrefs(world.dir)[PrefKey.DEVICE_ID] = RunWorld.DEVICE // the ledger's rows are those of one device
            world.clock.now += 86_400_000
            val asked = AtomicInteger()
            val net = FakeS3().let { FakeNet(FakePlaud(bearer = "unused", s3Host = it.host), it) }
            val platform = object : PlatformServices by JvmTestPlatform(net, "unused", world.clock.now, grant = false) {
                override val dataDir = world.dir
            }
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val graph = create(platform, scope, world.clock, PartGate { asked.incrementAndGet(); false })
            try {
                graph.wakeTranscribe()
                RunWorld.eventually("the gate") { asked.get() > 0 }
                assertEquals(1, world.deepgram.requests)
                return graph.db.transcriptDao().parts(run).last().also { assertEquals(1, it.idx) }.spans().map { it.role }
            } finally {
                scope.coroutineContext[Job]!!.cancelAndJoin()
                graph.db.close()
            }
        }
        runBlocking {
            assertEquals(listOf(SpanRole.OVERLAP, SpanRole.CORE), rolesOfPart2 { p, s, c, g -> AppGraph.create(p, s, c, g) }, "off unless asked for")
            assertEquals(listOf(SpanRole.SAMPLE, SpanRole.OVERLAP, SpanRole.CORE), rolesOfPart2 { p, s, c, g -> AppGraph.create(p, s, c, g, voiceSamples = true) })
        }
    }

    @Test
    fun otherFormatsGoWhole() {
        val silence = """{"metadata":{"duration":5.0},"results":{"utterances":[]}}""".encodeToByteArray()
        val fixtures = Paths.get(System.getProperty("markora.fixtures"))
        for ((name, type) in listOf("cbr.mp3" to "audio/mpeg", "aac.m4a" to "audio/mp4", "s16.wav" to "audio/wav", "vorbis.ogg" to "audio/ogg")) {
            val file = Files.readAllBytes(fixtures.resolve(name))
            val sent = MessageDigest.getInstance("SHA-256").digest(file).toHexString() to type
            with(RunWorld()) {
                deepgram.next(Act.Answer(body = silence))
                launch {
                    val run = request(import(file)) // the importer's check gives every file a length of 5 s
                    pass()
                    assertRequests(1, name)
                    assertEquals(sent, deepgram.uploads.single().let { it.sha256 to it.contentType }, name)
                    assertEquals(listOf(Span(SpanRole.CORE, 0, 5_000)), runs.parts(run).single().spans(), name)
                    assertEquals("DONE" to null, state(run), name)
                    assertEquals(1L to 1L, progress(run), name)
                }
            }
            // It cannot be cut here, so after a timeout it goes out once more as it is, and then the user is asked.
            with(RunWorld()) {
                next(504, 504, 504)
                var run = ""
                launch {
                    run = request(import(file))
                    repeat(4) { pass() }
                    assertRequests(2, name)
                }
                launch {
                    pass()
                    assertRequests(2, name)
                    assertEquals("BLOCKED" to "MAYBE_CHARGED", state(run), name)
                    assertEquals(listOf("FAILED504", "FAILED504(re 0)"), history(), name)
                    assertEquals(listOf(sent, sent), deepgram.uploads.map { it.sha256 to it.contentType }, name)
                    assertEquals(1, rows().map { it.payloadKey }.distinct().size, name)
                }
            }
        }
        // Nobody knows how long it is: the longest it may be is planned, and the answer is not measured against that.
        with(RunWorld()) {
            deepgram.next(Act.Answer(body = silence))
            launch {
                val recording = import(Files.readAllBytes(fixtures.resolve("cbr.mp3")))
                db.useWriterConnection { c -> c.usePrepared("UPDATE audio_blob SET durationMs = NULL") { it.step() } }
                val run = request(recording)
                pass()
                assertEquals(listOf(Span(SpanRole.CORE, 0, 5_400_000)), runs.parts(run).single().spans())
                assertEquals("DONE" to null, state(run))
                assertRequests(1)
            }
        }
    }
}
