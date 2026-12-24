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

    /**
     * A new local folder (D-23): flat, USER, its name stamped with an HLC. The name check and the insert are one
     * transaction (P4-WR-03: the unique index sees NULL source keys as distinct); -1 and no row when a live folder has [name].
     */
    @Transaction
    suspend fun insertUser(id: String, name: String, hlc: String, nowMs: Long): Long =
        if (liveUserNamed(name, null) != null) -1 else insertIgnore(FolderEntity(id, "USER", null, null, name, hlc, nowMs, null, null))

    /** Renames a live USER folder; 0 rows for a PLAUD folder (read-only) and when another live folder has [name]. */
    @Query(
        """UPDATE folder SET name = :name, nameHlc = :hlc
           WHERE id = :id AND sourceKind = 'USER' AND deletedAtMs IS NULL AND NOT EXISTS (
             SELECT 1 FROM folder o WHERE o.id != :id AND o.sourceKind = 'USER' AND o.deletedAtMs IS NULL AND o.name = :name COLLATE NOCASE)""",
    )
    suspend fun rename(id: String, name: String, hlc: String): Int

    /** Soft delete (D-23): the row stays, recordings keep their `folderId`; audio is never touched. USER folders only. */
    @Query("UPDATE folder SET deletedAtMs = :atMs, deletedHlc = :hlc WHERE id = :id AND sourceKind = 'USER' AND deletedAtMs IS NULL")
    suspend fun softDelete(id: String, atMs: Long, hlc: String): Int

    /**
     * Undo of [softDelete]: the folder and every recording still filed in it come back. When a live folder took its
     * name meanwhile it comes back as "{name} (2)", or the next free number (P4-WR-03), stamped with the delete's HLC:
     * later than the old name's, and spent by the restore.
     */
    @Transaction
    suspend fun undoDelete(id: String): Int {
        val f = byId(id)?.takeIf { it.sourceKind == "USER" && it.deletedAtMs != null } ?: return 0
        if (liveUserNamed(f.name, id) == null) return restore(id, f.name, f.nameHlc)
        var n = 2
        while (liveUserNamed("${f.name} ($n)", id) != null) n++
        return restore(id, "${f.name} ($n)", f.deletedHlc ?: f.nameHlc)
    }

    /** Only through [undoDelete], which picks a free [name]. */
    @Query("UPDATE folder SET deletedAtMs = NULL, deletedHlc = NULL, name = :name, nameHlc = :nameHlc WHERE id = :id AND sourceKind = 'USER' AND deletedAtMs IS NOT NULL")
    suspend fun restore(id: String, name: String, nameHlc: String?): Int
}

/** One drawer row: the folder and its live recording count. [sourceKind] is USER or PLAUD. */
data class FolderWithCount(val id: String, val name: String, val sourceKind: String, val count: Int) {
    // T-12 / T-02-13-3: a folder name is user data; never in a log line or crash report.
    override fun toString() = "FolderWithCount(id=$id, name=****, sourceKind=$sourceKind, count=$count)"
}
