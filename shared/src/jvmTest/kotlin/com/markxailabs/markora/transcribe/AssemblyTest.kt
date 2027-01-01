package com.markxailabs.markora.transcribe

import androidx.room3.useReaderConnection
import androidx.room3.useWriterConnection
import com.markxailabs.markora.core.Hlc
import com.markxailabs.markora.db.TranscriptChunkEntity
import com.markxailabs.markora.db.TranscriptEntity
import com.markxailabs.markora.fakes.FakeDeepgram
import com.markxailabs.markora.fakes.FakeDeepgram.Act
import com.markxailabs.markora.fakes.FakeDeepgram.Said
import com.markxailabs.markora.fakes.Killed
import com.markxailabs.markora.fakes.SyntheticOgg
import com.markxailabs.markora.transcript.CORE_MS
import com.markxailabs.markora.transcript.OVERLAP_MS
import com.markxailabs.markora.transcript.PackedWords
import com.markxailabs.markora.transcript.PartWords
import com.markxailabs.markora.transcript.Utterance
import com.markxailabs.markora.transcript.Word
import com.markxailabs.markora.transcript.joinParts
import com.markxailabs.markora.transcript.linesOf
import com.markxailabs.markora.transcript.planNext
import com.markxailabs.markora.transcript.spansJson
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import java.nio.file.Files
import java.nio.file.Paths
import java.util.concurrent.TimeUnit
import kotlin.io.path.createTempDirectory
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/** A word as it is stored, with the row and the number of its speaker. */
internal class Shown(val text: String, val startMs: Long, val endMs: Long, val speakerId: String?, val ordinal: Int?) {
    /** What stays the same in another run or another recording, where the rows have other ids. */
    val facts get() = listOf(text, startMs, endMs, ordinal)
}

/** Every word of a run, in the order of its lines. */
internal suspend fun RunWorld.Launch.shown(run: String): List<Shown> = db.useReaderConnection { c ->
    val sql = "SELECT s.text, s.words, s.speakerId, p.ordinal FROM transcript_segment s LEFT JOIN speaker p ON p.id = s.speakerId WHERE s.transcriptId = '$run' ORDER BY s.idx"
    c.usePrepared(sql) { row ->
        buildList {
            while (row.step()) {
                val text = row.getText(0)
                val speaker = if (row.isNull(2)) null else row.getText(2)
                val ordinal = if (row.isNull(3)) null else row.getLong(3).toInt()
                PackedWords.decode(row.getBlob(1)).forEach { add(Shown(text.substring(it.charStart, it.charEnd), it.startMs, it.endMs, speaker, ordinal)) }
            }
        }
    }
}

/** T-04, T-12, D-08, D-11: the stored answers of many parts become one transcript with one list of people, whole or not at all. */
class AssemblyTest {
    private val dir = createTempDirectory("assembly")
    private val core = CORE_MS
    private val half = CORE_MS / 2

    /** Packets of 60 ms: a third of the bytes of Plaud's. */
    private fun audio(durationMs: Long, seed: Int = 1): ByteArray = Files.readAllBytes(SyntheticOgg.write(dir, durationMs, seed, frame = 2_880))

    /** [run] ended well and shows every word of the script once, in order, where it was said. */
    private suspend fun RunWorld.Launch.assertWhole(run: String, said: List<Said>, why: String = ""): List<Shown> {
        assertEquals("DONE" to null, state(run), why)
        assertNotNull(assertNotNull(runs.get(run)).completedAtMs, why)
        val shown = shown(run)
        assertEquals(said.map { it.text }, shown.map { it.text }, why)
        said.zip(shown).forEach { (word, line) -> assertTrue(line.startMs - word.startMs in -200..200, "$why: ${word.text} moved by ${line.startMs - word.startMs} ms") }
        val starts = runs.lines(run).map { it.startMs }
        assertEquals(starts.sorted(), starts, "$why: the lines never go back")
        return shown
    }

