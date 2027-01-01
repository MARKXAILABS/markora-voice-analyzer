package com.markxailabs.markora.transcribe

import androidx.room3.withWriteTransaction
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.db.ProviderRequestState
import com.markxailabs.markora.db.Submission
import com.markxailabs.markora.db.TranscriptChunkEntity
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.jobs.JobErrorKind
import com.markxailabs.markora.jobs.JobKind
import com.markxailabs.markora.transcript.Span
import com.markxailabs.markora.transcript.spansJson
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/** What may happen to a part now (#c-05-ledger). */
sealed interface SendDecision {
    /** It is paid for, and its answer is stored. */
    data class UseAnswer(val requestId: String) : SendDecision

    /** A request may be on its way: a second one would be paid twice. */
    data object Wait : SendDecision

    /** Send it. [resubmitOfId] names the request whose answer never came, or null for a part that was never charged. */
    data class Send(val resubmitOfId: String?) : SendDecision

    /** Lost, sent again by itself, and lost again: only the user can allow one more. */
    data class AskUser(val lostRequestId: String) : SendDecision

    /** It was paid and asking again would give the same, or it was refused as often as it may be ([Ledger.MAX_COMPLETE_5XX]). */
    data class GiveUp(val errorKind: JobErrorKind) : SendDecision

    /**
     * It timed out, and a run with the same audio planned it again, shorter: [payloadKey] is the key that this run's chunk row
     * holds now. The job takes over that row's spans and decides again; nothing is sent under the old key.
     */
    data class Replanned(val payloadKey: String) : SendDecision
}

/** The writes of one run, in their order; FAILED and LOST stand in for DONE. Named for the crash tests, as `CommitStep` is. */
enum class RunWrite { PART, UPLOADING, SENT, DONE, FAILED, LOST, LINES }

/** The end of a request could not be written. The ledger keeps it and writes it before it decides again. */
class EndNotWritten(
    /** An earlier pass could not write it either, so the job's attempt counts. */
    val stillNot: Boolean,
) : Exception()

/**
 * Who may send, and what became of it (D-01, D-06, #c-05-ledger). One row per submission, committed before the first byte,
 * and every answer stored here before anyone reads it. It sees the rows of this device only.
 *
 * A lost answer, or a 504, is sent again by itself once; after that only the user's yes allows one more. That is read from
 * the rows alone, so neither a restart nor a job's attempts nor a clock can start it afresh. So is the cap on refusals that say
 * nothing about the reason, [MAX_COMPLETE_5XX]. After a 504 the one send is a shorter one ([replanAndOpen]); the link between
 * the two rows keeps the count although the key is new.
 *
 * `open` only so that tests can kill the app or fail the disk at any [write].
 */
open class Ledger(private val db: VaultDatabase, private val clock: Clock, private val deviceId: String) {
    private val dao = db.providerRequestDao()

    /**
     * By request: the end that the disk refused so far, an answer with its bytes. Without it the row would look alive, and its part
     * would wait for ever. It is gone with the process: then the row ends by [sweepAtStartup].
     */
    private val kept = ConcurrentHashMap<String, suspend () -> Any>()

    /** Every write of a run goes through here, those of the job and of the assembler too. */
    open suspend fun <T> write(step: RunWrite, sql: suspend () -> T): T = sql()

    /** Throws [EndNotWritten] while a request that is over cannot be recorded, whichever part it belongs to. */
    suspend fun decide(payloadKey: String): SendDecision {
        var refused = false // one that the disk refuses again does not hold up the others: each may be an answer that is paid
        for ((id, end) in kept) if (tried(end) == null) refused = true else kept.remove(id)
        if (refused) throw EndNotWritten(stillNot = true)
        return rule(payloadKey)
    }

    /** 03-RESEARCH.md, Pattern 4. The newest row is the one inserted last. */
    private suspend fun rule(payloadKey: String): SendDecision {
        val rows = dao.submissions(deviceId, payloadKey)
        rows.firstOrNull { it.state == ProviderRequestState.DONE.name }?.let { return SendDecision.UseAnswer(it.id) }
        if (rows.any { it.state == ProviderRequestState.UPLOADING.name || it.state == ProviderRequestState.SENT.name }) return SendDecision.Wait
        val newest = rows.firstOrNull() ?: return SendDecision.Send(null)
        val status = newest.httpStatus
        if (status == 504) lastPlan(newest)?.let { return SendDecision.Replanned(it) }
        return when {
            newest.state == ProviderRequestState.LOST.name || status == 504 ->
                // A row that names another is a re-send already: the one that goes out by itself has been used.
                if (newest.resubmitOfId == null || newest.agreedAtMs != null) SendDecision.Send(newest.id) else SendDecision.AskUser(newest.id)
            status in 200..299 -> SendDecision.GiveUp(JobErrorKind.API_CHANGED)
            else -> gaveUp(rows)?.let { SendDecision.GiveUp(it) }
                ?: SendDecision.Send(newest.resubmitOfId) // this one was free; what it stood in for may not have been
        }
    }

