package com.markxailabs.markora.transcribe

import com.markxailabs.markora.fakes.FakeDeepgram
import com.markxailabs.markora.fakes.FakeDeepgram.Act
import com.markxailabs.markora.fakes.FakeDeepgram.Said
import com.markxailabs.markora.fakes.Killed
import com.markxailabs.markora.fakes.SyntheticOgg
import com.markxailabs.markora.transcript.CORE_MS
import com.markxailabs.markora.transcript.OVERLAP_MS
import com.markxailabs.markora.transcript.partsTotal
import java.nio.file.Files
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * D-10, stage 0: the longest recording a Plaud can make goes the whole way for free, before real money is spent on one. The audio
 * is 30 hours of numbered packets without sound; what Deepgram hears in an upload follows from the packets that are in it.
 */
class ThirtyHourTest {
    /** The pass list of D-10 in numbers. Gives the words, for more questions. */
    private suspend fun RunWorld.Launch.assertPasses(run: String, said: List<Said>): List<Shown> {
        assertEquals("DONE" to null, state(run))
        assertNotNull(assertNotNull(runs.get(run)).completedAtMs)
        assertEquals(PARTS, runs.parts(run).size)
        val shown = shown(run)
        assertEquals(said.map { it.text }, shown.map { it.text }, "every word once, in order")

        val lines = runs.lines(run)
        assertEquals(lines.map { it.startMs }.sorted(), lines.map { it.startMs }, "the starts never go back")
        val lastWord = shown.maxOf { it.endMs }
        assertTrue(said.last().endMs - lastWord in -LAST_WORD_WITHIN_MS..LAST_WORD_WITHIN_MS, "the last word ends at $lastWord, the talk at ${said.last().endMs}")

        var heardUntil = 0L
        for (word in shown.sortedBy { it.startMs }) {
            if (word.startMs - heardUntil > MAX_GAP_MS) {
                val missed = said.count { it.startMs > heardUntil + 200 && it.endMs < word.startMs - 200 }
                assertEquals(0, missed, "nothing is shown from $heardUntil to ${word.startMs}, but there was talk")
            }
            heardUntil = maxOf(heardUntil, word.endMs)
        }

        // Each row of a speaker is the person who has most of its time.
        val time = said.zip(shown).groupBy({ it.second.speakerId }, { it.first.person to it.second.endMs - it.second.startMs })
            .mapValues { (_, words) -> words.groupBy({ it.first }, { it.second }).mapValues { it.value.sum() } }
        val right = time.values.sumOf { it.values.max() }.toDouble() / time.values.sumOf { it.values.sum() }
        println("${shown.size} words, ${lines.size} lines, ${time.size} speakers, ${"%.3f".format(right * 100)}% of the time on the right person")
        assertTrue(right >= RIGHT_PERSON, "only $right of the time is on the right person")
        return shown
    }

    @Test
    fun thirtyHoursOnce() = with(RunWorld()) {
        deepgram.said = talk
        launch {
            val recording = import(audio)
            val run = request(recording)
            pass()
            assertPasses(run, talk)
            assertRequests(PARTS)
            assertEquals(List(PARTS) { "DONE" }, history(), "one request for each part")
            assertEquals((1..PEOPLE).toList(), runs.speakers(recording).map { it.ordinal }, "nobody is two people")

            // Control: some cuts found a pause, others had none and stand in the exact middle of the overlap.
            val middles = runs.parts(run).drop(1).count { "\"atMs\":${it.idx * CORE_MS - OVERLAP_MS / 2}}" in assertNotNull(it.stitch) }
            println("thirtyHoursOnce: ${PARTS - 1} seams, $middles of them without a pause")
            assertTrue(middles in 10..PARTS - 10, "$middles of ${PARTS - 1} seams without a pause")
        }
    }

