package com.markxailabs.markora

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.DigestInputStream
import java.security.MessageDigest

/** A file copied into app storage under its content hash (C-03, D-26). */
data class Imported(val file: File, val bytes: Long, val sha256: String)

private val EXT = Regex("[a-z0-9]{1,5}")

/** Extension from an untrusted display name: lowercased, `[a-z0-9]{1,5}`, else `bin` (T-06-01). */
fun safeExt(displayName: String?): String {
    val ext = displayName?.substringAfterLast('.', "")?.lowercase() ?: return "bin"
    return if (EXT.matches(ext)) ext else "bin"
}

/**
 * Streams [input] into `importDir/<sha256>.<ext>` while hashing it; never reads it whole into
 * memory. Identical content maps to the same file. The caller owns (and closes) [input].
 */
fun copyAndHash(input: InputStream, importDir: File, ext: String): Imported {
    require(EXT.matches(ext)) { "unsafe extension" }
    if (!importDir.isDirectory && !importDir.mkdirs()) throw IOException("cannot create import dir")
    val md = MessageDigest.getInstance("SHA-256")
    val tmp = File.createTempFile("import-", ".part", importDir)
    try {
        val bytes = tmp.outputStream().use { DigestInputStream(input, md).copyTo(it) }
        val sha = md.digest().toHexString()
        val target = File(importDir, "$sha.$ext")
        if (!target.exists() && !tmp.renameTo(target)) throw IOException("rename to content name failed")
        return Imported(target, bytes, sha)
    } finally {
        tmp.delete() // no-op after a successful rename
    }
}
