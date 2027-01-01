package com.markxailabs.markora.db

import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import kotlinx.coroutines.Dispatchers
import java.nio.file.Path

/**
 * Opens the vault database at [file] on the bundled SQLite (same build on Android and macOS, P1 D-24).
 * No destructive fallback, ever (C-03): a missing migration fails loudly instead of dropping data.
 * The 15 triggers of [NoDeleteTriggers] (C-03, D-14 layer 2) are created on every open where they are missing, so a
 * migrated vault gets the new ones and a migration that rebuilds a table cannot silently lose them.
 */
fun openVaultDatabase(file: Path): VaultDatabase =
    Room.databaseBuilder<VaultDatabase>(file.toString()) { VaultDatabaseConstructor.initialize() }
        .setDriver(SyncedCommits(BundledSQLiteDriver()))
        .setQueryCoroutineContext(Dispatchers.IO)
        .addCallback(NoDeleteTriggers)
        .build()

/**
 * "Committed means on the disk" (#c-05-ledger), for each connection of Room's pool. Room opens them when they are needed and then
 * sets `synchronous = NORMAL` on every one, after the driver's `open` and with a callback for the first of them only. With a
 * write-ahead log that lets a power cut take back the last commits, so it is this statement of Room's that is changed.
 * `fullfsync` empties the drive's own cache as well. Only a Mac knows it; elsewhere it changes nothing.
 */
private class SyncedCommits(private val driver: SQLiteDriver) : SQLiteDriver by driver {
    override fun open(fileName: String): SQLiteConnection {
        val connection = driver.open(fileName)
        connection.execSQL("PRAGMA fullfsync = ON")
        return object : SQLiteConnection by connection {
            override fun prepare(sql: String): SQLiteStatement =
                connection.prepare(if (sql.startsWith("PRAGMA synchronous =")) "PRAGMA synchronous = FULL" else sql)
        }
    }
}

/**
 * Every abort message starts with `no-delete`, or with `no-double-submit` in the two money triggers (T-06), so a caught
 * SQLite error names the guard that refused. A trigger is created only when its name is missing and is never dropped: the
 * text that first shipped stays.
 *
 * `segment_machine_text_kept` holds the provider's own text and words of a line: each is copied from what was shown, no
 * later than the update that first changes it, and never changes again. Every act fits one update: `machineText =
 * COALESCE(machineText, text), machineWords = COALESCE(machineWords, words), text = …, words = …`. A new text with the
 * same words needs no `machineWords`: the words are still the provider's. Only updates are judged, so a line that is
 * inserted already edited must bring both machine columns.
 */
