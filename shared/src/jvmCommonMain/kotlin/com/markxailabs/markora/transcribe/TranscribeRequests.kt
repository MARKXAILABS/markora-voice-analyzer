package com.markxailabs.markora.transcribe

import androidx.room3.withWriteTransaction
import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.core.Ids
import com.markxailabs.markora.db.TranscriptEntity
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.transcript.SttParams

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
 * Asking for a transcript (D-02, D-04). The look for a run that is already there and the insert of a new one are one write
 * transaction, so two quick taps give one run, one job and one paid request. [wake] starts the lane; nobody waits for it.
 *
 * Still to come (03-07): a kept run becomes the current one, and a run that failed is queued again.
 */
class TranscribeRequests(
    private val db: VaultDatabase,
    private val clock: Clock,
    private val deviceId: String,
    private val wake: () -> Unit = {},
) {
    /** [language] is a Deepgram code or `multi`. */
    suspend fun request(recordingId: String, language: String): RequestResult {
        val params = SttParams.query(language)
        val result = db.withWriteTransaction {
            val recording = db.recordingDao().getById(recordingId) ?: return@withWriteTransaction RequestResult.Unknown
            val sha = recording.audioSha256 ?: return@withWriteTransaction RequestResult.NotSafe
            val blob = db.audioBlobDao().get(sha)
            if (blob == null || blob.localLostAtMs != null) return@withWriteTransaction RequestResult.NotSafe
            val runs = db.transcriptDao()
            val same = runs.sameRun(recordingId, deviceId, sha, params)
            if (same != null) {
                return@withWriteTransaction if (same.completedAtMs != null) RequestResult.KeptResult(same.id) else RequestResult.Queued(same.id)
            }
            val now = clock.nowMs()
            val run = TranscriptEntity(
                id = Ids.newV7(), recordingId = recordingId, audioSha256 = sha, deviceId = deviceId, provider = Ledger.PROVIDER,
                model = MODEL, language = language, params = params, createdAtMs = now,
            )
            runs.insertRun(run)
            db.jobDao().enqueueTranscript(run.id, recordingId, now)
            RequestResult.Queued(run.id)
        }
        if (result is RequestResult.Queued) wake()
        return result
    }

    private companion object {
        /** The model that `SttParams.DEFAULT_QUERY` names. */
        const val MODEL = "nova-3"
    }
}
