package com.markxailabs.markora.db

import androidx.room3.ConstructedBy
import androidx.room3.Database
import androidx.room3.RoomDatabase
import androidx.room3.RoomDatabaseConstructor

/** The vault database (C-03). Opened only through `openVaultDatabase` (jvmCommon). */
@Database(
    entities = [
        SourceAccountEntity::class,
        SyncStateEntity::class,
        FolderEntity::class,
        AudioBlobEntity::class,
        RecordingEntity::class,
        DriveInboxItemEntity::class,
        JobEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@ConstructedBy(VaultDatabaseConstructor::class)
abstract class VaultDatabase : RoomDatabase() {
    abstract fun sourceAccountDao(): SourceAccountDao
    abstract fun syncStateDao(): SyncStateDao
    abstract fun folderDao(): FolderDao
    abstract fun audioBlobDao(): AudioBlobDao
    abstract fun recordingDao(): RecordingDao
    abstract fun driveInboxDao(): DriveInboxDao
    abstract fun jobDao(): JobDao
}

@Suppress("KotlinNoActualForExpect")
expect object VaultDatabaseConstructor : RoomDatabaseConstructor<VaultDatabase> {
    override fun initialize(): VaultDatabase
}
