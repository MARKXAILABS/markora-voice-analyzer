package com.markxailabs.markora.transcribe

import androidx.room3.withWriteTransaction
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.core.Ids
import com.markxailabs.markora.db.SpeakerEntity
import com.markxailabs.markora.db.TalkRow
import com.markxailabs.markora.db.TranscriptChunkEntity
import com.markxailabs.markora.db.TranscriptDao
import com.markxailabs.markora.db.TranscriptEditEntity
import com.markxailabs.markora.db.TranscriptEntity
import com.markxailabs.markora.db.TranscriptSegmentEntity
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.transcript.EditSpan
import com.markxailabs.markora.transcript.EditedLine
import com.markxailabs.markora.transcript.Line
import com.markxailabs.markora.transcript.PackedWords
import com.markxailabs.markora.transcript.PartWords
import com.markxailabs.markora.transcript.Span
import com.markxailabs.markora.transcript.Stitch
import com.markxailabs.markora.transcript.SttLanguages
import com.markxailabs.markora.transcript.applyEdits
import com.markxailabs.markora.transcript.joinParts
import com.markxailabs.markora.transcript.linesOf
import com.markxailabs.markora.transcript.matchSpeakers
import com.markxailabs.markora.ui.transcript.TranscriptLine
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
 * speakers, lines, the user's edits in them, how the parts were joined, the completion and the stamp that makes the run
 * current are one transaction: whole or absent (T-12).
 *
 * The edits are read inside it (D-12). One that is saved earlier is among them, and one that is saved later waits for the
 * commit and then finds this run as the current one, so none falls between two runs.
 *
 * The answers are read one at a time and only their packed words are kept, so 30 hours fit into the memory of a phone.
 */
