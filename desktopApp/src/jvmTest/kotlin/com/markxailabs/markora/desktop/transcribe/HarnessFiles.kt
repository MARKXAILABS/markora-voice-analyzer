package com.markxailabs.markora.desktop.transcribe

import com.markxailabs.markora.AppConfig
import com.markxailabs.markora.transcribe.DeepgramClient
import com.markxailabs.markora.transcribe.gunzip
import com.markxailabs.markora.transcript.SttParams
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.nio.file.StandardOpenOption.WRITE
import java.security.MessageDigest

/** The golden folder of Phase 1, which is evidence: nothing here ever writes to it. */
internal val FROZEN_GOLDEN: Path = Paths.get(System.getProperty("user.home"), "${AppConfig.APP_NAME}Golden")

/**
 * A copy of the golden folder, into which the app's answers go under the names that `tools/stt-eval/eval.py` looks for (`cache_file`), so
 * that the harness judges them with its own rules (D-21). An [IllegalArgumentException] when [copy] leads into [frozen] by any way.
 */
internal class HarnessFiles(copy: Path, frozen: Path = FROZEN_GOLDEN) {
    private val cache: Path

    /** The clips that are scored, in the order of `golden.json`. */
    val clips: List<Path>

    init {
        require(copy.toAbsolutePath().normalize() != frozen) { "the frozen folder" } // also where it does not exist
        val folder = copy.toRealPath()
        if (Files.exists(frozen)) frozen.toRealPath().let { require(!folder.startsWith(it) && !it.startsWith(folder)) { "the frozen folder" } }
        cache = folder.resolve("cache")
        require(cache.toRealPath() == cache) { "the cache leads elsewhere" }
        val listed = (Json(Files.readString(folder.resolve("golden.json"))).document() as? Map<*, *>)?.get("clips") as? List<*>
        clips = listed.orEmpty().map { clip ->
            val file = (clip as? Map<*, *>)?.get("file") as? String ?: throw IOException("a clip without a file")
            folder.resolve(file).toRealPath().also { require(it.startsWith(folder)) { "a clip outside the copy" } }
        }
    }

    private fun place(clip: Path) = cache.resolve(sha256(clip)).resolve(NAME)

    fun has(clip: Path): Boolean = Files.exists(place(clip))

    /** Writes [answer] as it is. The same answer may come twice, another one never replaces what is there. */
    fun write(clip: Path, answer: ByteArray) {
        val file = place(clip)
        Files.createDirectories(file.parent)
        require(file.parent.toRealPath() == file.parent) { "the cache leads elsewhere" }
        if (Files.exists(file) && Files.readAllBytes(file).contentEquals(answer)) return
        Files.write(file, answer, CREATE_NEW, WRITE)
    }

    private companion object {
        /** `C2` is the harness's name for the app's default query. */
        val NAME = "C2-${hex(SttParams.DEFAULT_QUERY.encodeToByteArray()).take(12)}.json"
    }
}

private fun hex(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

internal fun sha256(file: Path): String = hex(Files.readAllBytes(file))

/** Deepgram's newest answer for the recording with the hash [sha256], byte for byte, from the library in [run]. */
internal fun storedAnswer(run: Path, sha256: String): ByteArray? {
    require(Regex("[0-9a-f]{64}").matches(sha256)) { "not a hash" }
    val row = readOnly(
        run.resolve("vault.db"),
        """SELECT hex(p.responseGz) FROM provider_request p JOIN recording r ON r.id = p.recordingId
           WHERE r.audioSha256 = '$sha256' AND p.httpStatus = 200 AND p.responseGz IS NOT NULL ORDER BY p.rowid DESC LIMIT 1""",
    ).firstOrNull() ?: return null
    return gunzip(row.hexToByteArray(), DeepgramClient.MAX_ANSWER_BYTES)
}
