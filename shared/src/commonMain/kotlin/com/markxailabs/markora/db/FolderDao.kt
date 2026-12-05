package com.markxailabs.markora.db

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query

@Dao
interface FolderDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(folder: FolderEntity): Long

    @Query("SELECT * FROM folder ORDER BY name")
    suspend fun all(): List<FolderEntity>
}
