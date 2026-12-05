package com.markxailabs.markora.db

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query

@Dao
interface DriveInboxDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(item: DriveInboxItemEntity): Long

    @Query("SELECT * FROM drive_inbox_item WHERE driveFileId = :driveFileId")
    suspend fun get(driveFileId: String): DriveInboxItemEntity?
}
