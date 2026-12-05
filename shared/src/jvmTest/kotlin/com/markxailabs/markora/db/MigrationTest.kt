package com.markxailabs.markora.db

import androidx.room3.testing.MigrationTestHelper
import androidx.room3.useReaderConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.markxailabs.markora.core.Ids
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * T-13 / D-15: the committed schema JSON is the source of truth for every version. v1: create the database
 * from `shared/schemas/…/1.json`, insert fixture rows with raw SQL, then open it with the real
 * `openVaultDatabase` (identity-hash validated) and check tables, unique indices and data. Every later
 * version adds one `n → n+1` case that also checks the fixture rows survive.
 */
class MigrationTest {
    private val dbFile: Path = createTempDirectory("migration").resolve("vault.db")

    // fixtures/audio → repo root → shared/schemas (independent of the test working directory)
    private val schemas: Path = Paths.get(System.getProperty("markora.fixtures")).parent.parent.resolve("shared/schemas")

    @get:Rule
    val helper = MigrationTestHelper(
        schemaDirectoryPath = schemas,
        databasePath = dbFile,
        driver = BundledSQLiteDriver(),
        databaseClass = VaultDatabase::class,
        databaseFactory = { VaultDatabaseConstructor.initialize() },
    )

    @Test
    fun v1FromExportedSchemaOpensWithTablesIndicesAndRows() = runBlocking {
        val accountId = Ids.fromNaturalKey("plaud-account:u1")
        val recordingId = Ids.fromNaturalKey("plaud:u1/f1")
        helper.createDatabase(1).use { c ->
            c.execSQL(
                "INSERT INTO source_account (id, kind, externalUserId, region, connectedAtMs, disconnectedAtMs) " +
                    "VALUES ('$accountId', 'PLAUD', 'u1', NULL, 1, NULL)",
            )
            c.execSQL(
                "INSERT INTO recording (id, sourceKind, sourceAccountId, sourceKey, title, recordedAtMs, discoveredAtMs) " +
                    "VALUES ('$recordingId', 'PLAUD', '$accountId', 'f1', 'Fixture', 2, 3)",
            )
        }

        val db = openVaultDatabase(dbFile)
        try {
            val master = db.useReaderConnection { t ->
                t.usePrepared("SELECT type, name, COALESCE(sql, '') FROM sqlite_master") { st ->
                    buildList { while (st.step()) add(Triple(st.getText(0), st.getText(1), st.getText(2))) }
                }
            }
            val tables = master.filter { it.first == "table" }.map { it.second }.toSet()
            for (t in TABLES) assertTrue(t in tables, "table $t missing")
            val uniques = master.filter { it.first == "index" && it.third.startsWith("CREATE UNIQUE INDEX") }.map { it.second }.toSet()
            for (i in UNIQUE_INDICES) assertTrue(i in uniques, "unique index $i missing (have $uniques)")

            val rec = assertNotNull(db.recordingDao().getById(recordingId))
            assertEquals(0, rec.missedListCount) // column default from the schema
            assertEquals(accountId, db.sourceAccountDao().byExternal("PLAUD", "u1")?.id)
        } finally {
            db.close()
        }
    }

    private companion object {
        val TABLES = listOf("source_account", "sync_state", "folder", "audio_blob", "recording", "drive_inbox_item", "job")
        val UNIQUE_INDICES = listOf(
            "index_source_account_kind_externalUserId",
            "index_folder_sourceKind_sourceAccountId_sourceKey",
            "index_recording_sourceKind_sourceAccountId_sourceKey",
            "index_job_kind_dedupeKey",
        )
    }
}
