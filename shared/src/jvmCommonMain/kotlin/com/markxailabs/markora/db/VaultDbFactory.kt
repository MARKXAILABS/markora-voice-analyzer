package com.markxailabs.markora.db

import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import kotlinx.coroutines.Dispatchers
import java.nio.file.Path

/**
 * Opens the vault database at [file] on the bundled SQLite (same build on Android and macOS, P1 D-24).
 * No destructive fallback, ever (C-03): a missing migration fails loudly instead of dropping data.
 * The four no-delete triggers (C-03, D-14 layer 2) are (re)created on every open, so a migration that
 * rebuilds a table cannot silently lose them.
 */
fun openVaultDatabase(file: Path): VaultDatabase =
    Room.databaseBuilder<VaultDatabase>(file.toString()) { VaultDatabaseConstructor.initialize() }
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .addCallback(NoDeleteTriggers)
        .build()

/**
 * Every abort message starts with `no-delete`, or with `no-double-submit` in the two money triggers (T-06), so a caught
 * SQLite error names the guard that refused. A trigger is created only when its name is missing and is never dropped: the
 * text that first shipped stays.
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
    )

    override suspend fun onOpen(connection: SQLiteConnection) {
        for (sql in SQL) connection.execSQL(sql)
    }
}