    /** The people of the script, each with the numbers of the rows that got their words. No row may have the words of two. */
    private fun people(said: List<Said>, shown: List<Shown>): Map<Int, Set<Int?>> {
        val who = said.associate { it.text to it.person }
        shown.groupBy { it.speakerId }.forEach { (id, words) -> assertEquals(1, words.map { who[it.text] }.distinct().size, "the words of two people under one name: $id") }
        return shown.groupBy({ who.getValue(it.text) }, { it.ordinal }).mapValues { it.value.toSet() }
    }

    private suspend fun RunWorld.Launch.sql(statement: String) = db.useWriterConnection { c -> c.usePrepared(statement) { it.step() } }

    @Test
    fun fourPartsThreePeople() = with(RunWorld()) {
        val said = FakeDeepgram.talk(3 * core + half) { _, turn -> turn % 3 }
        deepgram.said = said
        launch {
            val recording = import(audio(3 * core + half))
            val run = request(recording)
            pass()
            assertRequests(4)
            assertEquals(4L to 4L, job(run).let { it.progressDone to it.progressTotal })
            assertEquals(mapOf(0 to setOf<Int?>(1), 1 to setOf<Int?>(2), 2 to setOf<Int?>(3)), people(said, assertWhole(run, said)))
            assertEquals(listOf(1, 2, 3), runs.speakers(recording).map { it.ordinal })

            // What was decided is kept with each part: all three numbers of the seam, and whose voice each label is, with the ms.
            val ids = runs.speakers(recording).map { it.id }.toSet()
            runs.parts(run).forEachIndexed { i, part ->
                val stitch = Json.parseToJsonElement(assertNotNull(part.stitch)).jsonObject
                val seam = stitch["seam"] as? JsonObject
                assertEquals(i > 0, seam != null, "part $i")
                seam?.let {
                    assertEquals(setOf("prevEnd", "nextStart", "atMs"), it.keys)
                    assertTrue(it.getValue("atMs").jsonPrimitive.long in i * core - OVERLAP_MS..i * core, "part $i")
                }
                val voices = stitch.getValue("voices").jsonArray.map { it.jsonObject }
                assertEquals(setOf(0, 1, 2), voices.map { it.getValue("label").jsonPrimitive.int }.toSet(), "part $i")
                assertEquals(ids, voices.map { it.getValue("speaker").jsonPrimitive.content }.toSet(), "part $i")
                if (i > 0) voices.forEach { v ->
                    val evidence = v.getValue("evidenceMs").jsonObject.mapValues { it.value.jsonPrimitive.long }
                    assertTrue(evidence.getValue(v.getValue("speaker").jsonPrimitive.content) >= 5_000, "part $i: $evidence")
                }
            }
        }
    }

    @Test
    fun severalPartsEndDone() {
        with(RunWorld()) {
            val said = FakeDeepgram.talk(2 * core + half) { _, turn -> turn % 2 }
            deepgram.said = said
            launch {
                val run = request(import(audio(2 * core + half)))
                pass()
                assertWhole(run, said, "2.5 cores")
                assertRequests(3)
            }
        }
        // The first of two recordings with the same audio is cut shorter after its timeouts; the second takes the plan and the answers.
        for ((timeouts, requests) in listOf(1 to 3, 2 to 4)) with(RunWorld()) {
            val said = FakeDeepgram.talk(core) { _, turn -> turn % 2 }
            deepgram.said = said
            deepgram.next(*Array(timeouts) { Act.Answer(504) })
            launch {
                val first = import(audio(core))
                val run = request(first)
                repeat(3) { pass() }
                if (timeouts == 2) {
                    assertEquals("BLOCKED" to "MAYBE_CHARGED", state(run), "control: only a tap sends it again")
                    this.requests.tryAgainAnyway(run)
                    pass()
                }
                val shown = assertWhole(run, said, "$timeouts timeouts")
                assertRequests(requests)
                assertEquals(2, runs.parts(run).size)

                val copy = request(duplicateOf(first))
                repeat(3) { pass() }
                assertEquals(shown.map { it.facts }, assertWhole(copy, said, "the copy, $timeouts timeouts").map { it.facts })
                assertRequests(requests, "the copy costs nothing")
                assertTrue(shown.first().speakerId != shown(copy).first().speakerId, "people belong to a recording")
            }
        }
    }

