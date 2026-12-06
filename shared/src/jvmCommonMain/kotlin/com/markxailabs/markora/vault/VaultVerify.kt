package com.markxailabs.markora.vault

import com.markxailabs.markora.audio.OggOpusReader
import com.markxailabs.markora.importer.AudioSniffer
import com.markxailabs.markora.importer.Sniffed
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

/** C-04 verify outcome. [verifyMethod] lists the checks that ran and passed: `SHA`,`LEN`,`ETAG`,`OGGCRC`,`DUR`. */
sealed interface VerifyResult {
    data class Ok(
        val sha256: String,
        val md5: String,
        val sizeBytes: Long,
        val ext: String,
        val mime: String,
        val durationMs: Long?,
        val verifyMethod: String,
        val verifyWarning: String?,
    ) : VerifyResult

    data class Fail(val reason: RejectReason) : VerifyResult
}

/** Which unit a Plaud `get_file` `duration` matched the measured length in (C-04, WINDOWS #41). */
enum class DurationUnit { MS, S, BOTH, NEITHER }

/**
 * "Verified" (D-13, C-04), since Plaud gives no hash: one read-back pass computing SHA-256 and MD5 together;
 * the read-back SHA-256 equals the hash of the received stream; size equals the declared total; a plain
 * 32-hex ETag equals the MD5 (a multipart `-N` ETag is skipped with warning `etag-multipart`, O-5); an Ogg
 * stream of any codec has every page CRC passing and ends with EOS ([OggOpusReader.scanPages]); only an
 * OpusHead stream is opened for its duration (final granule at 48 kHz minus pre-skip), and with an API
 * duration it must be within `max(1 s, 0.5 %)`; with Plaud's raw duration it must match as ms or as s ([durationUnit]). Anything else fails; the caller quarantines the bytes.
 */
object VaultVerify {
    fun verify(path: Path, expect: Expectation): VerifyResult {
        val read = readBack(path)
        val tokens = ArrayList<String>()
        var warning: String? = null

        if (read.size == 0L) return VerifyResult.Fail(RejectReason.EMPTY)
        if (expect.streamSha256 != null) {
            if (!expect.streamSha256.equals(read.sha256, ignoreCase = true)) return VerifyResult.Fail(RejectReason.HASH_MISMATCH)
            tokens += "SHA"
        }
        if (expect.expectedSize != null) {
            if (expect.expectedSize != read.size) return VerifyResult.Fail(RejectReason.SIZE_MISMATCH)
            tokens += "LEN"
        }
        val etag = expect.etag?.trim()?.trim('"')?.lowercase()
        when {
            etag == null -> Unit
            PLAIN_ETAG.matches(etag) -> {
                if (etag != read.md5) return VerifyResult.Fail(RejectReason.ETAG_MISMATCH)
                tokens += "ETAG"
            }
            MULTIPART_ETAG.matches(etag) -> warning = "etag-multipart" // O-5
        }

        // Any Ogg (Plaud audio, whatever its codec) is page-checked; every other stored format is named by the
        // magic-byte sniff (C-11). Bytes that are neither are not stored.
        if (!read.head.startsWith(OGGS)) {
            val audio = AudioSniffer.sniff(path) as? Sniffed.Audio ?: return VerifyResult.Fail(RejectReason.UNSUPPORTED_FORMAT)
            return VerifyResult.Ok(read.sha256, read.md5, read.size, audio.ext, audio.mime, null, tokens.joinToString("+"), warning)
        }
        val scan = OggOpusReader.scanPages(path)
        if (scan.pages == 0 || scan.crcFailures > 0) return VerifyResult.Fail(RejectReason.OGG_CRC)
        if (!scan.lastPageEos) return VerifyResult.Fail(RejectReason.OGG_NO_EOS)
        tokens += "OGGCRC"

        val durationMs = if (scan.firstPacketMagic == "OpusHead") opusDurationMs(path) else null
        if (durationMs != null && expect.apiDurationMs != null) {
            val tolerance = maxOf(1_000L, expect.apiDurationMs / 200)
            if (kotlin.math.abs(durationMs - expect.apiDurationMs) > tolerance) return VerifyResult.Fail(RejectReason.DURATION_MISMATCH)
            tokens += "DUR"
        }
        // ponytail: either unit passes, so a file exactly 1000x shorter or longer than the true duration could pass via the
        // other unit; size, EOS and CRC still catch truncation, and WINDOWS #41 pins one unit once
        // `FACT PLAUD duration_unit` is captured live.
        if (durationMs != null && expect.apiDurationRaw != null) {
            if (durationUnit(expect.apiDurationRaw, durationMs) == DurationUnit.NEITHER) return VerifyResult.Fail(RejectReason.DURATION_MISMATCH)
            if ("DUR" !in tokens) tokens += "DUR"
        }
        return VerifyResult.Ok(read.sha256, read.md5, read.size, "ogg", "audio/ogg", durationMs, tokens.joinToString("+"), warning)
    }

    /**
     * C-04 (D-13 amendment 2026-12-06): which unit Plaud's raw `duration` matches the measured length in, within
     * `max(1 s, 0.5 % of measured)`. S is only tried when `raw * 1000` cannot overflow; a negative raw matches nothing.
     */
    fun durationUnit(raw: Long, measuredMs: Long): DurationUnit {
        if (raw < 0) return DurationUnit.NEITHER
        val tolerance = maxOf(1_000L, measuredMs / 200)
        val ms = kotlin.math.abs(measuredMs - raw) <= tolerance
        val s = raw <= Long.MAX_VALUE / 1000 && kotlin.math.abs(measuredMs - raw * 1000) <= tolerance
        return when {
            ms && s -> DurationUnit.BOTH
            ms -> DurationUnit.MS
            s -> DurationUnit.S
            else -> DurationUnit.NEITHER
        }
    }

    /** Final granule at 48 kHz minus pre-skip (RFC 7845 §4); null when the stream cannot be read as Opus. */
    private fun opusDurationMs(path: Path): Long? = try {
        OggOpusReader(path).use { r ->
            val samples = r.lastGranule - r.startGranule - r.preSkip
            if (samples < 0) null else samples * 1000 / 48_000
        }
    } catch (e: IOException) {
        null // e.g. a channel mapping the player does not support: no duration, no DUR token
    }

    internal class ReadBack(val size: Long, val sha256: String, val md5: String, val head: ByteArray)

    /** One pass: SHA-256 and MD5 together, the size, and the first bytes for format detection. */
    internal fun readBack(file: Path): ReadBack {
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

    private const val HEAD = 64
    private val OGGS = "OggS".toByteArray(Charsets.US_ASCII)
    private val PLAIN_ETAG = Regex("[0-9a-f]{32}")
    private val MULTIPART_ETAG = Regex("[0-9a-f]{32}-[0-9]+")
}
