package com.markxailabs.markora.app

import androidx.room3.useReaderConnection
import androidx.room3.useWriterConnection
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Hlc
import com.markxailabs.markora.core.HlcStamps
import com.markxailabs.markora.db.RecordingEntity
import com.markxailabs.markora.db.SpeakerEntity
import com.markxailabs.markora.db.TranscriptEntity
import com.markxailabs.markora.db.TranscriptSegmentEntity
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.db.openVaultDatabase
import com.markxailabs.markora.fakes.FakeNet
import com.markxailabs.markora.fakes.FakePlaud
import com.markxailabs.markora.fakes.FakeS3
import com.markxailabs.markora.fakes.JvmTestPlatform
import com.markxailabs.markora.fakes.SeededTranscript
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.privacy.ALL_SENTINELS
import com.markxailabs.markora.privacy.SENTINEL_EDIT
import com.markxailabs.markora.privacy.SENTINEL_SPEAKER
import com.markxailabs.markora.privacy.SENTINEL_TEXT
import com.markxailabs.markora.transcribe.TranscribeRequests
import com.markxailabs.markora.transcript.PackedWords
import com.markxailabs.markora.transcript.WordBorder
import com.markxailabs.markora.transcript.findAll
import com.markxailabs.markora.transcript.replaceIn
import com.markxailabs.markora.ui.transcript.EditResult
import com.markxailabs.markora.ui.transcript.LineChange
import com.markxailabs.markora.ui.transcript.SpeakerLabel
import com.markxailabs.markora.ui.transcript.TranscriptLine
import com.markxailabs.markora.ui.transcript.TranscriptUi
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.file.Path
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** STT-07, D-12, D-16: each act is one transaction with one stamp, it can be taken back from the rows alone, and the machine's words stay. */
class TranscriptEditsTest {
    private class World(private val file: Path = createTempDirectory("transcript-edits").resolve("vault.db")) {
        val clock = TestClock()
        var db: VaultDatabase = openVaultDatabase(file)
        var edits = acts()
        val runs get() = db.transcriptDao()

        private fun acts() = TranscriptEdits(db, HlcStamps(clock, DEVICE, db.transcriptDao()::greatestHlc)::next)

        /** Another process: only the rows are left. */
        fun restart() {
            db.close()
            db = openVaultDatabase(file)
            edits = acts()
        }

        suspend fun recording(id: String = "r1") {
            db.recordingDao().insertIgnore(
                RecordingEntity(
                    id = id, sourceKind = "PLAUD", sourceAccountId = null, sourceKey = id, title = "Fixture", userTitle = null,
                    userTitleHlc = null, recordedAtMs = 1, durationMs = 9_000, audioVariant = "AUDIO", audioSha256 = null,
                    duplicateOfId = null, folderId = null, folderHlc = null, sourceUpdatedAtMs = null, sourceSchemaVersion = null,
                    sourceMetaJson = null, plaudContentTypes = null, missedListCount = 0, remoteGoneAtMs = null, discoveredAtMs = 1,
                ),
            )
            runs.insertSpeakers(listOf(SpeakerEntity("$id-s1", id, 1), SpeakerEntity("$id-s2", id, 2)))
        }

        /** A completed run. Each line starts [stepMs] after the one before it, with words of 100 ms. */
        suspend fun run(id: String, vararg texts: String, recordingId: String = "r1", language: String = "multi", stepMs: Long = 10_000) {
            runs.insertRun(
                TranscriptEntity(
                    id = id, recordingId = recordingId, audioSha256 = "ab", deviceId = DEVICE, provider = "deepgram", model = "nova-3",
                    language = language, params = id, createdAtMs = clock.now,
                ),
            )
            runs.insertLines(
                texts.mapIndexed { i, text ->
                    var at = 0
                    val words = text.split(' ').mapIndexed { n, w ->
                        WordBorder(at, at + w.length, i * stepMs + n * 100, i * stepMs + n * 100 + 100).also { at += w.length + 1 }
                    }
                    TranscriptSegmentEntity(
                        transcriptId = id, idx = i, startMs = words.first().startMs, endMs = words.last().endMs, speakerId = "$recordingId-s${i % 2 + 1}",
                        text = text, words = PackedWords.encode(words),
                    )
                },
            )
            clock.now += 1_000
            runs.complete(id, clock.now, HlcStamps(clock, DEVICE, runs::greatestHlc).next())
        }

