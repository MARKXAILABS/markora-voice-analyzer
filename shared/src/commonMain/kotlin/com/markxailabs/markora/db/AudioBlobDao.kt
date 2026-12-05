package com.markxailabs.markora.db

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query

@Dao
interface AudioBlobDao {
    /** Identical bytes are stored once (D-09): a second insert of the same sha256 is a no-op. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(blob: AudioBlobEntity): Long

    @Query("SELECT * FROM audio_blob WHERE sha256 = :sha256")
    suspend fun get(sha256: String): AudioBlobEntity?

    /** Blobs believed on disk (startup check input, D-13). */
    @Query("SELECT * FROM audio_blob WHERE localLostAtMs IS NULL ORDER BY sha256")
    suspend fun allPresent(): List<AudioBlobEntity>

    /** D-13: the file is missing or the wrong size; the recording reads MISSING (not safe) until restored. */
    @Query("UPDATE audio_blob SET localLostAtMs = :nowMs WHERE sha256 = :sha256 AND localLostAtMs IS NULL")
    suspend fun markLost(sha256: String, nowMs: Long): Int

    /** The same bytes were verified into the vault again: safe once more (hash, md5 and size never change). */
    @Query("UPDATE audio_blob SET localLostAtMs = NULL, verifiedAtMs = :nowMs WHERE sha256 = :sha256 AND localLostAtMs IS NOT NULL")
    suspend fun markRestored(sha256: String, nowMs: Long): Int
}
