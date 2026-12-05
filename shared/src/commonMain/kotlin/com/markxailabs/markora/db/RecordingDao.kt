package com.markxailabs.markora.db

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import kotlinx.coroutines.flow.Flow

/**
 * Safe is derived, never stored (T-03, C-04): `recording.audioSha256 IS NOT NULL AND
 * audio_blob.localLostAtMs IS NULL`. Every "safe" query below uses exactly that predicate.
 */
@Dao
interface RecordingDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(recording: RecordingEntity): Long

    /**
     * Plaud-owned fields only (D-10): user fields (userTitle, folderId and their HLCs), audio, discovery
     * time and list-miss counters are never touched by sync. `plaudContentTypes` is the comma list of the
     * item's `content_types` names; the artifacts themselves are never fetched (D-08).
     */
    @Query(
        """UPDATE recording SET title = :title, recordedAtMs = :recordedAtMs, durationMs = :durationMs,
           sourceUpdatedAtMs = :sourceUpdatedAtMs, sourceSchemaVersion = :sourceSchemaVersion,
           sourceMetaJson = :sourceMetaJson, plaudContentTypes = :plaudContentTypes, audioVariant = :audioVariant
           WHERE id = :id""",
    )
    suspend fun upsertPlaudFields(
        id: String,
        title: String,
        recordedAtMs: Long,
        durationMs: Long?,
        sourceUpdatedAtMs: Long?,
        sourceSchemaVersion: String?,
        sourceMetaJson: String?,
        plaudContentTypes: String?,
        audioVariant: String?,
    ): Int

    @Query("SELECT * FROM recording WHERE id = :id")
    suspend fun getById(id: String): RecordingEntity?

    @Query("SELECT * FROM recording WHERE sourceKind = :kind AND sourceAccountId IS :accountId AND sourceKey = :key")
    suspend fun findBySource(kind: String, accountId: String?, key: String): RecordingEntity?

    /** Sets the audio once; a different hash for an already-safe recording is refused (0 rows). */
    @Query("UPDATE recording SET audioSha256 = :sha256 WHERE id = :id AND (audioSha256 IS NULL OR audioSha256 = :sha256)")
    suspend fun setAudio(id: String, sha256: String): Int

    /** The earliest-discovered recording already holding [sha256] (D-09 duplicate source), or null. */
    @Query("SELECT * FROM recording WHERE audioSha256 = :sha256 ORDER BY discoveredAtMs, id LIMIT 1")
    suspend fun firstByAudio(sha256: String): RecordingEntity?

    /** D-09: a Plaud recording whose bytes equal [otherId]'s is kept, marked, and hidden by default. */
    @Query("UPDATE recording SET duplicateOfId = :otherId WHERE id = :id AND id <> :otherId")
    suspend fun setDuplicateOf(id: String, otherId: String): Int

    /** Plaud recordings holding [sha256]: the ones a lost file can be downloaded again for (D-13). */
    @Query("SELECT id FROM recording WHERE audioSha256 = :sha256 AND sourceKind = 'PLAUD' ORDER BY id")
    suspend fun plaudIdsByAudio(sha256: String): List<String>

    @Query("SELECT COUNT(*) FROM recording WHERE audioSha256 = :sha256")
    suspend fun countByAudio(sha256: String): Int

    @Query(
        """SELECT r.id FROM recording r LEFT JOIN audio_blob b ON b.sha256 = r.audioSha256
           WHERE r.sourceKind = 'PLAUD' AND r.sourceAccountId = :accountId
             AND NOT (r.audioSha256 IS NOT NULL AND b.localLostAtMs IS NULL)
           ORDER BY r.id""",
    )
    suspend fun notSafeIds(accountId: String): List<String>

    @Query(
        """SELECT r.id FROM recording r JOIN audio_blob b ON b.sha256 = r.audioSha256
           WHERE r.audioSha256 IS NOT NULL AND b.localLostAtMs IS NULL ORDER BY r.id""",
    )
    suspend fun safeRecordingIds(): List<String>

    /** The `file_id`s of this account's Plaud rows still listed (not "no longer listed"): the guards' known set (C-07). */
    @Query(
        """SELECT sourceKey FROM recording
           WHERE sourceKind = 'PLAUD' AND sourceAccountId = :accountId AND remoteGoneAtMs IS NULL ORDER BY sourceKey""",
    )
    suspend fun knownPlaudIds(accountId: String): List<String>

    /**
     * Seen in a complete list (D-06): the miss counter goes back to 0 and "no longer listed" clears. Rows already
     * at 0 and listed are left alone, so an unchanged recording is never rewritten. List counters only.
     * ponytail: one IN list per call; fine at personal scale (bundled SQLite allows 32766 variables), chunk past that.
     */
    @Query(
        """UPDATE recording SET missedListCount = 0, remoteGoneAtMs = NULL
           WHERE sourceKind = 'PLAUD' AND sourceAccountId = :accountId AND sourceKey IN (:fileIds)
             AND (missedListCount <> 0 OR remoteGoneAtMs IS NOT NULL)""",
    )
    suspend fun markSeen(accountId: String, fileIds: List<String>): Int

    /**
     * Missing from a complete list that passed the guards (D-06 two-miss rule): one more miss; the second miss in
     * a row sets `remoteGoneAtMs` ("no longer listed"). Audio, user fields and the row itself are never touched.
     */
    @Query(
        """UPDATE recording SET missedListCount = missedListCount + 1,
             remoteGoneAtMs = CASE WHEN missedListCount + 1 >= 2 AND remoteGoneAtMs IS NULL THEN :nowMs ELSE remoteGoneAtMs END
           WHERE sourceKind = 'PLAUD' AND sourceAccountId = :accountId AND sourceKey IN (:fileIds)""",
    )
    suspend fun markMissed(accountId: String, fileIds: List<String>, nowMs: Long): Int

    /**
     * Folder mirror (D-23): files a Plaud recording into a mirrored folder only while the user has never moved it
     * (`folderHlc` null); a user's move always wins. Only the folder column changes.
     */
    @Query(
        """UPDATE recording SET folderId = :folderId
           WHERE sourceKind = 'PLAUD' AND sourceAccountId = :accountId AND sourceKey = :fileId
             AND folderHlc IS NULL AND folderId IS NOT :folderId""",
    )
    suspend fun setPlaudFolder(accountId: String, fileId: String, folderId: String): Int

    /** Library rows filed in [folderId] (duplicates are hidden, so not counted): the delete snackbar's number. */
    @Query("SELECT COUNT(*) FROM recording WHERE folderId = :folderId AND duplicateOfId IS NULL")
    suspend fun countInFolder(folderId: String): Int

    /** A user's move (D-23): the folder (null = Unfiled) and its HLC; from now on the folder mirror leaves this row alone. */
    @Query("UPDATE recording SET folderId = :folderId, folderHlc = :hlc WHERE id = :id")
    suspend fun moveToFolder(id: String, folderId: String?, hlc: String): Int

    /** A user's title (D-10): shown instead of Plaud's; sync updates `title` only, never this. */
    @Query("UPDATE recording SET userTitle = :title, userTitleHlc = :hlc WHERE id = :id")
    suspend fun setUserTitle(id: String, title: String, hlc: String): Int

    /** "Use original title" (D-10): the user title goes; the HLC records when, so a later merge knows the clear is newer. */
    @Query("UPDATE recording SET userTitle = NULL, userTitleHlc = :hlc WHERE id = :id")
    suspend fun clearUserTitle(id: String, hlc: String): Int

    /** Folder mirror (D-23): a recording Plaud no longer files anywhere is unfiled, again only while the user never moved it. */
    @Query(
        """UPDATE recording SET folderId = NULL
           WHERE sourceKind = 'PLAUD' AND sourceAccountId = :accountId AND folderHlc IS NULL AND folderId IS NOT NULL
             AND sourceKey NOT IN (:filedIds)""",
    )
    suspend fun unfilePlaudExcept(accountId: String, filedIds: List<String>): Int

    /**
     * Sync details counts (C-07, D-06), all queries over this account's Plaud rows: in library = still listed;
     * safe = the derived predicate; no longer listed = `remoteGoneAtMs` set; duplicates hidden = `duplicateOfId` set.
     * Plaud's own total is `sync_state.lastRemoteCount`. Re-emits whenever recording or audio_blob changes.
     */
    @Query(
        """SELECT
             (SELECT COUNT(*) FROM recording WHERE sourceKind = 'PLAUD' AND sourceAccountId = :accountId
                AND remoteGoneAtMs IS NULL) AS inLibrary,
             (SELECT COUNT(*) FROM recording r JOIN audio_blob b ON b.sha256 = r.audioSha256
                WHERE r.sourceKind = 'PLAUD' AND r.sourceAccountId = :accountId
                  AND r.audioSha256 IS NOT NULL AND b.localLostAtMs IS NULL) AS safe,
             (SELECT COUNT(*) FROM recording WHERE sourceKind = 'PLAUD' AND sourceAccountId = :accountId
                AND remoteGoneAtMs IS NOT NULL) AS noLongerListed,
             (SELECT COUNT(*) FROM recording WHERE sourceKind = 'PLAUD' AND sourceAccountId = :accountId
                AND duplicateOfId IS NOT NULL) AS duplicatesHidden""",
    )
    fun observePlaudCounts(accountId: String): Flow<PlaudCounts>

    /**
     * The library (D-24, C-13): ONE query over recording ⋈ audio_blob (LEFT) ⋈ its DOWNLOAD_AUDIO job (LEFT;
     * UNIQUE(kind, dedupeKey) and dedupeKey = recording id, so at most one). Duplicates (D-09) are hidden.
     * Room re-emits whenever any of the three tables changes; the state is derived by the caller (T-03).
     */
    @Query(
        """SELECT r.id, r.title, r.userTitle, r.recordedAtMs, r.durationMs, r.sourceKind, r.folderId, r.remoteGoneAtMs,
             r.discoveredAtMs AS addedAtMs, r.audioSha256, b.ext, b.durationMs AS blobDurationMs, b.localLostAtMs, b.decodeStatus,
             b.verifiedAtMs,
             j.state AS jobState, j.phase AS jobPhase, j.errorKind AS jobErrorKind, j.progressDone, j.progressTotal
           FROM recording r
           LEFT JOIN audio_blob b ON b.sha256 = r.audioSha256
           LEFT JOIN job j ON j.kind = 'DOWNLOAD_AUDIO' AND j.dedupeKey = r.id
           WHERE r.duplicateOfId IS NULL""",
    )
    fun observeLibraryRows(): Flow<List<LibraryRow>>
}

/** The four row counts of Sync details (C-07); Plaud's own total comes from `sync_state`. */
data class PlaudCounts(val inLibrary: Int, val safe: Int, val noLongerListed: Int, val duplicatesHidden: Int)

/** One library row as stored; [LibraryController] turns it into the UI model. */
data class LibraryRow(
    val id: String,
    val title: String,
    val userTitle: String?,
    val recordedAtMs: Long,
    val durationMs: Long?,
    val sourceKind: String,
    val folderId: String?,
    val remoteGoneAtMs: Long?,
    /** `recording.discoveredAtMs`: set when the row is first written, for every source kind (C-03 "Date added"). */
    val addedAtMs: Long,
    val audioSha256: String?,
    val ext: String?,
    val blobDurationMs: Long?,
    val localLostAtMs: Long?,
    val decodeStatus: String?,
    /** When the vault file last passed verification (the detail's "· verified {date}"), null before it is safe. */
    val verifiedAtMs: Long?,
    val jobState: String?,
    val jobPhase: String?,
    val jobErrorKind: String?,
    val progressDone: Long?,
    val progressTotal: Long?,
)
