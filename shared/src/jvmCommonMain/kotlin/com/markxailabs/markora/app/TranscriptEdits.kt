package com.markxailabs.markora.app

import androidx.room3.withWriteTransaction
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Ids
import com.markxailabs.markora.db.SpeakerEntity
import com.markxailabs.markora.db.TranscriptEditEntity
import com.markxailabs.markora.db.TranscriptEntity
import com.markxailabs.markora.db.TranscriptSegmentEntity
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.transcript.EditDraft
import com.markxailabs.markora.transcript.EditSpan
import com.markxailabs.markora.transcript.EditedLine
import com.markxailabs.markora.transcript.Line
import com.markxailabs.markora.transcript.PackedWords
import com.markxailabs.markora.transcript.SttLanguages
import com.markxailabs.markora.transcript.applyEdits
import com.markxailabs.markora.transcript.diffToEdits
import com.markxailabs.markora.transcript.tidy
import com.markxailabs.markora.ui.transcript.EditResult
import com.markxailabs.markora.ui.transcript.LineChange
import com.markxailabs.markora.ui.transcript.SpeakerLabel
import com.markxailabs.markora.ui.transcript.TranscriptLine
import kotlinx.coroutines.CancellationException

/**
 * The user's acts on the text and the names of a transcript (D-12, D-16, D-17). Each is one write transaction, whole or absent,
 * and has one stamp on all it writes: the `hlc` of its new edits and the `revokedHlc` of those it revokes. So the last act of a
 * recording is known from its rows alone. Edits are only added and revoked, and the lines are written from the machine's words
 * and the edits in force, so nothing the machine or the user said is ever gone.
 *
 * [nextHlc] is the one source of stamps of the process (#c-07-lane). Logs hold the act and counts.
 *
 * ponytail: an act reads its whole run, 31,000 lines at 30 hours. Read only the lines around the edits if 03-38 finds that slow.
 */
class TranscriptEdits(private val db: VaultDatabase, private val nextHlc: suspend () -> String) {
    private val dao = db.transcriptDao()

    /** The line [lineId] shall read [text]. A line of a run that is no longer the current one is changed in the current one, at its time (D-16). */
    suspend fun save(lineId: Long, text: String): EditResult = act("save") { write(mapOf(lineId to text)) }

    /** "Replace" and "Replace all": every change or none, and none if a line does not show what the user chose in any more. */
    suspend fun replace(changes: List<LineChange>): EditResult = act("replace") {
        if (changes.isEmpty()) return@act EditResult.Unchanged
        val run = runOf(changes.first().lineId)
        val shown = dao.segments(run.id).associate { it.id to it.text }
        if (dao.currentRun(run.recordingId)?.id != run.id || changes.any { shown[it.lineId] != it.shown }) return@act EditResult.Stale
        write(changes.associate { it.lineId to it.text })
    }

    /** "Use Deepgram's text": the edits of the line are revoked, and nothing is written in their place. */
    suspend fun restore(lineId: Long): EditResult = act("restore") {
        val run = runOf(lineId)
        val edits = inForce(run.recordingId)
        val shown = Shown(run, dao.segments(run.id), edits)
        store(run.recordingId, edits, shown.lines[shown.indexOf(lineId)].edits.map(edits::get), emptyList())
    }

    /**
     * Takes back the last act on the text, as a new one: what that act wrote is revoked, and what it revoked is written again. So
     * the next undo brings the change back. [only]: the act that the user was offered to undo, if it must be that one.
     */
    suspend fun undo(recordingId: String, only: String? = null): EditResult = act("undo") {
        val all = dao.edits(recordingId)
        val last = all.flatMap { listOfNotNull(it.hlc, it.revokedHlc) }.maxOrNull() ?: return@act EditResult.Unchanged
        if (only != null && only != last) return@act EditResult.Stale
        store(
            recordingId, all.filter { it.revokedHlc == null }, all.filter { it.hlc == last && it.revokedHlc == null },
            all.filter { it.revokedHlc == last }.map { EditDraft(it.startMs, it.endMs, it.beforeText, it.afterText) },
        )
    }

    /** One row: every line has only the speaker's id. A blank [name] brings "Speaker 2" back (D-17). */
    suspend fun rename(speakerId: String, name: String): EditResult = act("rename") {
        val stamp = nextHlc()
        if (dao.rename(speakerId, tidy(name).ifEmpty { null }, stamp) == 0) return@act EditResult.Unchanged
        EditResult.Done(stamp, speakers = listOf(labelOf(checkNotNull(dao.speaker(speakerId)))))
    }

