package com.markxailabs.markora.drive

import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.db.DriveInboxCounts
import com.markxailabs.markora.db.DriveInboxDao
import com.markxailabs.markora.db.DriveInboxItemEntity
import com.markxailabs.markora.db.DriveInboxState
import com.markxailabs.markora.importer.ImportOrigin
import com.markxailabs.markora.importer.ImportOutcome
import com.markxailabs.markora.importer.ImportSource
import com.markxailabs.markora.importer.Importer
import com.markxailabs.markora.importer.RefuseReason
import com.markxailabs.markora.vault.RejectReason
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest

/** What one inbox run did, as counts only (C-08). */
data class InboxRunResult(val imported: Int, val rejected: Int, val needsAttention: Int, val skipped: Int)

/**
 * The Drive inbox (C-14 algorithm, D-18, D-09), shared by every DRIVE-BUILD variant: each listed file gets a
 * `drive_inbox_item` row (NEW), is streamed into the importer (FETCHING) with Drive's `md5Checksum` and size as
 * the vault's expectation, and ends IMPORTED, REJECTED(reason) or NEEDS_ATTENTION. "Processed" lives only in
 * that local ledger: nothing is written back to Drive. A file already IMPORTED or REJECTED with the same MD5 is
 * never fetched again, except that [retryPending] gives a mismatch one more download; a changed MD5 starts over;
 * NEEDS_ATTENTION (network, disk) and an interrupted FETCHING retry on the next run. Google-native files (Docs, Sheets, folders) are REJECTED NOT_AUDIO without a download.
 * Names and ids are never logged. raw/drive-spike.md chose DRIVE-BUILD: FALLBACK, so the callers are [importPicked]
 * (Settings "Import from Drive"), [retryPending] and [scanLocalFolder] (the Mac's watched folder), both on every wake.
 */
