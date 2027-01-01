package com.markxailabs.markora.transcribe

import androidx.room3.useReaderConnection
import androidx.room3.useWriterConnection
import com.markxailabs.markora.app.TranscriptController
import com.markxailabs.markora.app.TranscriptEdits
import com.markxailabs.markora.core.Hlc
import com.markxailabs.markora.core.HlcStamps
import com.markxailabs.markora.db.openVaultDatabase
import com.markxailabs.markora.fakes.FakeDeepgram
import com.markxailabs.markora.fakes.FakeDeepgram.Act
import com.markxailabs.markora.fakes.FakeDeepgram.Said
import com.markxailabs.markora.fakes.Killed
import com.markxailabs.markora.fakes.SyntheticOgg
import com.markxailabs.markora.ui.transcript.EditResult
import com.markxailabs.markora.ui.transcript.TranscriptUi
import com.markxailabs.markora.ui.transcript.TranscriptUpdated
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** T-11, STT-06, D-12: whichever run of a recording is the current one, it shows the user's edits and names of today. */
class RerunEditsTest {
    private val dir = createTempDirectory("rerun")

    private fun audio(durationMs: Long = LENGTH_MS): ByteArray = Files.readAllBytes(SyntheticOgg.write(dir, durationMs, frame = 2_880))

    /** What two runs hear of the same four minutes of three people. */
    private val first = FakeDeepgram.talk(LENGTH_MS) { _, turn -> turn % 3 }

    /** The second hears nothing of these, so it has a pause there, and its utterances end elsewhere. */
    private val unheard = first.indices.filter { it % 50 in 20..23 }.toSet()
    private val second = first.mapIndexed { i, w -> Said(w.startMs + 30, w.endMs + 30, (w.person + 1) % 3, if (i % 4 == 0) "x$i" else w.text) }
        .filterIndexed { i, _ -> i !in unheard }

    /** The words the user corrects: four that the second run has too, four that it has otherwise, four that it does not have. */
    private val corrected = listOf(5, 55, 105, 155, 8, 108, 208, 308, 21, 71, 121, 171)

    /** What the second run shows with the edits in it. */
    private fun expected(edits: Map<Int, String>): List<String> =
        first.indices.mapNotNull { i -> edits[i] ?: if (i in unheard) null else if (i % 4 == 0) "x$i" else first[i].text }

    private suspend fun RunWorld.Launch.select(sql: String): List<String> = db.useReaderConnection { c ->
        c.usePrepared(sql) { st -> buildList { while (st.step()) add((0 until st.getColumnCount()).joinToString("|") { if (st.isNull(it)) "-" else st.getText(it) }) } }
    }

    private suspend fun RunWorld.Launch.sql(statement: String) = db.useWriterConnection { c -> c.usePrepared(statement) { it.step() } }

    /** Every column of the lines of a run. */
    private suspend fun RunWorld.Launch.rowsOf(run: String) = select(
        """SELECT id, idx, startMs, endMs, speakerId, text, hex(words), machineText, CASE WHEN machineWords IS NOT NULL THEN hex(machineWords) END
           FROM transcript_segment WHERE transcriptId = '$run' ORDER BY idx""",
    )

    private suspend fun RunWorld.Launch.shownBytes(run: String) = select("SELECT text, hex(words) FROM transcript_segment WHERE transcriptId = '$run' ORDER BY idx")

    private suspend fun RunWorld.Launch.machineBytes(run: String) =
        select("SELECT COALESCE(machineText, text), hex(COALESCE(machineWords, words)) FROM transcript_segment WHERE transcriptId = '$run' ORDER BY idx")

    private suspend fun RunWorld.Launch.inForce(recording: String) = runs.edits(recording).filter { it.revokedHlc == null }

    /** The texts and starts of the lines. */
    private suspend fun RunWorld.Launch.linesAt(run: String) = runs.lines(run).map { it.startMs to it.text }

    private fun RunWorld.Launch.acts(world: RunWorld) = TranscriptEdits(db, HlcStamps(world.clock, RunWorld.DEVICE, runs::greatestHlc)::next)