        suspend fun sql(statement: String) = db.useWriterConnection { c -> c.usePrepared(statement) { it.step() } }

        suspend fun rows(query: String): List<String> = db.useReaderConnection { c ->
            c.usePrepared(query) { st -> buildList { while (st.step()) add((0 until st.getColumnCount()).joinToString("|") { if (st.isNull(it)) "-" else st.getText(it) }) } }
        }

        suspend fun texts(run: String = "t") = runs.lines(run).map { it.text }

        suspend fun line(i: Int, run: String = "t") = runs.lines(run)[i].id

        /** What the machine said, whether a line was ever changed or not. */
        suspend fun machine() = rows("SELECT transcriptId, idx, COALESCE(machineText, text), hex(COALESCE(machineWords, words)) FROM transcript_segment ORDER BY transcriptId, idx")

        /** Every row an act could write. */
        suspend fun everything() =
            rows("SELECT id, text, hex(words), machineText, CASE WHEN machineWords IS NOT NULL THEN hex(machineWords) END FROM transcript_segment ORDER BY id") +
                rows("SELECT id, startMs, endMs, beforeText, afterText, batchId, hlc, revokedHlc FROM transcript_edit ORDER BY id") +
                rows("SELECT id, ordinal, name, nameHlc FROM speaker ORDER BY id") +
                rows("SELECT id, activeHlc FROM transcript ORDER BY id")

        suspend fun allOf(query: String, by: String, run: String = "t"): List<LineChange> {
            val lines = runs.lines(run)
            return findAll(lines.map { it.text }, query, wholeWords = false).groupBy { it.line }
                .map { (i, matches) -> LineChange(lines[i].id, lines[i].text, replaceIn(lines[i].text, matches, by)) }
        }
    }

    private fun world(block: suspend World.(CoroutineScope) -> Unit) {
        val w = World()
        try {
            runBlocking { w.recording(); w.block(this) }
        } finally {
            w.db.close()
        }
    }

    private fun done(result: EditResult) = assertIs<EditResult.Done>(result)

    @Test
    fun saveOneLine() = world {
        run("t", "we met ana at the old barn", "and then", "she left")
        val before = machine()
        val result = done(edits.save(line(0), "we met Anna at the new barn"))

        assertEquals(listOf("we met Anna at the new barn", "and then", "she left"), texts())
        assertEquals(
            listOf("200|300|ana|Anna|-", "500|600|old|new|-"),
            rows("SELECT startMs, endMs, beforeText, afterText, revokedHlc FROM transcript_edit ORDER BY startMs"), "one edit for each changed run",
        )
        assertEquals(listOf("1|1|${result.act}"), rows("SELECT COUNT(DISTINCT batchId), COUNT(DISTINCT hlc), MAX(hlc) FROM transcript_edit"), "one act, one stamp")
        assertEquals(listOf(true, false, false), runs.lines("t").map { it.edited })
        assertEquals(listOf(TranscriptLine(line(0), 0, 700, "r1-s1", "we met Anna at the new barn", edited = true)), result.lines, "only what changed")
        assertEquals(before, machine())
        val words = PackedWords.decode(assertNotNull(runs.words(line(0))))
        assertEquals(listOf("we", "met", "Anna", "at", "the", "new", "barn"), words.map { texts()[0].substring(it.charStart, it.charEnd) })
        assertEquals(List(7) { it * 100L }, words.map { it.startMs })

        // The next save of the same line takes the place of the first: what it replaces is revoked with its own stamp.
        clock.now += 5
        val second = done(edits.save(line(0), "we met Hannah at the old barn"))
        assertEquals("we met Hannah at the old barn", texts()[0])
        assertEquals(
            listOf("Anna|${result.act}|${second.act}", "new|${result.act}|${second.act}", "Hannah|${second.act}|-"),
            rows("SELECT afterText, hlc, revokedHlc FROM transcript_edit ORDER BY hlc, startMs"),
        )

        // Back to the machine's own words by hand: the line is not "Edited" any more.
        val third = done(edits.save(line(0), "we met ana at the old barn"))
        assertEquals(false, runs.lines("t")[0].edited)
        assertEquals(false, third.lines.single().edited)
        assertEquals(emptyList(), runs.edits("r1").filter { it.revokedHlc == null })

        // A line can be emptied; it stays where it is.
        done(edits.save(line(2), "  "))
        assertEquals(listOf("we met ana at the old barn", "and then", ""), texts())
    }

