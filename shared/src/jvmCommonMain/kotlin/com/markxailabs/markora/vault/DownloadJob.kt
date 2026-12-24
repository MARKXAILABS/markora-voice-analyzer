package com.markxailabs.markora.vault

import androidx.room3.withWriteTransaction
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.db.AudioBlobEntity
import com.markxailabs.markora.db.JobEntity
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.jobs.JobErrorKind
import com.markxailabs.markora.jobs.JobHandler
import com.markxailabs.markora.jobs.JobOutcome
import com.markxailabs.markora.jobs.JobRunner
import com.markxailabs.markora.net.Audience
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.plaud.PlaudError
import com.markxailabs.markora.plaud.PlaudSource
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.contentLength
import io.ktor.utils.io.jvm.javaio.toInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.file.Files
import java.security.MessageDigest

/**
 * DOWNLOAD_AUDIO handler (D-07, D-09, C-04, C-05, T-04). Per attempt: a fresh presigned URL from
 * `get_file` (a local val only: never persisted, logged or put in an exception), then a GET through the
 * S3_DOWNLOAD audience (no Authorization) streamed into `staging/<recordingId>.part` while hashing.
 *
 * - Resume: a partial plus the ETag in `job.remoteRef` → `Range: bytes=<size>-` + `If-Match`; 206 appends,
 *   200 (range ignored) discards and writes fresh, 412 (object changed) or 416 discards, clears the ETag
 *   and restarts from zero; a 416 saying the partial is already whole goes straight to verify. A partial that
 *   verification could not check (a multipart ETag, not Ogg) is not resumed: it starts from zero.
 * - 403 (URL expired) re-resolves up to twice inside the attempt, then `Retry(URL_EXPIRED)` not counted.
 * - Disk full (pre-flight or a write that fails with no space) → `Blocked(DISK_FULL)`, partial kept.
 * - Upload unfinished or account needing reconnect → `WaitRemote` (never fails, T-17).
 * - Rate limited (429) → `RateLimited`: every download waits out Plaud's Retry-After.
 * - A body shorter than its declared total keeps the partial and retries (resume next time).
 * - A commit that fails verification quarantines the bytes → `Failed(VERIFY_FAILED)` → DAMAGED.
 * Errors are logged as enum words and HTTP status only (T-12).
 */
