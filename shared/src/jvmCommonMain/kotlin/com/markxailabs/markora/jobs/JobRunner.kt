package com.markxailabs.markora.jobs

import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.core.Ids
import com.markxailabs.markora.db.JobEntity
import com.markxailabs.markora.db.VaultDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

enum class JobKind { DOWNLOAD_AUDIO, TRANSCRIBE }

/** C-05. WAITING_REMOTE never fails; BLOCKED keeps the partial; FAILED is "Needs attention". */
enum class JobState { QUEUED, RUNNING, WAITING_REMOTE, BLOCKED, FAILED, DONE }

/**
 * Stored by name; new ones go at the end. For a transcript (D-06): MAYBE_CHARGED = nothing more is sent without the user's
 * yes; NO_CREDIT = the account is empty; REJECTED_AUDIO = the provider cannot read the file; TOO_LONG = the file is longer or
 * larger than one of its format may be, and nothing was sent (D-03).
 */
enum class JobErrorKind {
    NETWORK, HTTP_4XX, HTTP_5XX, URL_EXPIRED, DISK_FULL, VERIFY_FAILED, REMOTE_NOT_READY, AUTH, API_CHANGED,
    MAYBE_CHARGED, NO_CREDIT, REJECTED_AUDIO, TOO_LONG,
}

sealed interface JobOutcome {
    data class Done(val resultRef: String?) : JobOutcome
    /** [local]: this device failed, not the network and not the provider. Stored as the word `local` in `job.errorDetail` (#c-07-lane). */
    data class Retry(
        val errorKind: JobErrorKind,
        val countsAsAttempt: Boolean = true,
        val local: Boolean = false,
        /** Something was finished in this run, so the failures before it no longer count: the backoff starts again at attempt 1. */
        val madeProgress: Boolean = false,
    ) : JobOutcome

    /** WAITING_REMOTE until [untilMs]; never fails (Plaud upload unfinished, or the account needs reconnecting). */
    data class WaitRemote(val untilMs: Long, val errorKind: JobErrorKind = JobErrorKind.REMOTE_NOT_READY) : JobOutcome
    data class Blocked(val errorKind: JobErrorKind) : JobOutcome

    /** The server asked for quiet: this job and every other waiting one of its kind run no earlier than [untilMs]; no attempt counts. */
    data class RateLimited(val untilMs: Long) : JobOutcome

    /** FAILED at once, no backoff (used for VERIFY_FAILED). */
    data class Failed(val errorKind: JobErrorKind) : JobOutcome
}

fun interface JobHandler {
    suspend fun run(job: JobEntity): JobOutcome
}

/**
 * Runs due jobs (C-05, T-04): claim with one UPDATE (5-minute lease, renewed every 60 s while running),
 * run the kind's handler, finish as lease holder. The table is the scheduler of record; wake sources only
 * call [runDue]. Backoff: `min(30 s × 2^(attempt−1), 6 h)`; the attempt whose delay reaches 6 h ends FAILED
 * ("Needs attention"), and the next sync's `JobDao.enqueue` re-queues it (D-07). [freeBytes] is the vault's
 * usable space (`VaultStore::freeBytes`); unknown = try again and let the handler's pre-flight decide.
 */