    @Test
    fun saveUnchangedWritesNothing() = world {
        run("t", "we met ana", "and then")
        edits.save(line(0), "we met Anna")
        val before = everything()
        for (text in listOf("we met Anna", " we met  Anna\n")) assertEquals(EditResult.Unchanged, edits.save(line(0), text))
        assertEquals(EditResult.Unchanged, edits.save(line(1), "and then"))
        assertEquals(EditResult.Unchanged, edits.replace(listOf(LineChange(line(1), "and then", "and then"))))
        assertEquals(EditResult.Unchanged, edits.replace(emptyList()))
        assertEquals(EditResult.Unchanged, edits.restore(line(1)), "there is nothing of the user's in it")
        assertEquals(before, everything())
    }

    @Test
    fun pastedLineBreakBecomesSpace() = world {
        run("t", "we met ana today")
        done(edits.save(line(0), "we met\r\nAnna\tB.\u2028today\n"))
        assertEquals(listOf("we met Anna B. today"), texts())
    }

    /** T-03-17-2: quotes, a statement and wildcards are text. They are saved, searched for and read back letter for letter, and no other row changes. */
    @Test
    fun aStatementIsText() = world {
        val statement = "o'clock'); DROP TABLE speaker; --"
        val signs = """100% "sure" \ _ ?1 :id ${'$'}2 ' OR 1=1 /* `x`"""
        recording("r2")
        run("t", "we met ana", "then ana left", "and so on")
        run("other", "we met ana", recordingId = "r2")
        val before = everything()
        val touched = setOf("${line(0)}", "${line(1)}", "r1-s1")

        done(edits.save(line(0), "we met $statement"))
        assertEquals("we met $statement", texts()[0])
        done(edits.rename("r1-s1", statement))
        done(edits.replace(allOf(statement, signs)))
        assertEquals(listOf("we met $signs", "then ana left", "and so on"), texts(), "found as it stands, and replaced")
        done(edits.replace(allOf("ana", statement)))

        restart()
        assertEquals(listOf("we met $signs", "then $statement left", "and so on"), texts())
        assertEquals(listOf(statement, null), listOf("r1-s1", "r1-s2").map { runs.speaker(it)?.name })
        assertEquals(listOf("ana" to signs, "ana" to statement), runs.edits("r1").filter { it.revokedHlc == null }.map { it.beforeText to it.afterText })
        assertEquals(touched, (before - everything().toSet()).map { it.substringBefore('|') }.toSet(), "every other row is as it was")
        done(edits.undo("r1"))
        assertEquals(listOf("we met $signs", "then ana left", "and so on"), texts())
    }

    /** 41 matches in 31 lines. Whichever write fails, the database is as it was. */
    @Test
    fun replaceAllIsOneBatch() = world {
        run("t", *Array(40) { i -> if (i % 4 == 3) "nothing here" else if (i < 14) "ana met ana today" else "then ana left $i" })
        edits.save(line(0), "ana met ana yesterday")
        val matches = findAll(texts(), "ana", wholeWords = false).size
        val changes = allOf("ana", "Anna")
        assertEquals(41 to 30, matches to changes.size, "control")
        val before = everything()
        val machine = machine()

        for (stop in listOf(
            "BEFORE UPDATE OF text ON transcript_segment WHEN OLD.idx = 22", "BEFORE INSERT ON transcript_edit WHEN NEW.startMs > 200000",
            "BEFORE UPDATE OF revokedHlc ON transcript_edit",
        )) {
            sql("CREATE TRIGGER full $stop BEGIN SELECT RAISE(ABORT, 'database or disk is full'); END")
            assertEquals(EditResult.Refused, edits.replace(changes), stop)
            sql("DROP TRIGGER full")
            assertEquals(before, everything(), stop)
        }

        val result = done(edits.replace(changes))
        assertEquals(30, result.lines.size)
        assertEquals(0, findAll(texts(), "ana", wholeWords = true).count { texts()[it.line].substring(it.start, it.end) == "ana" })
        assertEquals("Anna met Anna yesterday", texts()[0], "the word that was corrected before stays so")
        val act = "hlc = '${result.act}'"
        // In the line that was edited before, the second match stands beside the older change: one run of changed words, so one edit.
        assertEquals(listOf("41|1"), rows("SELECT COUNT(*), COUNT(DISTINCT batchId) FROM transcript_edit WHERE $act"))
        assertEquals(listOf("ana|Anna", "ana today|Anna yesterday"), rows("SELECT beforeText, afterText FROM transcript_edit WHERE $act AND startMs < 10000 ORDER BY startMs"))
        assertEquals(listOf("1"), rows("SELECT COUNT(*) FROM transcript_edit WHERE revokedHlc = '${result.act}'"))
        assertEquals(machine, machine())

        done(edits.undo("r1"))
        assertEquals(before.take(40).map { it.split('|')[1] }, texts(), "one undo for all of it")
    }

