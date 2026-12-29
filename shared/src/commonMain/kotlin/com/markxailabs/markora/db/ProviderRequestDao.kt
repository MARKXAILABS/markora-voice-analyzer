package com.markxailabs.markora.db

import androidx.room3.Dao
import androidx.room3.Query

/**
 * D-01, stored by `name`. UPLOADING: committed before the first byte. SENT: committed before the last block is
 * released. DONE: paid and held. FAILED: refused, or broken before SENT. LOST: sent, and the answer never came.
 */
enum class ProviderRequestState { UPLOADING, SENT, DONE, FAILED, LOST }

/**
 * The statements of the money ledger: one UPDATE per state change, each naming the states it may leave, so a late
 * writer changes nothing and gets 0. Who may send is decided by the `Ledger`, not here.
 */
@Dao
interface ProviderRequestDao {
    /**
     * T-06: the only way into the ledger, one row per submission, committed before the first byte. It takes no state: the
     * money triggers judge only a row that arrives as UPLOADING, so a caller that could write another one could send unseen.
     * Rows that a restore brings back in their final state get a statement of their own in Phase 5.
     */
    @Query(
        """INSERT INTO provider_request
           (id, recordingId, deviceId, provider, payloadKey, state, uploadMs, resubmitOfId, startedAtMs)
           VALUES (:id, :recordingId, :deviceId, :provider, :payloadKey, 'UPLOADING', :uploadMs, :resubmitOfId, :nowMs)""",
    )
    suspend fun open(
        id: String,
        recordingId: String,
        deviceId: String,
        provider: String,
        payloadKey: String,
        uploadMs: Long,
        resubmitOfId: String?,
        nowMs: Long,
    )

    @Query("UPDATE provider_request SET state = 'SENT', sentAtMs = :nowMs WHERE id = :id AND state = 'UPLOADING'")
    suspend fun markSent(id: String, nowMs: Long): Int

    /** T-05: the answer and DONE are one fact, written before any parsing. A lost row whose answer still arrives is paid too. */
    @Query(
        """UPDATE provider_request SET state = 'DONE', responseGz = :responseGz, providerRequestId = :providerRequestId,
           httpStatus = :httpStatus, errorKind = NULL, endedAtMs = :nowMs
           WHERE id = :id AND state IN ('UPLOADING', 'SENT', 'LOST')""",
    )
    suspend fun markDone(id: String, responseGz: ByteArray, providerRequestId: String?, httpStatus: Int, nowMs: Long): Int

    @Query(
        """UPDATE provider_request SET state = 'FAILED', httpStatus = :httpStatus, errorKind = :errorKind, endedAtMs = :nowMs
           WHERE id = :id AND state IN ('UPLOADING', 'SENT')""",
    )
    suspend fun markFailed(id: String, httpStatus: Int?, errorKind: String, nowMs: Long): Int

    @Query("UPDATE provider_request SET state = 'LOST', endedAtMs = :nowMs WHERE id = :id AND state = 'SENT'")
    suspend fun markLost(id: String, nowMs: Long): Int

    /** The user's yes to one more send. Set once, so it never carries over to the next loss. */
    @Query(
        """UPDATE provider_request SET agreedAtMs = :nowMs
           WHERE id = :id AND agreedAtMs IS NULL AND state IN ('LOST', 'FAILED')""",
    )
    suspend fun agree(id: String, nowMs: Long): Int

    /** Startup only: what a dead process of this device was still uploading never reached the provider whole. */
    @Query(
        """UPDATE provider_request SET state = 'FAILED', errorKind = 'NETWORK', endedAtMs = :nowMs
           WHERE deviceId = :deviceId AND state = 'UPLOADING'""",
    )
    suspend fun failUploading(deviceId: String, nowMs: Long): Int

    /** Startup only: what a dead process of this device had sent has no reader for its answer any more. */
    @Query("UPDATE provider_request SET state = 'LOST', endedAtMs = :nowMs WHERE deviceId = :deviceId AND state = 'SENT'")
    suspend fun loseSent(deviceId: String, nowMs: Long): Int

    @Query("SELECT * FROM provider_request WHERE id = :id")
    suspend fun get(id: String): ProviderRequestEntity?

    /** The states of every submission of one part by this device. */
    @Query("SELECT state FROM provider_request WHERE deviceId = :deviceId AND payloadKey = :payloadKey")
    suspend fun states(deviceId: String, payloadKey: String): List<String>

    /** The stored answer of a part this device has paid for, or null. */
    @Query(
        """SELECT responseGz FROM provider_request
           WHERE deviceId = :deviceId AND payloadKey = :payloadKey AND state = 'DONE' LIMIT 1""",
    )
    suspend fun answer(deviceId: String, payloadKey: String): ByteArray?
}