class Assembler(
    private val db: VaultDatabase,
    private val ledger: Ledger,
    private val clock: Clock,
    private val nextHlc: suspend () -> String,
) {
    /**
     * [wholeMs] is for a file that went up whole as it is, so that no span of the plan says how long it really is: its length where the
     * app counted it, otherwise 0. Then no answer is too short, and its times stay as they are (#c-04-spans).
     */
    suspend fun assemble(transcriptId: String, wholeMs: Long? = null): AssembleResult {
        val runs = db.transcriptDao()
        val run = checkNotNull(runs.get(transcriptId)) { "no such run" }
        val parts = runs.parts(transcriptId)
        check(parts.isNotEmpty()) { "a run without a part" }
        val joined = try {
            joinParts(parts.map { read(it, wholeMs) })
        } catch (e: IOException) {
            return unreadable(e)
        } catch (e: IllegalArgumentException) {
            return unreadable(e)
        }
        val lines = linesOf(joined.utterances, SttLanguages.joinsWithSpace(run.language)) // read twice, and never all in memory
        val voices = lines.mapNotNull { it.speaker }.distinct().toList() // in the order they first speak
        var count = 0
        var words = 0
        ledger.write(RunWrite.LINES) {
            db.withWriteTransaction {
                if (runs.get(transcriptId)?.completedAtMs != null) return@withWriteTransaction // killed between this and the job's end
                val known = matchSpeakers(together(lines, voices, runs.talk(run.recordingId)))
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
                reapplyEdits(transcriptId)
                check(runs.complete(transcriptId, clock.nowMs(), nextHlc()) == 1) { "the run did not complete" }
            }
        }
        AppLog.event("stt.lines", "parts" to parts.size, "lines" to count, "words" to words, "speakers" to voices.size)
        return AssembleResult.COMPLETED
    }

    /**
     * Writes the lines of a run as they read with the edits of today. It belongs into the transaction that makes the run the
     * current one: a run without them must never be seen, and nothing would repair it later.
     */
    suspend fun reapplyEdits(transcriptId: String) {
        val runs = db.transcriptDao()
        val run = checkNotNull(runs.get(transcriptId)) { "no such run" }
        val edits = runs.edits(run.recordingId)
        if (edits.isEmpty()) return // no line was ever changed, so a long run is not read for nothing
        // ponytail: with an edit the whole run is in memory, as for every act of TranscriptEdits; read only the lines near the edits if 30 hours are too much for the phone.
        runs.writeLines(run, edits.filter { it.revokedHlc == null })
    }

    private suspend fun read(part: TranscriptChunkEntity, wholeMs: Long?): PartWords {
        val stored = checkNotNull(ledger.answer(part.payloadKey)) { "the part has no answer" }
        val answer = DeepgramAnswer.parse(gunzip(stored, DeepgramClient.MAX_ANSWER_BYTES))
        require(answer.durationMs >= (wholeMs ?: part.uploadMs) - MAX_MISSING_MS) { "the answer covers less than was sent" }
        val spans = Json.decodeFromString<List<Span>>(part.spans)
        val heard = if (wholeMs == null) spans else spans.map { it.copy(srcEndMs = maxOf(it.srcEndMs, answer.durationMs)) } // there is one
        return PartWords(heard, answer.utterances) // a time that fits no recording is refused here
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

    /**
     * `transcript_chunk.stitch`. A voice without a line has no row: its speaker is null, and it is left out of the evidence. A seam
     * names the words that one part heard alone only where there are some.
     */
    private fun json(stitch: Stitch, people: Map<Int, String>): String = buildJsonObject {
        val seam = stitch.seam
        if (seam == null) put("seam", JsonNull) else putJsonObject("seam") {
            put("prevEnd", seam.prevEnd)
            put("nextStart", seam.nextStart)
            put("atMs", seam.atMs)
            for ((key, also) in listOf("alsoNext" to seam.alsoNext, "alsoPrev" to seam.alsoPrev)) if (also.isNotEmpty()) putJsonArray(key) {
                for (words in also) addJsonObject {
                    put("before", words.before)
                    put("from", words.from)
                    put("until", words.until)
                }
            }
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

/**
 * A run with [edits] in it, always from the machine's words: [machine] and [lines] have one entry for each of its [rows].
 *
 * Where the machine heard no word, an edit has a line of its own, with nothing as the machine's text. Such a line belongs to the
 * time of its edit, so a later edit never joins it. [without]: the lines that have no row yet.
 */
internal class EditedRun(val run: TranscriptEntity, private val rows: List<TranscriptSegmentEntity>, edits: List<TranscriptEditEntity>) {
    val machine: List<Line> = rows.map {
        Line(it.startMs, it.endMs, null, it.machineText ?: it.text, PackedWords.decode(it.machineWords ?: it.words))
    }
    val lines: List<EditedLine>
    val without: List<Line>

    init {
        val silent = machine.all { it.words.isEmpty() }
        val spans = edits.map { EditSpan(it.startMs, it.endMs, it.beforeText, it.afterText, it.hlc) }
        val shown = applyEdits(if (silent) emptyList() else machine, spans, SttLanguages.joinsWithSpace(run.language))
        if (silent) {
            val own = shown.toMutableList()
            lines = machine.map { row ->
                val at = own.indexOfFirst { it.line.startMs == row.startMs && it.line.endMs == row.endMs }
                if (at < 0) EditedLine(row, emptySet()) else own.removeAt(at)
            }
            without = own.map { it.line }
        } else {
            lines = shown
            without = emptyList()
        }
    }

    fun indexOf(lineId: Long): Int = rows.indexOfFirst { it.id == lineId }.also { check(it >= 0) { "no such line in this run" } }
}

/**
 * Writes the lines of [run] that do not read as they do with [edits], which are all that are in force, and gives them back. The
 * one way in which an edit gets into a line, for a run that becomes current and for an act of the user (`TranscriptEdits`).
 * [verify] may refuse what would be shown.
 */
internal suspend fun TranscriptDao.writeLines(run: TranscriptEntity, edits: List<TranscriptEditEntity>, verify: (EditedRun) -> Unit = {}): List<TranscriptLine> {
    val rows = segments(run.id)
    val now = EditedRun(run, rows, edits)
    verify(now)
    val changed = rows.mapIndexedNotNull { i, row ->
        val line = now.lines[i].line
        if (line === now.machine[i] && row.machineText == null && row.machineWords == null) return@mapIndexedNotNull null
        val words = PackedWords.encode(line.words)
        if (line.text == row.text && words.contentEquals(row.words)) return@mapIndexedNotNull null
        check(rewrite(row.id, line.text, words) == 1)
        TranscriptLine(row.id, row.startMs, row.endMs, row.speakerId, line.text, edited = line.text != now.machine[i].text)
    }
    if (now.without.isEmpty()) return changed

    // Their number is their time, so one that comes later gets its place between those that are there.
    val taken = rows.mapTo(HashSet()) { it.idx }
    insertLines(
        now.without.map { line ->
            TranscriptSegmentEntity(
                transcriptId = run.id, idx = generateSequence(line.startMs.toInt()) { it + 1 }.first(taken::add), startMs = line.startMs, endMs = line.endMs,
                speakerId = null, text = line.text, words = PackedWords.encode(line.words), machineText = "", machineWords = ByteArray(0),
            )
        },
    )
    val before = rows.mapTo(HashSet()) { it.id }
    return changed + lines(run.id).filter { it.id !in before }.map { TranscriptLine(it.id, it.startMs, it.endMs, it.speakerId, it.text, it.edited) }
}
