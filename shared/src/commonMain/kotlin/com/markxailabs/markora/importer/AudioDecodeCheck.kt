package com.markxailabs.markora.importer

/**
 * The test-decode seam (C-11, D-16, T-09): before an imported file reaches the vault, the platform opens the
 * staged bytes with the engine that will play them. Actuals: Mac `DesktopDecodeCheck` (02-11), Android
 * `AndroidDecodeCheck` (02-09); tests a fake. [path] is the staging file (its name ends `.part`, so [ext], the
 * sniffed format of record, is the only type hint). Implementations never log the path.
 */
interface AudioDecodeCheck {
    suspend fun check(path: String, ext: String): DecodeCheckResult
}

sealed interface DecodeCheckResult {
    /** Decoded; [durationMs] is null only when the engine cannot tell. */
    data class Playable(val durationMs: Long?) : DecodeCheckResult

    /** [reason] is a short fixed word for diagnostics ("no audio track", "decode failed"), never shown raw. */
    data class Unplayable(val reason: String) : DecodeCheckResult

    /**
     * The file reads fine but this device has no decoder for its [codec] (a MIME such as "audio/alac"): ALAC is an
     * optional codec on Android, and the Fold (SM-F976B, Android 17) exposes none to apps (02-12).
     */
    data class NoDecoder(val codec: String) : DecodeCheckResult
}
