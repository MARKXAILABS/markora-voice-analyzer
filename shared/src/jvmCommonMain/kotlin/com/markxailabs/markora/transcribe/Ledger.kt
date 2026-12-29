package com.markxailabs.markora.transcribe

import androidx.room3.withWriteTransaction
import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.db.ProviderRequestState
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.jobs.JobErrorKind

/**
 * Who may send, and what became of it (D-01, #c-05-ledger). One row per submission, committed before the first byte, and
 * every answer stored here before anyone reads it. It sees the rows of this device only.
 *
 * It knows no re-send yet: a part that is under way, paid or lost is never sent a second time. The rules for that, the
 * startup sweep and the repeated tries of a failed write come with 03-06.
 */
class Ledger(private val db: VaultDatabase, private val clock: Clock, private val deviceId: String) {
    private val dao = db.providerRequestDao()

    suspend fun states(payloadKey: String): Set<ProviderRequestState> =
        dao.states(deviceId, payloadKey).mapTo(HashSet(), ProviderRequestState::valueOf)

    /** The stored answer of a part, as [gzip] made it, or null while there is none. */
    suspend fun answer(payloadKey: String): ByteArray? = dao.answer(deviceId, payloadKey)

    /**
     * Writes the row that allows one send. False, and no row, when this part may be charged already: that is looked up in
     * the transaction of the insert, so two jobs with the same audio cannot both get a yes. [recordingId] is the recording
     * whose job sends, for its cost.
     */
    suspend fun open(id: String, recordingId: String, payloadKey: String, uploadMs: Long): Boolean = db.withWriteTransaction {
        val free = states(payloadKey).all { it == ProviderRequestState.FAILED }
        if (free) dao.open(id, recordingId, deviceId, PROVIDER, payloadKey, uploadMs, resubmitOfId = null, nowMs = clock.nowMs())
        free
    }

    /** Returns only when SENT is committed. Any other end must throw: the last block of the upload waits for this. */
    suspend fun markSent(id: String) = check(dao.markSent(id, clock.nowMs()) == 1) { "the request is not uploading" }

    suspend fun markDone(id: String, responseGz: ByteArray, httpStatus: Int) =
        // The provider's own request id stays inside the answer: reading it out first would be parsing before storing.
        check(dao.markDone(id, responseGz, providerRequestId = null, httpStatus, clock.nowMs()) == 1) { "the request is over" }

    suspend fun markFailed(id: String, httpStatus: Int?, error: JobErrorKind) {
        dao.markFailed(id, httpStatus, error.name, clock.nowMs())
    }

    /** No answer came. True when the whole upload may have arrived (LOST), false when it broke before that (FAILED). */
    suspend fun markBroken(id: String): Boolean = db.withWriteTransaction {
        val lost = dao.markLost(id, clock.nowMs()) == 1
        if (!lost) dao.markFailed(id, null, JobErrorKind.NETWORK.name, clock.nowMs())
        lost
    }

    companion object {
        const val PROVIDER = "deepgram"
    }
}