    /**
     * The app dies before and after each of the four writes of a part, eight deaths in each third of the run. Each hits a part of
     * its own: two of them cost a request, and the second loss of one part is the user's to decide, not the ledger's (D-06).
     */
    @Test
    fun killAtEveryState() = with(RunWorld()) {
        deepgram.said = talk
        class Death(val part: Int, val step: RunWrite, val after: Boolean)

        val steps = listOf(RunWrite.PART, RunWrite.UPLOADING, RunWrite.SENT, RunWrite.DONE).flatMap { listOf(it to false, it to true) }
        val deaths = ConcurrentLinkedQueue((0..2).flatMap { third -> steps.mapIndexed { i, (step, after) -> Death(third * PARTS / 3 + 1 + i, step, after) } })
        assertEquals(24, deaths.size)
        val finished = AtomicInteger()
        var run = ""
        while (deaths.isNotEmpty()) {
            val death = deaths.peek()
            var dead = false
            launch(onWrite = { step, after ->
                if (dead) throw Killed("a dead process writes no more")
                val part = if (step == RunWrite.DONE && after) finished.getAndIncrement() else finished.get()
                if (part == death.part && step == death.step && after == death.after) {
                    dead = true
                    throw Killed("part $part, $step")
                }
            }) {
                if (run == "") run = request(import(audio))
                assertFailsWith<Killed>("part ${death.part}, ${death.step}, after: ${death.after}") { pass() }
            }
            deaths.remove()
        }
        launch {
            pass()
            assertPasses(run, talk)
            val sent = rows().filter { it.sentAtMs != null }
            val again = sent.filter { it.resubmitOfId != null }
            println("killAtEveryState: ${sent.size} rows sent, ${again.size} of them again, ${deepgram.requests} at Deepgram")
            // After SENT and before DONE nobody knows whether Deepgram has the part, so it goes out again, once.
            assertEquals(PARTS + 2 * 3, sent.size)
            assertEquals(2 * 3, again.size, "each of them names the one it repeats")
            assertEquals(sent.filter { it.state == "LOST" }.map { it.id }.toSet(), again.map { it.resubmitOfId }.toSet())
            // Killed between the SENT commit and the last block: a row, but no request (#c-05-ledger).
            assertEquals(sent.size - 3, deepgram.requests)
            assertEquals(PARTS, sent.count { it.state == "DONE" })
            assertEquals(PARTS, sent.map { it.payloadKey }.distinct().size)
        }
    }

    @Test
    fun quietHour() = with(RunWorld()) {
        val quiet = PARTS / 2
        val talk = FakeDeepgram.talk(LENGTH_MS) { at, turn -> if (at in quiet * CORE_MS - OVERLAP_MS - 10_000..(quiet + 1) * CORE_MS) null else turn % PEOPLE }
        deepgram.said = talk
        launch {
            val run = request(import(audio))
            pass()
            assertPasses(run, talk)
            assertRequests(PARTS)
            assertEquals(1, runs.parts(run).count { assertNotNull(it.stitch).endsWith("\"voices\":[]}") }, "control: nobody spoke in one part")
        }
    }

    @Test
    fun sameResultTwice() {
        val results = List(2) { i ->
            with(RunWorld()) {
                deepgram.said = talk
                // In the second one every request gets other numbers for the people: a refused one comes first.
                if (i == 1) deepgram.next(Act.Answer(500))
                var result = emptyList<List<Any?>>()
                launch {
                    val run = request(import(audio))
                    repeat(2) { pass() }
                    assertRequests(PARTS + i)
                    result = runs.lines(run).map { listOf(it.idx, it.startMs, it.endMs, it.text) } + shown(run).map { it.facts }
                }
                result
            }
        }
        assertTrue(results[0].size > talk.size, "control")
        assertEquals(results[0], results[1])
    }

    private companion object {
        const val LENGTH_MS = 108_000_000L
        const val PEOPLE = 8
        const val LAST_WORD_WITHIN_MS = 5_000L
        const val MAX_GAP_MS = 2_000L
        const val RIGHT_PERSON = 0.95

        /** 33 with 55 minutes of new audio in each, 60 with 30. */
        val PARTS = partsTotal(0, LENGTH_MS, CORE_MS).also { check(it == if (CORE_MS == 3_300_000L) 33 else 60) }

        /** Packets of 60 ms and 10 bytes: about 20 MB. */
        val audio: ByteArray by lazy { Files.readAllBytes(SyntheticOgg.write(createTempDirectory("thirty-hours"), LENGTH_MS, frame = 2_880)) }
        val talk: List<Said> by lazy { FakeDeepgram.talk(LENGTH_MS) { _, turn -> turn % PEOPLE } }
    }
}