    /** What the user counted is what is changed: nothing is replaced in a text that has become another one since. */
    @Test
    fun replaceOfAnotherTextIsRefused() = world {
        run("t", "ana one", "ana two")
        val counted = allOf("ana", "Anna")
        edits.save(line(1), "ana too")
        val before = everything()
        assertEquals(EditResult.Stale, edits.replace(counted))
        assertEquals(before, everything())
        done(edits.replace(allOf("ana", "Anna")))
        assertEquals(listOf("Anna one", "Anna too"), texts())
    }

    @Test
    fun undoBatch() = world {
        run("t", "ana one", "ana two", "ana three")
        edits.save(line(1), "ana 2")
        val before = runs.lines("t")
        val replaced = done(edits.replace(allOf("ana", "Anna")))
        val undone = done(edits.undo("r1", replaced.act))
        assertEquals(before, runs.lines("t"))
        assertEquals(3, undone.lines.size)
        assertEquals(listOf(false, true, false), runs.lines("t").map { it.edited })
        // It wrote new edits: what was revoked stays revoked.
        assertEquals(
            listOf("2|${undone.act}|-"), rows("SELECT afterText, hlc, revokedHlc FROM transcript_edit WHERE revokedHlc IS NULL"),
        )
        assertEquals(EditResult.Stale, edits.undo("r1", replaced.act), "never more than the one act it was offered for")
        assertEquals(before, runs.lines("t"))
    }

    @Test
    fun undoDeepgramsText() = world {
        run("t", "we met ana today", "and then")
        edits.save(line(0), "we met Anna B. today")
        val mine = runs.lines("t")
        val restored = done(edits.restore(line(0)))
        assertEquals("we met ana today" to false, runs.lines("t")[0].let { it.text to it.edited })
        assertEquals(listOf("0|1"), rows("SELECT SUM(hlc = '${restored.act}'), SUM(revokedHlc = '${restored.act}') FROM transcript_edit"), "it only revokes")
        done(edits.undo("r1"))
        assertEquals(mine, runs.lines("t"), "the user's words are back")
        assertEquals(List(5) { true }, PackedWords.decode(assertNotNull(runs.words(line(0)))).map { it.endMs > it.startMs })
    }

    @Test
    fun undoIsOnlyTheNewest() = world {
        run("t", "ana one", "bob two")
        assertEquals(EditResult.Unchanged, edits.undo("r1"), "there is nothing yet")
        recording("r2")
        run("other", "ana there", recordingId = "r2")
        edits.save(line(0), "Anna one")
        edits.save(line(1), "Bob two")
        edits.save(line(0, "other"), "Anna there")
        done(edits.undo("r1"))
        assertEquals(listOf("Anna one", "bob two"), texts(), "the newest of this recording")
        assertEquals(listOf("Anna there"), texts("other"))
        done(edits.undo("r1"))
        assertEquals(listOf("Anna one", "Bob two"), texts(), "an undo is an act: the next one takes it back")
    }