    @Test
    fun personWhoFirstSpeaksLate() = with(RunWorld()) {
        val said = FakeDeepgram.talk(3 * core) { at, turn -> if (at < 2 * core + 60_000) turn % 2 else turn % 3 }
        deepgram.said = said
        launch {
            val run = request(import(audio(3 * core)))
            pass()
            assertEquals(mapOf(0 to setOf<Int?>(1), 1 to setOf<Int?>(2), 2 to setOf<Int?>(3)), people(said, assertWhole(run, said)))
        }
    }

    @Test
    fun personSilentInOneOverlap() = with(RunWorld()) {
        val silence = core - OVERLAP_MS - 10_000 until core + 10_000
        val said = FakeDeepgram.talk(3 * core) { at, turn -> if (at in silence) turn % 2 else turn % 3 }
        deepgram.said = said
        launch {
            val recording = import(audio(3 * core))
            val run = request(recording)
            pass()
            assertEquals(mapOf(0 to setOf<Int?>(1), 1 to setOf<Int?>(2), 2 to setOf<Int?>(3, 4)), people(said, assertWhole(run, said)), "shown as two, never as another")
            assertEquals(listOf(1, 2, 3, 4), runs.speakers(recording).map { it.ordinal })
        }
    }

    @Test
    fun emptyPartInTheMiddle() = with(RunWorld()) {
        val said = FakeDeepgram.talk(3 * core) { at, turn -> if (at in core - OVERLAP_MS - 10_000..2 * core) null else turn % 2 }
        deepgram.said = said
        launch {
            val run = request(import(audio(3 * core)))
            pass()
            val people = people(said, assertWhole(run, said))
            assertEquals(mapOf(0 to setOf<Int?>(1), 1 to setOf<Int?>(2)), people.mapValues { (_, numbers) -> numbers.filter { it!! <= 2 }.toSet() })
            assertEquals(3, runs.parts(run).count { it.stitch != null })
            assertRequests(3)
        }
    }

    @Test
    fun everyPartEmpty() = with(RunWorld()) {
        deepgram.said = emptyList()
        launch {
            val recording = import(audio(2 * core))
            val run = request(recording)
            pass()
            assertWhole(run, emptyList())
            assertEquals(0 to 0, runs.lines(run).size to runs.speakers(recording).size)
            assertEquals(run, runs.currentRun(recording)?.id)
            assertRequests(2)
        }
    }

    /** One person talks through the seam without a pause. The lines are those of one answer that heard it all. */
    @Test
    fun lineAcrossTheSeam() = with(RunWorld()) {
        val random = Random(1)
        var at = core - 300_000
        val said = List(1_500) { i ->
            val end = at + random.nextLong(250, 551)
            Said(at, end, 0, if (i % 25 == 24) "w$i." else "w$i").also { at = end + random.nextLong(100) }
        }
        deepgram.said = said
        launch {
            val run = request(import(audio(2 * core)))
            pass()
            assertWhole(run, said)
            val lines = runs.lines(run)
            assertEquals(linesOf(listOf(Utterance(said.map { Word(it.startMs, it.endMs, it.text, 0) }))).map { it.text }, lines.map { it.text })
            val seam = Json.parseToJsonElement(assertNotNull(runs.parts(run).last().stitch)).jsonObject.getValue("seam").jsonObject.getValue("atMs").jsonPrimitive.long
            assertEquals(1, lines.count { it.startMs < seam - 1_000 && it.endMs > seam + 1_000 }, "one line goes over the seam")
        }
    }