class JobRunner(
    private val db: VaultDatabase,
    private val handlers: Map<JobKind, JobHandler>,
    private val clock: Clock,
    private val owner: String = Ids.newV7(),
    private val freeBytes: () -> Long = { Long.MAX_VALUE },
) {
    /** The names of the kinds this runner has a handler for: it reads and changes jobs of no other kind (D-01). */
    val kinds: List<String> = handlers.keys.map { it.name }

    /** BLOCKED/DISK_FULL jobs return to QUEUED when [free] covers what is left plus the D-07 margin. */
    suspend fun unblockIfSpace(free: Long = freeBytes()): Int =
        db.jobDao().unblockIfSpace(kinds, free, SPACE_MARGIN_BYTES, clock.nowMs())

    suspend fun runDue(maxParallel: Int = 2) {
        unblockIfSpace()
        val tried = HashSet<String>()
        val permits = Semaphore(maxParallel)
        while (true) {
            val batch = db.jobDao().due(kinds, clock.nowMs()).filter { tried.add(it.id) }
            if (batch.isEmpty()) return
            coroutineScope {
                for (job in batch) launch { permits.withPermit { runOne(job) } }
            }
        }
    }

    private suspend fun runOne(job: JobEntity) {
        val dao = db.jobDao()
        val now = clock.nowMs()
        if (dao.claim(job.id, owner, now, now + LEASE_MS) != 1) return
        val (outcome, detail) = coroutineScope {
            val renew = launch {
                while (true) {
                    delay(RENEW_MS)
                    dao.renewLease(job.id, owner, clock.nowMs() + LEASE_MS)
                }
            }
            try {
                runHandler(job)
            } finally {
                renew.cancel()
            }
        }
        val end = clock.nowMs()
        // Before this job ends, so that the rest of this pass can no longer claim one of them (P3-WR-12).
        if (outcome is JobOutcome.RateLimited) dao.pauseUntil(job.kind, outcome.untilMs, end)
        val (state, attempt, next, error) = when (outcome) {
            is JobOutcome.Done -> Row(JobState.DONE, job.attempt, end, null)
            is JobOutcome.Retry -> {
                val attempt = if (outcome.madeProgress) 1 else job.attempt + if (outcome.countsAsAttempt) 1 else 0
                val delay = backoffMs(attempt)
                if (outcome.countsAsAttempt && delay >= MAX_BACKOFF_MS) Row(JobState.FAILED, attempt, end, outcome.errorKind)
                else Row(JobState.QUEUED, attempt, end + delay, outcome.errorKind)
            }
            is JobOutcome.WaitRemote -> Row(JobState.WAITING_REMOTE, job.attempt, outcome.untilMs, outcome.errorKind)
            is JobOutcome.Blocked -> Row(JobState.BLOCKED, job.attempt, end, outcome.errorKind)
            is JobOutcome.RateLimited -> Row(JobState.QUEUED, job.attempt, outcome.untilMs, JobErrorKind.NETWORK)
            is JobOutcome.Failed -> Row(JobState.FAILED, job.attempt + 1, end, outcome.errorKind)
        }
        dao.finish(
            id = job.id,
            owner = owner,
            state = state.name,
            attempt = attempt,
            nextRunAtMs = next,
            errorKind = error?.name,
            errorDetail = detail,
            resultRef = (outcome as? JobOutcome.Done)?.resultRef,
            nowMs = end,
        )
        AppLog.event("job", "kind" to job.kind, "state" to state.name, "error" to error?.name, "attempt" to attempt)
    }

    /** The outcome plus an errorDetail: `local`, or for an unexpected throw the exception's class simple name only (T-12). */
    private suspend fun runHandler(job: JobEntity): Pair<JobOutcome, String?> {
        val handler = handlers[JobKind.entries.firstOrNull { it.name == job.kind }]
            ?: return JobOutcome.Failed(JobErrorKind.API_CHANGED) to "no-handler"
        return try {
            handler.run(job).let { it to if (it is JobOutcome.Retry && it.local) "local" else null }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A handler bug must not strand the row in RUNNING: retry, recording the class name only.
            JobOutcome.Retry(JobErrorKind.NETWORK) to (e::class.simpleName ?: "Exception")
        }
    }

    private data class Row(val state: JobState, val attempt: Int, val next: Long, val error: JobErrorKind?)

    companion object {
        private const val LEASE_MS = 300_000L
        private const val RENEW_MS = 60_000L
        const val BASE_BACKOFF_MS = 30_000L
        const val MAX_BACKOFF_MS = 6 * 3_600_000L

        /** D-07: room a download needs beyond its remaining bytes before it runs (pre-flight and unblock). */
        const val SPACE_MARGIN_BYTES = 200L * 1024 * 1024

        /** C-05: `min(30 s × 2^(attempt−1), 6 h)`; attempt 0 (a retry that did not count) waits 30 s. */
        fun backoffMs(attempt: Int): Long {
            if (attempt <= 1) return BASE_BACKOFF_MS
            val shift = minOf(attempt - 1, 20) // 30 s × 2^20 is far past the cap; no overflow
            return minOf(BASE_BACKOFF_MS shl shift, MAX_BACKOFF_MS)
        }
    }
}