    @Test
    fun undoSurvivesRestart() {
        val acts = mapOf<String, suspend World.() -> EditResult>(
            "a saved line" to { edits.save(line(0), "we met Hannah today") },
            "Replace all" to { edits.replace(allOf("anna", "Hannah")) },
            "Deepgram's text" to { edits.restore(line(0)) },
        )
        for ((name, act) in acts) world {
            run("t", "we met ana today", "ana left")
            edits.replace(allOf("ana", "Anna"))
            val before = runs.lines("t")
            val machine = machine()
            done(act())
            val after = runs.lines("t")
            assertNotEquals(before, after, "control: $name")
            clock.now -= 3_600_000 // the clock was set back: the order of the acts is not the clock's
            restart()
            done(edits.undo("r1"))
            assertEquals(before, runs.lines("t"), name)
            restart()
            done(edits.undo("r1"))
            assertEquals(after, runs.lines("t"), "$name, and back")
            restart()
            done(edits.undo("r1"))
            assertEquals(before, runs.lines("t"), "$name, a third time")
            assertEquals(machine, machine())
        }
    }

    @Test
    fun machineTextUntouched() = world {
        run("t", "we met ana at the old barn", "ana left", "कल की meeting रद्द है", "uh huh")
        val first = machine()
        val rowsBefore = rows("SELECT text, hex(words) FROM transcript_segment ORDER BY idx")
        edits.save(line(0), "we met Anna at the barn")
        edits.replace(allOf("ana", "Hannah"))
        edits.save(line(2), "कल की Meeting रद्द है।")
        edits.undo("r1")
        edits.undo("r1")
        edits.save(line(3), "")
        edits.restore(line(0))
        edits.undo("r1")
        edits.save(line(0), "something else altogether")
        assertEquals(first, machine())
        for (i in 0..3) edits.restore(line(i))
        assertEquals(rowsBefore, rows("SELECT text, hex(words) FROM transcript_segment ORDER BY idx"), "and they are shown again, byte for byte")
        assertEquals(List(4) { false }, runs.lines("t").map { it.edited })
    }

    @Test
    fun refusedWriteKeepsTheDraft() = world {
        run("t", "we met ana today", "and then")
        edits.save(line(0), "we met Anna today")
        val before = everything()
        val acts = mapOf<String, suspend () -> EditResult>(
            "save" to { edits.save(line(0), "we met Hannah today") }, "restore" to { edits.restore(line(0)) }, "undo" to { edits.undo("r1") },
        )
        for ((name, act) in acts) {
            for (stop in listOf("UPDATE OF text ON transcript_segment", "UPDATE OF revokedHlc ON transcript_edit")) {
                sql("CREATE TRIGGER full BEFORE $stop BEGIN SELECT RAISE(ABORT, 'database or disk is full'); END")
                assertEquals(EditResult.Refused, act(), "$name, $stop")
                sql("DROP TRIGGER full")
                assertEquals(before, everything(), "$name, $stop")
            }
        }
        assertEquals(EditResult.Refused, edits.save(-1, "no such line"))
        assertEquals(EditResult.Refused, TranscriptEdits(db) { error("no stamp") }.save(line(0), "x"))
        assertEquals(before, everything())
        done(edits.save(line(0), "we met Hannah today")) // the same draft, when there is room again
    }

    /** D-16: the editor was open on the old run when a new one landed. The words belong to audio time, so they are in the new run. */
    @Test
    fun aSaveWhileANewRunLands() = world {
        run("t", "we met ana today", "and then")
        edits.save(line(0), "we met Anna today")
        val old = line(0)
        run("t2", "we met anna", "today and then")
        val oldRows = runs.lines("t")
        val result = done(edits.save(old, "we met Hannah today"))
        assertEquals(listOf("we met Hannah", "today and then"), texts("t2"))
        assertEquals(oldRows, runs.lines("t"), "the old run stays as it was")
        assertEquals(listOf(line(0, "t2")), result.lines.map { it.id })
        assertEquals(EditResult.Stale, edits.replace(listOf(LineChange(old, "we met Anna today", "x"))), "a count of the old run is no count of this one")
    }

