package com.markxailabs.markora.db

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * The job table is the scheduler of record (T-04, C-05). States and kinds are the `name`s of the
 * jvmCommon `JobState` / `JobKind` enums. Two lanes share the table (D-01): the statements that take `kinds` never touch a
 * row of another lane.
 */
@Dao
interface JobDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(job: JobEntity): Long

    /**
     * C-05: one row per (kind, recording) via `dedupeKey = recordingId` (insert IGNORE). An existing
     * FAILED/BLOCKED row of a recording that is not safe returns to QUEUED with attempt 0, so every
     * sync re-queues anything not safe (D-07; the sync itself holds back [verifyFailedSince]). A DONE row whose recording is no longer safe (its file was
     * found missing by the startup check, D-13) is re-queued the same way.
     */
    @Transaction
    suspend fun enqueue(kind: String, recordingId: String, nowMs: Long) {
        insertIgnore(newJob(kind, recordingId, dedupeKey = recordingId, nowMs))
        requeueIfNotSafe(kind, recordingId, nowMs)
    }

    /**
     * D-01: one job per run (`dedupeKey` = transcript id), so asking twice for one run queues it once. Its recording is safe already.
     *
     * [auto]: nobody asked for this run, the app queued it (D-05). The row says so with the word `auto` in `resultRef`, and
     * [finish] keeps it there; [autoQueued] finds these runs. On a run that a person asked for, the column holds what the job
     * reports, as for every other kind.
     */
    suspend fun enqueueTranscript(transcriptId: String, recordingId: String, nowMs: Long, auto: Boolean = false) {
        insertIgnore(newJob("TRANSCRIBE", recordingId, dedupeKey = transcriptId, nowMs).copy(resultRef = if (auto) "auto" else null))
    }

    /** The audio that this device queued by itself after [sinceMs], a run dated in the future included (D-05's flood guard). */
    @Query(
        """SELECT b.ext, b.sizeBytes, b.durationMs, $GUARD_LENGTH AS lengthMs, j.errorKind FROM transcript t
           JOIN job j ON j.kind = 'TRANSCRIBE' AND j.dedupeKey = t.id AND j.resultRef = 'auto'
           JOIN recording r ON r.id = t.recordingId JOIN audio_blob b ON b.sha256 = t.audioSha256
           WHERE t.deviceId = :deviceId AND t.createdAtMs > :sinceMs""",
    )
    suspend fun autoQueued(deviceId: String, sinceMs: Long): List<AutoQueuedRow>

    /** A run of this device for this recording, whatever became of it, or null. */
    @Query("SELECT id FROM transcript WHERE recordingId = :recordingId AND deviceId = :deviceId LIMIT 1")
    suspend fun anyRun(recordingId: String, deviceId: String): String?

    @Query(
        """UPDATE job SET state = 'QUEUED', attempt = 0, nextRunAtMs = :nowMs, errorKind = NULL,
           errorDetail = NULL, updatedAtMs = :nowMs
           WHERE kind = :kind AND dedupeKey = :recordingId AND state IN ('FAILED', 'BLOCKED', 'DONE')
             AND recordingId IN (
               SELECT r.id FROM recording r LEFT JOIN audio_blob b ON b.sha256 = r.audioSha256
               WHERE NOT (r.audioSha256 IS NOT NULL AND b.localLostAtMs IS NULL))""",
    )
    suspend fun requeueIfNotSafe(kind: String, recordingId: String, nowMs: Long): Int

    /** The user's own retry of a run that stopped: due now, its attempts at 0. It allows no send by itself; the ledger does (D-06). */
    @Query(
        """UPDATE job SET state = 'QUEUED', attempt = 0, nextRunAtMs = :nowMs, errorKind = NULL,
           errorDetail = NULL, updatedAtMs = :nowMs
           WHERE kind = 'TRANSCRIBE' AND dedupeKey = :transcriptId AND state IN ('FAILED', 'BLOCKED')""",
    )
    suspend fun retryTranscript(transcriptId: String, nowMs: Long): Int

    /** The user asked again for a run that waits: due now, and its attempts still count. One that is at work or over is left alone. */
    @Query(
        """UPDATE job SET nextRunAtMs = :nowMs, updatedAtMs = :nowMs
           WHERE kind = 'TRANSCRIBE' AND dedupeKey = :transcriptId AND state IN ('QUEUED', 'WAITING_REMOTE') AND nextRunAtMs > :nowMs""",
    )
    suspend fun hurryTranscript(transcriptId: String, nowMs: Long): Int

    /** The cause of a hold is gone, or is worth one more look: the runs held for one of [errorKinds] are due now, those held for another stay. */
    @Query(
        """UPDATE job SET state = 'QUEUED', nextRunAtMs = :nowMs, errorKind = NULL, errorDetail = NULL, updatedAtMs = :nowMs
           WHERE kind = 'TRANSCRIBE' AND state = 'BLOCKED' AND errorKind IN (:errorKinds)""",
    )
    suspend fun unblockTranscripts(errorKinds: List<String>, nowMs: Long): Int

    /** Startup only: a RUNNING job of [kind] has lost its process, so it is due now and does not wait for the dead lease. */
    @Query(
        """UPDATE job SET state = 'QUEUED', phase = NULL, leaseOwner = NULL, leaseUntilMs = NULL,
           nextRunAtMs = :nowMs, updatedAtMs = :nowMs WHERE kind = :kind AND state = 'RUNNING'""",
    )
    suspend fun requeueRunning(kind: String, nowMs: Long): Int

    /**
     * Recordings whose download failed verification after [sinceMs]. Such a failure is usually permanent and costs
     * a whole download, so a sync leaves these alone for a while; the user's own retry calls [enqueue] at once.
     */
    @Query(
        """SELECT dedupeKey FROM job WHERE kind = :kind AND state = 'FAILED' AND errorKind = 'VERIFY_FAILED'
           AND updatedAtMs > :sinceMs""",
    )
    suspend fun verifyFailedSince(kind: String, sinceMs: Long): List<String>

    @Query("SELECT * FROM job WHERE id = :id")
    suspend fun get(id: String): JobEntity?

    @Query("SELECT * FROM job WHERE kind = :kind AND dedupeKey = :key")
    suspend fun byDedupe(kind: String, key: String): JobEntity?

    @Query(
        """SELECT * FROM job WHERE kind IN (:kinds) AND nextRunAtMs <= :nowMs
           AND (state IN ('QUEUED', 'WAITING_REMOTE') OR (state = 'RUNNING' AND leaseUntilMs < :nowMs))
           ORDER BY nextRunAtMs, id LIMIT :limit""",
    )
    suspend fun due(kinds: List<String>, nowMs: Long, limit: Int = 50): List<JobEntity>

    /**
     * When the next unfinished job of [kinds] can run, or null: the end of a retry's backoff or of a remote wait, or the lease of
     * a RUNNING job whose runner may be dead. In the past when a job came due while a pass ran.
     */
    @Query(
        """SELECT MIN(CASE state WHEN 'RUNNING' THEN leaseUntilMs ELSE nextRunAtMs END) FROM job
           WHERE kind IN (:kinds) AND state IN ('QUEUED', 'WAITING_REMOTE', 'RUNNING')""",
    )
    suspend fun nextWakeAt(kinds: List<String>): Long?

    /**
     * The user asked for a sync or a retry, or has just signed in: a queued job stops waiting out its backoff (its
     * attempts still count), and one parked on the sign-in tries again; still signed out, it parks again.
     */
    @Query(
        """UPDATE job SET nextRunAtMs = :nowMs, updatedAtMs = :nowMs WHERE kind IN (:kinds) AND nextRunAtMs > :nowMs
           AND (state = 'QUEUED' OR (state = 'WAITING_REMOTE' AND errorKind = 'AUTH'))""",
    )
    suspend fun runNow(kinds: List<String>, nowMs: Long): Int

    /**
     * A rate limit: no waiting job of [kind] runs before [untilMs]; one that waits longer keeps its time. A RUNNING job
     * whose lease ran out has no runner left and waits as QUEUED; a live one is left to finish. The user's [runNow] still wins.
     */
    @Query(
        """UPDATE job SET state = CASE state WHEN 'RUNNING' THEN 'QUEUED' ELSE state END, phase = NULL,
             leaseOwner = NULL, leaseUntilMs = NULL, nextRunAtMs = :untilMs, updatedAtMs = :nowMs
           WHERE kind = :kind AND nextRunAtMs < :untilMs
             AND (state IN ('QUEUED', 'WAITING_REMOTE') OR (state = 'RUNNING' AND leaseUntilMs < :nowMs))""",
    )
    suspend fun pauseUntil(kind: String, untilMs: Long, nowMs: Long): Int

    /** C-05 claim: ONE update; returns 1 when this owner won the lease, 0 when another runner holds it. */
    @Query(
        """UPDATE job SET state = 'RUNNING', leaseOwner = :owner, leaseUntilMs = :leaseUntilMs, updatedAtMs = :nowMs
           WHERE id = :id AND nextRunAtMs <= :nowMs
             AND (state IN ('QUEUED', 'WAITING_REMOTE') OR (state = 'RUNNING' AND leaseUntilMs < :nowMs))""",
    )
    suspend fun claim(id: String, owner: String, nowMs: Long, leaseUntilMs: Long): Int

    @Query("UPDATE job SET leaseUntilMs = :leaseUntilMs WHERE id = :id AND leaseOwner = :owner AND state = 'RUNNING'")
    suspend fun renewLease(id: String, owner: String, leaseUntilMs: Long): Int

    /** The ETag a resumable partial belongs to (never a URL, C-03); null clears it (412 / restart). */
    @Query("UPDATE job SET remoteRef = :etag, updatedAtMs = :nowMs WHERE id = :id")
    suspend fun setRemoteRef(id: String, etag: String?, nowMs: Long): Int

    @Query("UPDATE job SET progressDone = :done, progressTotal = :total, updatedAtMs = :nowMs WHERE id = :id")
    suspend fun setProgress(id: String, done: Long, total: Long?, nowMs: Long): Int

    /** C-05 phase of a RUNNING job: RESOLVING, DOWNLOADING, VERIFYING, COMMITTING (`finish` clears it). */
    @Query("UPDATE job SET phase = :phase, updatedAtMs = :nowMs WHERE id = :id AND state = 'RUNNING'")
    suspend fun setPhase(id: String, phase: String, nowMs: Long): Int

    /**
     * D-07 / D-12: a BLOCKED disk-full job returns to QUEUED once the store has room for what is left of it
     * plus [marginBytes]; its partial and attempt count are kept.
     */
    @Query(
        """UPDATE job SET state = 'QUEUED', nextRunAtMs = :nowMs, errorKind = NULL, errorDetail = NULL, updatedAtMs = :nowMs
           WHERE kind IN (:kinds) AND state = 'BLOCKED' AND errorKind = 'DISK_FULL'
             AND COALESCE(progressTotal, 0) - COALESCE(progressDone, 0) + :marginBytes <= :freeBytes""",
    )
    suspend fun unblockIfSpace(kinds: List<String>, freeBytes: Long, marginBytes: Long, nowMs: Long): Int

    /**
     * Ends a run; only the lease holder can write (a stale runner's finish is a no-op). The mark `auto` of [enqueueTranscript]
     * outlasts what the run reports, or the flood guard would forget every run that is done.
     */
    @Query(
        """UPDATE job SET state = :state, phase = NULL, attempt = :attempt, nextRunAtMs = :nextRunAtMs,
           leaseOwner = NULL, leaseUntilMs = NULL, errorKind = :errorKind, errorDetail = :errorDetail,
           resultRef = CASE WHEN resultRef = 'auto' THEN resultRef ELSE COALESCE(:resultRef, resultRef) END, updatedAtMs = :nowMs
           WHERE id = :id AND leaseOwner = :owner""",
    )
    suspend fun finish(
        id: String,
        owner: String,
        state: String,
        attempt: Int,
        nextRunAtMs: Long,
        errorKind: String?,
        errorDetail: String?,
        resultRef: String?,
        nowMs: Long,
    ): Int
}

/** One run that the app queued by itself. [durationMs] is the vault's own length, [lengthMs] the one that the guard counts. */
class AutoQueuedRow(val ext: String, val sizeBytes: Long, val durationMs: Long?, val lengthMs: Long, val errorKind: String?)

@OptIn(ExperimentalUuidApi::class)
private fun newJob(kind: String, recordingId: String, dedupeKey: String, nowMs: Long) = JobEntity(
    id = Uuid.generateV7().toString(),
    kind = kind,
    recordingId = recordingId,
    dedupeKey = dedupeKey,
    state = "QUEUED",
    phase = null,
    attempt = 0,
    nextRunAtMs = nowMs,
    leaseOwner = null,
    leaseUntilMs = null,
    progressDone = null,
    progressTotal = null,
    remoteRef = null,
    resultRef = null,
    errorKind = null,
    errorDetail = null,
    createdAtMs = nowMs,
    updatedAtMs = nowMs,
)