    private fun done(result: EditResult) = assertIs<EditResult.Done>(result)

    /** The user corrects one word of the current run. */
    private suspend fun RunWorld.Launch.correct(world: RunWorld, recording: String, word: String, by: String): EditResult.Done {
        world.clock.now += 1_000
        val line = runs.lines(assertNotNull(runs.currentRun(recording)).id).single { word in it.text.split(' ') }
        return done(acts(world).save(line.id, line.text.split(' ').joinToString(" ") { if (it == word) by else it }))
    }

    /** Names the three people of [first] after the run that is the current one. */
    private suspend fun RunWorld.Launch.nameAll(world: RunWorld, run: String) {
        val speakerOf = shown(run).associate { it.text to it.speakerId }
        NAMES.forEachIndexed { person, name -> done(acts(world).rename(assertNotNull(speakerOf[first.first { it.person == person }.text]), name)) }
    }

    /** A run in [language] of what is [said], ended well. */
    private suspend fun RunWorld.Launch.run(world: RunWorld, recording: String, said: List<Said>, language: String): String {
        world.deepgram.said = said
        return request(recording, language).also {
            pass()
            assertEquals("DONE" to null, state(it))
        }
    }

    /** The open recording on screen, while [block] runs. */
    private suspend fun RunWorld.Launch.watching(world: RunWorld, recording: String, block: suspend (TranscriptController) -> Unit) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val transcript = TranscriptController(db, scope, requests, world.clock) { _, _, _ -> }
        transcript.stampWith(HlcStamps(world.clock, RunWorld.DEVICE, runs::greatestHlc)::next)
        try {
            transcript.open(recording)
            RunWorld.eventually("the lines") { transcript.ui.value is TranscriptUi.Loaded }
            block(transcript)
        } finally {
            assertNotNull(scope.coroutineContext[Job]).cancelAndJoin()
        }
    }

    /** The one message there is, and no second one. */
    private suspend fun TranscriptController.message(): String? {
        val message = withTimeoutOrNull(5_000) { updates.first() }?.message
        assertNull(nothing(), "one message for one run")
        return message
    }

    private suspend fun TranscriptController.nothing(): String? = withTimeoutOrNull(200) { updates.first() }?.message

    private fun TranscriptController.texts() = (ui.value as TranscriptUi.Loaded).lines.map { it.text }

    @Test
    fun otherWordsBordersAndOrder() = with(RunWorld()) {
        launch {
            val recording = import(audio())
            val one = run(this@with, recording, first, "multi")
            nameAll(this@with, one)
            val edits = corrected.withIndex().associate { (k, i) -> i to "Edit$k" }
            for ((i, by) in edits) correct(this@with, recording, first[i].text, by)
            assertEquals(12, inForce(recording).size, "control")

            watching(this@with, recording) { screen ->
                val two = run(this@with, recording, second, "hi")
                assertRequests(2)
                assertNotEquals(runs.lines(one).size, runs.lines(two).size, "control: other borders")
                assertNotEquals(labels(one), labels(two), "control: the voices have other numbers")

                val shown = shown(two)
                assertEquals(expected(edits), shown.map { it.text }, "every edit once, in its place, and every other word as the run heard it")
                val numbers = first.withIndex().associate { (i, w) -> (edits[i] ?: if (i % 4 == 0) "x$i" else w.text) to i }
                for (word in shown) {
                    val said = numbers.getValue(word.text)
                    // What the run did not hear goes to the nearest line, and no word is before its line (03-17): it stays in its pause.
                    val around = if (said !in unheard) first[said].startMs - 400..first[said].startMs + 400
                    else first[(said downTo 0).first { it !in unheard }].startMs + 30..first[(said..first.lastIndex).first { it !in unheard }].startMs + 30
                    assertTrue(word.startMs in around, "${word.text} moved by ${word.startMs - first[said].startMs} ms")
                }
                val names = runs.speakers(recording).associate { it.id to it.name }
                assertEquals(3, names.size, "nobody is new")
                for (word in shown) {
                    val said = numbers.getValue(word.text)
                    if (said !in unheard) assertEquals(NAMES[first[said].person], names[word.speakerId], word.text)
                }
                assertEquals("Transcript updated. 12 edits and 3 speaker names kept.", screen.message())
                assertEquals(runs.lines(two).map { it.text }, screen.texts(), "the screen shows them")

                // A third run hears the corrected words itself, a missing one too, and one of the old words a second time close by.
                correct(this@with, recording, "w10", "w10 and")
                val right = first.flatMapIndexed { i, w ->
                    val from = w.startMs + 20
                    val until = w.endMs + 20
                    val half = (from + until) / 2
                    if (i == 10) listOf(Said(from, half, w.person, w.text), Said(half, until, w.person, "and"))
                    else listOf(Said(from, until, w.person, if (i == 7) "w5" else edits[i] ?: w.text))
                }
                val three = run(this@with, recording, right, "en")
                assertEquals(right.map { it.text }, shown(three).map { it.text }, "a run that heard it right stays as it is")
                assertEquals("Transcript updated. 13 edits and 3 speaker names kept.", screen.message())
                assertEquals(runs.lines(three).map { it.text }, screen.texts())
            }
        }
    }

    /** Which speaker each of the provider's numbers stands for. */
    private suspend fun RunWorld.Launch.labels(run: String): Map<String, String> =
        Json.parseToJsonElement(assertNotNull(runs.parts(run).single().stitch)).jsonObject.getValue("voices").jsonArray.map { it.jsonObject }
            .associate { it.getValue("label").jsonPrimitive.content to it.getValue("speaker").jsonPrimitive.content }

    @Test
    fun editDuringTheRun() = with(RunWorld()) {
        var beforeLanding: (suspend () -> Unit)? = null
        var atLanding: (() -> Unit)? = null
        launch(
            onWrite = { step, after -> if (step == RunWrite.LINES && !after) beforeLanding?.invoke() },
            nextHlc = { atLanding?.invoke(); Hlc.next(null, clock.now, RunWorld.DEVICE) }, // inside the completing transaction, after its lines
        ) {
            val recording = import(audio())
            val one = run(this@with, recording, first, "multi")
            deepgram.next(Act.Answer(before = { correct(this@with, recording, "w5", "While") }))
            beforeLanding = { correct(this@with, recording, "w105", "Before") }
            val two = run(this@with, recording, second, "hi")
            assertEquals(expected(mapOf(5 to "While", 105 to "Before")), shown(two).map { it.text })
            beforeLanding = null

            // One that is saved when the run has read the edits and is not committed. Its line is open since the first run.
            lateinit var late: Deferred<EditResult>
            val open = runs.lines(one).single { "w155" in it.text.split(' ') }
            atLanding = {
                late = CoroutineScope(Dispatchers.Default).async { acts(this@with).save(open.id, open.text.split(' ').joinToString(" ") { if (it == "w155") "Late" else it }) }
                Thread.sleep(100)
                assertTrue(!late.isCompleted, "control: it waits for the run to land")
            }
            val three = run(this@with, recording, second, "en")
            done(late.await())
            assertEquals(expected(mapOf(5 to "While", 105 to "Before", 155 to "Late")), shown(three).map { it.text })
            assertEquals(listOf("While", "Before", "Late"), inForce(recording).map { it.afterText })
            assertEquals(three, runs.currentRun(recording)?.id)
        }
    }

    @Test
    fun undoAfterTheRerun() {
        var heard = emptyList<List<String>>()
        with(RunWorld()) { // the same two runs of a recording nobody has corrected
            launch {
                val recording = import(audio())
                heard = listOf(run(this@with, recording, first, "multi"), run(this@with, recording, second, "hi")).map { shownBytes(it) }
            }
        }
        with(RunWorld()) {
            launch {
                val recording = import(audio())
                val one = run(this@with, recording, first, "multi")
                corrected.forEachIndexed { k, i -> correct(this@with, recording, first[i].text, "Edit$k") }
                val two = run(this@with, recording, second, "hi")
                assertEquals(12, shown(two).count { it.text.startsWith("Edit") }, "control")
                assertEquals(heard, listOf(machineBytes(one), machineBytes(two)))

                val acts = acts(this@with)
                clock.now += 1_000
                done(acts.undo(recording))
                assertEquals(11, shown(two).count { it.text.startsWith("Edit") }, "the newest one")
                while (true) {
                    val edited = runs.lines(two).firstOrNull { it.edited } ?: break
                    done(acts.restore(edited.id))
                }
                assertEquals(heard[1], shownBytes(two), "byte for byte")
                assertEquals(heard, listOf(machineBytes(one), machineBytes(two)))
                assertEquals(emptyList(), inForce(recording))
                assertEquals(RequestResult.KeptResult(one), requests.request(recording, "multi"))
                assertEquals(heard[0], shownBytes(one), "and so is the first run, when it is back")
            }
        }
    }

    @Test
    fun failedRunChangesNothing() = with(RunWorld()) {
        launch {
            val recording = import(audio())
            val one = run(this@with, recording, first, "multi")
            nameAll(this@with, one)
            correct(this@with, recording, "w5", "Edited")
            suspend fun everything() = rowsOf(one) + select("SELECT * FROM transcript_edit ORDER BY id") + select("SELECT * FROM speaker ORDER BY id") + "${runs.currentRun(recording)}"
            val before = everything()
            watching(this@with, recording) { screen ->
                deepgram.next(Act.Answer(400), Act.Answer(body = "not an answer".encodeToByteArray()))
                for (language in listOf("hi", "en")) {
                    val failed = request(recording, language)
                    pass()
                    assertEquals("FAILED", state(failed).first, "control")
                    assertEquals(before, everything(), language)
                }
                // The answer is there, and an edit cannot be written into the new lines.
                deepgram.said = second
                sql("CREATE TRIGGER full BEFORE UPDATE OF text ON transcript_segment BEGIN SELECT RAISE(ABORT, 'database or disk is full'); END")
                val stopped = request(recording, "de")
                pass()
                assertEquals("QUEUED", state(stopped).first, "control: it will be tried again")
                assertEquals(before, everything())
                assertEquals(0, runs.lines(stopped).size, "whole or absent")
                assertNull(screen.nothing())
                sql("DROP TRIGGER full")
                pass()
                assertEquals("DONE" to null, state(stopped))
                assertEquals(expected(mapOf(5 to "Edited")), shown(stopped).map { it.text })
                assertRequests(4)
            }
        }
    }

    @Test
    fun oldRunStaysWhole() = with(RunWorld()) {
        launch {
            val recording = import(audio())
            val one = run(this@with, recording, first, "multi")
            nameAll(this@with, one)
            correct(this@with, recording, "w5", "Edited")
            val before = rowsOf(one) + "${runs.get(one)}" + runs.parts(one).map { "${it.spans} ${it.stitch}" }
            val two = run(this@with, recording, second, "hi")
            correct(this@with, recording, "w55", "Later")
            assertEquals(two, runs.currentRun(recording)?.id, "control")
            assertEquals(before, rowsOf(one) + "${runs.get(one)}" + runs.parts(one).map { "${it.spans} ${it.stitch}" })
        }
    }

    /** The way back to the first run, stopped at every write of it: it is not done at all, or whole. */
    @Test
    fun switchBackIsFree() = with(RunWorld()) {
        lateinit var recording: String
        lateinit var one: String
        lateinit var two: String
        // In the first run, with the edits of today: an older one that was taken back, one that stays, and those made in the second run.
        val today = mapOf(55 to "Stays", 108 to "Other", 300 to "Same")
        val expected = first.mapIndexed { i, w -> today[i] ?: w.text }
        var old = emptyList<String>()
        launch {
            recording = import(audio())
            one = run(this@with, recording, first, "multi")
            nameAll(this@with, one)
            correct(this@with, recording, "w5", "Back")
            correct(this@with, recording, "w55", "Stays")
            two = run(this@with, recording, second, "hi")
            correct(this@with, recording, "x108", "Other")
            correct(this@with, recording, "x300", "Same")
            clock.now += 1_000
            done(acts(this@with).restore(runs.lines(two).single { "Back" in it.text.split(' ') }.id))
            old = rowsOf(one) + rowsOf(two)
        }

        suspend fun RunWorld.Launch.assertNotDone(why: String) {
            assertEquals(two, runs.currentRun(recording)?.id, why)
            assertEquals(old, rowsOf(one) + rowsOf(two), why)
            assertRequests(2, why)
        }

        var stops = emptyList<String>()
        launch {
            val changed = runs.lines(one).filter { line -> line.text.split(' ').any { it in setOf("Back", "w108", "w300") } }.map { it.id }
            assertTrue(changed.size in 2..3, "control: ${changed.size} lines read otherwise today")
            stops = changed.map { "UPDATE ON transcript_segment WHEN OLD.id = $it" } + "UPDATE OF activeHlc ON transcript"
        }
        for (stop in stops.flatMap { listOf("BEFORE $it", "AFTER $it") }) {
            launch {
                sql("CREATE TRIGGER kill $stop BEGIN SELECT RAISE(ABORT, 'killed'); END")
                assertFails(stop) { requests.request(recording, "multi") }
                sql("DROP TRIGGER kill")
            }
            launch { assertNotDone(stop) }
        }
        // What lies on the disk when the process is gone after the last line, before the stamp.
        launch {
            val copy = dir.resolve("killed").also { Files.createDirectory(it) }
            val dying = TranscribeRequests(db, clock, RunWorld.DEVICE, ledger = ledger) {
                val file = Path.of(select("PRAGMA database_list").single { it.startsWith("0|main") }.substringAfterLast('|'))
                for (part in listOf("", "-wal")) Files.copy(file.resolveSibling("${file.fileName}$part"), copy.resolve("vault.db$part"))
                throw Killed("before the stamp")
            }
            assertFailsWith<Killed> { dying.request(recording, "multi") }
            val db = openVaultDatabase(copy.resolve("vault.db"))
            try {
                assertEquals(two, db.transcriptDao().currentRun(recording)?.id, "the killed process")
                assertEquals(old.size, db.transcriptDao().lines(one).size + db.transcriptDao().lines(two).size)
                assertTrue(db.transcriptDao().lines(one).none { "Other" in it.text || "Same" in it.text }, "no line is ahead of the run")
            } finally {
                db.close()
            }
        }
        launch { assertNotDone("killed before the stamp") }

        launch {
            watching(this@with, recording) { screen ->
                assertEquals(RequestResult.KeptResult(one), requests.request(recording, "multi"))
                assertEquals("Transcript updated. 3 edits and 3 speaker names kept.", screen.message())
                assertEquals(runs.lines(one).map { it.text }, screen.texts())
            }
        }
        launch { // killed right after it
            repeat(2) { pass() }
            assertEquals(one, runs.currentRun(recording)?.id)
            assertEquals(expected, shown(one).map { it.text })
            assertEquals(setOf("Stays", "Other", "Same"), inForce(recording).map { it.afterText }.toSet())
            assertEquals(RequestResult.KeptResult(two), requests.request(recording, "hi"))
            assertEquals(expected(today), shown(two).map { it.text }, "and there again")
            assertRequests(2, "nothing was sent")
            assertEquals(2, deepgram.uploads.size)
        }
    }

    @Test
    fun noSpacesFromTheAssembler() = with(RunWorld()) {
        val words = listOf("今日", "は", "天気", "が", "いい", "です", "ね。")
        val said = List(28) { i -> Said(i * 500L, i * 500L + 400, i / 7 % 2, words[i % 7]) }
        launch {
            val recording = import(audio(20_000))
            val spaced = run(this@with, recording, said, "en")
            val line = runs.lines(spaced).first()
            assertEquals("今日 は 天気 が いい です ね。", line.text, "control")
            clock.now += 1_000
            done(acts(this@with).save(line.id, "今日 は 空気 が いい です ね。"))
            for (language in listOf("ja", "zh-CN", "zh-TW", "th")) {
                val run = run(this@with, recording, said, language)
                assertEquals(listOf("今日は空気がいいですね。") + List(3) { "今日は天気がいいですね。" }, runs.lines(run).map { it.text }, language)
                assertEquals(28, shown(run).size, language)
            }
            val hindi = run(this@with, recording, said, "hi")
            assertEquals(listOf("今日 は 空気 が いい です ね。") + List(3) { "今日 は 天気 が いい です ね。" }, runs.lines(hindi).map { it.text })
        }
    }

    @Test
    fun unpairedVoiceIsNew() = with(RunWorld()) {
        launch {
            val quiet = 60_000L..90_000L
            val before = first.filter { it.startMs !in quiet }
            val recording = import(audio())
            val one = run(this@with, recording, before, "multi")
            nameAll(this@with, one)
            watching(this@with, recording) { screen ->
                // Somebody talks where nobody was heard, and the third person is not heard any more.
                var at = 61_000L
                val more = (before.filter { it.person != 2 } + List(60) { Said(at, at + 300, 3, "new$it").also { at += 400 } }).sortedBy { it.startMs }
                val two = run(this@with, recording, more, "hi")
                val people = runs.speakers(recording)
                assertEquals(NAMES + null, people.sortedBy { it.ordinal }.map { it.name })
                assertEquals(listOf(4), shown(two).filter { it.text.startsWith("new") }.map { it.ordinal }.distinct())
                assertEquals("Transcript updated. 2 speaker names kept.", screen.message(), "a name that no line shows is not counted")
                assertEquals("Speaker 4", (screen.ui.value as TranscriptUi.Loaded).speakers.last().name)
            }
        }
    }

    @Test
    fun messageForms() {
        val forms = mapOf(
            (12 to 3) to "Transcript updated. 12 edits and 3 speaker names kept.",
            (1 to 1) to "Transcript updated. 1 edit and 1 speaker name kept.",
            (1 to 2) to "Transcript updated. 1 edit and 2 speaker names kept.",
            (2 to 0) to "Transcript updated. 2 edits kept.",
            (1 to 0) to "Transcript updated. 1 edit kept.",
            (0 to 3) to "Transcript updated. 3 speaker names kept.",
            (0 to 1) to "Transcript updated. 1 speaker name kept.",
            (0 to 0) to "Transcript updated.",
        )
        for ((kept, message) in forms) assertEquals(message, TranscriptUpdated(kept.first, kept.second).message)
    }

    @Test
    fun nothingToKeep() = with(RunWorld()) {
        launch {
            val recording = import(audio())
            val one = watchingFirstRun(this@with, recording)
            watching(this@with, recording) { screen ->
                val two = run(this@with, recording, second, "hi")
                assertEquals("Transcript updated.", screen.message())
                assertEquals(expected(emptyMap()), shown(two).map { it.text })
                assertEquals(0, runs.lines(two).count { it.edited })

                nameAll(this@with, one)
                for (i in listOf(105, 5, 308)) correct(this@with, recording, if (i == 308) "x308" else "w$i", "Edit$i")
                val at = inForce(recording).associate { it.afterText to it.startMs }
                val silent = run(this@with, recording, emptyList(), "en")
                assertEquals(listOf("Edit5", "Edit105", "Edit308").map { at.getValue(it) to it }, linesAt(silent), "each at its time")
                assertEquals("Transcript updated. 3 edits kept.", screen.message())
                assertEquals(listOf("Edit5", "Edit105", "Edit308"), screen.texts())
            }
        }
    }

    /** The first transcript of a recording is no update of anything. */
    private suspend fun RunWorld.Launch.watchingFirstRun(world: RunWorld, recording: String): String {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val transcript = TranscriptController(db, scope, requests, world.clock) { _, _, _ -> }
        try {
            transcript.open(recording)
            val run = run(world, recording, first, "multi")
            RunWorld.eventually("the first lines") { transcript.ui.value is TranscriptUi.Loaded }
            assertNull(transcript.nothing())
            return run
        } finally {
            assertNotNull(scope.coroutineContext[Job]).cancelAndJoin()
        }
    }

    /** A run that heard nobody is a run like any other: it takes later edits at their time, an undo, and it hands the names on. */
    @Test
    fun aRunWithoutWords() = with(RunWorld()) {
        launch {
            val recording = import(audio())
            val one = run(this@with, recording, first, "multi")
            nameAll(this@with, one)
            correct(this@with, recording, "w105", "Edit105")
            val silent = run(this@with, recording, emptyList(), "en")
            assertEquals(listOf("Edit105"), linesAt(silent).map { it.second })
            assertEquals(listOf("|0|1"), select("SELECT machineText, LENGTH(machineWords), LENGTH(words) > 0 FROM transcript_segment WHERE transcriptId = '$silent'"), "the machine said nothing")

            requests.request(recording, "multi")
            correct(this@with, recording, "w5", "Edit5")
            correct(this@with, recording, "w308", "Edit308")
            requests.request(recording, "en")
            val at = inForce(recording).associate { it.afterText to it.startMs }
            val all = listOf("Edit5", "Edit105", "Edit308").map { at.getValue(it) to it }
            assertEquals(all, linesAt(silent), "each at its time, in order")

            watching(this@with, recording) { screen ->
                val last = runs.lines(silent).last()
                done(screen.saveLine(last.id, "Mine now"))
                assertEquals(all.dropLast(1) + (all.last().first to "Mine now"), linesAt(silent))
                done(screen.undoLast())
                assertEquals(all, linesAt(silent))
                done(screen.useMachineText(last.id))
                assertEquals(all.dropLast(1) + (all.last().first to ""), linesAt(silent))
                done(screen.undoLast())
                assertEquals(all, linesAt(silent))
                assertEquals(all.map { it.second }, screen.texts())
            }

            val third = run(this@with, recording, second, "hi")
            assertEquals(expected(mapOf(5 to "Edit5", 105 to "Edit105", 308 to "Edit308")), shown(third).map { it.text })
            assertEquals(NAMES, runs.speakers(recording).map { it.name }, "nobody is new")
        }
    }

    /** All edits were taken back before the silent run came, so it has no line at all; the undo brings one. */
    @Test
    fun undoWhereThereIsNoLine() = with(RunWorld()) {
        launch {
            val recording = import(audio())
            val one = run(this@with, recording, first, "multi")
            correct(this@with, recording, "w105", "Edit105")
            clock.now += 1_000
            done(acts(this@with).restore(runs.lines(one).single { it.edited }.id))
            val silent = run(this@with, recording, emptyList(), "en")
            assertEquals(emptyList(), linesAt(silent), "control")
            watching(this@with, recording) { screen ->
                done(screen.undoLast())
                assertEquals(listOf("Edit105"), linesAt(silent).map { it.second })
                assertEquals(listOf("Edit105"), screen.texts(), "on the screen too")
            }
        }
    }

    @Test
    fun comparedInNfc() {
        val forms = listOf("cafe\u0301", "caf\u00e9") // the same word in two spellings of its last letter
        for ((mine, theirs) in listOf(forms, forms.reversed())) with(RunWorld()) {
            fun said(word: String, later: Long) = List(20) { i -> (i * 500 + if (i < 8) 0 else later).let { Said(it, it + 400, 0, if (i == 8) word else "w$i") } }
            launch {
                val recording = import(audio(20_000))
                val one = run(this@with, recording, said(mine, 0), "multi")
                correct(this@with, recording, mine, "${mine}s")
                // It comes 600 ms later: at the old time nothing is heard now, so only the word itself leads to its place.
                val two = run(this@with, recording, said(theirs, 600), "hi")
                assertEquals(List(20) { if (it == 8) "${mine}s" else "w$it" }, shown(two).map { it.text })
                assertEquals(listOf("$mine|${mine}s"), select("SELECT beforeText, afterText FROM transcript_edit"), "as the user wrote it")
                assertEquals(listOf(mine, theirs), listOf(one, two).map { run -> machineBytes(run).single().substringBefore('|').split(' ')[8] }, "as Deepgram wrote it")
            }
        }
    }

    private companion object {
        const val LENGTH_MS = 240_000L
        val NAMES = listOf("Ana", "Ben", "Kim")
    }
}