    /** An edit that crosses a border of the new run: saving one of its two lines leaves the other as it is shown. */
    @Test
    fun aNeighbourKeepsWhatItShows() = world {
        run("t", "see the old barn yard now")
        edits.save(line(0), "see the new bar now")
        run("t2", "see the old", "barn yard now", "and so on", stepMs = 300)
        edits.save(line(2, "t2"), "and so forth")
        assertEquals(listOf("see the", "new bar now", "and so forth"), texts("t2"), "control: the older edit is in this run, over the border")
        val machine = machine()

        done(edits.save(line(0, "t2"), "look at the"))
        assertEquals(listOf("look at the", "new bar now", "and so forth"), texts("t2"))
        done(edits.undo("r1"))
        assertEquals(listOf("see the", "new bar now", "and so forth"), texts("t2"))
        done(edits.restore(line(1, "t2")))
        assertEquals(listOf("see the old", "barn yard now", "and so forth"), texts("t2"), "the machine's text of an edit is in both lines")
        assertEquals(machine, machine())

        // One edit over the first border and one over the second: the third line keeps what it shows, too.
        recording("r2")
        run("u", "see the old barn yard now we go", recordingId = "r2")
        edits.save(line(0, "u"), "see the new bar yard then I go")
        run("u2", "see the old", "barn yard now", "we go", "on", recordingId = "r2", stepMs = 300)
        edits.save(line(3, "u2"), "onwards")
        assertEquals(listOf("see the new bar", "yard then I", "go", "onwards"), texts("u2"), "control")
        done(edits.save(line(0, "u2"), "see the new car"))
        assertEquals(listOf("see the new car", "yard then I", "go", "onwards"), texts("u2"))
    }

    @Test
    fun linesWithoutSpaces() = world {
        run("t", "今天天气好", language = "ja")
        done(edits.save(line(0), "今天空气好"))
        assertEquals(listOf("今天空气好"), texts())
    }

    /** The screen's list: only the changed lines are new, and an act goes on when the screen that asked for it is gone. */
    @Test
    fun theOpenTranscriptFollows() = world {
        run("t", "we met ana", "and then", "ana left")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val transcript = TranscriptController(db, scope, TranscribeRequests(db, clock, DEVICE)) { _, _, _ -> }
        try {
            assertEquals(EditResult.Refused, transcript.saveLine(line(0), "x"), "without a source of stamps nothing is written")
            transcript.stampWith(HlcStamps(clock, DEVICE, runs::greatestHlc)::next)
            transcript.open("r1")
            fun loaded() = transcript.ui.value as? TranscriptUi.Loaded
            suspend fun eventually(what: String, check: () -> Boolean) =
                assertNotNull(withTimeoutOrNull(5_000) { while (!check()) delay(5); true }, what)
            eventually("the lines") { loaded() != null }
            val first = assertNotNull(loaded())

            done(transcript.saveLine(first.lines[0].id, "we met Anna"))
            val second = assertNotNull(loaded())
            assertEquals(listOf("we met Anna", "and then", "ana left"), second.lines.map { it.text })
            assertTrue(second.lines[1] === first.lines[1], "a line that did not change is the same object")
            assertEquals(runs.lines("t").map { it.text to it.edited }, second.lines.map { it.text to it.edited })

            val matches = findAll(second.lines.map { it.text }, "left", wholeWords = true)
            done(transcript.replace(second.lines, matches, "stayed"))
            assertEquals("ana stayed", loaded()?.lines?.get(2)?.text)
            assertEquals(EditResult.Stale, transcript.replace(second.lines, matches, "went"))
            done(transcript.undoLast())
            assertEquals("ana left", loaded()?.lines?.get(2)?.text)
            done(transcript.useMachineText(first.lines[0].id))
            assertEquals(first.lines, loaded()?.lines)

            done(transcript.renameSpeaker("r1-s2", SENTINEL_SPEAKER))
            assertEquals(listOf(SpeakerLabel("r1-s1", "Speaker 1"), SpeakerLabel("r1-s2", SENTINEL_SPEAKER)), loaded()?.speakers)
            done(transcript.renameSpeaker("r1-s2", ""))
            assertEquals("Speaker 2", loaded()?.speakers?.get(1)?.name)

            coroutineScope {
                val screen = launch(start = CoroutineStart.UNDISPATCHED) { transcript.saveLine(first.lines[1].id, "and now") }
                screen.cancelAndJoin()
            }
            eventually("the draft of a screen that is gone") { loaded()?.lines?.get(1)?.text == "and now" }

            transcript.open("r1-other")
            assertEquals(EditResult.Unchanged, transcript.undoLast(), "another recording is open, and it has no edit")
        } finally {
            val job = assertNotNull(scope.coroutineContext[Job])
            job.cancelAndJoin()
        }
    }

