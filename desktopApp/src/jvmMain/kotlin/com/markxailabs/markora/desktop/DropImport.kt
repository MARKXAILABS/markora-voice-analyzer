package com.markxailabs.markora.desktop

import java.net.URI
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.security.DigestInputStream
import java.security.MessageDigest

// ponytail: deliberate desktop twin of 01-06's androidApp ImportCopier (safeExt + hash-named copy);
// no jvm+android source set exists yet (D-15). Merge into one when Phase 2 adds that source set.

/** A file copied into app storage under its content hash (C-03, D-26). */
data class Imported(val file: Path, val bytes: Long, val sha256: String, val mime: String)

private val EXT = Regex("[a-z0-9]{1,5}")

/** Extension from an untrusted display name: lowercased, `[a-z0-9]{1,5}`, else `bin` (T-08-03). */
fun safeExt(displayName: String?): String {
    val ext = displayName?.substringAfterLast('.', "")?.lowercase() ?: return "bin"
    return if (EXT.matches(ext)) ext else "bin"
}

/** Compose Desktop's `DragData.FilesList.readFiles()` yields URI strings (C7); only `file:` is accepted. */
fun pathFromDropUri(uri: String): Path {
    val u = URI(uri)
    require(u.scheme.equals("file", ignoreCase = true)) { "not a file URI" }
    return Paths.get(u)
}

/**
 * Streams [src] into `importDir/<sha256>.<ext>` while hashing it, through a temp file in [importDir]
 * and an atomic move; the source name is never used as a path. Identical content maps to one file.
 * The temp file is fsynced before the move, so a crash cannot leave a torn file under a hash name.
 * An existing hash-named file is kept only if its size and hash still match; otherwise it is replaced.
 */
fun importFile(src: Path, importDir: Path): Imported {
    Files.createDirectories(importDir)
    val md = MessageDigest.getInstance("SHA-256")
    val tmp = Files.createTempFile(importDir, "import-", ".part")
    try {
        val bytes = Files.newInputStream(src).use { DigestInputStream(it, md).use { d -> Files.copy(d, tmp, StandardCopyOption.REPLACE_EXISTING) } } // no-delete-allow: legacy-drop-import
        FileChannel.open(tmp, StandardOpenOption.WRITE).use { it.force(true) }
        val sha = md.digest().toHexString()
        val target = importDir.resolve("$sha.${safeExt(src.fileName?.toString())}")
        val intact = Files.isRegularFile(target) && Files.size(target) == bytes && sha256Of(target) == sha
        // ATOMIC_MOVE is rename(2) on macOS, which replaces a corrupt existing target in one step.
        // ponytail: the directory entry is not fsynced; a crash right after the move at worst loses the
        // move (the .part stays, the import is redone), never the content under a hash name.
        if (!intact) Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE) // no-delete-allow: legacy-drop-import
        return Imported(target, bytes, sha, Files.probeContentType(src) ?: "unknown")
    } finally {
        Files.deleteIfExists(tmp) // no-delete-allow: legacy-drop-import (no-op after a successful move)
    }
}

private fun sha256Of(f: Path): String {
    val md = MessageDigest.getInstance("SHA-256")
    Files.newInputStream(f).use { s ->
        val buf = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) { val n = s.read(buf); if (n < 0) break; md.update(buf, 0, n) }
    }
    return md.digest().toHexString()
}
