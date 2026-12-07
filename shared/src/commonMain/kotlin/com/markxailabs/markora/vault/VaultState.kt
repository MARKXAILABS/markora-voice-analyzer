package com.markxailabs.markora.vault

/** What the UI says about a recording's audio (C-04, D-13). Always derived, never stored (T-03). */
enum class VaultState {
    SAFE, WAITING, WAITING_FOR_PLAUD, DOWNLOADING, PAUSED, VERIFYING, NEEDS_ATTENTION, DAMAGED, MISSING, CANT_PLAY_HERE,
}

/**
 * Derives the badge state from the row's columns (C-04). Strings, not DB enums, so commonMain UI has no
 * Room dependency; job values are the C-05 names. First match wins, in the UI-SPEC order:
 * Damaged → Missing → Needs attention → Paused → Downloading → Verifying → Waiting for Plaud → Waiting
 * → Can't play here → Safe. A `DONE` or unknown job state counts as no job.
 */
fun deriveVaultState(
    audioSha256: String?,
    localLostAtMs: Long?,
    decodeStatus: String?,
    jobState: String?,
    jobPhase: String?,
    jobErrorKind: String?,
): VaultState {
    val stored = audioSha256 != null
    return when {
        jobState == "FAILED" && jobErrorKind == "VERIFY_FAILED" -> VaultState.DAMAGED
        stored && localLostAtMs != null -> VaultState.MISSING
        jobState == "FAILED" -> VaultState.NEEDS_ATTENTION
        jobState == "BLOCKED" -> VaultState.PAUSED
        // RESOLVING (URL fetch) and an unset phase read as Downloading; COMMITTING is still pre-safe checking.
        jobState == "RUNNING" && jobPhase != "VERIFYING" && jobPhase != "COMMITTING" -> VaultState.DOWNLOADING
        jobState == "RUNNING" -> VaultState.VERIFYING
        jobState == "WAITING_REMOTE" -> VaultState.WAITING_FOR_PLAUD
        jobState == "QUEUED" || !stored -> VaultState.WAITING
        decodeStatus == "UNPLAYABLE_HERE" -> VaultState.CANT_PLAY_HERE
        else -> VaultState.SAFE
    }
}