    /** Lets [free] steps of its coroutines go on and keeps the later ones until [release]. */
    private class Gate : CoroutineDispatcher() {
        private val kept = ConcurrentLinkedQueue<Pair<CoroutineContext, Runnable>>()
        val free = AtomicInteger(Int.MAX_VALUE)

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            if (free.getAndDecrement() > 0) Dispatchers.Default.dispatch(context, block) else kept += context to block
        }

        fun release() {
            free.set(Int.MAX_VALUE)
            while (true) kept.poll()?.let { (context, block) -> Dispatchers.Default.dispatch(context, block) } ?: return
        }
    }

    /** The reading of the lines is stopped at each of its steps in turn, and an act goes on: the screen ends with what is stored. */
    @Test
    fun anActWhileTheListIsRead() = world { test ->
        run("t", "line one", "line two")
        val gate = Gate()
        val scope = CoroutineScope(SupervisorJob() + gate)
        val transcript = TranscriptController(db, scope, TranscribeRequests(db, clock, DEVICE)) { _, _, _ -> }
        transcript.stampWith(HlcStamps(clock, DEVICE, runs::greatestHlc)::next)
        try {
            val first = line(0)
            repeat(20) { step ->
                transcript.open(null)
                delay(20)
                gate.free.set(step)
                transcript.open("r1")
                delay(40) // the reading has come as far as it may
                gate.free.set(Int.MAX_VALUE)
                val saved = test.async(Dispatchers.Default) { transcript.saveLine(first, "said $step") }
                withTimeoutOrNull(60) { saved.join() } // it waits if the reading is at the lines
                gate.release()
                done(saved.await())
                val shown = withTimeoutOrNull(5_000) {
                    while (transcript.ui.value !is TranscriptUi.Loaded) delay(1)
                    delay(20)
                    (transcript.ui.value as TranscriptUi.Loaded).lines[0].text
                }
                assertEquals("said $step", shown)
            }
        } finally {
            gate.release()
            assertNotNull(scope.coroutineContext[Job]).cancelAndJoin()
        }
    }

    /** #c-07-lane: in the app every stamp comes from one source, so an edit sorts after all that was written before it. */
    @Test
    fun theAppStampsFromItsOneSource() {
        val clock = TestClock()
        val net = FakeNet(FakePlaud(bearer = "t", s3Host = "s3.test"), FakeS3())
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val graph = AppGraph(JvmTestPlatform(net, "t", clock.now, grant = false), net.engine, scope, clock)
        try {
            runBlocking {
                SeededTranscript.writeTo(graph.db)
                graph.db.transcriptDao().makeCurrent(SeededTranscript.RUN_ID, Hlc.next(null, 1, DEVICE)) // its own stamp is only a "1"
                val line = graph.db.transcriptDao().lines(SeededTranscript.RUN_ID).first()
                val before = graph.nextHlc()
                val start = System.nanoTime()
                val act = done(graph.transcript.saveLine(line.id, "$SENTINEL_EDIT ${line.text}")).act
                println("one save in ${SeededTranscript.LINES} lines: ${(System.nanoTime() - start) / 1_000_000} ms")
                val after = graph.nextHlc()
                assertTrue(before < act && act < after, "$before, $act, $after")
            }
        } finally {
            runBlocking { scope.coroutineContext[Job]?.cancelAndJoin() }
            graph.db.close()
        }
    }

    @Test
    fun nothingOfTheUsersIsPrinted() = world {
        run("t", SENTINEL_TEXT)
        val log = CopyOnWriteArrayList<String>()
        val sink = AppLog.sink
        AppLog.sink = { log += it }
        try {
            val change = LineChange(line(0), SENTINEL_TEXT, SENTINEL_EDIT)
            val results = listOf(
                edits.save(line(0), SENTINEL_EDIT), edits.undo("r1"), edits.replace(listOf(change)), edits.restore(line(0)),
                edits.rename("r1-s1", SENTINEL_SPEAKER), edits.save(-1, SENTINEL_EDIT),
            )
            assertEquals(5, results.count { it is EditResult.Done })
            assertEquals(6, log.size)
            for (said in log + results.map { it.toString() } + change.toString()) assertTrue(ALL_SENTINELS.none { it in said }, said)
        } finally {
            AppLog.sink = sink
        }
    }

    private companion object {
        const val DEVICE = "device-1"
    }
}