    private suspend fun write(wanted: Map<Long, String>): EditResult {
        val run = runOf(wanted.keys.first())
        val edits = inForce(run.recordingId)
        val rows = dao.segments(run.id)
        val shown = Shown(run, rows, edits)
        val changed = wanted.entries.associate { (id, text) -> shown.indexOf(id) to tidy(text) }.filter { (i, text) -> text != tidy(rows[i].text) }
        if (changed.isEmpty()) return EditResult.Unchanged

        // An edit that stands in two lines goes as a whole, so its other line is written anew with what it shows now.
        val lines = changed.keys.toMutableSet()
        val replaced = HashSet<Int>()
        do {
            lines.forEach { replaced += shown.lines[it].edits }
            val more = lines.addAll(shown.lines.indices.filter { i -> shown.lines[i].edits.any(replaced::contains) })
        } while (more)
        val drafts = lines.sorted().flatMap { i -> diffToEdits(shown.machine[i], changed[i] ?: shown.lines[i].line.text) }
        return store(run.recordingId, edits, replaced.map(edits::get), drafts) { current ->
            // The same words at the very same time in another line would take the text instead. Then nothing is stored.
            check(current.run.id != run.id || changed.all { (i, text) -> current.lines[i].line.text == text }) { "the text would be somewhere else" }
        }
    }

    /** Revokes and adds edits, and writes the lines of the current run that read otherwise now. */
    private suspend fun store(
        recordingId: String, inForce: List<TranscriptEditEntity>, revoked: List<TranscriptEditEntity>, added: List<EditDraft>, verify: (Shown) -> Unit = {},
    ): EditResult {
        if (revoked.isEmpty() && added.isEmpty()) return EditResult.Unchanged
        val run = checkNotNull(dao.currentRun(recordingId)) { "no run to change" }
        val stamp = nextHlc()
        val batch = Ids.newV7()
        val new = added.map { TranscriptEditEntity(Ids.newV7(), recordingId, it.startMs, it.endMs, it.beforeText, it.afterText, batch, stamp) }
        for (edit in revoked) check(dao.revoke(edit.id, stamp) == 1) { "revoked before" }
        dao.insertEdits(new)

        val rows = dao.segments(run.id)
        val now = Shown(run, rows, inForce - revoked.toSet() + new)
        verify(now)
        val changed = rows.mapIndexedNotNull { i, row ->
            val line = now.lines[i].line
            if (line === now.machine[i] && row.machineText == null && row.machineWords == null) return@mapIndexedNotNull null
            val words = PackedWords.encode(line.words)
            if (line.text == row.text && words.contentEquals(row.words)) return@mapIndexedNotNull null
            check(dao.rewrite(row.id, line.text, words) == 1)
            TranscriptLine(row.id, row.startMs, row.endMs, row.speakerId, line.text, edited = line.text != now.machine[i].text)
        }
        return EditResult.Done(stamp, changed)
    }

    private suspend fun runOf(lineId: Long): TranscriptEntity = checkNotNull(dao.runOfLine(lineId)) { "no such line" }

    private suspend fun inForce(recordingId: String) = dao.edits(recordingId).filter { it.revokedHlc == null }

    private suspend fun act(name: String, block: suspend () -> EditResult): EditResult {
        var error: String? = null
        val result: EditResult = try {
            db.withWriteTransaction { block() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) { // a full disk; the transaction has taken everything back
            error = e::class.simpleName
            EditResult.Refused
        }
        AppLog.event(
            "transcript.edit", "act" to name, "outcome" to result::class.simpleName, "lines" to (result as? EditResult.Done)?.lines?.size, "error" to error,
        )
        return result
    }
}

/** A run with [edits] in it: [machine] and [lines] have one entry for each of its rows. */
private class Shown(val run: TranscriptEntity, private val rows: List<TranscriptSegmentEntity>, edits: List<TranscriptEditEntity>) {
    val machine: List<Line> = rows.map {
        Line(it.startMs, it.endMs, null, it.machineText ?: it.text, PackedWords.decode(it.machineWords ?: it.words))
    }
    val lines: List<EditedLine> =
        applyEdits(machine, edits.map { EditSpan(it.startMs, it.endMs, it.beforeText, it.afterText, it.hlc) }, SttLanguages.joinsWithSpace(run.language))

    fun indexOf(lineId: Long): Int = rows.indexOfFirst { it.id == lineId }.also { check(it >= 0) { "no such line in this run" } }
}

internal fun labelOf(speaker: SpeakerEntity) = SpeakerLabel(speaker.id, speaker.name ?: "Speaker ${speaker.ordinal}")
