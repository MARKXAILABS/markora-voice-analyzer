package com.markxailabs.markora.importer

import androidx.room3.withWriteTransaction
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.core.Ids
import com.markxailabs.markora.db.AudioBlobEntity
import com.markxailabs.markora.db.RecordingEntity
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.vault.CommitResult
import com.markxailabs.markora.vault.CommitStep
import com.markxailabs.markora.vault.Expectation
import com.markxailabs.markora.vault.RejectReason
import com.markxailabs.markora.vault.VaultStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import java.io.InputStream
import java.security.MessageDigest

/**
 * One file handed to the app (share sheet, SAF, drag-drop, Cmd+O, Drive inbox). [open] is called once, while
 * the grant is live; the stream is only read. [displayName] is untrusted: it becomes a sanitised title and
 * nothing else (never a path, never a log field).
 */
class ImportSource(val open: () -> InputStream, val displayName: String?) {
    override fun toString() = "ImportSource(****)" // never the display name (C-08)
}

sealed interface ImportOutcome {
    data class Imported(val recordingId: String) : ImportOutcome
    data class AlreadyInLibrary(val recordingId: String) : ImportOutcome
    data class Refused(val reason: RefuseReason) : ImportOutcome
}

/** One outcome per source, in source order. */
data class ImportBatchResult(val outcomes: List<ImportOutcome>)

enum class RefuseReason { NOT_AUDIO, UNSUPPORTED_FORMAT, DECODE_FAILED, EMPTY, TOO_LARGE, OWN_APP_URI, GRANT_LOST }

/**
 * The one importer (C-11, D-09, D-16, D-17): copy (never move) into `staging/<v7>.part` while hashing, sniff the
 * magic bytes, test-decode, [VaultStore.commit] (`source = IMPORT`), then one Room transaction. Identical bytes
 * already in the library are reported, not duplicated. Runs in the app [scope], so a caller that goes away does
 * not cut an import short.
 */
