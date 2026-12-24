package com.markxailabs.markora.vault

import androidx.room3.withWriteTransaction
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.core.SystemClock
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.importer.AudioSniffer
import com.markxailabs.markora.jobs.JobKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import kotlin.io.path.listDirectoryEntries

/** What the caller knows about the bytes before commit (C-04). Null = not known, not checked. */
data class Expectation(
    /** Content-Length / Content-Range total. */
    val expectedSize: Long?,
    /** HTTP ETag (quotes allowed); a plain 32-hex value must equal the MD5 of the bytes. */
    val etag: String?,
    val apiDurationMs: Long?,
    val source: SourceKind,
    /** SHA-256 the writer computed over the received stream; the read-back must equal it (D-13). */
    val streamSha256: String? = null,
    /** Plaud `get_file` `duration` as sent, unit unknown (WINDOWS #41): verify accepts it as ms or as s (C-04). */
    val apiDurationRaw: Long? = null,
)

sealed interface CommitResult {
    data class Committed(
        val sha256: String,
        val md5: String,
        val sizeBytes: Long,
        val ext: String,
        val mime: String,
        val durationMs: Long?,
        /** Tokens `SHA`, `LEN`, `ETAG`, `OGGCRC`, `DUR` joined by `+` (C-03). */
        val verifyMethod: String,
        val verifyWarning: String?,
    ) : CommitResult

    data class Rejected(val reason: RejectReason) : CommitResult
}

enum class RejectReason {
    EMPTY,
    SIZE_MISMATCH,
    HASH_MISMATCH,
    ETAG_MISMATCH,
    UNSUPPORTED_FORMAT,

    /** A file already sits at the content name but its size or hash differs: it is quarantined, never overwritten. */
    TARGET_DAMAGED,

    /** An Ogg page failed its CRC, was cut short, or non-page bytes follow the last page. */
    OGG_CRC,

    /** The Ogg stream does not end with an end-of-stream page (truncated at a page boundary). */
    OGG_NO_EOS,

    /** The measured Opus duration is off the API duration by more than `max(1 s, 0.5 %)` (D-13). */
    DURATION_MISMATCH,
}

/** The commit steps in D-07 order; [VaultStore]'s `onStep` hook runs before each (crash injection in tests). */
enum class CommitStep { FSYNC_FILE, VERIFY, MOVE, FSYNC_DIR, DB_COMMIT }

/**
 * The vault (C-04, D-07, D-12): `<dataDir>/vault/audio/<sha256>.<ext>` (computed, never stored) and
 * `<dataDir>/vault/staging/<id>.part`. Original bytes only, never transcoded. Nothing here deletes or
 * overwrites a committed file; a bad file is moved whole into `<dataDir>/vault/quarantine/`, and the only
 * delete is [discardStaging]. `open` only so tests can fail the disk ([openStaging], [freeBytes]).
 */
