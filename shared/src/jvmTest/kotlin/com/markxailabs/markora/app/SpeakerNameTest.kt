package com.markxailabs.markora.app

import androidx.room3.useReaderConnection
import androidx.room3.useWriterConnection
import com.markxailabs.markora.core.Hlc
import com.markxailabs.markora.core.HlcStamps
import com.markxailabs.markora.db.openVaultDatabase
import com.markxailabs.markora.fakes.SeededTranscript
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.ui.transcript.EditResult
import com.markxailabs.markora.ui.transcript.SpeakerLabel
import kotlinx.coroutines.runBlocking
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** STT-04, D-17: a name belongs to the speaker's one row, and the lines hold only its id. */
class SpeakerNameTest {
    @Test
    fun rename() = runBlocking {
        val db = openVaultDatabase(createTempDirectory("speaker-name").resolve("vault.db"))
        try {
            SeededTranscript.writeTo(db)
            val runs = db.transcriptDao()
            runs.makeCurrent(SeededTranscript.RUN_ID, Hlc.next(null, 1, "device-1")) // its own stamp is only a "1"
            val edits = TranscriptEdits(db, HlcStamps(TestClock(), "device-1", runs::greatestHlc)::next)
            val id = SeededTranscript.RECORDING_ID
            val (first, second) = runs.speakers(id).map { it.id }
            suspend fun names() = runs.speakers(id).map { it.name }
            suspend fun changes(): Int = db.useReaderConnection { c -> c.usePrepared("SELECT COUNT(*) FROM written") { it.step(); it.getInt(0) } }
            suspend fun sql(statement: String) = db.useWriterConnection { c -> c.usePrepared(statement) { it.step() } }
            sql("CREATE TABLE written (id TEXT NOT NULL)")
            for (table in listOf("speaker", "transcript_segment")) {
                sql("CREATE TRIGGER see_$table AFTER UPDATE ON $table BEGIN INSERT INTO written VALUES (NEW.id); END")
            }
            val lines = runs.lines(SeededTranscript.RUN_ID)

            val named = assertIs<EditResult.Done>(edits.rename(second, "  Anna\n B. "))
            assertEquals(1, changes(), "one row")
            assertEquals(listOf(null, "Anna B.") + List(6) { null }, names())
            assertEquals(named.act, runs.speakers(id)[1].nameHlc)
            assertEquals(listOf(SpeakerLabel(second, "Anna B.")) to emptyList(), named.speakers to named.lines)
            assertEquals(lines, runs.lines(SeededTranscript.RUN_ID), "every line follows through the id it has")

            assertIs<EditResult.Done>(edits.rename(first, "Anna B."))
            assertEquals(listOf("Anna B.", "Anna B.", null), names().take(3), "two people of one name are two")
            assertEquals(EditResult.Unchanged, edits.rename(first, "Anna B."))
            assertEquals(EditResult.Unchanged, edits.rename("nobody", "Anna"))
            assertEquals(2, changes())

            val cleared = assertIs<EditResult.Done>(edits.rename(second, " "))
            assertEquals(listOf("Anna B.", null), names().take(2))
            assertEquals(listOf(SpeakerLabel(second, "Speaker 2")), cleared.speakers)
            assertEquals(EditResult.Unchanged, edits.rename(second, ""))

            sql("CREATE TRIGGER full BEFORE UPDATE ON speaker BEGIN SELECT RAISE(ABORT, 'database or disk is full'); END")
            assertEquals(EditResult.Refused, edits.rename(first, "Bob"))
            assertEquals(listOf("Anna B.", null), names().take(2))
            assertEquals(EditResult.Unchanged, edits.undo(id), "a name has its own way back: the same dialog")
        } finally {
            db.close()
        }
    }
}
