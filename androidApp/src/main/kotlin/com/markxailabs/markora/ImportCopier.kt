package com.markxailabs.markora

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import kotlin.coroutines.cancellation.CancellationException

/** A file copied into app storage under its content hash (C-03, D-26). */
data class Imported(val file: File, val bytes: Long, val sha256: String)

private val EXT = Regex("[a-z0-9]{1,5}")

/** Extension from an untrusted display name: lowercased, `[a-z0-9]{1,5}`, else `bin` (T-06-01). */
fun safeExt(displayName: String?): String {
    val ext = displayName?.substringAfterLast('.', "")?.lowercase() ?: return "bin"
    return if (EXT.matches(ext)) ext else "bin"
}

/**
 * Share-target gate (WR-04): only `content://` is read. `ContentResolver.openInputStream` opens
 * `file://` (and `android.resource://`) inside this app's own process with its permissions, so
 * another app could otherwise make this app copy its own private files. Exact match, as the resolver uses.
 */
fun isShareableScheme(scheme: String?): Boolean = scheme == "content"

/**
 * Runs [copy] and maps the outcome to the on-screen status; [ok] / [fail] get the logcat line
 * (C-03: mime, bytes and sha256 only, never the display name). A cancellation is rethrown, never
 * reported as IMPORT_FAIL (WR-05: structured concurrency).
 */
suspend fun importStatus(
    mime: String,
    ok: (String) -> Unit,
    fail: (String) -> Unit,
    copy: suspend () -> Pair<String?, Imported>,
): String = try {
    val (name, r) = copy()
    ok("IMPORT_OK mime=$mime bytes=${r.bytes} sha256=${r.sha256}")
    "Imported ${name ?: "(unnamed file)"}\n${r.bytes} bytes\nSHA-256 ${r.sha256}"
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    fail("IMPORT_FAIL ${e.javaClass.simpleName}")
    "Import failed (${e.javaClass.simpleName})."
}

/**
 * Streams [input] into `importDir/<sha256>.<ext>` while hashing it; never reads it whole into
 * memory. Identical content maps to the same file. The caller owns (and closes) [input].
 * The temp file is fsynced before the rename, so a crash cannot leave a torn file under a hash name.
 * An existing hash-named file is kept only if its size and hash still match; otherwise it is replaced.
 */
fun copyAndHash(input: InputStream, importDir: File, ext: String): Imported {
    require(EXT.matches(ext)) { "unsafe extension" }
    if (!importDir.isDirectory && !importDir.mkdirs()) throw IOException("cannot create import dir")
    val md = MessageDigest.getInstance("SHA-256")
    val tmp = File.createTempFile("import-", ".part", importDir)
    try {
        val bytes = tmp.outputStream().use { out -> DigestInputStream(input, md).copyTo(out).also { out.fd.sync() } }
        val sha = md.digest().toHexString()
        val target = File(importDir, "$sha.$ext")
        if (target.isFile && target.length() == bytes && sha256Of(target) == sha) return Imported(target, bytes, sha)
        // ponytail: the directory entry is not fsynced; a crash right after the rename at worst loses the
        // rename (the .part stays, the import is redone), never the content under a hash name.
        if (!tmp.renameTo(target)) throw IOException("rename to content name failed") // no-delete-allow: legacy-import-copier
        return Imported(target, bytes, sha)
    } finally {
        tmp.delete() // no-delete-allow: legacy-import-copier (no-op after a successful rename)
    }
}

private fun sha256Of(f: File): String {
    val md = MessageDigest.getInstance("SHA-256")
    f.inputStream().use { s ->
        val buf = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) { val n = s.read(buf); if (n < 0) break; md.update(buf, 0, n) }
    }
    return md.digest().toHexString()
}