open class VaultStore(
    dataDir: Path,
    private val clock: Clock = SystemClock,
    private val onStep: (CommitStep) -> Unit = {},
) {
    private val audioDir: Path = dataDir.resolve("vault").resolve("audio")
    private val stagingDir: Path = dataDir.resolve("vault").resolve("staging")
    private val quarantineDir: Path = dataDir.resolve("vault").resolve("quarantine")

    fun stagingFile(id: String): Path {
        require(SAFE_ID.matches(id)) { "unsafe staging id" }
        Files.createDirectories(stagingDir)
        return stagingDir.resolve("$id.part")
    }

    fun pathFor(sha256: String, ext: String): Path {
        require(HEX64.matches(sha256)) { "not a sha256" }
        require(ext in AudioSniffer.STORED_EXTS) { "unknown ext" }
        return audioDir.resolve("$sha256.$ext")
    }

    /**
     * Commit order (D-07): (1) fsync staging; (2) [VaultVerify] (one read-back pass, SHA-256 + MD5 together,
     * plus the Ogg page walk); (3) atomic move to the content name, or reuse an identical existing file; a
     * file at that name with a different size or hash is quarantined first, never overwritten; (4) read-only
     * + directory fsync. Step (5), the single Room transaction, belongs to the caller, who calls
     * [step]`(DB_COMMIT)` inside it. A crash between any two steps leaves the recording not-safe, never
     * falsely safe. A rejected staging file is left in place for the caller to [quarantine].
     */
    suspend fun commit(staging: Path, expect: Expectation): CommitResult = withContext(Dispatchers.IO) {
        onStep(CommitStep.FSYNC_FILE)
        VaultFs.fsyncFile(staging)
        onStep(CommitStep.VERIFY)
        val ok = when (val v = VaultVerify.verify(staging, expect)) {
            is VerifyResult.Fail -> return@withContext CommitResult.Rejected(v.reason)
            is VerifyResult.Ok -> v
        }

        val target = pathFor(ok.sha256, ok.ext)
        Files.createDirectories(audioDir)
        onStep(CommitStep.MOVE)
        if (Files.exists(target) && Files.size(target) == ok.sizeBytes && VaultVerify.readBack(target).sha256 == ok.sha256) {
            VaultFs.discardStaging(stagingDir, staging) // identical bytes are stored once (D-09)
        } else {
            if (Files.exists(target)) quarantine(target, RejectReason.TARGET_DAMAGED) // D-14 layer 1: never overwrite
            VaultFs.commitMove(staging, target)
        }
        VaultFs.makeReadOnly(target)
        onStep(CommitStep.FSYNC_DIR)
        VaultFs.fsyncDir(audioDir)
        CommitResult.Committed(ok.sha256, ok.md5, ok.sizeBytes, ok.ext, ok.mime, ok.durationMs, ok.verifyMethod, ok.verifyWarning)
    }

    /** The caller's hook for steps it owns (DB_COMMIT runs inside its Room transaction). */
    fun step(s: CommitStep) = onStep(s)

    /**
     * D-13 startup check: every blob not already marked lost whose file is missing or has the wrong size is
     * demoted (`localLostAtMs = now`, derived state MISSING) and its Plaud recordings are re-queued, so the
     * next run downloads them again (a re-download of the same bytes calls `markRestored`). Returns the count.
     * ponytail: size only, no re-hash (a full read of the library on every start); a same-size bit flip is
     * caught when the file is next read or re-verified.
     */
    suspend fun startupCheck(db: VaultDatabase): Int = withContext(Dispatchers.IO) {
        var lost = 0
        for (blob in db.audioBlobDao().allPresent()) {
            val file = pathFor(blob.sha256, blob.ext)
            if (Files.isRegularFile(file) && Files.size(file) == blob.sizeBytes) continue
            val now = clock.nowMs()
            db.withWriteTransaction {
                if (db.audioBlobDao().markLost(blob.sha256, now) == 1) {
                    lost++
                    for (id in db.recordingDao().plaudIdsByAudio(blob.sha256)) {
                        db.jobDao().enqueue(JobKind.DOWNLOAD_AUDIO.name, id, now)
                    }
                }
            }
            AppLog.event("vault.lost", "sha256" to blob.sha256.take(12))
        }
        lost
    }

    /** The id of every `staging/<id>.part` there is now. */
    fun stagingIds(): List<String> {
        if (!Files.isDirectory(stagingDir)) return emptyList()
        return stagingDir.listDirectoryEntries("*.part")
            .filter { Files.isRegularFile(it, LinkOption.NOFOLLOW_LINKS) }
            .map { it.fileName.toString().removeSuffix(".part") }
    }

    /** Removes `staging/<id>.part` only (marker `staging-discard` in VaultFs). */
    fun discardStaging(id: String) {
        VaultFs.discardStaging(stagingDir, stagingFile(id))
    }

    /**
     * The writer for `staging/<id>.part`: [append] continues a resumed partial, otherwise the file must not
     * exist yet (`CREATE_NEW`, the caller discards first). Unbuffered, so a write error surfaces at once.
     */
    open fun openStaging(id: String, append: Boolean): OutputStream =
        if (append) Files.newOutputStream(stagingFile(id), StandardOpenOption.WRITE, StandardOpenOption.APPEND) // no-delete-allow: staging-write
        else Files.newOutputStream(stagingFile(id), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE) // no-delete-allow: staging-write

    /** Usable bytes on the vault's file store (D-07 disk pre-flight, `JobRunner.unblockIfSpace`). */
    // java.io.File (statvfs) answers on both hosts; Files.getFileStore throws SecurityException on Android.
    open fun freeBytes(): Long = Files.createDirectories(stagingDir).toFile().usableSpace

    /**
     * Moves [path] (a staging partial or a committed vault file) into `quarantine/<utcMillis>-<name>` and
     * returns the new path (C-04, D-13). Never deletes a quarantined file and never overwrites: an existing name
     * gets the next millisecond. A staging file whose exact bytes (size and SHA-256) are already in quarantine is
     * discarded and the kept copy returned, so a download that is bad every time cannot fill the disk. The reason
     * is logged as an enum word only.
     */
    fun quarantine(path: Path, reason: RejectReason): Path {
        val file = path.toAbsolutePath().normalize()
        require(file.parent == stagingDir.toAbsolutePath().normalize() || file.parent == audioDir.toAbsolutePath().normalize()) {
            "not a vault file"
        }
        Files.createDirectories(quarantineDir)
        if (file.parent == stagingDir.toAbsolutePath().normalize()) {
            identicalInQuarantine(file)?.let { kept ->
                VaultFs.discardStaging(stagingDir, file)
                AppLog.event("vault.quarantine", "reason" to reason.name, "kept" to "identical")
                return kept
            }
        }
        var ms = clock.nowMs()
        var target = quarantineDir.resolve("$ms-${file.fileName}")
        while (Files.exists(target)) target = quarantineDir.resolve("${++ms}-${file.fileName}")
        VaultFs.quarantineMove(file, target)
        VaultFs.fsyncDir(quarantineDir)
        AppLog.event("vault.quarantine", "reason" to reason.name)
        return target
    }

    private fun identicalInQuarantine(file: Path): Path? {
        val sameSize = quarantineDir.listDirectoryEntries().filter { Files.isRegularFile(it) && Files.size(it) == Files.size(file) }
        if (sameSize.isEmpty()) return null
        val sha = VaultVerify.readBack(file).sha256
        return sameSize.firstOrNull { VaultVerify.readBack(it).sha256 == sha }
    }

    private companion object {
        val SAFE_ID = Regex("[A-Za-z0-9._-]{1,80}")
        val HEX64 = Regex("[0-9a-f]{64}")
    }
}
