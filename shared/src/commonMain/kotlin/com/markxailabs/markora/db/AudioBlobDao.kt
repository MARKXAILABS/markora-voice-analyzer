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
}