    /**
     * The second part hears nothing for 5 s behind the cut of its first overlap, where the first one heard person 2. The lines have
     * these words, and the part says where they stand and which they are. The second world puts the same answers together after a kill.
     */
    @Test
    fun wordsOfOnePartInAPause() {
        val pause = core - 25_000 until core - 20_000
        val said = FakeDeepgram.talk(3 * core) { at, turn -> if (at in core - 32_000..core - 20_000) 1 else turn % 2 }
        val alone = said.filter { it.startMs in pause && it.endMs in pause }
        assertTrue(alone.size > 9 && alone.all { it.person == 1 }, "control: ${alone.size} words of person 2")
        var expected = emptyList<List<Any?>>()
        for (killed in listOf(false, true)) with(RunWorld()) {
            deepgram.said = said
            deepgram.next(Act.Answer(), Act.Answer(before = { deepgram.said = said - alone.toSet() }), Act.Answer(before = { deepgram.said = said }))
            var run = ""
            launch(onWrite = { step, _ -> if (killed && step == RunWrite.LINES) throw Killed("all paid, nothing assembled") }) {
                run = request(import(audio(3 * core)))
                if (killed) assertFailsWith<Killed> { pass() } else pass()
                assertRequests(3)
                assertEquals(!killed, runs.lines(run).isNotEmpty(), "control")
            }
            launch {
                pass()
                assertRequests(3, "put together from what is stored")
                val shown = assertWhole(run, said)
                assertEquals(mapOf(0 to setOf<Int?>(1), 1 to setOf<Int?>(2)), people(said, shown))
                if (killed) assertEquals(expected, shown.map { it.facts }) else expected = shown.map { it.facts }

                val answers = runs.parts(run).map { part ->
                    PartWords(Json.decodeFromString(part.spans), DeepgramAnswer.parse(gunzip(assertNotNull(ledger.answer(part.payloadKey)), DeepgramClient.MAX_ANSWER_BYTES)).utterances)
                }
                val seam = assertNotNull(joinParts(answers).stitches[1].seam)
                assertEquals(alone.map { it.text }, seam.alsoPrev.flatMap { answers[0].words().subList(it.from, it.until) }.map { it.text })
                val kept = runs.parts(run).map { Json.parseToJsonElement(assertNotNull(it.stitch)).jsonObject["seam"] as? JsonObject }
                assertEquals(setOf("prevEnd", "nextStart", "atMs", "alsoPrev"), assertNotNull(kept[1]).keys)
                assertEquals(
                    seam.alsoPrev.map { mapOf("before" to it.before, "from" to it.from, "until" to it.until) },
                    kept[1]?.get("alsoPrev")?.jsonArray?.map { entry -> entry.jsonObject.mapValues { it.value.jsonPrimitive.int } },
                )
                assertEquals(setOf("prevEnd", "nextStart", "atMs"), assertNotNull(kept[2]).keys)
            }
        }
    }

    @Test
    fun wholeOrAbsent() = with(RunWorld()) {
        val said = FakeDeepgram.talk(core + half) { _, turn -> turn % 2 }
        deepgram.said = said
        var run = ""
        suspend fun RunWorld.Launch.assertAbsent(why: String) {
            assertEquals(0 to 0, runs.lines(run).size to runs.speakers(assertNotNull(runs.get(run)).recordingId).size, why)
            assertEquals(0, runs.parts(run).count { it.stitch != null }, why)
            assertNull(assertNotNull(runs.get(run)).completedAtMs, why)
        }
        launch(nextHlc = { throw Killed("all is written but the completion") }) {
            run = request(import(audio(core + half)))
            assertFailsWith<Killed> { pass() }
            assertAbsent("killed")
        }
        for (fault in listOf(
            "BEFORE INSERT ON transcript_segment WHEN NEW.idx = 1", "BEFORE INSERT ON transcript_segment WHEN NEW.idx = 700",
            "BEFORE UPDATE OF stitch ON transcript_chunk WHEN NEW.idx = 1",
        )) launch {
            sql("CREATE TRIGGER test_fault $fault BEGIN SELECT RAISE(ABORT, 'disk full'); END")
            pass()
            assertEquals("QUEUED", state(run).first, "control: the write failed, $fault")
            assertAbsent(fault)
            sql("DROP TRIGGER test_fault")
        }
        launch {
            pass()
            assertWhole(run, said)
            assertTrue(runs.lines(run).size > 700, "control: the second fault had a line to meet")
            assertRequests(2)
        }
    }

