package com.markxailabs.markora.db

import androidx.room3.testing.MigrationTestHelper
import androidx.room3.useReaderConnection
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.markxailabs.markora.core.Ids
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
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

    /** T-12: a vault as version 1 left it, with its triggers and a value in every column, loses nothing by becoming version 2. */
    @Test
    fun v1RowsSurviveTo2() = runBlocking {
        val before = helper.createDatabase(1).use { c ->
            val v1Triggers = NoDeleteTriggers.SQL.filter { " ON recording\n" in it || " ON audio_blob\n" in it }
            assertEquals(4, v1Triggers.size)
            for (sql in v1Triggers) c.execSQL(sql)
            for (sql in V1_ROWS) c.execSQL(sql)
            V1_TABLES.associateWith { t -> c.prepare("SELECT * FROM $t").use(::row) }
        }
        for ((table, row) in before) assertTrue(row.none { it.second == null }, "control: every column of $table is filled in: $row")

        val db = openVaultDatabase(dbFile)
        try {
            db.useReaderConnection { t ->
                for ((table, row) in before) assertEquals(row, t.usePrepared("SELECT * FROM $table", ::row), "$table changed")
                val indices = t.usePrepared("SELECT name FROM sqlite_master WHERE type = 'index'") { st ->
                    buildSet { while (st.step()) add(st.getText(0)) }
                }
                assertEquals(emptyList(), V2_INDICES.filter { it !in indices }, "indices missing (have $indices)")
                for (table in V2_TABLES) assertEquals("0", t.usePrepared("SELECT COUNT(*) AS n FROM $table", ::row).single().second)
                assertEquals("ok", t.usePrepared("PRAGMA integrity_check", ::row).single().second)
            }

            val runs = db.transcriptDao()
            runs.insertRun(TranscriptEntity("t1", "r1", "s", "d", "deepgram", "nova-3", "multi", "language=multi", createdAtMs = 1))
            runs.insertSpeakers(listOf(SpeakerEntity("s1", "r1", ordinal = 2), SpeakerEntity("s2", "r1", ordinal = 2)))
            assertEquals(listOf(2, 2), runs.speakers("r1").map { it.ordinal })
            val line = TranscriptSegmentEntity(
                transcriptId = "t1", idx = 0, startMs = 0, endMs = 1, speakerId = "s1", text = "a", words = ByteArray(16),
            )
            runs.insertLines(listOf(line))
            val refusal = assertFails { runs.insertLines(listOf(line)) }
            assertContains(refusal.message.orEmpty(), "UNIQUE constraint failed: transcript_segment.transcriptId, transcript_segment.idx")
            assertEquals(1, runs.lines("t1").size)
        } finally {
            db.close()
        }
    }

    /** The no-delete scan does not read `build/`, so the class that Room writes for the migration is read here. */
    @Test
    fun generatedMigrationOnlyCreates() {
        for (rebuilds in listOf("DROP TABLE a", "alter table a add b", "ALTER TABLE a\n RENAME TO b")) {
            assertTrue(REBUILDS.containsMatchIn(rebuilds), "the search itself must see: $rebuilds")
        }
        val file = schemas.parent.resolve(
            "build/generated/ksp/jvm/jvmMain/kotlin/com/markxailabs/markora/db/VaultDatabase_AutoMigration_1_2_Impl.kt",
        ).toFile()
        assertTrue(file.isFile, "Room's generated migration is not at $file: nothing was checked")
        val text = file.readText()
        assertEquals(emptyList(), REBUILDS.findAll(text).map { it.value }.toList(), "the migration must only create")
        val statements = Regex("""execSQL\("(.*?)"\)""").findAll(text).map { it.groupValues[1] }.toList()
        assertEquals(6, statements.count { it.startsWith("CREATE TABLE ") })
        val others = statements.filterNot { it.startsWith("CREATE TABLE ") || it.startsWith("CREATE INDEX ") || it.startsWith("CREATE UNIQUE INDEX ") }
        assertEquals(emptyList(), others)
        assertEquals(Regex("execSQL\\(").findAll(text).count(), statements.size, "every statement was read")
    }

    /** The one row of [st], column by column. */
    private fun row(st: SQLiteStatement): List<Pair<String, String?>> {
        assertTrue(st.step(), "no row")
        val row = List(st.getColumnCount()) { st.getColumnName(it) to if (st.isNull(it)) null else st.getText(it) }
        assertFalse(st.step(), "more than one row")
        return row
    }

    private companion object {
        val V1_TABLES = listOf("source_account", "sync_state", "folder", "audio_blob", "recording", "drive_inbox_item", "job")
        val V2_TABLES = listOf("transcript", "transcript_chunk", "provider_request", "speaker", "transcript_segment", "transcript_edit")
        val TABLES = V1_TABLES + V2_TABLES
        val UNIQUE_INDICES = listOf(
            "index_source_account_kind_externalUserId",
            "index_folder_sourceKind_sourceAccountId_sourceKey",
            "index_recording_sourceKind_sourceAccountId_sourceKey",
            "index_job_kind_dedupeKey",
            "index_transcript_segment_transcriptId_idx",
        )

        /** Every index of 03-CONTRACTS.md #c-02-schema. */
        val V2_INDICES = listOf(
            "index_transcript_recordingId", "index_transcript_audioSha256", "index_transcript_chunk_payloadKey",
            "index_provider_request_recordingId", "index_provider_request_payloadKey", "index_provider_request_resubmitOfId",
            "index_speaker_recordingId", "index_transcript_segment_transcriptId_idx", "index_transcript_segment_speakerId",
            "index_transcript_edit_recordingId",
        )
        val REBUILDS = Regex("""\b(DROP|ALTER|RENAME)\b""", RegexOption.IGNORE_CASE)

        /** One row in each v1 table, a value in every column. */
        val V1_ROWS = listOf(
            "INSERT INTO source_account (id, kind, externalUserId, region, connectedAtMs, disconnectedAtMs) VALUES ('a1', 'PLAUD', 'u1', 'eu', 1, 2)",
            """INSERT INTO sync_state (accountId, lastStartedAtMs, lastCompletedAtMs, lastOutcome, lastRemoteCount, maxRemoteCount,
               lastListMetaJson, lastErrorKind) VALUES ('a1', 1, 2, 'OK', 3, 4, '{}', 'NETWORK')""",
            """INSERT INTO folder (id, sourceKind, sourceAccountId, sourceKey, name, nameHlc, createdAtMs, deletedAtMs, deletedHlc)
               VALUES ('f1', 'LOCAL', 'a1', 'k', 'Folder', 'h1', 1, 2, 'h2')""",
            """INSERT INTO audio_blob (sha256, md5, sizeBytes, ext, mime, durationMs, decodeStatus, verifiedAtMs, verifyMethod, verifyWarning,
               firstRecordingId, localLostAtMs) VALUES ('sha', 'md', 5, 'ogg', 'audio/ogg', 6, 'PLAYABLE', 7, 'SHA+LEN', 'w', 'r1', 8)""",
            """INSERT INTO recording (id, sourceKind, sourceAccountId, sourceKey, title, userTitle, userTitleHlc, recordedAtMs, durationMs,
               audioVariant, audioSha256, duplicateOfId, folderId, folderHlc, sourceUpdatedAtMs, sourceSchemaVersion, sourceMetaJson,
               plaudContentTypes, missedListCount, remoteGoneAtMs, discoveredAtMs)
               VALUES ('r1', 'PLAUD', 'a1', 'k1', 'Fixture', 'Mine', 'h3', 1, 2, 'AUDIO', 'sha', 'r1', 'f1', 'h4', 3, '1', '{}', 'x', 4, 5, 6)""",
            """INSERT INTO drive_inbox_item (driveFileId, md5, sizeBytes, seenAtMs, recordingId, state, reason, updatedAtMs)
               VALUES ('d1', 'md', 5, 1, 'r1', 'IMPORTED', 'x', 2)""",
            """INSERT INTO job (id, kind, recordingId, dedupeKey, state, phase, attempt, nextRunAtMs, leaseOwner, leaseUntilMs, progressDone,
               progressTotal, remoteRef, resultRef, errorKind, errorDetail, createdAtMs, updatedAtMs)
               VALUES ('j1', 'DOWNLOAD_AUDIO', 'r1', 'r1', 'DONE', 'COMMITTING', 1, 2, 'o', 3, 4, 5, 'x', 'y', 'NETWORK', 'z', 6, 7)""",
        )
    }
}
