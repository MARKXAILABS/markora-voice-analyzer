package com.markxailabs.markora.db

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction

@Dao
interface FolderDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(folder: FolderEntity): Long

    @Query("SELECT * FROM folder ORDER BY name")
    suspend fun all(): List<FolderEntity>

    /** The mirrored folder for Plaud folder [key] of [accountId] (D-23), or null. */
    @Query("SELECT * FROM folder WHERE sourceKind = 'PLAUD' AND sourceAccountId = :accountId AND sourceKey = :key")
    suspend fun byPlaudKey(accountId: String, key: String): FolderEntity?

    /** Sync owns a Plaud folder's name (the user cannot rename one, UI-SPEC folder drawer). */
    @Query("UPDATE folder SET name = :name WHERE sourceKind = 'PLAUD' AND sourceAccountId = :accountId AND sourceKey = :key AND name <> :name")
    suspend fun renamePlaud(accountId: String, key: String, name: String): Int

    /** Mirrors one Plaud folder (D-23, C-07): inserted once under [id] (from the `plaud-folder:` key), renamed with Plaud. */
    @Transaction
    suspend fun upsertPlaud(id: String, accountId: String, key: String, name: String, nowMs: Long) {
        insertIgnore(FolderEntity(id, "PLAUD", accountId, key, name, null, nowMs, null, null))
        renamePlaud(accountId, key, name)
    }
}