    @Test
    fun rebuildNeedsNoNetwork() {
        val said = FakeDeepgram.talk(2 * core + half) { _, turn -> turn % 3 }
        var expected = emptyList<List<Any?>>()
        with(RunWorld()) {
            deepgram.said = said
            launch {
                val run = request(import(audio(2 * core + half)))
                pass()
                expected = assertWhole(run, said).map { it.facts }
            }
        }
        for (refusedBefore in listOf(false, true)) with(RunWorld()) {
            deepgram.said = said
            var run = ""
            launch(onWrite = { step, _ -> if (step == RunWrite.LINES) throw Killed("all paid, nothing assembled") }) {
                run = request(import(audio(2 * core + half)))
                assertFailsWith<Killed> { pass() }
                assertEquals(0, runs.lines(run).size)
            }
            deepgram.next(*Array(9) { Act.Answer(500) }) // switched off
            launch {
                if (refusedBefore) { // as an app that could not join parts left it
                    sql("UPDATE job SET state = 'FAILED', errorKind = 'API_CHANGED' WHERE dedupeKey = '$run'")
                    pass()
                    assertEquals("FAILED" to "API_CHANGED", state(run), "control: only the tap brings it back")
                    requests.retry(run)
                }
                pass()
                assertEquals(expected, assertWhole(run, said).map { it.facts })
                assertRequests(3)
                assertEquals(3, deepgram.uploads.size, "not one upload was begun")
            }
        }
    }

    /**
     * 33 answers of an hour each, 10,500 words and almost 4 MB of JSON as S-4 measured, are put together in a heap that cannot hold
     * three of them, each as its bytes, its text and what was read from it. The process then tries to hold three, to show that.
     * The heap is the smallest, in steps of 1 MB, in which the 33 are put together. Only a lack of memory leads to the next step.
     */
    @Test
    fun onePartInMemory() {
        for (mb in FIRST_HEAP_MB..LAST_HEAP_MB) {
            val log = dir.resolve("heap-$mb.txt").toFile() // not a pipe: reading one would wait for a process that hangs
            val process = ProcessBuilder(
                Paths.get(System.getProperty("java.home"), "bin", "java").toString(), "-Xmx${mb}m", "-XX:+UseSerialGC", "-Djava.awt.headless=true",
                "-Dapple.awt.UIElement=true", "-cp", System.getProperty("java.class.path"), ManyAnswers::class.java.name,
            ).redirectErrorStream(true).redirectOutput(log).start()
            val ended = process.waitFor(120, TimeUnit.SECONDS)
            if (!ended) process.destroyForcibly().waitFor()
            val out = log.readText()
            assertTrue(ended, "no end within 120 s in $mb MB: $out")
            if (process.exitValue() != 0 && "OutOfMemoryError" in out) continue
            assertEquals(0, process.waitFor(), out)
            println(out)
            assertTrue("COMPLETED 33 parts" in out, out)
            println("onePartInMemory: 33 parts fit in $mb MB, ${out.trim().lines().last()}") // before the last check, so a red run names its size too
            assertTrue("three do not fit" in out, out)
            return
        }
        fail("33 parts do not fit in any heap up to $LAST_HEAP_MB MB")
    }

