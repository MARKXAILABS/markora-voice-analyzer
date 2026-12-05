package com.markxailabs.markora.db

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SourceAccountDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(account: SourceAccountEntity): Long

    @Query("SELECT * FROM source_account WHERE id = :id")
    suspend fun get(id: String): SourceAccountEntity?

    @Query("SELECT * FROM source_account WHERE kind = :kind AND externalUserId = :externalUserId")
    suspend fun byExternal(kind: String, externalUserId: String): SourceAccountEntity?

    /** Connected (not disconnected) accounts of [kind]: the C-07 different-account check reads this. */
    @Query("SELECT * FROM source_account WHERE kind = :kind AND disconnectedAtMs IS NULL")
    suspend fun activeByKind(kind: String): List<SourceAccountEntity>

    /** The same rows as a Flow: Settings' Plaud account row shows the region from it (display only, D-01). */
    @Query("SELECT * FROM source_account WHERE kind = :kind AND disconnectedAtMs IS NULL")
    fun observeActiveByKind(kind: String): Flow<List<SourceAccountEntity>>
}