    /**
     * Where the part of [timedOut] is planned now, or null when nobody planned it again. Followed to the end: a plan is changed
     * in place, so only the last key is one that a chunk row holds. Each step goes to a row inserted later, so it ends.
     */
    private suspend fun lastPlan(timedOut: Submission): String? {
        var key = dao.replannedAs(deviceId, timedOut.id) ?: return null
        while (true) {
            val newest = dao.submissions(deviceId, key).first()
            key = (if (newest.httpStatus == 504) dao.replannedAs(deviceId, newest.id) else null) ?: return key
        }
    }

    /** Whether [requestId] is a timeout of the part with this very key: then the part is planned shorter, not sent again as it is. */
    suspend fun timedOut(requestId: String, payloadKey: String): Boolean =
        dao.submissions(deviceId, payloadKey).any { it.id == requestId && it.httpStatus == 504 }

    /** The complete uploads that ended in an [unnamed] status since the user's last yes, the newest first. */
    private fun capped(rows: List<Submission>): List<Submission> = rows.takeWhile { it.agreedAtMs == null }
        .filter { row -> row.sentAtMs != null && row.httpStatus?.let(::unnamed) != null }

    /** The word of the newest of them once they are [MAX_COMPLETE_5XX], otherwise null. */
    private fun gaveUp(rows: List<Submission>): JobErrorKind? =
        capped(rows).takeIf { it.size >= MAX_COMPLETE_5XX }?.first()?.httpStatus?.let(::unnamed)

    /** The stored answer of a part, as [gzip] made it, or null while there is none. */
    suspend fun answer(payloadKey: String): ByteArray? = dao.answer(deviceId, payloadKey)

    /**
     * Writes the row that allows one send. False, and no row, when the rule no longer says exactly this send: it is asked again
     * in the transaction of the insert, so two jobs with the same audio cannot both get a yes. [recordingId] is the recording
     * whose job sends, for its cost.
     */
    suspend fun open(id: String, recordingId: String, payloadKey: String, uploadMs: Long, resubmitOfId: String?): Boolean =
        write(RunWrite.UPLOADING) {
            db.withWriteTransaction {
                val allowed = rule(payloadKey) == SendDecision.Send(resubmitOfId)
                if (allowed) dao.open(id, recordingId, deviceId, PROVIDER, payloadKey, uploadMs, resubmitOfId, clock.nowMs())
                allowed
            }
        }

    /**
     * [open] for a part that timed out: [chunk] gets the shorter [spans] and their [payloadKey] in its place, and the row that
     * allows the send names the timeout, [resubmitOfId], in one transaction. A new plan without that link would be a send that
     * neither the rule nor the database counts. False, and nothing changed, when the rule no longer says exactly this send.
     */
    suspend fun replanAndOpen(
        id: String, recordingId: String, chunk: TranscriptChunkEntity, spans: List<Span>, payloadKey: String, resubmitOfId: String,
    ): Boolean = write(RunWrite.UPLOADING) {
        db.withWriteTransaction {
            val allowed = rule(chunk.payloadKey) == SendDecision.Send(resubmitOfId)
            if (allowed) {
                val uploadMs = spans.sumOf { it.srcEndMs - it.srcStartMs }
                val changed = write(RunWrite.PART) {
                    db.transcriptDao().replanPart(chunk.transcriptId, chunk.idx, chunk.payloadKey, spansJson(spans), uploadMs, payloadKey)
                }
                check(changed == 1) { "the part has another plan" }
                dao.open(id, recordingId, deviceId, PROVIDER, payloadKey, uploadMs, resubmitOfId, clock.nowMs())
            }
            allowed
        }
    }

