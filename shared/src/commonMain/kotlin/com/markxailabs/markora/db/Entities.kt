package com.markxailabs.markora.db

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey

/**
 * Schema v1 (C-03, D-15). Column names are final; v1 freezes once it lands on main (T-13). Ids are TEXT
 * (UUIDv8 of a natural key, or v7); enums are stored by `name`; every FK column is indexed; FKs RESTRICT,
 * never CASCADE. A later need ships as a v2 migration with a MigrationTest case, never an edit here.
 */
enum class SourceKind { PLAUD, IMPORT, DRIVE }

@Entity(
    tableName = "source_account",
    indices = [Index(value = ["kind", "externalUserId"], unique = true)],
)
data class SourceAccountEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val externalUserId: String,
    val region: String?,
    val connectedAtMs: Long,
    val disconnectedAtMs: Long?,
)

@Entity(
    tableName = "sync_state",
    foreignKeys = [
        ForeignKey(SourceAccountEntity::class, ["id"], ["accountId"], onDelete = ForeignKey.RESTRICT),
    ],
)
data class SyncStateEntity(
    @PrimaryKey val accountId: String,
    val lastStartedAtMs: Long?,
    val lastCompletedAtMs: Long?,
    val lastOutcome: String?,
    val lastRemoteCount: Int?,
    val maxRemoteCount: Int?,
    val lastListMetaJson: String?,
    val lastErrorKind: String?,
)

@Entity(
    tableName = "folder",
    indices = [
        Index(value = ["sourceKind", "sourceAccountId", "sourceKey"], unique = true),
        Index(value = ["sourceAccountId"]),
    ],
    foreignKeys = [
        ForeignKey(SourceAccountEntity::class, ["id"], ["sourceAccountId"], onDelete = ForeignKey.RESTRICT),
    ],
)
data class FolderEntity(
    @PrimaryKey val id: String,
    val sourceKind: String,
    val sourceAccountId: String?,
    val sourceKey: String?,
    val name: String,
    val nameHlc: String?,
    val createdAtMs: Long,
    val deletedAtMs: Long?,
    val deletedHlc: String?,
) {
    // T-12: a folder name is user data; never in a log line or crash report.
    override fun toString() = "FolderEntity(id=$id, sourceKind=$sourceKind, deletedAtMs=$deletedAtMs)"
}

@Entity(tableName = "audio_blob")
data class AudioBlobEntity(
    @PrimaryKey val sha256: String,
    val md5: String,
    val sizeBytes: Long,
    val ext: String,
    val mime: String,
    val durationMs: Long?,
    val decodeStatus: String,
    val verifiedAtMs: Long,
    val verifyMethod: String,
    val verifyWarning: String?,
    val firstRecordingId: String?,
    val localLostAtMs: Long?,
)

@Entity(
    tableName = "recording",
    indices = [
        Index(value = ["sourceKind", "sourceAccountId", "sourceKey"], unique = true),
        Index(value = ["sourceAccountId"]),
        Index(value = ["audioSha256"]),
        Index(value = ["duplicateOfId"]),
        Index(value = ["folderId"]),
    ],
    foreignKeys = [
        ForeignKey(SourceAccountEntity::class, ["id"], ["sourceAccountId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(AudioBlobEntity::class, ["sha256"], ["audioSha256"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(RecordingEntity::class, ["id"], ["duplicateOfId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(FolderEntity::class, ["id"], ["folderId"], onDelete = ForeignKey.RESTRICT),
    ],
)
data class RecordingEntity(
    @PrimaryKey val id: String,
    val sourceKind: String,
    val sourceAccountId: String?,
    val sourceKey: String,
    val title: String,
    val userTitle: String?,
    val userTitleHlc: String?,
    val recordedAtMs: Long,
    val durationMs: Long?,
    val audioVariant: String?,
    val audioSha256: String?,
    val duplicateOfId: String?,
    val folderId: String?,
    val folderHlc: String?,
    val sourceUpdatedAtMs: Long?,
    val sourceSchemaVersion: String?,
    val sourceMetaJson: String?,
    val plaudContentTypes: String?,
    @ColumnInfo(defaultValue = "0") val missedListCount: Int,
    val remoteGoneAtMs: Long?,
    val discoveredAtMs: Long,
) {
    // T-12: never the titles, the source key or the source metadata.
    override fun toString() = "RecordingEntity(id=$id, sourceKind=$sourceKind, stored=${audioSha256 != null}, " +
        "duplicateOfId=$duplicateOfId, folderId=$folderId, missedListCount=$missedListCount, remoteGoneAtMs=$remoteGoneAtMs)"
}

@Entity(
    tableName = "drive_inbox_item",
    indices = [Index(value = ["recordingId"])],
    foreignKeys = [
        ForeignKey(RecordingEntity::class, ["id"], ["recordingId"], onDelete = ForeignKey.RESTRICT),
    ],
)
data class DriveInboxItemEntity(
    @PrimaryKey val driveFileId: String,
    val md5: String?,
    val sizeBytes: Long?,
    val seenAtMs: Long,
    val recordingId: String?,
    val state: String,
    val reason: String?,
    val updatedAtMs: Long,
) {
    // T-12: never the Drive file id (the inbox never logs it either).
    override fun toString() = "DriveInboxItemEntity(recordingId=$recordingId, state=$state, reason=$reason, updatedAtMs=$updatedAtMs)"
}

@Entity(
    tableName = "job",
    indices = [
        Index(value = ["kind", "dedupeKey"], unique = true),
        Index(value = ["state", "nextRunAtMs"]),
        Index(value = ["recordingId"]),
    ],
    foreignKeys = [
        ForeignKey(RecordingEntity::class, ["id"], ["recordingId"], onDelete = ForeignKey.RESTRICT),
    ],
)
data class JobEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val recordingId: String?,
    val dedupeKey: String,
    val state: String,
    val phase: String?,
    val attempt: Int,
    val nextRunAtMs: Long,
    val leaseOwner: String?,
    val leaseUntilMs: Long?,
    val progressDone: Long?,
    val progressTotal: Long?,
    /** ETag only, never a URL (C-03). */
    val remoteRef: String?,
    val resultRef: String?,
    val errorKind: String?,
    /** Exception class + HTTP status only. */
    val errorDetail: String?,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)