    @Test
    fun secondRunReusesPeople() = with(RunWorld()) {
        val said = FakeDeepgram.talk(core + half) { at, turn -> if (at in 600_000..900_000) null else turn % 3 }
        deepgram.said = said
        launch {
            val recording = import(audio(core + half))
            val first = request(recording)
            pass()
            val before = assertWhole(first, said).associate { it.text to it.speakerId }

            // The second run hears one more person where the first heard nobody.
            var at = 610_000L
            val more = (said + List(100) { Said(at, at + 300, 3, "new$it").also { at += 400 } }).sortedBy { it.startMs }
            deepgram.said = more
            val second = request(recording, "en")
            pass()
            assertRequests(4)
            val after = assertWhole(second, more)
            assertEquals(second, runs.currentRun(recording)?.id)
            assertEquals(before, after.filter { it.text in before }.associate { it.text to it.speakerId }, "the same rows")
            assertEquals(listOf(1, 2, 3, 4), runs.speakers(recording).map { it.ordinal })
            assertEquals(setOf<Int?>(4), after.filter { it.text.startsWith("new") }.map { it.ordinal }.toSet(), "the unknown one has the next number")
        }
    }

    internal companion object {
        /** A range, not one size: how much heap the same work needs differs by platform. 29 MB, measured on the Mac, was too small on CI's Linux. */
        const val FIRST_HEAP_MB = 24
        const val LAST_HEAP_MB = 64
    }
}

/** [AssemblyTest.onePartInMemory] in a process of its own. */
internal object ManyAnswers {
    private const val WORDS = 10_500

    /** One hour as Deepgram sends it: every word twice, once by channel and once by utterance. [word]: the one at a place. */
    internal fun answer(word: (Int) -> String = { "word$it" }): ByteArray {
        fun words(from: Int, to: Int) = (from until to).joinToString(",") { i ->
            val at = i * 0.34
            """{"word":"${word(i)}","start":$at,"end":${at + 0.3},"confidence":0.98765432,"speaker":${i / 40 % 8},"speaker_confidence":0.87654321,"language":"en","punctuated_word":"${word(i).replaceFirstChar(Char::uppercase)},"}"""
        }
        val utterances = (0 until WORDS step 20).joinToString(",") { """{"start":0.1,"end":0.2,"confidence":0.9,"channel":0,"words":[${words(it, minOf(it + 20, WORDS))}]}""" }
        return """{"metadata":{"duration":3600.0},"results":{"channels":[{"alternatives":[{"transcript":"","words":[${words(0, WORDS)}]}]}],"utterances":[$utterances]}}""".encodeToByteArray()
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val world = RunWorld()
        val gz = answer().also { println("answer: ${it.size} bytes") }.let(::gzip)
        world.launch {
            val coreMs = CORE_MS
            db.recordingDao().insertIgnore(RunWorld.recording("r", null))
            runs.insertRun(TranscriptEntity("run", "r", "sha", RunWorld.DEVICE, "deepgram", "nova-3", "multi", "p", 1))
            repeat(33) { i ->
                val spans = planNext(i, i * coreMs, 40 * coreMs, coreMs, emptyList())
                runs.insertPart(TranscriptChunkEntity("run", i, spansJson(spans), spans.sumOf { it.srcEndMs - it.srcStartMs }, "part$i"))
                ledger.open("q$i", "r", "part$i", 1, null)
                ledger.markSent("q$i")
                ledger.markDone("q$i", gz, 200)
            }
            val result = Assembler(db, ledger, world.clock) { Hlc.next(null, world.clock.now, RunWorld.DEVICE) }.assemble("run")
            println("$result ${runs.parts("run").size} parts, ${runs.lines("run").size} lines")
        }
        val held = ArrayList<Any>()
        try {
            repeat(3) {
                val bytes = gunzip(gz, DeepgramClient.MAX_ANSWER_BYTES)
                held.addAll(listOf(bytes, bytes.decodeToString(), DeepgramAnswer.parse(bytes)))
            }
            println("three fit: ${held.size}")
        } catch (_: OutOfMemoryError) {
            held.clear()
            println("three do not fit")
        }
    }
}
