package com.markxailabs.markora.transcribe

import androidx.room3.withWriteTransaction
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.core.Ids
import com.markxailabs.markora.db.SpeakerEntity
import com.markxailabs.markora.db.TalkRow
import com.markxailabs.markora.db.TranscriptChunkEntity
import com.markxailabs.markora.db.TranscriptSegmentEntity
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.transcript.Line
import com.markxailabs.markora.transcript.PackedWords
import com.markxailabs.markora.transcript.PartWords
import com.markxailabs.markora.transcript.Stitch
import com.markxailabs.markora.transcript.UNKNOWN_LENGTH_MS
import com.markxailabs.markora.transcript.joinParts
import com.markxailabs.markora.transcript.linesOf
import com.markxailabs.markora.transcript.matchSpeakers
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.IOException

enum class AssembleResult {
    /** The run is complete, with all its lines or, when nobody spoke, with none. */
    COMPLETED,

    /** A stored answer is not one the app understands. It stays stored; asking again would give the same. */
    UNREADABLE,
}

/**
 * Stored answers to lines (D-11, D-13), never the network: a run can be put together again at any time for free. New
 * speakers, lines, how the parts were joined, the completion and the stamp that makes the run current are one transaction:
 * whole or absent (T-12).
 *
 * The answers are read one at a time and only their packed words are kept, so 30 hours fit into the memory of a phone.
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
        val parts = runs.parts(transcriptId)
        check(parts.isNotEmpty()) { "a run without a part" }
        val joined = try {
            joinParts(parts.map { read(it) })
        } catch (e: IOException) {
            return unreadable(e)
        } catch (e: IllegalArgumentException) {
            return unreadable(e)
        }
        val lines = linesOf(joined.utterances) // read twice, and never all in memory
        val voices = lines.mapNotNull { it.speaker }.distinct().toList() // in the order they first speak
        var count = 0
        var words = 0
        ledger.write(RunWrite.LINES) {
            db.withWriteTransaction {
                if (runs.get(transcriptId)?.completedAtMs != null) return@withWriteTransaction // killed between this and the job's end
                val current = runs.currentRun(run.recordingId)
                val known = if (current == null) emptyMap() else matchSpeakers(together(lines, voices, runs.talk(current.id)))
                val last = runs.speakers(run.recordingId).maxOfOrNull { it.ordinal } ?: 0
                val new = voices.filter { known[it] == null }.mapIndexed { i, voice -> voice to SpeakerEntity(Ids.newV7(), run.recordingId, last + i + 1) }.toMap()
                val people = voices.associateWith { known[it] ?: new.getValue(it).id }
                runs.insertSpeakers(new.values.toList())
                for (some in lines.withIndex().chunked(LINES_AT_ONCE)) {
                    runs.insertLines(
                        some.map { (idx, line) ->
                            TranscriptSegmentEntity(
                                transcriptId = transcriptId, idx = idx, startMs = line.startMs, endMs = line.endMs,
                                speakerId = line.speaker?.let(people::getValue), text = line.text, words = PackedWords.encode(line.words),
                            )
                        },
                    )
                    count += some.size
                    words += some.sumOf { it.value.words.size }
                }
                for ((part, stitch) in parts zip joined.stitches) {
                    check(runs.setStitch(transcriptId, part.idx, json(stitch, people)) == 1) { "the part is gone" }
                }
                check(runs.complete(transcriptId, clock.nowMs(), nextHlc()) == 1) { "the run did not complete" }
            }
        }
        AppLog.event("stt.lines", "parts" to parts.size, "lines" to count, "words" to words, "speakers" to voices.size)
        return AssembleResult.COMPLETED
    }

    /** The words of one answered part. Throws an [IOException] or an [IllegalArgumentException] when the answer is not one the app understands. */
    internal suspend fun read(part: TranscriptChunkEntity): PartWords {
        val stored = checkNotNull(ledger.answer(part.payloadKey)) { "the part has no answer" }
        val answer = DeepgramAnswer.parse(gunzip(stored, DeepgramClient.MAX_ANSWER_BYTES))
        // A file of unknown length: how much was sent is not known, so nothing can be missing.
        require(part.uploadMs == UNKNOWN_LENGTH_MS || answer.durationMs >= part.uploadMs - MAX_MISSING_MS) { "the answer covers less than was sent" }
        return PartWords(Json.decodeFromString(part.spans), answer.utterances) // a time that fits no recording is refused here
    }

    /** For each of the [voices], the ms in which it talks while each speaker of [talk], the lines of another run, does (D-12). Both are in the order of their starts. */
    private fun together(lines: Sequence<Line>, voices: List<Int>, talk: List<TalkRow>): Map<Int, Map<String, Long>> {
        val shared = voices.associateWith { HashMap<String, Long>() }
        var from = 0
        for (line in lines) {
            val voice = shared[line.speaker ?: continue] ?: continue
            while (from < talk.size && talk[from].endMs <= line.startMs) from++
            var i = from
            while (i < talk.size && talk[i].startMs < line.endMs) {
                val other = talk[i++]
                val ms = minOf(line.endMs, other.endMs) - maxOf(line.startMs, other.startMs)
                if (ms > 0) voice[other.speakerId] = (voice[other.speakerId] ?: 0) + ms
            }
        }
        return shared
    }

    /** `transcript_chunk.stitch`. A voice without a line has no row: its speaker is null, and it is left out of the evidence. */
    private fun json(stitch: Stitch, people: Map<Int, String>): String = buildJsonObject {
        val seam = stitch.seam
        if (seam == null) put("seam", JsonNull) else putJsonObject("seam") {
            put("prevEnd", seam.prevEnd)
            put("nextStart", seam.nextStart)
            put("atMs", seam.atMs)
        }
        putJsonArray("voices") {
            for (voice in stitch.voices) addJsonObject {
                put("label", voice.label)
                put("speaker", people[voice.person])
                putJsonObject("evidenceMs") {
                    voice.evidenceMs.entries.groupBy { people[it.key] }.forEach { (id, ms) -> if (id != null) put(id, ms.sumOf { it.value }) }
                }
            }
        }
    }.toString()

    /** The class name only: the message of a parser quotes what it read (#c-15-privacy). */
    private fun unreadable(e: Exception): AssembleResult {
        AppLog.event("stt.lines", "error" to e::class.simpleName)
        return AssembleResult.UNREADABLE
    }

    private companion object {
        /** #c-06-http: an answer may cover this much less than was sent. */
        const val MAX_MISSING_MS = 2_000L

        const val LINES_AT_ONCE = 1_000
    }
}