    /**
     * Returns only when SENT is committed. Any other end must throw: the last block of the upload waits for this. [costMicroUsd]
     * is the estimate for what is sent (D-05); the cost of a recording is the sum over its rows.
     */
    suspend fun markSent(id: String, costMicroUsd: Long? = null) = write(RunWrite.SENT) {
        check(dao.markSent(id, clock.nowMs(), costMicroUsd) == 1) { "the request is not uploading" }
    }

    /** The answer. One that cannot be stored now is kept too: it is paid, and asking again would be paid again. */
    suspend fun markDone(id: String, responseGz: ByteArray, httpStatus: Int) {
        // The provider's own request id stays inside the answer: reading it out first would be parsing before storing.
        end(id, { write(RunWrite.DONE) { dao.markDone(id, responseGz, providerRequestId = null, httpStatus, clock.nowMs()) } })
    }

    /** A lost row stays lost: an error that comes late does not say what was charged. */
    suspend fun markFailed(id: String, httpStatus: Int?, error: JobErrorKind) {
        end(id, { failed(id, httpStatus, error) })
    }

    /** No answer came. True when the whole upload may have arrived (LOST), false when it broke before that (FAILED). */
    suspend fun markBroken(id: String): Boolean = end(id, { broken(id) })

    private suspend fun failed(id: String, httpStatus: Int?, error: JobErrorKind) =
        write(RunWrite.FAILED) { dao.markFailed(id, httpStatus, error.name, clock.nowMs()) }

    private suspend fun broken(id: String): Boolean {
        val lost = write(RunWrite.LOST) { dao.markLost(id, clock.nowMs()) } == 1
        if (!lost) failed(id, null, JobErrorKind.NETWORK)
        return lost
    }

    /** Runs [sql] or, when it fails for good, keeps it for the next [decide] and throws [EndNotWritten]. */
    private suspend fun <T : Any> end(id: String, sql: suspend () -> T): T =
        tried(sql) ?: run {
            kept[id] = sql
            throw EndNotWritten(stillNot = false)
        }

    /** Null when all [TRIES] failed. The request is over whatever the app does now, so a cancelled job still writes its end. */
    private suspend fun <T : Any> tried(sql: suspend () -> T): T? = withContext(NonCancellable) {
        repeat(TRIES) {
            try {
                return@withContext sql()
            } catch (e: Exception) {
                AppLog.event("stt.ledger", "error" to e::class.simpleName)
            }
        }
        null
    }

    /** The user's yes to one more send. It is stored on the row that was lost, once. */
    suspend fun agree(requestId: String, nowMs: Long): Int = dao.agree(requestId, nowMs)

    /**
     * The user's own Retry of a part that the cap stopped: [MAX_COMPLETE_5XX] more. The yes is stored on the row that reached the
     * cap, so a second tap adds nothing. A part that stopped for another reason gets no yes here. Throws like [decide].
     */
    suspend fun agreeAfterCap(payloadKey: String) {
        if (decide(payloadKey) !is SendDecision.GiveUp) return
        val rows = dao.submissions(deviceId, payloadKey)
        if (gaveUp(rows) != null) agree(capped(rows).first().id, clock.nowMs())
    }

    /**
     * What the last process left behind (D-01): no upload of it is still running and nobody waits for its answers. Only
     * before the first pass of a process: later it would call a live request lost.
     */
    suspend fun sweepAtStartup() = db.withWriteTransaction {
        val now = clock.nowMs()
        val broken = dao.failUploading(deviceId, now)
        val lost = dao.loseSent(deviceId, now)
        val jobs = db.jobDao().requeueRunning(JobKind.TRANSCRIBE.name, now)
        AppLog.event("stt.sweep", "broken" to broken, "lost" to lost, "jobs" to jobs)
    }

    companion object {
        const val PROVIDER = "deepgram"
        private const val TRIES = 3

        /** So often a part goes out whole and is refused by a server error or an [unnamed] status, until the user says more (T-03-39-1). */
        const val MAX_COMPLETE_5XX = 3

        /**
         * The two default rows of #c-06-http: how a run is refused by a status that has no row of its own, or null for one that
         * has. [TranscribeJob] asks this too, so what it sends again and what the cap counts are the same statuses.
         */
        fun unnamed(status: Int): JobErrorKind? = when (status) {
            in 200..299, 400, 401, 402, 403, 408, 413, 415, 422, 429, 504 -> null
            in 500..599 -> JobErrorKind.HTTP_5XX
            else -> JobErrorKind.HTTP_4XX
        }
    }
}
