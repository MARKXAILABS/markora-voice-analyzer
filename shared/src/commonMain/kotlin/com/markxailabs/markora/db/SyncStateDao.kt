package com.markxailabs.markora.db

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface SyncStateDao {
    @Upsert
    suspend fun upsert(state: SyncStateEntity)

    @Query("SELECT * FROM sync_state WHERE accountId = :accountId")
    suspend fun get(accountId: String): SyncStateEntity?

    /** The account's sync state as it changes: the library's sync alerts and Sync details read it (C-13). */
    @Query("SELECT * FROM sync_state WHERE accountId = :accountId")
    fun observe(accountId: String): Flow<SyncStateEntity?>
}
