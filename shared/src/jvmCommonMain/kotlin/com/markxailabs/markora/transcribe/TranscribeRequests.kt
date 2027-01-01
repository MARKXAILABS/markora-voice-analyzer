package com.markxailabs.markora.transcribe

import androidx.room3.useReaderConnection
import androidx.room3.withWriteTransaction
import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.core.HlcStamps
import com.markxailabs.markora.core.Ids
import com.markxailabs.markora.db.TranscriptChunkEntity
import com.markxailabs.markora.db.TranscriptEntity
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.jobs.JobErrorKind
import com.markxailabs.markora.jobs.JobKind
import com.markxailabs.markora.transcript.SttParams
import com.markxailabs.markora.transcript.SttPrice
import java.io.IOException

/** What became of a request for a transcript (#c-08-requests). */
sealed interface RequestResult {
    /** The run that is, or already was, on its way. */
    data class Queued(val transcriptId: String) : RequestResult

    /** This device has the result for these settings already: nothing is sent. */
    data class KeptResult(val transcriptId: String) : RequestResult

    /** The audio is not in this device's vault. */
    data object NotSafe : RequestResult

    /** No such recording. */
    data object Unknown : RequestResult
}

/**
 * What a run came to, for the proof runner (#c-13-runner): numbers, enum words and a protocol name. It is printed into files of a
 * public repository, so no text, name, id or key may ever join it (T-03-05-3).
 */
data class RunFacts(
    /** A `JobState` name. */
    val state: String,
    val partsDone: Long,
    val partsTotal: Long,
    /** What was planned to be sent, in ms of audio. */
    val uploadMs: Long,
    /** The length Deepgram reports for it; null until every part has a readable answer. */
    val reportedMs: Long?,
    val words: Long,
    val speakers: Long,
    /** From the request to its finished lines; null until then. */
    val wallMs: Long?,
    val expectedMicroUsd: Long,
    /** Of the latest submission. */
    val httpStatus: Int?,
    /** Of the latest answer in this process: it is not stored. */
    val httpVersion: String?,
    /** A `JobErrorKind` name. */
    val error: String?,
)

/**
 * Asking for a transcript (D-02, D-04). The look for a run that is already there and the insert of a new one are one write
 * transaction, so two quick taps give one run, one job and one paid request. [wake] starts the lane; nobody waits for it.
 *
 * What is kept is looked for in this device's rows only, on purpose: another device's payment is not known here before that
 * device's data arrives, in Phase 5 or 8, so until then the same recording can be paid once on each device (D-04).
 */
