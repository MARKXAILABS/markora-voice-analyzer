package com.markxailabs.markora.db

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import kotlinx.coroutines.flow.Flow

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

    @Query("SELECT * FROM folder WHERE id = :id")
    suspend fun byId(id: String): FolderEntity?

    /**
     * The drawer's folders (D-23): live ones only, each with the number of library rows filed in it (duplicates are
     * hidden from the library, so they do not count). Re-emits when folder or recording changes.
     */
    @Query(
        """SELECT f.id, f.name, f.sourceKind, COUNT(r.id) AS count
           FROM folder f LEFT JOIN recording r ON r.folderId = f.id AND r.duplicateOfId IS NULL
           WHERE f.deletedAtMs IS NULL
           GROUP BY f.id ORDER BY f.name COLLATE NOCASE, f.id""",
    )
    fun observeFolders(): Flow<List<FolderWithCount>>

    /** Soft-deleted folders: their recordings keep `folderId` (so Undo restores them) and show as Unfiled. */
    @Query("SELECT id FROM folder WHERE deletedAtMs IS NOT NULL ORDER BY id")
    fun observeDeletedIds(): Flow<List<String>>

    /** A live USER folder named [name], ignoring ASCII case: the duplicate-name check (UI-SPEC New folder). */
    @Query("SELECT id FROM folder WHERE sourceKind = 'USER' AND deletedAtMs IS NULL AND name = :name COLLATE NOCASE AND id IS NOT :exceptId LIMIT 1")
    suspend fun liveUserNamed(name: String, exceptId: String?): String?

    /** A new local folder (D-23): flat, USER, its name stamped with an HLC. */
    suspend fun insertUser(id: String, name: String, hlc: String, nowMs: Long): Long =
        insertIgnore(FolderEntity(id, "USER", null, null, name, hlc, nowMs, null, null))

    /** Renames a live USER folder; Plaud folders are sync's (0 rows). */
    @Query("UPDATE folder SET name = :name, nameHlc = :hlc WHERE id = :id AND sourceKind = 'USER' AND deletedAtMs IS NULL")
    suspend fun rename(id: String, name: String, hlc: String): Int

    /** Soft delete (D-23): the row stays, recordings keep their `folderId`; audio is never touched. USER folders only. */
    @Query("UPDATE folder SET deletedAtMs = :atMs, deletedHlc = :hlc WHERE id = :id AND sourceKind = 'USER' AND deletedAtMs IS NULL")
    suspend fun softDelete(id: String, atMs: Long, hlc: String): Int

    /** Undo of [softDelete]: the folder and every recording still filed in it come back. */
    @Query("UPDATE folder SET deletedAtMs = NULL, deletedHlc = NULL WHERE id = :id AND sourceKind = 'USER' AND deletedAtMs IS NOT NULL")
    suspend fun undoDelete(id: String): Int
}

/** One drawer row: the folder and its live recording count. [sourceKind] is USER or PLAUD. */
data class FolderWithCount(val id: String, val name: String, val sourceKind: String, val count: Int) {
    // T-12 / T-02-13-3: a folder name is user data; never in a log line or crash report.
    override fun toString() = "FolderWithCount(id=$id, name=****, sourceKind=$sourceKind, count=$count)"
}
