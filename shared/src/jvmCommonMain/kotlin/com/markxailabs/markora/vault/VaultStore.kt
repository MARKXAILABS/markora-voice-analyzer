package com.markxailabs.markora.vault

import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.core.SystemClock
import com.markxailabs.markora.db.SourceKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.security.MessageDigest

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

    /** A file already sits at the content name but its size or hash differs: never overwritten (02-04 quarantines). */
    TARGET_DAMAGED,
}

/**
 * The vault (C-04, D-07, D-12): `<dataDir>/vault/audio/<sha256>.<ext>` (computed, never stored) and
 * `<dataDir>/vault/staging/<id>.part`. Original bytes only, never transcoded. Nothing here deletes or
 * overwrites a committed file; a bad file is moved whole into `<dataDir>/vault/quarantine/`, and the only
 * delete is [discardStaging]. `open` only so tests can fail the disk ([openStaging], [freeBytes]).
 */
open class VaultStore(dataDir: Path, private val clock: Clock = SystemClock) {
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
        require(ext in EXTS) { "unknown ext" }
        return audioDir.resolve("$sha256.$ext")
    }

    /**
     * Commit order (D-07): (1) fsync staging; (2) verify in one read-back pass (SHA-256 + MD5 together);
     * (3) atomic move to the content name, or reuse an identical existing file; (4) read-only + directory
     * fsync. Step (5), the single Room transaction, belongs to the caller. A crash between any two steps
     * leaves the recording not-safe, never falsely safe. A rejected staging file is left in place.
     */
    suspend fun commit(staging: Path, expect: Expectation): CommitResult = withContext(Dispatchers.IO) {
        VaultFs.fsyncFile(staging)
        val read = readBack(staging)
        val tokens = ArrayList<String>()
        var warning: String? = null

        if (read.size == 0L) return@withContext CommitResult.Rejected(RejectReason.EMPTY)
        if (expect.streamSha256 != null) {
            if (!expect.streamSha256.equals(read.sha256, ignoreCase = true)) {
                return@withContext CommitResult.Rejected(RejectReason.HASH_MISMATCH)
            }
            tokens += "SHA"
        }
        if (expect.expectedSize != null) {
            if (expect.expectedSize != read.size) return@withContext CommitResult.Rejected(RejectReason.SIZE_MISMATCH)
            tokens += "LEN"
        }
        val etag = expect.etag?.trim()?.trim('"')?.lowercase()
        when {
            etag == null -> Unit
            MD5.matches(etag) -> {
                if (etag != read.md5) return@withContext CommitResult.Rejected(RejectReason.ETAG_MISMATCH)
                tokens += "ETAG"
            }
            MULTIPART_ETAG.matches(etag) -> warning = "etag-multipart" // O-5
        }
        // ponytail: Ogg only until the 02-06 sniffer (C-11) supplies ext/mime for every stored format.
        val (ext, mime) = if (read.head.startsWith(OGGS)) "ogg" to "audio/ogg"
        else return@withContext CommitResult.Rejected(RejectReason.UNSUPPORTED_FORMAT)

        val target = pathFor(read.sha256, ext)
        Files.createDirectories(audioDir)
        if (Files.exists(target)) {
            if (Files.size(target) != read.size || readBack(target).sha256 != read.sha256) {
                return@withContext CommitResult.Rejected(RejectReason.TARGET_DAMAGED)
            }
            VaultFs.discardStaging(stagingDir, staging) // identical bytes are stored once (D-09)
        } else {
            VaultFs.commitMove(staging, target)
        }
        VaultFs.makeReadOnly(target)
        VaultFs.fsyncDir(audioDir)
        CommitResult.Committed(read.sha256, read.md5, read.size, ext, mime, null, tokens.joinToString("+"), warning)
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
        if (append) Files.newOutputStream(stagingFile(id), StandardOpenOption.WRITE, StandardOpenOption.APPEND)
        else Files.newOutputStream(stagingFile(id), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)

    /** Usable bytes on the vault's file store (D-07 disk pre-flight, `JobRunner.unblockIfSpace`). */
    open fun freeBytes(): Long = Files.getFileStore(Files.createDirectories(stagingDir)).usableSpace

    /**
     * Moves [path] (a staging partial or a committed vault file) into `quarantine/<utcMillis>-<name>` and
     * returns the new path (C-04, D-13). Never deletes and never overwrites: an existing name gets the next
     * millisecond. The reason is logged as an enum word only.
     */
    fun quarantine(path: Path, reason: RejectReason): Path {
        val file = path.toAbsolutePath().normalize()
        require(file.parent == stagingDir.toAbsolutePath().normalize() || file.parent == audioDir.toAbsolutePath().normalize()) {
            "not a vault file"
        }
        Files.createDirectories(quarantineDir)
        var ms = clock.nowMs()
        var target = quarantineDir.resolve("$ms-${file.fileName}")
        while (Files.exists(target)) target = quarantineDir.resolve("${++ms}-${file.fileName}")
        VaultFs.quarantineMove(file, target)
        VaultFs.fsyncDir(quarantineDir)
        AppLog.event("vault.quarantine", "reason" to reason.name)
        return target
    }

    private class ReadBack(val size: Long, val sha256: String, val md5: String, val head: ByteArray)

    private fun readBack(file: Path): ReadBack {
        val sha = MessageDigest.getInstance("SHA-256")
        val md5 = MessageDigest.getInstance("MD5")
        val head = ByteArray(HEAD)
        var headLen = 0
        var size = 0L
        Files.newInputStream(file).use { input ->
            val buf = ByteArray(1 shl 16)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                sha.update(buf, 0, n)
                md5.update(buf, 0, n)
                if (headLen < HEAD) {
                    val k = minOf(n, HEAD - headLen)
                    System.arraycopy(buf, 0, head, headLen, k)
                    headLen += k
                }
                size += n
            }
        }
        return ReadBack(size, sha.digest().toHexString(), md5.digest().toHexString(), head.copyOf(headLen))
    }

    private fun ByteArray.startsWith(prefix: ByteArray) =
        size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }

    private companion object {
        const val HEAD = 64
        val OGGS = "OggS".toByteArray(Charsets.US_ASCII)
        val SAFE_ID = Regex("[A-Za-z0-9._-]{1,80}")
        val HEX64 = Regex("[0-9a-f]{64}")
        val MD5 = Regex("[0-9a-f]{32}")
        val MULTIPART_ETAG = Regex("[0-9a-f]{32}-[0-9]+")
        val EXTS = setOf("ogg", "mp3", "m4a", "wav")
    }
}
