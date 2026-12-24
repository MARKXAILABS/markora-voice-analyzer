package com.markxailabs.markora.vault

import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption

/**
 * The ONLY file that moves, deletes, fsyncs or write-protects files (C-04, D-14 layer 1). Each banned-form
 * line carries its registered `no-delete-allow` marker (C-16). A committed vault file is only ever made
 * read-only or moved, whole, into quarantine; the one delete is limited to `staging/<id>.part`.
 */
internal object VaultFs {
    fun fsyncFile(file: Path) {
        FileChannel.open(file, StandardOpenOption.WRITE).use { it.force(true) }
    }

    /** Best effort: an IOException from a directory fsync is ignored (the startup check is the backstop, C-04). */
    fun fsyncDir(dir: Path) {
        try {
            FileChannel.open(dir, StandardOpenOption.READ).use { it.force(true) }
        } catch (e: IOException) {
            // Some platforms refuse to open a directory for fsync; nothing to do.
        }
    }

    /**
     * Commit move of a verified staging file to its content name. The caller checks the target does not
     * exist first (identical bytes are reused, never replaced).
     * ponytail: check-then-move is not atomic across processes; a racing commit of the same sha256 writes
     * byte-identical verified content, so the worst case is an equal file replacing an equal file.
     */
    fun commitMove(staging: Path, target: Path) {
        Files.move(staging, target, StandardCopyOption.ATOMIC_MOVE) // no-delete-allow: vault-commit-move
    }

    /**
     * Moves a rejected staging file or a damaged committed file into `quarantine/` (D-13, D-14 layer 1): kept,
     * never deleted, never overwritten. The caller picks a [target] that does not exist yet.
     */
    fun quarantineMove(file: Path, target: Path) {
        check(Files.notExists(target)) { "quarantine target exists" }
        Files.move(file, target, StandardCopyOption.ATOMIC_MOVE) // no-delete-allow: quarantine-move
    }

    fun makeReadOnly(file: Path) {
        file.toFile().setWritable(false, false)
    }

    /** Removes a staging partial; refuses anything that is not `<stagingDir>/<name>.part`. */
    fun discardStaging(stagingDir: Path, file: Path) {
        val f = file.toAbsolutePath().normalize()
        require(f.parent == stagingDir.toAbsolutePath().normalize() && f.fileName.toString().endsWith(".part")) { "not a staging file" }
        Files.deleteIfExists(f) // no-delete-allow: staging-discard
    }
}
private fun redProofPlant() { java.io.File("x").delete() }
