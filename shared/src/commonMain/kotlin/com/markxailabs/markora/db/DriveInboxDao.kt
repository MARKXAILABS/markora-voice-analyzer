package com.markxailabs.markora.db

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import kotlinx.coroutines.flow.Flow

/** The local Drive ledger (C-03 `drive_inbox_item`, C-14): "processed" lives only here, never in Drive (D-18). */
@Dao
interface DriveInboxDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(item: DriveInboxItemEntity): Long

    @Query("SELECT * FROM drive_inbox_item WHERE driveFileId = :driveFileId")
    suspend fun byId(driveFileId: String): DriveInboxItemEntity?

    /** A listed file whose `md5Checksum` changed goes back to NEW (C-14); an unchanged one keeps its state. */
    @Query(
        """UPDATE drive_inbox_item SET md5 = :md5, sizeBytes = :sizeBytes, seenAtMs = :atMs, state = 'NEW', reason = NULL,
             updatedAtMs = :atMs WHERE driveFileId = :driveFileId AND md5 IS NOT :md5""",
    )
    suspend fun resetIfChanged(driveFileId: String, md5: String?, sizeBytes: Long?, atMs: Long): Int

    /** Records a listing: a new id is inserted NEW, a changed MD5 returns to NEW, anything else is left alone. */
    @Transaction
    suspend fun upsertSeen(driveFileId: String, md5: String?, sizeBytes: Long?, atMs: Long) {
        val fresh = DriveInboxItemEntity(driveFileId, md5, sizeBytes, atMs, null, DriveInboxState.NEW.name, null, atMs)
        if (insertIgnore(fresh) == -1L) resetIfChanged(driveFileId, md5, sizeBytes, atMs)
    }

    /** [recordingId] null keeps the row's current one (a retry never forgets which recording it made). */
    @Query(
        """UPDATE drive_inbox_item SET state = :state, reason = :reason, recordingId = COALESCE(:recordingId, recordingId),
             updatedAtMs = :atMs WHERE driveFileId = :driveFileId""",
    )
    suspend fun setState(driveFileId: String, state: String, reason: String?, recordingId: String?, atMs: Long): Int

    /**
     * Drive rows not yet settled (FALLBACK picks are never listed again, so the wake retries them); local keys excluded.
     * A first checksum or size mismatch counts as unsettled: it gets one more download.
     */
    @Query(
        """SELECT driveFileId FROM drive_inbox_item WHERE driveFileId NOT LIKE 'local:%'
             AND (state IN ('NEW', 'FETCHING', 'NEEDS_ATTENTION')
               OR (state = 'REJECTED' AND reason IN ('MD5_MISMATCH', 'SIZE_MISMATCH')))
           ORDER BY driveFileId""",
    )
    suspend fun pendingDriveIds(): List<String>

    @Query(
        """SELECT
             (SELECT COUNT(*) FROM drive_inbox_item WHERE state = 'IMPORTED') AS imported,
             (SELECT COUNT(*) FROM drive_inbox_item WHERE state = 'REJECTED') AS rejected,
             (SELECT COUNT(*) FROM drive_inbox_item WHERE state = 'NEEDS_ATTENTION') AS needsAttention,
             (SELECT COUNT(*) FROM drive_inbox_item WHERE state IN ('NEW', 'FETCHING')) AS pending""",
    )
    fun observeCounts(): Flow<DriveInboxCounts>
}

/** C-03 `drive_inbox_item.state`, stored by name. */
enum class DriveInboxState { NEW, FETCHING, IMPORTED, REJECTED, NEEDS_ATTENTION }

data class DriveInboxCounts(val imported: Int, val rejected: Int, val needsAttention: Int, val pending: Int)