internal object NoDeleteTriggers : RoomDatabase.Callback() {
    val SQL = listOf(
        """CREATE TRIGGER IF NOT EXISTS no_delete_recording BEFORE DELETE ON recording
           BEGIN SELECT RAISE(ABORT, 'no-delete: recording rows are never deleted'); END""",
        """CREATE TRIGGER IF NOT EXISTS no_delete_audio_blob BEFORE DELETE ON audio_blob
           BEGIN SELECT RAISE(ABORT, 'no-delete: audio_blob rows are never deleted'); END""",
        """CREATE TRIGGER IF NOT EXISTS audio_blob_immutable BEFORE UPDATE OF sha256, md5, sizeBytes ON audio_blob
           WHEN NEW.sha256 IS NOT OLD.sha256 OR NEW.md5 IS NOT OLD.md5 OR NEW.sizeBytes IS NOT OLD.sizeBytes
           BEGIN SELECT RAISE(ABORT, 'no-delete: a stored hash or size never changes'); END""",
        """CREATE TRIGGER IF NOT EXISTS recording_never_unsafe BEFORE UPDATE OF audioSha256 ON recording
           WHEN OLD.audioSha256 IS NOT NULL AND (NEW.audioSha256 IS NULL OR NEW.audioSha256 <> OLD.audioSha256)
           BEGIN SELECT RAISE(ABORT, 'no-delete: a stored recording keeps its audio'); END""",
        // The two money triggers, word for word from 03-RESEARCH.md "The amended guard". They judge live sends only: a row
        // that arrives as UPLOADING. In the second one the bracket after the state test must hold all three conditions.
        """CREATE TRIGGER IF NOT EXISTS no_double_submit BEFORE INSERT ON provider_request
           WHEN NEW.state = 'UPLOADING' AND (
             EXISTS (SELECT 1 FROM provider_request p
               WHERE p.payloadKey = NEW.payloadKey AND p.deviceId = NEW.deviceId
                 AND (p.state IN ('UPLOADING','SENT','DONE')
                   OR (p.state = 'LOST' AND p.id IS NOT NEW.resubmitOfId
                       AND NOT EXISTS (SELECT 1 FROM provider_request q
                                       WHERE q.resubmitOfId = p.id
                                         AND (q.state <> 'FAILED' OR q.httpStatus = 504))))))
           BEGIN SELECT RAISE(ABORT, 'no-double-submit: this audio was already sent'); END""",
        """CREATE TRIGGER IF NOT EXISTS no_auto_resend_twice BEFORE INSERT ON provider_request
           WHEN NEW.state = 'UPLOADING' AND (
             EXISTS (SELECT 1 FROM provider_request p WHERE p.id = NEW.resubmitOfId
                     AND p.resubmitOfId IS NOT NULL AND p.agreedAtMs IS NULL)
             OR (NEW.resubmitOfId IS NULL AND EXISTS (SELECT 1 FROM provider_request p
                 WHERE p.payloadKey = NEW.payloadKey AND p.deviceId = NEW.deviceId
                   AND (p.resubmitOfId IS NOT NULL OR p.httpStatus = 504)))
             OR EXISTS (SELECT 1 FROM provider_request q WHERE q.resubmitOfId = NEW.resubmitOfId
                        AND (q.state <> 'FAILED' OR q.httpStatus = 504)))
           BEGIN SELECT RAISE(ABORT, 'no-double-submit: this part was already sent again'); END""",
        // Schema v2 (D-11 to D-13): the transcript tables are as safe as the audio.
        """CREATE TRIGGER IF NOT EXISTS no_delete_transcript BEFORE DELETE ON transcript
           BEGIN SELECT RAISE(ABORT, 'no-delete: transcript rows are never deleted'); END""",
        """CREATE TRIGGER IF NOT EXISTS no_delete_transcript_chunk BEFORE DELETE ON transcript_chunk
           BEGIN SELECT RAISE(ABORT, 'no-delete: transcript_chunk rows are never deleted'); END""",
        """CREATE TRIGGER IF NOT EXISTS no_delete_provider_request BEFORE DELETE ON provider_request
           BEGIN SELECT RAISE(ABORT, 'no-delete: provider_request rows are never deleted'); END""",
        """CREATE TRIGGER IF NOT EXISTS no_delete_speaker BEFORE DELETE ON speaker
           BEGIN SELECT RAISE(ABORT, 'no-delete: speaker rows are never deleted'); END""",
        """CREATE TRIGGER IF NOT EXISTS no_delete_transcript_segment BEFORE DELETE ON transcript_segment
           BEGIN SELECT RAISE(ABORT, 'no-delete: transcript_segment rows are never deleted'); END""",
        """CREATE TRIGGER IF NOT EXISTS no_delete_transcript_edit BEFORE DELETE ON transcript_edit
           BEGIN SELECT RAISE(ABORT, 'no-delete: transcript_edit rows are never deleted'); END""",
        """CREATE TRIGGER IF NOT EXISTS paid_answer_kept BEFORE UPDATE OF responseGz, state, payloadKey ON provider_request
           WHEN (OLD.responseGz IS NOT NULL AND NEW.responseGz IS NOT OLD.responseGz)
             OR (OLD.state = 'DONE' AND NEW.state IS NOT 'DONE')
             OR NEW.payloadKey IS NOT OLD.payloadKey
           BEGIN SELECT RAISE(ABORT, 'no-delete: a paid answer and what it answers never change'); END""",
        """CREATE TRIGGER IF NOT EXISTS edit_immutable BEFORE UPDATE ON transcript_edit
           WHEN NEW.id IS NOT OLD.id OR NEW.recordingId IS NOT OLD.recordingId
             OR NEW.startMs IS NOT OLD.startMs OR NEW.endMs IS NOT OLD.endMs
             OR NEW.beforeText IS NOT OLD.beforeText OR NEW.afterText IS NOT OLD.afterText
             OR NEW.batchId IS NOT OLD.batchId OR NEW.hlc IS NOT OLD.hlc
             OR (OLD.revokedHlc IS NOT NULL AND NEW.revokedHlc IS NOT OLD.revokedHlc)
           BEGIN SELECT RAISE(ABORT, 'no-delete: an edit never changes, it can only be revoked once'); END""",
        """CREATE TRIGGER IF NOT EXISTS segment_machine_text_kept
           BEFORE UPDATE OF text, words, machineText, machineWords ON transcript_segment
           WHEN (OLD.machineText IS NOT NULL AND NEW.machineText IS NOT OLD.machineText)
             OR (OLD.machineWords IS NOT NULL AND NEW.machineWords IS NOT OLD.machineWords)
             OR (NEW.machineText IS NULL AND (NEW.text IS NOT OLD.text OR NEW.words IS NOT OLD.words))
             OR (OLD.machineText IS NULL AND NEW.machineText IS NOT NULL AND NEW.machineText IS NOT OLD.text)
             OR (OLD.machineWords IS NULL AND NEW.machineWords IS NOT NULL AND NEW.machineWords IS NOT OLD.words)
             OR (NEW.machineWords IS NULL AND NEW.words IS NOT OLD.words)
           BEGIN SELECT RAISE(ABORT, 'no-delete: the provider''s own text is kept before a line changes'); END""",
    )

    override suspend fun onOpen(connection: SQLiteConnection) {
        for (sql in SQL) connection.execSQL(sql)
    }
}
