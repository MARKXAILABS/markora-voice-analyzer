package com.markxailabs.markora.desktop.transcribe

import com.markxailabs.markora.secrets.Secret
import java.math.BigDecimal
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.time.LocalDate

// What counts as proof that 30 hours came through (D-10). Fixed before the run, so that its result cannot shape the list.

/** One part of the recording: whether its answer is stored, and how long it took. */
internal class ProofPart(val done: Boolean, val tookMs: Long)

/** What `tools/proof/material.py` says about its recording: where it repeats itself, where somebody speaks, where the quiet lines are. */
internal class ProofLayout(val repeat: Repeat, val speech: List<Pair<Long, Long>>, val quietLines: List<Pair<Long, Long>>, val lengthMs: Long)

/** The builder's table of the 30 hours. Null when any row is not one of its own, or when it lacks what the pass list needs. */
internal fun proofLayout(table: List<String>): ProofLayout? {
    val (spoken, pieces) = table.partition { it.startsWith("SPEECH ") }
    val (quiet, long) = pieces.partition { it.startsWith("LAYOUT quiet_line ") }
    val repeat = repeatIn(long) ?: return null
    val speech = spoken.map { row ->
        val (from, to) = (SPEECH_ROW.matchEntire(row) ?: return null).destructured
        (from.toLong() to to.toLong()).also { if (it.first >= it.second) return null }
    }
    if (speech.isEmpty() || quiet.size != QUIET_LINES || repeatIn(quiet) == null) return null // the last one reads every row
    fun spans(rows: List<String>) = rows.map { row -> row.split(' ').let { it[2].toLong() to it[3].toLong() } }
    return ProofLayout(repeat, speech, spans(quiet), spans(long).maxOf { it.second })
}

private val SPEECH_ROW = Regex("SPEECH (\\d{1,12}) (\\d{1,12})")
private const val QUIET_LINES = 6

/** What Deepgram's own log holds of a run's requests. */
internal sealed interface LogCount {
    /** [entries] carry a tag of the run. Of the rows, [absent] are not in the log, and [answeredAbsent] of those had an answer. */
    class Read(val entries: Int, val absent: Int, val answeredAbsent: Int) : LogCount

    /** The key may not read the log. [reason] is one word. */
    class Unreadable(val reason: String) : LogCount
}

/** The app's side and Deepgram's. [noAnswer] of the [submissions] in the ledger have no HTTP status: cut by the kill, or lost. */
internal class ProofRequests(val submissions: Int, val noAnswer: Int, val log: LogCount) {
    /** One entry for every row that the log holds, and only a row without an answer may be missing there. */
    val equal: Boolean? = (log as? LogCount.Read)?.let { it.entries + it.absent == submissions && it.answeredAbsent == 0 }
}

