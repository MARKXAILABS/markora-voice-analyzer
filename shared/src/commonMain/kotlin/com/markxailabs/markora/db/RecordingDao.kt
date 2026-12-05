package com.markxailabs.markora.db

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query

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
}
