package com.markxailabs.markora.vault

import androidx.room3.withWriteTransaction
import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.db.AudioBlobEntity
import com.markxailabs.markora.db.JobEntity
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.jobs.JobErrorKind
import com.markxailabs.markora.jobs.JobHandler
import com.markxailabs.markora.jobs.JobOutcome
import com.markxailabs.markora.net.Audience
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.plaud.PlaudError
import com.markxailabs.markora.plaud.PlaudSource
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.contentLength
import io.ktor.utils.io.jvm.javaio.toInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import java.security.DigestInputStream
import java.security.MessageDigest

/**
 * DOWNLOAD_AUDIO handler (D-07, C-04, C-05), single path: a fresh presigned URL from `get_recording`
 * (memory only, never persisted, logged or put in an exception), a plain GET through the S3_DOWNLOAD
 * audience (no Authorization header) streamed into `staging/<recordingId>.part` while hashing, then
 * [VaultStore.commit] and ONE Room transaction (audio_blob insert IGNORE + recording.audioSha256).
 * 02-04 adds Range resume, If-Match, quarantine and backoff.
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
        rec.audioSha256?.let { return JobOutcome.Done(it) }

        val download = try {
            plaud.resolveDownload(rec.sourceKey)
        } catch (e: PlaudError) {
            return when (e) {
                is PlaudError.NotReady -> JobOutcome.WaitRemote(clock.nowMs() + WAIT_REMOTE_MS)
                is PlaudError.RateLimited -> JobOutcome.Retry(JobErrorKind.NETWORK, countsAsAttempt = false)
                is PlaudError.Network -> JobOutcome.Retry(JobErrorKind.NETWORK)
                is PlaudError.NeedsReconnect, is PlaudError.DifferentAccount -> JobOutcome.Retry(JobErrorKind.AUTH)
                is PlaudError.ApiChanged -> JobOutcome.Retry(JobErrorKind.API_CHANGED)
            }
        }
        if (!download.available) return JobOutcome.WaitRemote(clock.nowMs() + WAIT_REMOTE_MS)

        val staging = vault.stagingFile(recordingId)
        vault.discardStaging(recordingId) // no resume yet: start the partial from zero
        val sha = MessageDigest.getInstance("SHA-256")
        val fetched = try {
            http.client(Audience.S3_DOWNLOAD).prepareGet(download.url).execute { resp ->
                val status = resp.status.value
                if (status != 200) return@execute status to null
                withContext(Dispatchers.IO) {
                    Files.newOutputStream(staging, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE).use { out ->
                        DigestInputStream(resp.bodyAsChannel().toInputStream(), sha).use { it.copyTo(out) }
                    }
                }
                status to Pair(resp.contentLength(), resp.headers[HttpHeaders.ETag])
            }
        } catch (e: IOException) {
            return JobOutcome.Retry(JobErrorKind.NETWORK)
        }
        val (status, meta) = fetched
        if (meta == null) {
            return when {
                status == 403 -> JobOutcome.Retry(JobErrorKind.URL_EXPIRED, countsAsAttempt = false)
                status >= 500 -> JobOutcome.Retry(JobErrorKind.HTTP_5XX)
                else -> JobOutcome.Retry(JobErrorKind.HTTP_4XX)
            }
        }
        val (contentLength, etag) = meta

        val expect = Expectation(contentLength, etag, rec.durationMs, SourceKind.PLAUD, sha.digest().toHexString())
        val committed = when (val r = vault.commit(staging, expect)) {
            is CommitResult.Rejected -> return JobOutcome.Failed(JobErrorKind.VERIFY_FAILED)
            is CommitResult.Committed -> r
        }
        val now = clock.nowMs()
        db.withWriteTransaction {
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
            db.recordingDao().setAudio(recordingId, committed.sha256)
        }
        return JobOutcome.Done(committed.sha256)
    }

    private companion object {
        const val WAIT_REMOTE_MS = 30 * 60_000L // C-05: WaitRemote re-checks every 30 min
    }
}
