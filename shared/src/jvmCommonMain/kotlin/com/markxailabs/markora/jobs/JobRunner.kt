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

enum class JobKind { DOWNLOAD_AUDIO }

/** C-05. WAITING_REMOTE never fails; BLOCKED keeps the partial; FAILED is "Needs attention". */
enum class JobState { QUEUED, RUNNING, WAITING_REMOTE, BLOCKED, FAILED, DONE }

enum class JobErrorKind { NETWORK, HTTP_4XX, HTTP_5XX, URL_EXPIRED, DISK_FULL, VERIFY_FAILED, REMOTE_NOT_READY, AUTH, API_CHANGED }

sealed interface JobOutcome {
    data class Done(val resultRef: String?) : JobOutcome
    data class Retry(val errorKind: JobErrorKind, val countsAsAttempt: Boolean = true) : JobOutcome
    data class WaitRemote(val untilMs: Long) : JobOutcome
    data class Blocked(val errorKind: JobErrorKind) : JobOutcome

    /** FAILED at once, no backoff (used for VERIFY_FAILED). */
    data class Failed(val errorKind: JobErrorKind) : JobOutcome
}

fun interface JobHandler {
    suspend fun run(job: JobEntity): JobOutcome
}

/**
 * Runs due jobs (C-05, T-04): claim with one UPDATE (5-minute lease, renewed every 60 s while running),
 * run the kind's handler, finish as lease holder. The table is the scheduler of record; wake sources only
 * call [runDue]. Backoff is a flat 30 s until 02-04 adds the C-05 curve.
 */
class JobRunner(
    private val db: VaultDatabase,
    private val handlers: Map<JobKind, JobHandler>,
    private val clock: Clock,
    private val owner: String = Ids.newV7(),
) {
    suspend fun runDue(maxParallel: Int = 2) {
        val tried = HashSet<String>()
        val permits = Semaphore(maxParallel)
        while (true) {
            val batch = db.jobDao().due(clock.nowMs()).filter { tried.add(it.id) }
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
        val (state, attempt, next, error) = when (outcome) {
            is JobOutcome.Done -> Row(JobState.DONE, job.attempt, end, null)
            is JobOutcome.Retry ->
                Row(JobState.QUEUED, job.attempt + if (outcome.countsAsAttempt) 1 else 0, end + RETRY_MS, outcome.errorKind)
            is JobOutcome.WaitRemote -> Row(JobState.WAITING_REMOTE, job.attempt, outcome.untilMs, JobErrorKind.REMOTE_NOT_READY)
            is JobOutcome.Blocked -> Row(JobState.BLOCKED, job.attempt, end, outcome.errorKind)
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

    /** The outcome plus an errorDetail (exception class simple name only, T-12) for an unexpected throw. */
    private suspend fun runHandler(job: JobEntity): Pair<JobOutcome, String?> {
        val handler = handlers[JobKind.entries.firstOrNull { it.name == job.kind }]
            ?: return JobOutcome.Failed(JobErrorKind.API_CHANGED) to "no-handler"
        return try {
            handler.run(job) to null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A handler bug must not strand the row in RUNNING: retry, recording the class name only.
            JobOutcome.Retry(JobErrorKind.NETWORK) to (e::class.simpleName ?: "Exception")
        }
    }

    private data class Row(val state: JobState, val attempt: Int, val next: Long, val error: JobErrorKind?)

    private companion object {
        const val LEASE_MS = 300_000L
        const val RENEW_MS = 60_000L
        const val RETRY_MS = 30_000L
    }
}