class DriveInbox(
    private val client: DriveClient,
    private val importer: Importer,
    private val dao: DriveInboxDao,
    private val clock: Clock,
) {
    /** The whole ledger as counts, Drive and watched-folder files alike (Settings' Drive row). */
    val counts: Flow<DriveInboxCounts> = dao.observeCounts()

    suspend fun importFiles(files: List<DriveFile>): InboxRunResult = importFiles(files, retryMismatch = false)

    private suspend fun importFiles(files: List<DriveFile>, retryMismatch: Boolean): InboxRunResult {
        val tally = Tally()
        for (f in files) tally += ledger(f.id, f.md5Checksum, f.size, retryMismatch) { fetch(f) }
        return tally.done("drive.inbox", files.size)
    }

    /**
     * DRIVE-BUILD: FALLBACK, "Import from Drive" on both platforms (D-18, C-14): the Google Picker inside the OAuth
     * flow (files only, audio types), then each picked file's metadata through [importFiles]. A closed Picker
     * returns no ids and nothing is asked of Drive's API. Every picked id gets its NEW row before any is fetched, so an
     * app killed partway through the batch forgets none of them: [retryPending] brings in the rest.
     */
    suspend fun importPicked(auth: DriveAuth): InboxRunResult {
        val ids = auth.pick(allowMultiple = true, allowFolders = false, mimeTypes = PICKER_AUDIO_TYPES)
        val now = clock.nowMs()
        for (id in ids) dao.insertIgnore(DriveInboxItemEntity(id, null, null, now, null, DriveInboxState.NEW.name, null, now))
        return idsMutex.withLock { importIds(ids) }
    }

    /** One batch of ids at a time: a wake during a pick sees the pick's rows and would fetch the same files again. */
    private val idsMutex = Mutex()

    /**
     * A picked file is never listed again, so a ledger row left NEW, FETCHING or NEEDS_ATTENTION (a network error,
     * a full disk, a killed process) is retried from its id on every wake while Drive is connected. So is, once, one
     * whose bytes did not match Drive's checksum or size: a bad transfer, or a file replaced in Drive between its
     * metadata and its download. While a pick runs it does nothing: the pick has those files, and the wake must not
     * wait for them.
     */
    suspend fun retryPending(): InboxRunResult {
        if (!idsMutex.tryLock()) return InboxRunResult(0, 0, 0, 0)
        try {
            return importIds(dao.pendingDriveIds())
        } finally {
            idsMutex.unlock()
        }
    }

    /**
     * Ids already in the ledger → metadata → [importFiles]. An id whose metadata cannot be read now (offline, gone
     * from Drive) is NEEDS_ATTENTION, so [retryPending] tries it again on the next wake; a settled row stays settled.
     */
    private suspend fun importIds(ids: List<String>): InboxRunResult {
        var failed = 0
        val metas = ids.mapNotNull { id ->
            try {
                client.getMeta(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed++
                AppLog.event("drive.inbox", "meta" to "FAILED", "error" to e.javaClass.simpleName, "status" to (e as? DriveError)?.status)
                if (dao.byId(id)?.state !in DONE) dao.setState(id, DriveInboxState.NEEDS_ATTENTION.name, NETWORK, null, clock.nowMs())
                null
            }
        }
        val r = if (metas.isEmpty()) InboxRunResult(0, 0, 0, 0) else importFiles(metas, retryMismatch = true)
        return r.copy(needsAttention = r.needsAttention + failed)
    }

    /**
     * DRIVE-BUILD: FALLBACK, the Mac's watched Drive-for-desktop folder (C-14): every regular file under [dir] that
     * has been still for [SETTLE_MS] goes through the same ledger under `local:<sha256(relativePath|size|mtimeMs)>`
     * and imports with [ImportOrigin.Local]; the source is only read. Symlinks are never followed, hidden files and
     * folders (Drive for desktop's `.tmp.drivedownload` staging) are skipped, an unreadable subfolder is passed over.
     * Throws IOException when [dir] itself is missing or cannot be read.
     */
    suspend fun scanLocalFolder(dir: Path): InboxRunResult {
        val now = clock.nowMs()
        val files = withContext(Dispatchers.IO) { settledFiles(dir, now) }
        val tally = Tally()
        for (c in files) {
            val src = ImportSource({ Files.newInputStream(c.path, LinkOption.NOFOLLOW_LINKS) }, c.path.fileName.toString(), c.size)
            tally += ledger(c.key, null, c.size) { importLocal(c.key, src, c.size) }
        }
        return tally.done("drive.local", files.size)
    }

    private class Candidate(val path: Path, val key: String, val size: Long)

    private fun settledFiles(dir: Path, now: Long): List<Candidate> {
        val found = mutableListOf<Candidate>()
        Files.walkFileTree(
            dir,
            object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(d: Path, attrs: BasicFileAttributes): FileVisitResult =
                    if (d != dir && d.fileName.toString().startsWith(".")) FileVisitResult.SKIP_SUBTREE else FileVisitResult.CONTINUE

                override fun visitFile(f: Path, attrs: BasicFileAttributes): FileVisitResult {
                    val mtime = attrs.lastModifiedTime().toMillis()
                    // walkFileTree reads attributes without following links: a symlink is never a regular file here.
                    if (attrs.isRegularFile && !f.fileName.toString().startsWith(".") && now - mtime >= SETTLE_MS) {
                        val rel = dir.relativize(f).joinToString("/")
                        val key = "local:" + MessageDigest.getInstance("SHA-256").digest("$rel|${attrs.size()}|$mtime".toByteArray()).toHexString()
                        found += Candidate(f, key, attrs.size())
                    }
                    return FileVisitResult.CONTINUE
                }

                // The chosen folder itself: moved away, not mounted, access denied. That is not "no files" (P3-WR-16).
                override fun visitFileFailed(f: Path, e: IOException): FileVisitResult = if (f == dir) throw e else FileVisitResult.CONTINUE
            },
        )
        return found
    }

    /**
     * One ledger pass for one key: an unchanged IMPORTED or REJECTED row is skipped (null), anything else runs [run].
     * [retryMismatch]: a first checksum or size mismatch runs again; the second in a row is final ([MISMATCH_TWICE]).
     */
    private suspend fun ledger(key: String, md5: String?, size: Long?, retryMismatch: Boolean = false, run: suspend () -> End): End? {
        val row = dao.byId(key)
        val mismatched = row != null && row.md5 == md5 && row.reason in MISMATCH
        if (row != null && row.md5 == md5 && row.state in DONE && !(retryMismatch && mismatched)) return null
        dao.upsertSeen(key, md5, size, clock.nowMs())
        val end = run().let { if (mismatched && it is End.Rejected && it.reason in MISMATCH) End.Rejected(MISMATCH_TWICE) else it }
        when (end) {
            is End.Imported -> dao.setState(key, DriveInboxState.IMPORTED.name, null, end.recordingId, clock.nowMs())
            is End.Rejected -> dao.setState(key, DriveInboxState.REJECTED.name, end.reason, null, clock.nowMs())
            is End.Attention -> dao.setState(key, DriveInboxState.NEEDS_ATTENTION.name, end.reason, null, clock.nowMs())
        }
        return end
    }

    private class Tally {
        var imported = 0
        var rejected = 0
        var attention = 0
        var skipped = 0

        operator fun plusAssign(end: End?) {
            when (end) {
                null -> skipped++
                is End.Imported -> imported++
                is End.Rejected -> rejected++
                is End.Attention -> attention++
            }
        }

        fun done(event: String, listed: Int): InboxRunResult {
            AppLog.event(event, "listed" to listed, "imported" to imported, "rejected" to rejected, "attention" to attention, "skipped" to skipped)
            return InboxRunResult(imported, rejected, attention, skipped)
        }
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
            client.openMedia(f.id, f.size) { input ->
                val src = ImportSource({ input }, f.name, f.size, ImportOrigin.Drive(f.id, f.md5Checksum, f.size, f.createdAtMs))
                importer.import(listOf(src)).outcomes.single()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Network, an expired grant, a 5xx: nothing was imported, so the next run tries again.
            AppLog.event("drive.inbox", "fetch" to "FAILED", "error" to e.javaClass.simpleName, "status" to (e as? DriveError)?.status)
            return End.Attention(NETWORK)
        }
        return outcome.toEnd(f.size)
    }

    private suspend fun importLocal(key: String, src: ImportSource, size: Long): End {
        if (size > Importer.MAX_FILE_BYTES) return End.Rejected(RefuseReason.TOO_LARGE.name) // never read
        dao.setState(key, DriveInboxState.FETCHING.name, null, null, clock.nowMs())
        return importer.import(listOf(src)).outcomes.single().toEnd(size)
    }

    private fun ImportOutcome.toEnd(listedSize: Long?): End = when (this) {
        is ImportOutcome.Imported -> End.Imported(recordingId)
        is ImportOutcome.AlreadyInLibrary -> End.Imported(recordingId) // same bytes as an earlier import (D-09)
        is ImportOutcome.Refused -> when {
            vaultReason == RejectReason.ETAG_MISMATCH -> End.Rejected(MD5_MISMATCH)
            vaultReason != null -> End.Rejected(vaultReason.name)
            // The stream broke mid-copy: a network failure (or a file moved away), not a verdict on the file.
            reason == RefuseReason.GRANT_LOST -> End.Attention(NETWORK)
            // TOO_LARGE also means the disk refused the staging write; only a listed size over the cap is final.
            reason == RefuseReason.TOO_LARGE && (listedSize ?: 0) <= Importer.MAX_FILE_BYTES -> End.Attention(RefuseReason.TOO_LARGE.name)
            else -> End.Rejected(reason.name)
        }
    }

    companion object {
        const val MD5_MISMATCH = "MD5_MISMATCH"
        const val MISMATCH_TWICE = "MISMATCH_TWICE"

        /** The reasons `DriveInboxDao.pendingDriveIds` still lists. */
        private val MISMATCH = setOf(MD5_MISMATCH, RejectReason.SIZE_MISMATCH.name)
        const val NETWORK = "NETWORK"
        private const val GOOGLE_NATIVE = "application/vnd.google-apps."

        /** C-14 FALLBACK: a watched file modified in the last 60 s may still be arriving from Drive for desktop. */
        const val SETTLE_MS = 60_000L

        /** What the Picker offers (UI-SPEC drop line: m4a, mp3, wav, ogg, opus); the sniffer still decides (D-16). */
        val PICKER_AUDIO_TYPES = listOf(
            "audio/mpeg", "audio/mp4", "audio/x-m4a", "audio/wav", "audio/x-wav", "audio/vnd.wave", "audio/ogg", "audio/opus", "application/ogg",
        )
        private val DONE = setOf(DriveInboxState.IMPORTED.name, DriveInboxState.REJECTED.name)
    }
}
