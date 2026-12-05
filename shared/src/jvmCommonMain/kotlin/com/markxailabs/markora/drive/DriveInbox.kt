package com.markxailabs.markora.drive

import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.db.DriveInboxDao
import com.markxailabs.markora.db.DriveInboxState
import com.markxailabs.markora.importer.ImportOrigin
import com.markxailabs.markora.importer.ImportOutcome
import com.markxailabs.markora.importer.ImportSource
import com.markxailabs.markora.importer.Importer
import com.markxailabs.markora.importer.RefuseReason
import com.markxailabs.markora.vault.RejectReason
import kotlinx.coroutines.CancellationException

/** What one inbox run did, as counts only (C-08). */
data class InboxRunResult(val imported: Int, val rejected: Int, val needsAttention: Int, val skipped: Int)

/**
 * The Drive inbox (C-14 algorithm, D-18, D-09), shared by every DRIVE-BUILD variant: each listed file gets a
 * `drive_inbox_item` row (NEW), is streamed into the importer (FETCHING) with Drive's `md5Checksum` and size as
 * the vault's expectation, and ends IMPORTED, REJECTED(reason) or NEEDS_ATTENTION. "Processed" lives only in
 * that local ledger: nothing is written back to Drive. A file already IMPORTED or REJECTED with the same MD5 is
 * never fetched again; a changed MD5 starts over; NEEDS_ATTENTION (network, disk) and an interrupted FETCHING
 * retry on the next run. Google-native files (Docs, Sheets, folders) are REJECTED NOT_AUDIO without a download.
 * Names and ids are never logged.
 */
class DriveInbox(
    private val client: DriveClient,
    private val importer: Importer,
    private val dao: DriveInboxDao,
    private val clock: Clock,
) {
    suspend fun importFiles(files: List<DriveFile>): InboxRunResult {
        var imported = 0
        var rejected = 0
        var attention = 0
        var skipped = 0
        for (f in files) {
            val row = dao.byId(f.id)
            if (row != null && row.md5 == f.md5Checksum && row.state in DONE) {
                skipped++
                continue
            }
            dao.upsertSeen(f.id, f.md5Checksum, f.size, clock.nowMs())
            when (val end = fetch(f)) {
                is End.Imported -> imported++.also { dao.setState(f.id, DriveInboxState.IMPORTED.name, null, end.recordingId, clock.nowMs()) }
                is End.Rejected -> rejected++.also { dao.setState(f.id, DriveInboxState.REJECTED.name, end.reason, null, clock.nowMs()) }
                is End.Attention -> attention++.also { dao.setState(f.id, DriveInboxState.NEEDS_ATTENTION.name, end.reason, null, clock.nowMs()) }
            }
        }
        AppLog.event("drive.inbox", "listed" to files.size, "imported" to imported, "rejected" to rejected, "attention" to attention, "skipped" to skipped)
        return InboxRunResult(imported, rejected, attention, skipped)
    }

    private sealed interface End {
        data class Imported(val recordingId: String) : End
        data class Rejected(val reason: String) : End
        data class Attention(val reason: String) : End
    }

    private suspend fun fetch(f: DriveFile): End {
        if (f.mimeType.startsWith(GOOGLE_NATIVE)) return End.Rejected(RefuseReason.NOT_AUDIO.name)
        if ((f.size ?: 0) > Importer.MAX_FILE_BYTES) return End.Rejected(RefuseReason.TOO_LARGE.name) // no download
        dao.setState(f.id, DriveInboxState.FETCHING.name, null, null, clock.nowMs())
        val outcome = try {
            client.openMedia(f.id) { input ->
                val src = ImportSource({ input }, f.name, f.size, ImportOrigin.Drive(f.id, f.md5Checksum, f.size))
                importer.import(listOf(src)).outcomes.single()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Network, an expired grant, a 5xx: nothing was imported, so the next run tries again.
            AppLog.event("drive.inbox", "fetch" to "FAILED", "error" to e.javaClass.simpleName, "status" to (e as? DriveError)?.status)
            return End.Attention(NETWORK)
        }
        return when (outcome) {
            is ImportOutcome.Imported -> End.Imported(outcome.recordingId)
            is ImportOutcome.AlreadyInLibrary -> End.Imported(outcome.recordingId) // same bytes as an earlier import (D-09)
            is ImportOutcome.Refused -> when {
                outcome.vaultReason == RejectReason.ETAG_MISMATCH -> End.Rejected(MD5_MISMATCH)
                outcome.vaultReason != null -> End.Rejected(outcome.vaultReason.name)
                // The stream broke mid-copy: a network failure, not a verdict on the file.
                outcome.reason == RefuseReason.GRANT_LOST -> End.Attention(NETWORK)
                // TOO_LARGE also means the disk refused the staging write; only a listed size over the cap is final.
                outcome.reason == RefuseReason.TOO_LARGE && (f.size ?: 0) <= Importer.MAX_FILE_BYTES -> End.Attention(RefuseReason.TOO_LARGE.name)
                else -> End.Rejected(outcome.reason.name)
            }
        }
    }

    companion object {
        const val MD5_MISMATCH = "MD5_MISMATCH"
        const val NETWORK = "NETWORK"
        private const val GOOGLE_NATIVE = "application/vnd.google-apps."
        private val DONE = setOf(DriveInboxState.IMPORTED.name, DriveInboxState.REJECTED.name)
    }
}
