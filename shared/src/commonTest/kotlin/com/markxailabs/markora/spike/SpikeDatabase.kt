package com.markxailabs.markora.spike

import androidx.room3.ColumnInfo
import androidx.room3.ConstructedBy
import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Entity
import androidx.room3.Fts5
import androidx.room3.FtsOptions
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.RoomDatabase
import androidx.room3.RoomDatabaseConstructor

// Phase 1 FTS spike (D-24): in-memory only, test-only since D-15/D-32 (trigram regression tests).
@Entity
@Fts5(tokenizer = FtsOptions.TOKENIZER_TRIGRAM)
data class SpikeSegmentFts(
    @PrimaryKey @ColumnInfo(name = "rowid") val rowId: Long,
    val text: String,
)

@Dao
interface SpikeDao {
    @Insert
    suspend fun insert(rows: List<SpikeSegmentFts>)

    @Query("SELECT rowid FROM SpikeSegmentFts WHERE SpikeSegmentFts MATCH :q ORDER BY rowid")
    suspend fun match(q: String): List<Long>

    @Query("SELECT rowid FROM SpikeSegmentFts WHERE text LIKE '%' || :q || '%' ORDER BY rowid")
    suspend fun like(q: String): List<Long>
}

@Database(entities = [SpikeSegmentFts::class], version = 1, exportSchema = false)
@ConstructedBy(SpikeDatabaseConstructor::class)
abstract class SpikeDatabase : RoomDatabase() {
    abstract fun dao(): SpikeDao
}

@Suppress("KotlinNoActualForExpect")
expect object SpikeDatabaseConstructor : RoomDatabaseConstructor<SpikeDatabase> {
    override fun initialize(): SpikeDatabase
}
