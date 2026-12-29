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
 * D-14 layer 2 / C-03, and D-11 to D-13 for schema v2: 15 triggers. With a `no-delete` message they abort every DELETE on
 * recording, audio_blob and the six transcript tables, any change to a stored hash/md5/size, un-setting or changing a
 * stored recording's audio, and any change to a paid answer, to an edit or to the provider's own text. With a
 * `no-double-submit` message two of them abort a repeated live send; `ProviderRequestTriggerTest` holds their full matrix.
 * Asserted on a fresh database and on one created at v1 from the exported schema JSON (no triggers in it)
 * and then opened through `openVaultDatabase`, which migrates it and must re-assert them on open.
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

    /** Every table is tried before the case fails, so its message lists each removal that went wrong. */
    @Test
    fun noNewTableLosesARow() = runBlocking {
        helper.createDatabase(1).close()
        val wrong = listOf("fresh2.db", "migrated.db").flatMap { file ->
            val db = openVaultDatabase(dir.resolve(file))
            try {
                seed(db)
                seedTranscript(db)
                NEW_TABLES.mapNotNull { table ->
                    val removal = runCatching { refused(db, "DELETE FROM $table", "no-delete: $table rows are never deleted") }
                    val problem = removal.exceptionOrNull()?.message ?: if (db.count(table) == 1) null else "the row is gone"
                    problem?.let { "$file, $table: $it" }
                }
            } finally {
                db.close()
            }
        }
        assertEquals(emptyList(), wrong, "all 12 removals must be refused, each by the trigger of its own table")
    }

    @Test
    fun paidAnswerNeverChanges() = runBlocking {
        val db = openVaultDatabase(dir.resolve("paid.db"))
        try {
            seed(db)
            val requests = db.providerRequestDao()
            // UPLOADING, SENT, DONE; and a lost row whose answer still arrives.
            assertEquals(1, open(db, "q1", "part-1").markSent("q1", 2))
            assertEquals(1, requests.markDone("q1", ANSWER, "a1", 200, 3))
            assertEquals(1, open(db, "q2", "part-2").markSent("q2", 2))
            assertEquals(1, requests.markLost("q2", 3))
            assertEquals(1, requests.markDone("q2", ANSWER, "a2", 200, 4))
            assertEquals(1, open(db, "q3", "part-3").markFailed("q3", 503, "HTTP_5XX", 3))

            for (id in listOf("q1", "q2")) {
                refused(db, "UPDATE provider_request SET responseGz = x'00' WHERE id = '$id'")
                refused(db, "UPDATE provider_request SET responseGz = NULL WHERE id = '$id'")
                for (state in listOf("UPLOADING", "SENT", "FAILED", "LOST")) {
                    refused(db, "UPDATE provider_request SET state = '$state' WHERE id = '$id'")
                }
            }
            for (id in listOf("q1", "q2", "q3")) refused(db, "UPDATE provider_request SET payloadKey = 'other' WHERE id = '$id'")

            db.exec("UPDATE provider_request SET state = 'DONE', costMicroUsd = 780 WHERE id = 'q1'") // not a guarded change
            for ((id, key) in listOf("q1" to "part-1", "q2" to "part-2")) {
                val row = assertNotNull(requests.get(id))
                assertEquals(listOf("DONE", key, ANSWER.toList()), listOf(row.state, row.payloadKey, row.responseGz?.toList()))
            }
            assertEquals("part-3", requests.get("q3")?.payloadKey)
        } finally {
            db.close()
        }
    }

    @Test
    fun editIsImmutable() = runBlocking {
        val db = openVaultDatabase(dir.resolve("edit.db"))
        try {
            seed(db)
            seedTranscript(db)
            val given = db.transcriptDao().edits("r1").single()
            for (change in listOf(
                "id = 'other'", "recordingId = 'r2'", "startMs = 1", "endMs = 1", "beforeText = 'x'", "afterText = 'x'",
                "batchId = 'x'", "hlc = 'x'", "revokedHlc = '2', afterText = 'x'",
            )) refused(db, "UPDATE transcript_edit SET $change")
            assertEquals(given, db.transcriptDao().edits("r1").single())

            db.exec("UPDATE transcript_edit SET revokedHlc = '2'")
            refused(db, "UPDATE transcript_edit SET revokedHlc = '3'")
            refused(db, "UPDATE transcript_edit SET revokedHlc = NULL")
            assertEquals(given.copy(revokedHlc = "2"), db.transcriptDao().edits("r1").single())
        } finally {
            db.close()
        }
    }

    @Test
    fun machineTextKeptOnce() = runBlocking {
        val db = openVaultDatabase(dir.resolve("machine.db"))
        try {
            seed(db)
            seedTranscript(db)
            suspend fun line() = db.useReaderConnection { c ->
                c.usePrepared("SELECT text, hex(words), machineText, hex(machineWords) FROM transcript_segment") { st ->
                    st.step()
                    List(4) { if (st.isNull(it)) null else st.getText(it) }
                }
            }
            val seeded = line()
            refused(db, "UPDATE transcript_segment SET text = 'x'")
            refused(db, "UPDATE transcript_segment SET words = x'01'")
            assertEquals(seeded, line())

            db.exec("UPDATE transcript_segment SET machineText = text, machineWords = words, text = 'mine', words = x'02'")
            assertEquals(listOf("mine", "02", seeded[0], seeded[1]), line())
            db.exec("UPDATE transcript_segment SET text = 'mine again', words = x'03'")
            for (change in listOf("machineText = 'x'", "machineText = NULL", "machineWords = x'04'", "machineWords = NULL")) {
                refused(db, "UPDATE transcript_segment SET $change")
            }
            assertEquals(listOf("mine again", "03", seeded[0], seeded[1]), line())
        } finally {
            db.close()
        }
    }

    /** What is kept first is the text that was shown until then, never another one. */
    @Test
    fun machineTextIsTheShownText() = runBlocking {
        val db = openVaultDatabase(dir.resolve("first-text.db"))
        try {
            seed(db)
            seedTranscript(db)
            val seeded = storedLine(db)
            refused(db, "UPDATE transcript_segment SET machineText = 'x'")
            refused(db, "UPDATE transcript_segment SET machineText = 'x', text = 'mine'")
            refused(db, "UPDATE transcript_segment SET machineText = 'mine', machineWords = words, text = 'mine', words = x'02'")
            assertEquals(seeded, storedLine(db))

            db.exec("UPDATE transcript_segment SET machineText = text, text = 'mine'") // the words are still the provider's own
            assertEquals(listOf("mine", seeded[1], seeded[0], null), storedLine(db))
        } finally {
            db.close()
        }
    }

    /** The same for the word borders, which do not follow from a kept text. */
    @Test
    fun machineWordsAreKept() = runBlocking {
        val db = openVaultDatabase(dir.resolve("first-words.db"))
        try {
            seed(db)
            seedTranscript(db)
            val seeded = storedLine(db)
            refused(db, "UPDATE transcript_segment SET machineWords = x'04'")
            refused(db, "UPDATE transcript_segment SET machineText = text, machineWords = x'02', text = 'mine', words = x'02'")
            refused(db, "UPDATE transcript_segment SET machineText = text, text = 'mine', words = x'02'")
            refused(db, "UPDATE transcript_segment SET machineWords = words, words = x'02'") // the text is not kept yet
            assertEquals(seeded, storedLine(db))

            // A kept text does not open the words: they are kept by the update that first changes them.
            db.exec("UPDATE transcript_segment SET machineText = text, text = 'mine'")
            refused(db, "UPDATE transcript_segment SET words = x'02'")
            db.exec("UPDATE transcript_segment SET machineWords = words, words = x'02'")
            assertEquals(listOf("mine", "02", seeded[0], seeded[1]), storedLine(db))
        } finally {
            db.close()
        }
    }

    /** Edit, edit again, "Use Deepgram's text", undo, and an edit that leaves this line as it is: one form of UPDATE. */
    @Test
    fun everyActIsOneUpdate() = runBlocking {
        val db = openVaultDatabase(dir.resolve("acts.db"))
        try {
            seed(db)
            seedTranscript(db)
            val (text, words) = storedLine(db)
            for ((newText, newWords) in listOf(text to words, "mine" to "02", "" to "", text to words, "mine" to "02")) {
                db.exec(
                    "UPDATE transcript_segment SET machineText = COALESCE(machineText, text), " +
                        "machineWords = COALESCE(machineWords, words), text = '$newText', words = x'$newWords'",
                )
                assertEquals(listOf(newText, newWords, text, words), storedLine(db))
            }
        } finally {
            db.close()
        }
    }

    /** Text, words, machine text and machine words of the one seeded line, the blobs as hex. */
    private suspend fun storedLine(db: VaultDatabase): List<String?> = db.useReaderConnection { c ->
        c.usePrepared(
            "SELECT text, hex(words), machineText, CASE WHEN machineWords IS NOT NULL THEN hex(machineWords) END FROM transcript_segment",
        ) { st ->
            st.step()
            List(4) { if (st.isNull(it)) null else st.getText(it) }
        }
    }

    private suspend fun assertAllGuardsHold(db: VaultDatabase) {
        val triggers = db.useReaderConnection { t ->
            t.usePrepared("SELECT name, sql FROM sqlite_master WHERE type = 'trigger'") { st ->
                buildMap { while (st.step()) put(st.getText(0), st.getText(1)) }
            }
        }
        assertEquals(
            setOf("no_delete_recording", "no_delete_audio_blob", "audio_blob_immutable", "recording_never_unsafe") +
                setOf(
                    "no_delete_transcript", "no_delete_transcript_chunk", "no_delete_provider_request", "no_delete_speaker",
                    "no_delete_transcript_segment", "no_delete_transcript_edit", "no_double_submit", "no_auto_resend_twice",
                    "paid_answer_kept", "edit_immutable", "segment_machine_text_kept",
                ),
            triggers.keys,
        )
        // SQLite keeps the text it was given, without IF NOT EXISTS: a migrated file holds the same guards as a new one.
        assertEquals(NoDeleteTriggers.SQL.map { it.replace("IF NOT EXISTS ", "") }.toSet(), triggers.values.toSet())
        assertMoneyGuardsHold(db)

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

    /** Every state that forbids a second live send of a part, then the bound on the automatic re-send. */
    private suspend fun assertMoneyGuardsHold(db: VaultDatabase) {
        val requests = db.providerRequestDao()
        open(db, "m-up", "part-up")
        open(db, "m-sent", "part-sent").markSent("m-sent", 2)
        open(db, "m-done", "part-done").markSent("m-done", 2)
        requests.markDone("m-done", ANSWER, null, 200, 3)
        open(db, "m-lost", "part-lost").markSent("m-lost", 2)
        requests.markLost("m-lost", 3)
        for (part in listOf("part-up", "part-sent", "part-done", "part-lost")) refusedSend("$part again") { open(db, "m-new", part) }

        open(db, "m-again", "part-lost", resubmitOfId = "m-lost").markSent("m-again", 4)
        requests.markLost("m-again", 5)
        refusedSend("a second re-send") { open(db, "m-new", "part-lost", resubmitOfId = "m-again") }
        assertEquals(5, db.count("provider_request"))
    }

    private suspend fun refused(db: VaultDatabase, sql: String, message: String = "no-delete") {
        try {
            db.exec(sql)
        } catch (e: Exception) {
            assertTrue(e.message.orEmpty().contains(message), "refusal of [$sql] must name the guard, got: ${e.message}")
            return
        }
        fail("not refused: $sql")
    }

    /** The same for the two money triggers, which have their own word. */
    private suspend fun refusedSend(what: String, send: suspend () -> Unit) {
        try {
            send()
        } catch (e: Exception) {
            assertTrue(e.message.orEmpty().contains("no-double-submit"), "refusal of [$what] must name the guard, got: ${e.message}")
            return
        }
        fail("not refused: $what")
    }

    private suspend fun open(db: VaultDatabase, id: String, payloadKey: String, resubmitOfId: String? = null) =
        db.providerRequestDao().also {
            it.open(id, "r1", "device-1", "deepgram", payloadKey, uploadMs = 5_000, resubmitOfId = resubmitOfId, nowMs = 1)
        }

    /** One row in each of the six tables of schema v2. */
    private suspend fun seedTranscript(db: VaultDatabase) {
        val runs = db.transcriptDao()
        runs.insertRun(
            TranscriptEntity(
                id = "t1", recordingId = "r1", audioSha256 = SHA, deviceId = "device-1", provider = "deepgram", model = "nova-3",
                language = "multi", params = "language=multi", createdAtMs = 1,
            ),
        )
        runs.insertPart(TranscriptChunkEntity("t1", idx = 0, spans = "[]", uploadMs = 5_000, payloadKey = "part-0"))
        open(db, "q0", "part-0")
        runs.insertSpeakers(listOf(SpeakerEntity("s1", "r1", ordinal = 1)))
        runs.insertLines(
            listOf(
                TranscriptSegmentEntity(
                    transcriptId = "t1", idx = 0, startMs = 0, endMs = 900, speakerId = "s1", text = "one word", words = ByteArray(32) { 7 },
                ),
            ),
        )
        runs.insertEdits(listOf(TranscriptEditEntity("e1", "r1", 10, 20, "one", "two", batchId = "b1", hlc = "1")))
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
        val ANSWER = byteArrayOf(31, -117, 8, 0, 42)
        val NEW_TABLES = listOf("transcript", "transcript_chunk", "provider_request", "speaker", "transcript_segment", "transcript_edit")
    }
}
