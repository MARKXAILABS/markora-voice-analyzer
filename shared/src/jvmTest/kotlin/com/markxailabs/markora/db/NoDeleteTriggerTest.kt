package com.markxailabs.markora.db

import androidx.room3.testing.MigrationTestHelper
import androidx.room3.useReaderConnection
import androidx.room3.useWriterConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * D-14 layer 2 / C-03: the four triggers abort, with a `no-delete` message, every DELETE on recording and
 * audio_blob, any change to a stored hash/md5/size, and un-setting or changing a stored recording's audio.
 * Asserted on a fresh database and on one created at v1 from the exported schema JSON (no triggers in it)
 * and then opened through `openVaultDatabase`, which must re-assert them on open.
 */
class NoDeleteTriggerTest {
    private val dir: Path = createTempDirectory("no-delete-trigger")
    private val schemas: Path = Paths.get(System.getProperty("markora.fixtures")).parent.parent.resolve("shared/schemas")

    @get:Rule
    val helper = MigrationTestHelper(
        schemaDirectoryPath = schemas,
        databasePath = dir.resolve("migrated.db"),
        driver = BundledSQLiteDriver(),
        databaseClass = VaultDatabase::class,
        databaseFactory = { VaultDatabaseConstructor.initialize() },
    )

    @Test
    fun freshDatabaseRefusesEveryDeleteAndRewrite() = runBlocking {
        val db = openVaultDatabase(dir.resolve("fresh.db"))
        try {
            seed(db)
            assertAllGuardsHold(db)
        } finally {
            db.close()
        }
    }

    @Test
    fun triggersAreReassertedAfterMigration() = runBlocking {
        helper.createDatabase(1).close() // v1 from 1.json: tables only, no triggers
        val db = openVaultDatabase(dir.resolve("migrated.db"))
        try {
            seed(db)
            assertAllGuardsHold(db)
        } finally {
            db.close()
        }
    }

    @Test
    fun allowedWritesStillWork() = runBlocking {
        val db = openVaultDatabase(dir.resolve("allowed.db"))
        try {
            seed(db)
            // Setting the same hash again, and the lost/restored marker, are not guarded changes.
            db.exec("UPDATE recording SET audioSha256 = '$SHA' WHERE id = 'r1'")
            db.exec("UPDATE audio_blob SET localLostAtMs = 5 WHERE sha256 = '$SHA'")
            db.exec("UPDATE audio_blob SET localLostAtMs = NULL, decodeStatus = 'PLAYABLE' WHERE sha256 = '$SHA'")
            db.exec("UPDATE recording SET audioSha256 = '$SHA' WHERE id = 'r2'") // a not-yet-stored row gets audio
            assertEquals(SHA, db.recordingDao().getById("r2")?.audioSha256)
        } finally {
            db.close()
        }
    }

    private suspend fun assertAllGuardsHold(db: VaultDatabase) {
        val triggers = db.useReaderConnection { t ->
            t.usePrepared("SELECT name FROM sqlite_master WHERE type = 'trigger'") { st ->
                buildSet { while (st.step()) add(st.getText(0)) }
            }
        }
        assertEquals(setOf("no_delete_recording", "no_delete_audio_blob", "audio_blob_immutable", "recording_never_unsafe"), triggers)

        refused(db, "DELETE FROM recording WHERE id = 'r1'")
        refused(db, "DELETE FROM recording WHERE id = 'r2'") // not-yet-stored rows are protected too
        refused(db, "DELETE FROM recording")
        refused(db, "DELETE FROM audio_blob WHERE sha256 = '$SHA'")
        refused(db, "UPDATE audio_blob SET sha256 = '$OTHER' WHERE sha256 = '$SHA'")
        refused(db, "UPDATE audio_blob SET md5 = '00000000000000000000000000000000' WHERE sha256 = '$SHA'")
        refused(db, "UPDATE audio_blob SET sizeBytes = 1 WHERE sha256 = '$SHA'")
        refused(db, "UPDATE recording SET audioSha256 = NULL WHERE id = 'r1'")
        refused(db, "UPDATE recording SET audioSha256 = '$OTHER' WHERE id = 'r1'")

        assertEquals(2, db.count("recording"))
        assertEquals(2, db.count("audio_blob"))
        val blob = assertNotNull(db.audioBlobDao().get(SHA))
        assertEquals(MD5, blob.md5)
        assertEquals(1234L, blob.sizeBytes)
        assertEquals(SHA, db.recordingDao().getById("r1")?.audioSha256)
    }

    private suspend fun refused(db: VaultDatabase, sql: String) {
        try {
            db.exec(sql)
        } catch (e: Exception) {
            assertTrue(e.message.orEmpty().contains("no-delete"), "refusal of [$sql] must name the guard, got: ${e.message}")
            return
        }
        fail("not refused: $sql")
    }

    private suspend fun seed(db: VaultDatabase) {
        db.audioBlobDao().insertIgnore(blob(SHA, MD5))
        db.audioBlobDao().insertIgnore(blob(OTHER, "11111111111111111111111111111111"))
        db.recordingDao().insertIgnore(rec("r1", "k1", SHA))
        db.recordingDao().insertIgnore(rec("r2", "k2", null))
    }

    private fun blob(sha: String, md5: String) = AudioBlobEntity(
        sha256 = sha, md5 = md5, sizeBytes = 1234, ext = "ogg", mime = "audio/ogg", durationMs = 5000,
        decodeStatus = "UNCHECKED", verifiedAtMs = 1, verifyMethod = "SHA+LEN", verifyWarning = null,
        firstRecordingId = null, localLostAtMs = null,
    )

    private fun rec(id: String, key: String, sha: String?) = RecordingEntity(
        id = id, sourceKind = "IMPORT", sourceAccountId = null, sourceKey = key, title = "t", userTitle = null,
        userTitleHlc = null, recordedAtMs = 1, durationMs = null, audioVariant = null, audioSha256 = sha,
        duplicateOfId = null, folderId = null, folderHlc = null, sourceUpdatedAtMs = null, sourceSchemaVersion = null,
        sourceMetaJson = null, plaudContentTypes = null, missedListCount = 0, remoteGoneAtMs = null, discoveredAtMs = 1,
    )

    private suspend fun VaultDatabase.exec(sql: String) =
        useWriterConnection { t -> t.usePrepared(sql) { it.step() } }

    private suspend fun VaultDatabase.count(table: String): Int =
        useReaderConnection { c -> c.usePrepared("SELECT COUNT(*) FROM $table") { st -> st.step(); st.getLong(0).toInt() } }

    private companion object {
        const val SHA = "aa00000000000000000000000000000000000000000000000000000000000001" // pragma: allowlist secret (synthetic)
        const val OTHER = "bb00000000000000000000000000000000000000000000000000000000000002" // pragma: allowlist secret (synthetic)
        const val MD5 = "cc000000000000000000000000000003" // pragma: allowlist secret (synthetic)
    }
}