class Importer(
    private val vault: VaultStore,
    private val db: VaultDatabase,
    private val decodeCheck: AudioDecodeCheck,
    private val clock: Clock,
    private val scope: CoroutineScope,
) {
    suspend fun import(sources: List<ImportSource>): ImportBatchResult =
        scope.async(Dispatchers.IO) { ImportBatchResult(sources.map { importOne(it) }) }.await()

    private suspend fun importOne(src: ImportSource): ImportOutcome {
        val id = Ids.newV7()
        try {
            val sha = MessageDigest.getInstance("SHA-256")
            var bytes = 0L
            src.open().use { input ->
                vault.openStaging(id, append = false).use { out ->
                    val buf = ByteArray(1 shl 16)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        sha.update(buf, 0, n)
                        out.write(buf, 0, n)
                        bytes += n
                    }
                }
            }
            if (bytes == 0L) return refuse(RefuseReason.EMPTY, bytes)
            val staging = vault.stagingFile(id)
            val audio = when (val s = AudioSniffer.sniff(staging)) {
                null -> return refuse(RefuseReason.NOT_AUDIO, bytes)
                is Sniffed.Unsupported -> return refuse(RefuseReason.UNSUPPORTED_FORMAT, bytes)
                is Sniffed.Audio -> s
            }
            val playable = when (val d = decodeCheck.check(staging.toString(), audio.ext)) {
                is DecodeCheckResult.Unplayable -> return refuse(RefuseReason.DECODE_FAILED, bytes)
                is DecodeCheckResult.Playable -> d
            }
            val expect = Expectation(bytes, null, null, SourceKind.IMPORT, sha.digest().toHexString())
            val committed = when (val r = vault.commit(staging, expect)) {
                is CommitResult.Rejected -> return refuse(r.reason.toRefuse(), bytes)
                is CommitResult.Committed -> r
            }
            val outcome = record(committed, playable.durationMs, src.displayName)
            AppLog.event("import", "outcome" to outcome::class.simpleName, "bytes" to bytes, "sha256" to committed.sha256.take(12))
            return outcome
        } finally {
            vault.discardStaging(id) // a no-op once committed: the commit moved or discarded it
        }
    }

    /**
     * Step (5) of the commit (C-04): one transaction. The blob row is IGNOREd when the bytes are already stored;
     * then a recording already holding them wins (D-09, AlreadyInLibrary), else the IMPORT recording is
     * inserted, Unfiled, safe at once. Its id is `file:<sha>`, so a racing second import of the same bytes
     * hits the primary key and reads AlreadyInLibrary too.
     */
    private suspend fun record(c: CommitResult.Committed, decodedMs: Long?, displayName: String?): ImportOutcome {
        val recId = Ids.fromNaturalKey("file:${c.sha256}")
        val now = clock.nowMs()
        return db.withWriteTransaction {
            val blobs = db.audioBlobDao()
            val recordings = db.recordingDao()
            val blobIsNew = blobs.insertIgnore(
                AudioBlobEntity(
                    sha256 = c.sha256,
                    md5 = c.md5,
                    sizeBytes = c.sizeBytes,
                    ext = c.ext,
                    mime = c.mime,
                    durationMs = c.durationMs ?: decodedMs,
                    decodeStatus = "PLAYABLE",
                    verifiedAtMs = now,
                    verifyMethod = c.verifyMethod,
                    verifyWarning = c.verifyWarning,
                    firstRecordingId = recId,
                    localLostAtMs = null,
                ),
            ) != -1L
            blobs.markRestored(c.sha256, now) // a lost file came back byte-identical (D-13)
            val holder = if (blobIsNew) null else holderOf(c.sha256)
            val outcome = if (holder != null) {
                ImportOutcome.AlreadyInLibrary(holder)
            } else {
                val inserted = recordings.insertIgnore(importRecording(recId, c, decodedMs, displayName, now)) != -1L
                if (inserted) ImportOutcome.Imported(recId) else ImportOutcome.AlreadyInLibrary(recId)
            }
            vault.step(CommitStep.DB_COMMIT)
            outcome
        }
    }

    /** The blob's first recording when it really holds these bytes (C-11), else the earliest one that does. */
    private suspend fun holderOf(sha256: String): String? {
        val first = db.audioBlobDao().get(sha256)?.firstRecordingId
        if (first != null && db.recordingDao().getById(first)?.audioSha256 == sha256) return first
        return db.recordingDao().firstByAudio(sha256)?.id
    }

    private fun importRecording(id: String, c: CommitResult.Committed, decodedMs: Long?, displayName: String?, now: Long) =
        RecordingEntity(
            id = id,
            sourceKind = SourceKind.IMPORT.name,
            sourceAccountId = null,
            sourceKey = c.sha256,
            title = displayName ?: "Imported recording",
            userTitle = null,
            userTitleHlc = null,
            recordedAtMs = now,
            durationMs = decodedMs ?: c.durationMs,
            audioVariant = null,
            audioSha256 = c.sha256,
            duplicateOfId = null,
            folderId = null, // Unfiled
            folderHlc = null,
            sourceUpdatedAtMs = null,
            sourceSchemaVersion = null,
            sourceMetaJson = null,
            plaudContentTypes = null,
            missedListCount = 0,
            remoteGoneAtMs = null,
            discoveredAtMs = now,
        )

    private fun refuse(reason: RefuseReason, bytes: Long): ImportOutcome.Refused {
        AppLog.event("import", "outcome" to "Refused", "reason" to reason.name, "bytes" to bytes)
        return ImportOutcome.Refused(reason)
    }

    private fun RejectReason.toRefuse(): RefuseReason = when (this) {
        RejectReason.EMPTY -> RefuseReason.EMPTY
        RejectReason.UNSUPPORTED_FORMAT -> RefuseReason.UNSUPPORTED_FORMAT
        else -> RefuseReason.DECODE_FAILED // verify failed on the staged copy: it is damaged
    }
}
