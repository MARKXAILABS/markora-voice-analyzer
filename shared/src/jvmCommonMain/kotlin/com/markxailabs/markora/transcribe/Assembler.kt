package com.markxailabs.markora.transcribe

import androidx.room3.withWriteTransaction
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.core.Ids
import com.markxailabs.markora.db.SpeakerEntity
import com.markxailabs.markora.db.TranscriptSegmentEntity
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.transcript.PackedWords
import com.markxailabs.markora.transcript.UNKNOWN_LENGTH_MS
import com.markxailabs.markora.transcript.linesOf
import java.io.IOException

enum class AssembleResult {
    /** The run is complete, with all its lines or, when nobody spoke, with none. */
    COMPLETED,

    /** The stored answer is not one the app understands. It stays stored; asking again would give the same. */
    UNREADABLE,
}

/**
 * Stored answers to lines (D-11, D-13), never the network: a run can be put together again at any time for free. New
 * speakers, lines, the completion and the stamp that makes the run current are one transaction: whole or absent (T-12).
 *
 * One part so far, a single `CORE` span from 0, so a time in the upload is the time in the recording; 03-13 joins several.
 */
class Assembler(
    private val db: VaultDatabase,
    private val ledger: Ledger,
    private val clock: Clock,
    private val nextHlc: suspend () -> String,
) {
    suspend fun assemble(transcriptId: String): AssembleResult {
        val runs = db.transcriptDao()
        val run = checkNotNull(runs.get(transcriptId)) { "no such run" }
        // Several parts cannot be joined before 03-13. Their answers stay stored, so the run is put together then, for free.
        val part = runs.parts(transcriptId).singleOrNull() ?: return AssembleResult.UNREADABLE
        val stored = checkNotNull(ledger.answer(part.payloadKey)) { "the part has no answer" }
        val lines = try {
            val answer = DeepgramAnswer.parse(gunzip(stored, DeepgramClient.MAX_ANSWER_BYTES))
            // A file of unknown length: how much was sent is not known, so nothing can be missing.
            require(part.uploadMs == UNKNOWN_LENGTH_MS || answer.durationMs >= part.uploadMs - MAX_MISSING_MS) { "the answer covers less than was sent" }
            linesOf(answer.utterances).map { it to PackedWords.encode(it.words) } // a time that fits no recording is refused here
        } catch (e: IOException) {
            return unreadable(e)
        } catch (e: IllegalArgumentException) {
            return unreadable(e)
        }
        val labels = lines.mapNotNull { it.first.speaker }.distinct() // in the order they first speak
        ledger.write(RunWrite.LINES) {
            db.withWriteTransaction {
                if (runs.get(transcriptId)?.completedAtMs != null) return@withWriteTransaction // killed between this and the job's end
                // A later run cannot tell yet who is who, so its voices are new people with the next numbers (03-13 pairs them).
                val known = runs.speakers(run.recordingId).maxOfOrNull { it.ordinal } ?: 0
                val people = labels.mapIndexed { i, _ -> SpeakerEntity(Ids.newV7(), run.recordingId, known + i + 1) }
                runs.insertSpeakers(people)
                runs.insertLines(
                    lines.mapIndexed { idx, (line, words) ->
                        TranscriptSegmentEntity(
                            transcriptId = transcriptId, idx = idx, startMs = line.startMs, endMs = line.endMs,
                            speakerId = line.speaker?.let { people[labels.indexOf(it)].id }, text = line.text, words = words,
                        )
                    },
                )
                check(runs.complete(transcriptId, clock.nowMs(), nextHlc()) == 1) { "the run did not complete" }
            }
        }
        AppLog.event("stt.lines", "lines" to lines.size, "words" to lines.sumOf { it.first.words.size }, "speakers" to labels.size)
        return AssembleResult.COMPLETED
    }

    /** The class name only: the message of a parser quotes what it read (#c-15-privacy). */
    private fun unreadable(e: Exception): AssembleResult {
        AppLog.event("stt.lines", "error" to e::class.simpleName)
        return AssembleResult.UNREADABLE
    }

    private companion object {
        /** #c-06-http: an answer may cover this much less than was sent. */
        const val MAX_MISSING_MS = 2_000L
    }
}