class TranscribeRequests(
    private val db: VaultDatabase,
    private val clock: Clock,
    private val deviceId: String,
    private val wake: () -> Unit = {},
    private val httpVersion: () -> String? = { null },
    /** The app hands in the one its lane uses: a request whose end is not written yet is known to that one alone. */
    private val ledger: Ledger = Ledger(db, clock, deviceId),
    /** The app hands in `AppGraph.nextHlc`, the one source of stamps in a process. */
    private val nextHlc: suspend () -> String = HlcStamps(clock, deviceId, db.transcriptDao()::greatestHlc)::next,
) {
    private val assembler = Assembler(db, ledger, clock, nextHlc)

    /**
     * [language] is a Deepgram code or `multi`. The same recording with the same settings has one run: when it is complete it
     * becomes the current one, with the edits of today in it, and nothing is sent; otherwise, also when it failed, it is due now.
     * That allows no send which the [Ledger] does not allow, so asking again is no yes to a second charge ([tryAgainAnyway]).
     *
     * [auto]: the app asks by itself ([AutoTranscribe]). Then a recording that has any run of this device is left alone, also
     * when a tap has made that run since, and a run that will cost something is marked for the flood guard (D-05).
     */
    suspend fun request(recordingId: String, language: String, auto: Boolean = false): RequestResult {
        val params = SttParams.query(language)
        val result = db.withWriteTransaction {
            if (auto) db.jobDao().anyRun(recordingId, deviceId)?.let { return@withWriteTransaction RequestResult.Queued(it) }
            val recording = db.recordingDao().getById(recordingId) ?: return@withWriteTransaction RequestResult.Unknown
            val sha = recording.audioSha256 ?: return@withWriteTransaction RequestResult.NotSafe
            val blob = db.audioBlobDao().get(sha)
            if (blob == null || blob.localLostAtMs != null) return@withWriteTransaction RequestResult.NotSafe
            val runs = db.transcriptDao()
            val now = clock.nowMs()
            val same = runs.sameRun(recordingId, deviceId, sha, params)
            if (same?.completedAtMs != null) {
                assembler.reapplyEdits(same.id) // here, not after the commit: a kill in between would leave it without them for good
                runs.makeCurrent(same.id, nextHlc())
                return@withWriteTransaction RequestResult.KeptResult(same.id)
            }
            if (same != null) {
                if (db.jobDao().retryTranscript(same.id, now) == 0) db.jobDao().hurryTranscript(same.id, now)
                return@withWriteTransaction RequestResult.Queued(same.id)
            }
            val run = TranscriptEntity(
                id = Ids.newV7(), recordingId = recordingId, audioSha256 = sha, deviceId = deviceId, provider = Ledger.PROVIDER,
                model = MODEL, language = language, params = params, createdAtMs = now,
            )
            val costs = !runs.isPaid(deviceId, sha, params)
            runs.insertRun(run)
            db.jobDao().enqueueTranscript(run.id, recordingId, now, auto = auto && costs)
            RequestResult.Queued(run.id)
        }
        if (result is RequestResult.Queued) wake()
        return result
    }

    /**
     * Whether [request] would be served from answers that are paid for and stored, so that the dialog names no price. False for a
     * run that is held or given up without an answer: [request] sends nothing for it either, but there is no kept result.
     */
    suspend fun isPaid(recordingId: String, language: String): Boolean {
        val sha = db.recordingDao().getById(recordingId)?.audioSha256 ?: return false
        return db.transcriptDao().isPaid(deviceId, sha, SttParams.query(language))
    }

    /**
     * The user's yes after an answer was lost twice (D-06): one more send, which may be charged again. The yes is stored first
     * and the run queued second, so a kill in between loses nothing. A second tap finds no part that still asks.
     */
    suspend fun tryAgainAnyway(transcriptId: String) = again(transcriptId) { payloadKey ->
        val next = ledger.decide(payloadKey)
        if (next is SendDecision.AskUser) ledger.agree(next.lostRequestId, clock.nowMs())
    }

    /**
     * The user's Retry of a run that failed (D-06): three more complete uploads for a part that the cap stopped. It is no yes to a
     * second charge, which is [tryAgainAnyway], and a paid answer that cannot be used is not asked for again.
     */
    suspend fun retry(transcriptId: String) = again(transcriptId, ledger::agreeAfterCap)

    private suspend fun again(transcriptId: String, yes: suspend (payloadKey: String) -> Unit) {
        try {
            for (part in db.transcriptDao().parts(transcriptId)) yes(part.payloadKey)
        } catch (_: EndNotWritten) {
            // Nothing to agree to before that end is written; the run's next pass tries it again.
        }
        db.jobDao().retryTranscript(transcriptId, clock.nowMs())
        wake()
    }

    /** A key was saved: the runs held for the key go on. */
    suspend fun keyChanged() = unblock(JobErrorKind.AUTH)

    /** The user says there is credit again: the runs held for it go on, and no run waits out its backoff. */
    suspend fun tryNow() {
        db.jobDao().runNow(listOf(JobKind.TRANSCRIBE.name), clock.nowMs())
        unblock(JobErrorKind.NO_CREDIT)
    }

    /**
     * The app was opened (D-06): each run held for missing credit is asked about once more, and a 402 holds it again. Only a
     * person may bring this about, by the opening or by [tryNow]. From a timer, a worker or the lane's own start it would send
     * the audio again and again with nobody there (T-03-39-5).
     */
    suspend fun appOpened() = unblock(JobErrorKind.NO_CREDIT)

    private suspend fun unblock(held: JobErrorKind) {
        db.jobDao().unblockTranscripts(listOf(held.name), clock.nowMs())
        wake()
    }

    /** The numbers of one run of this device, or null when there is no such run. */
    suspend fun facts(transcriptId: String): RunFacts? {
        val run = db.transcriptDao().get(transcriptId) ?: return null
        val job = db.jobDao().byDedupe(JobKind.TRANSCRIBE.name, transcriptId) ?: return null
        val parts = db.transcriptDao().parts(transcriptId)
        val uploadMs = parts.sumOf { it.uploadMs }
        return RunFacts(
            state = job.state,
            partsDone = job.progressDone ?: 0,
            partsTotal = job.progressTotal ?: 0,
            uploadMs = uploadMs,
            reportedMs = reportedMs(parts),
            words = number("SELECT SUM(LENGTH(words)) / $BYTES_PER_WORD FROM transcript_segment WHERE transcriptId = ?", transcriptId) ?: 0,
            speakers = number("SELECT COUNT(DISTINCT speakerId) FROM transcript_segment WHERE transcriptId = ?", transcriptId) ?: 0,
            wallMs = run.completedAtMs?.let { it - run.createdAtMs },
            expectedMicroUsd = SttPrice.microUsd(uploadMs, run.language),
            httpStatus = number(
                """SELECT httpStatus FROM provider_request WHERE deviceId = ? AND payloadKey IN
                   (SELECT payloadKey FROM transcript_chunk WHERE transcriptId = ?) ORDER BY rowid DESC LIMIT 1""",
                deviceId, transcriptId,
            )?.toInt(),
            httpVersion = httpVersion(),
            error = job.errorKind,
        )
    }

    private suspend fun reportedMs(parts: List<TranscriptChunkEntity>): Long? {
        if (parts.isEmpty()) return null
        return parts.sumOf { part ->
            val stored = db.providerRequestDao().answer(deviceId, part.payloadKey) ?: return null
            try {
                DeepgramAnswer.parse(gunzip(stored, DeepgramClient.MAX_ANSWER_BYTES)).durationMs
            } catch (_: IOException) {
                return null
            } catch (_: IllegalArgumentException) { // not an answer; the message can quote it
                return null
            }
        }
    }

    /** The first number of a read-only [sql], or null when there is none. */
    private suspend fun number(sql: String, vararg args: String): Long? = db.useReaderConnection { c ->
        c.usePrepared(sql) { st ->
            args.forEachIndexed { i, arg -> st.bindText(i + 1, arg) }
            if (st.step() && !st.isNull(0)) st.getLong(0) else null
        }
    }

    private companion object {
        /** Four Int32 per word (`PackedWords`). */
        const val BYTES_PER_WORD = 16

        /** The model that `SttParams.DEFAULT_QUERY` names. */
        const val MODEL = "nova-3"
    }
}