class DownloadJob(
    private val db: VaultDatabase,
    private val vault: VaultStore,
    private val plaud: PlaudSource,
    private val http: HttpClients,
    private val clock: Clock,
) : JobHandler {
    override suspend fun run(job: JobEntity): JobOutcome {
        val recordingId = job.recordingId ?: return JobOutcome.Failed(JobErrorKind.API_CHANGED)
        val rec = db.recordingDao().getById(recordingId) ?: return JobOutcome.Failed(JobErrorKind.API_CHANGED)
        rec.audioSha256?.let { sha ->
            // Safe (C-04): stored and not marked lost. A lost file (startup check) is downloaded again.
            if (db.audioBlobDao().get(sha)?.localLostAtMs == null) return JobOutcome.Done(sha)
        }

        phase(job, "RESOLVING")
        var resolved = when (val r = resolve(rec.sourceKey)) {
            is Resolved.Url -> r
            is Resolved.Outcome -> return r.outcome
        }
        var etag = job.remoteRef
        var resolves = 0
        var restarts = 0
        phase(job, "DOWNLOADING")
        val fetched: Fetch.Complete
        while (true) {
            when (val f = fetch(job, recordingId, resolved.url, etag)) {
                is Fetch.Complete -> { fetched = f; break }
                is Fetch.Expired -> {
                    if (++resolves > MAX_RESOLVES) return JobOutcome.Retry(JobErrorKind.URL_EXPIRED, countsAsAttempt = false)
                    resolved = when (val r = resolve(rec.sourceKey)) {
                        is Resolved.Url -> r // the duration is refreshed with the URL
                        is Resolved.Outcome -> return r.outcome
                    }
                }
                is Fetch.Restart -> {
                    vault.discardStaging(recordingId)
                    etag = null
                    db.jobDao().setRemoteRef(job.id, null, clock.nowMs())
                    if (++restarts > MAX_RESTARTS) return JobOutcome.Retry(JobErrorKind.HTTP_4XX)
                }
                is Fetch.Stop -> {
                    AppLog.event("download", "outcome" to f.outcome::class.simpleName, "status" to f.status)
                    return f.outcome
                }
            }
        }

        phase(job, "VERIFYING")
        val staging = vault.stagingFile(recordingId)
        val durationRaw = resolved.durationRaw
        val expect = Expectation(fetched.total, fetched.etag, rec.durationMs, SourceKind.PLAUD, fetched.sha256, apiDurationRaw = durationRaw)
        val result = vault.commit(staging, expect)
        // C-01 `FACT O-5 etag_plain_md5`: only when a plain 32-hex ETag was actually compared with the bytes' MD5.
        if (fetched.etag?.let(::isPlainMd5) == true) {
            when {
                result is CommitResult.Committed -> AppLog.fact("O-5 etag_plain_md5", "yes")
                (result as CommitResult.Rejected).reason == RejectReason.ETAG_MISMATCH -> AppLog.fact("O-5 etag_plain_md5", "no")
            }
        }
        // C-01: the container and duration-unit facts settle two gap unknowns on the live run (never a guessed value).
        when (result) {
            is CommitResult.Committed -> {
                AppLog.fact("PLAUD audio container", if (result.ext == "ogg" && result.durationMs != null) "ogg-opus" else result.ext)
                AppLog.fact(
                    "PLAUD duration_unit",
                    when {
                        durationRaw == null -> "unreported"
                        result.durationMs == null -> "unmeasured"
                        else -> VaultVerify.durationUnit(durationRaw, result.durationMs).name.lowercase()
                    },
                )
            }
            is CommitResult.Rejected -> when (result.reason) {
                RejectReason.UNSUPPORTED_FORMAT -> AppLog.fact("PLAUD audio container", if (startsWith(staging, ZIP_MAGIC)) "zip" else "unsupported")
                RejectReason.DURATION_MISMATCH -> AppLog.fact("PLAUD duration_unit", "none")
                else -> Unit
            }
        }
        val committed = when (val r = result) {
            is CommitResult.Rejected -> {
                vault.quarantine(staging, r.reason)
                db.jobDao().setRemoteRef(job.id, null, clock.nowMs())
                AppLog.event("download", "outcome" to "Failed", "error" to JobErrorKind.VERIFY_FAILED.name, "reason" to r.reason.name)
                return JobOutcome.Failed(JobErrorKind.VERIFY_FAILED)
            }
            is CommitResult.Committed -> r
        }

        phase(job, "COMMITTING")
        val now = clock.nowMs()
        val bound = db.withWriteTransaction {
            db.audioBlobDao().insertIgnore(
                AudioBlobEntity(
                    sha256 = committed.sha256,
                    md5 = committed.md5,
                    sizeBytes = committed.sizeBytes,
                    ext = committed.ext,
                    mime = committed.mime,
                    durationMs = committed.durationMs,
                    decodeStatus = "UNCHECKED",
                    verifiedAtMs = now,
                    verifyMethod = committed.verifyMethod,
                    verifyWarning = committed.verifyWarning,
                    firstRecordingId = recordingId,
                    localLostAtMs = null,
                ),
            )
            db.audioBlobDao().markRestored(committed.sha256, now) // a lost file came back byte-identical
            // ponytail: two identical recordings committing concurrently may mark the later-discovered one as
            // the original; sequential runs (the normal case) always mark the later one as the duplicate.
            val first = db.recordingDao().firstByAudio(committed.sha256)
            val set = db.recordingDao().setAudio(recordingId, committed.sha256)
            if (set == 1 && first != null && first.id != recordingId) db.recordingDao().setDuplicateOf(recordingId, first.id) // D-09
            vault.step(CommitStep.DB_COMMIT)
            set == 1
        }
        // The recording already holds OTHER bytes (lost, and Plaud now serves different ones): never rebound
        // (recording_never_unsafe); the new bytes stay in the vault and the row reads Damaged.
        if (!bound) return JobOutcome.Failed(JobErrorKind.VERIFY_FAILED)
        return JobOutcome.Done(committed.sha256)
    }

    private sealed interface Resolved {
        class Url(val url: String, val durationRaw: Long?) : Resolved {
            override fun toString() = "Resolved.Url(****)" // never the URL (T-12)
        }
        data class Outcome(val outcome: JobOutcome) : Resolved
    }

    private suspend fun resolve(fileId: String): Resolved {
        val download = try {
            plaud.resolveDownload(fileId)
        } catch (e: PlaudError) {
            val waitUntil = clock.nowMs() + WAIT_REMOTE_MS
            return Resolved.Outcome(
                when (e) {
                    is PlaudError.NotReady -> JobOutcome.WaitRemote(waitUntil, JobErrorKind.REMOTE_NOT_READY)
                    is PlaudError.NeedsReconnect, is PlaudError.DifferentAccount -> JobOutcome.WaitRemote(waitUntil, JobErrorKind.AUTH)
                    // Retry-After as sent, never under the base backoff (none, or nonsense) nor over the longest one.
                    is PlaudError.RateLimited ->
                        JobOutcome.RateLimited(clock.nowMs() + (e.retryAfterMs ?: 0).coerceIn(JobRunner.BASE_BACKOFF_MS, JobRunner.MAX_BACKOFF_MS))
                    is PlaudError.Network -> JobOutcome.Retry(JobErrorKind.NETWORK)
                    is PlaudError.ApiChanged, is PlaudError.ToolMissing -> JobOutcome.Retry(JobErrorKind.API_CHANGED)
                },
            )
        }
        if (!download.available) return Resolved.Outcome(JobOutcome.WaitRemote(clock.nowMs() + WAIT_REMOTE_MS, JobErrorKind.REMOTE_NOT_READY))
        return Resolved.Url(download.url, download.durationRaw)
    }

    private sealed interface Fetch {
        data class Complete(val total: Long, val etag: String?, val sha256: String) : Fetch
        data object Expired : Fetch
        data object Restart : Fetch
        data class Stop(val outcome: JobOutcome, val status: Int?) : Fetch
    }

    /** One GET (resuming when a partial and its ETag exist). The partial is kept on every non-restart exit. */
    private suspend fun fetch(job: JobEntity, id: String, url: String, etag: String?): Fetch {
        val staging = vault.stagingFile(id)
        var have = if (Files.exists(staging)) Files.size(staging) else 0L
        // Resumed only when its object can be pinned (the ETag) and damage to it would show: by a plain-MD5 ETag or the Ogg
        // page checksums. Without either (a multipart ETag, not Ogg) a damaged partial would be stored as Safe.
        if (have > 0 && (etag == null || !(isPlainMd5(etag) || startsWith(staging, OGG_MAGIC)))) {
            vault.discardStaging(id)
            have = 0
        }
        return try {
            http.client(Audience.S3_DOWNLOAD).prepareGet(url) {
                if (have > 0) {
                    header(HttpHeaders.Range, "bytes=$have-")
                    header(HttpHeaders.IfMatch, etag)
                }
            }.execute { resp -> receive(job, id, resp, have, etag) }
        } catch (e: IOException) {
            Fetch.Stop(JobOutcome.Retry(JobErrorKind.NETWORK), null)
        }
    }

    private suspend fun receive(job: JobEntity, id: String, resp: HttpResponse, have: Long, etag: String?): Fetch {
        val status = resp.status.value
        if (have > 0 && (status == 206 || status == 200)) AppLog.fact("O-5 range_status", status.toString()) // C-01, resumed GET
        val append: Boolean
        val total: Long
        val etagNow: String?
        when {
            status == 206 && have > 0 -> {
                val range = CONTENT_RANGE.matchEntire(resp.headers[HttpHeaders.ContentRange].orEmpty())
                if (range == null || range.groupValues[1].toLong() != have) return Fetch.Restart
                append = true
                total = range.groupValues[3].toLong()
                etagNow = etag
            }
            status == 200 -> {
                append = false
                total = resp.contentLength() ?: return Fetch.Stop(JobOutcome.Retry(JobErrorKind.HTTP_5XX), status)
                etagNow = resp.headers[HttpHeaders.ETag]
            }
            status == 403 -> return Fetch.Expired
            status == 416 && have > 0 && etag != null &&
                UNSATISFIABLE.matchEntire(resp.headers[HttpHeaders.ContentRange].orEmpty())?.groupValues?.get(1)?.toLong() == have -> {
                // The partial is already whole (a crash between download and commit): verify it, no re-download.
                val sha = MessageDigest.getInstance("SHA-256")
                rehash(vault.stagingFile(id), sha)
                return Fetch.Complete(have, etag, sha.digest().toHexString())
            }
            status == 412 || status == 416 || status == 206 -> return Fetch.Restart
            status >= 500 -> return Fetch.Stop(JobOutcome.Retry(JobErrorKind.HTTP_5XX), status)
            else -> return Fetch.Stop(JobOutcome.Retry(JobErrorKind.HTTP_4XX), status)
        }
        val start = if (append) have else 0L
        if (vault.freeBytes() < total - start + JobRunner.SPACE_MARGIN_BYTES) {
            return Fetch.Stop(JobOutcome.Blocked(JobErrorKind.DISK_FULL), status) // D-07 pre-flight; partial kept
        }
        val sha = MessageDigest.getInstance("SHA-256")
        if (append) {
            rehash(vault.stagingFile(id), sha)
        } else {
            vault.discardStaging(id) // 200 to a Range request: the server ignored it, write fresh
            db.jobDao().setRemoteRef(job.id, etagNow, clock.nowMs()) // before any byte: a crash can resume
        }
        db.jobDao().setProgress(job.id, start, total, clock.nowMs())

        var done = start
        val stop = withContext(Dispatchers.IO) {
            vault.openStaging(id, append).use { out ->
                val input = resp.bodyAsChannel().toInputStream()
                val buf = ByteArray(BUFFER)
                var sinceProgress = 0L
                while (true) {
                    val n = try {
                        input.read(buf)
                    } catch (e: IOException) {
                        return@use Fetch.Stop(JobOutcome.Retry(JobErrorKind.NETWORK), status) // connection dropped
                    }
                    if (n < 0) break
                    try {
                        out.write(buf, 0, n)
                    } catch (e: IOException) {
                        val full = e.message.orEmpty().contains("No space left", ignoreCase = true) ||
                            vault.freeBytes() < total - done
                        if (full) return@use Fetch.Stop(JobOutcome.Blocked(JobErrorKind.DISK_FULL), status)
                        throw e
                    }
                    sha.update(buf, 0, n)
                    done += n
                    sinceProgress += n
                    if (sinceProgress >= PROGRESS_EVERY) {
                        sinceProgress = 0
                        db.jobDao().setProgress(job.id, done, total, clock.nowMs())
                    }
                }
                null
            }
        }
        db.jobDao().setProgress(job.id, done, total, clock.nowMs())
        if (stop != null) return stop
        if (done < total) return Fetch.Stop(JobOutcome.Retry(JobErrorKind.NETWORK), status) // short body: resume later
        return Fetch.Complete(total, etagNow, sha.digest().toHexString())
    }

    /** Re-hashes the k bytes already on disk so the stream hash covers the whole object (D-07 step 4). */
    private suspend fun rehash(file: java.nio.file.Path, sha: MessageDigest) = withContext(Dispatchers.IO) {
        Files.newInputStream(file).use { input ->
            val buf = ByteArray(BUFFER)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                sha.update(buf, 0, n)
            }
        }
    }

    private fun isPlainMd5(etag: String): Boolean = etag.trim().trim('"').lowercase().matches(PLAIN_ETAG)

    private fun startsWith(staging: java.nio.file.Path, magic: ByteArray): Boolean =
        Files.newInputStream(staging).use { it.readNBytes(magic.size) }.contentEquals(magic)

    private suspend fun phase(job: JobEntity, phase: String) {
        db.jobDao().setPhase(job.id, phase, clock.nowMs())
    }

    private companion object {
        const val WAIT_REMOTE_MS = 30 * 60_000L // C-05: WaitRemote re-checks every 30 min
        const val MAX_RESOLVES = 2
        const val MAX_RESTARTS = 2
        const val BUFFER = 1 shl 16
        const val PROGRESS_EVERY = 256L * 1024
        val CONTENT_RANGE = Regex("""bytes (\d+)-(\d+)/(\d+)""")
        val UNSATISFIABLE = Regex("""bytes \*/(\d+)""")
        val PLAIN_ETAG = Regex("[0-9a-f]{32}")
        val ZIP_MAGIC = byteArrayOf(0x50, 0x4B, 0x03, 0x04) // `PK\u0003\u0004`: names the container of a rejected body
        val OGG_MAGIC = "OggS".encodeToByteArray()
    }
}