/** The pass list of D-10 over the numbers of one run. [lines] are in the order of the transcript, [partsTotal] is the plan at the end. */
internal class ProofReport(
    private val partsTotal: Int,
    private val parts: List<ProofPart>,
    private val lines: List<SpokenLine>,
    private val layout: ProofLayout,
    private val kills: Int,
    private val requests: ProofRequests,
) {
    /** One line for each check with its number, then what it comes to. True when all of them pass. */
    fun print(): Boolean {
        val failed = ArrayList<String>()
        fun check(name: String, number: Any, ok: Boolean) {
            say(name, number)
            if (!ok) failed += name
        }
        val done = parts.count { it.done }
        check("parts_done", "$done/$partsTotal", done == partsTotal && done > 0)
        val slowest = parts.maxOfOrNull { it.tookMs } ?: 0
        check("slowest_part_s", BigDecimal.valueOf(slowest, 3).toPlainString(), slowest < PART_LIMIT_MS)
        val early = layout.speech.maxOf { it.second } - (lines.maxOfOrNull { it.endMs } ?: 0)
        check("last_word_gap_ms", early, early in -END_LIMIT_MS..END_LIMIT_MS)
        val back = lines.count { it.endMs < it.startMs } + lines.zipWithNext().count { (a, b) -> b.startMs < a.startMs }
        check("times_go_back", back, back == 0)
        val (gap, at) = longestGap()
        check("longest_gap_over_speech_ms", gap, gap <= GAP_LIMIT_MS)
        say("longest_gap_at_ms", at) // where to listen: the builder knows how loud it is there, not whether it is a voice
        val same = agreement(lines, layout.repeat).percent
        check("same_voice_pct", same?.toPlainString() ?: "none", same != null && same >= SAME_VOICE_PCT)
        val heard = layout.quietLines.count { (from, to) -> lines.any { it.startMs < to && it.endMs > from } }
        check("quiet_lines", "$heard/${layout.quietLines.size}", heard == layout.quietLines.size)
        check("forced_kills", kills, kills == 1)
        val (source, entries, absent) = when (val log = requests.log) {
            is LogCount.Read -> Triple("usage_log", log.entries, log.absent)
            is LogCount.Unreadable -> Triple("unreadable", "unknown", "unknown")
        }
        say("requests_source", source)
        // What nobody could count has not failed: it is among the things that this run cannot prove.
        check("requests", "$entries submissions: ${requests.submissions} no_answer: ${requests.noAnswer} absent: $absent", requests.equal != false)
        (requests.log as? LogCount.Unreadable)?.let { say("requests_reason", it.reason) }
        CANNOT_PROVE.forEach { say("cannot_prove", it) }
        if (requests.equal == null) say("cannot_prove", "that Deepgram got no request more than the ledger has: its log could not be read")
        say("checks_failed", failed.joinToString(",").ifEmpty { "none" })
        say("passed", if (failed.isEmpty()) "yes" else "no")
        return failed.isEmpty()
    }

    /**
     * The longest stretch of speech without a line over it, and where it begins. What comes after the last line is not counted: that
     * is the check of the last word, which allows more.
     */
    private fun longestGap(): Pair<Long, Long> {
        var longest = 0L to 0L
        fun gap(from: Long, to: Long) = layout.speech.forEach { (a, b) ->
            val start = maxOf(a, from)
            if (minOf(b, to) - start > longest.first) longest = minOf(b, to) - start to start
        }
        var at = 0L
        for (line in lines.sortedBy { it.startMs }) {
            if (line.startMs > at) gap(at, line.startMs)
            at = maxOf(at, line.endMs)
        }
        if (lines.isEmpty()) gap(0, Long.MAX_VALUE)
        return longest
    }

    private companion object {
        const val PART_LIMIT_MS = 600_000L
        const val END_LIMIT_MS = 5_000L
        const val GAP_LIMIT_MS = 2_000L
        val SAME_VOICE_PCT = BigDecimal(95)
        val CANNOT_PROVE = listOf(
            "accuracy on Plaud's microphone", "far or overlapping voices over a day", "Hinglish at length",
            "Plaud's own 30-hour file layout", "the Fold transcribing 30 hours alone",
        )
    }
}

// ---- Requests, counted at Deepgram

/** One row of the money ledger. [tag] is its id, which its request carried (D-11); it is never printed. */
internal class LedgerRow(val tag: String, val answered: Boolean)

/** Looks the [rows] up in Deepgram's log, from the day before [since] on. Any failure but "this key may not" is an exception: it says nothing. */
internal fun countRequests(rows: List<LedgerRow>, since: LocalDate, key: Secret, lookup: UsageLookup): ProofRequests {
    val tags = rows.map { it.tag }.toSet()
    require(tags.size == rows.size) { "two rows with one id" }
    val log = try {
        val held = lookup.tagged(tags, since.minusDays(1), key)
        LogCount.Read(held.values.sum(), rows.count { it.tag !in held }, rows.count { it.answered && it.tag !in held })
    } catch (e: LogRefused) {
        if (e.status != 403) throw e
        LogCount.Unreadable("status_403")
    }
    return ProofRequests(rows.size, rows.count { !it.answered }, log)
}

// ---- The one forced kill

private fun marker(folder: Path) = folder.resolve("killed.txt")

/** How often the run in [folder] was killed on purpose. */
internal fun forcedKills(folder: Path): Int = if (Files.exists(marker(folder))) 1 else 0

/**
 * Kills this process once in the life of the run in [folder]: from a third of its parts on (of the plan as it is then), and while a
 * part is being uploaded or waited for. The marker is written first, so the run that goes on finds it and never comes here again.
 * True when there is nothing left to watch for.
 */
internal fun killOnce(folder: Path, kill: () -> Unit = ::killThisProcess): Boolean {
    if (forcedKills(folder) > 0) return true
    val (done, total, underWay) = readOnly(
        folder.resolve("vault.db"),
        """SELECT COALESCE(progressDone, 0), COALESCE(progressTotal, 0), EXISTS(SELECT 1 FROM provider_request WHERE state IN ('UPLOADING', 'SENT'))
           FROM job WHERE kind = 'TRANSCRIBE' ORDER BY createdAtMs DESC, rowid DESC LIMIT 1""",
    ).firstOrNull()?.split('|')?.map { it.toInt() } ?: return false
    if (total == 0 || done * 3 < total || underWay == 0) return false
    Files.writeString(marker(folder), "$done of $total\n", CREATE_NEW)
    kill()
    return true
}

/** SIGKILL. Java refuses to do it to itself, and [Runtime.halt] would be an exit that `detach.py` does not take for a crash. */
internal fun killThisProcess() {
    ProcessBuilder("/bin/kill", "-KILL", ProcessHandle.current().pid().toString()).start().waitFor()
}
