package com.markxailabs.markora.drive

import kotlinx.coroutines.flow.StateFlow

/** The ONLY Drive scope this app ever requests (D-18, D-19, C-14). Non-sensitive; per-file access. */
const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"

/**
 * One Drive grant per device (D-19), shared with Phase 5 backups (C-14). Mac: [LoopbackDriveAuth] (system
 * browser + 127.0.0.1 + PKCE, refresh token in the Keychain entry `DRIVE_GRANT`). Android: 02-17's
 * `AuthorizationClient` actual (no token stored by us). The granted scope is re-checked on every token
 * response; a grant without drive.file reads [DriveAuthState.NeedsReconnect].
 */
interface DriveAuth {
    val state: StateFlow<DriveAuthState>

    /** Reads whether a grant is stored (no network) so the state is right after a restart. */
    suspend fun restore() {}

    /** The browser sign-in. Throws [DriveAuthError] when it does not end in a usable drive.file grant. */
    suspend fun connect()

    /** A current access token, refreshed first when it is about to expire (single-flight). */
    suspend fun bearer(): String

    /** Best-effort revoke, then the stored grant is forgotten. Nothing in the user's Drive is touched. */
    suspend fun disconnect()

    /** The Google Picker inside the same OAuth flow (drive.file only); returns the picked file ids. */
    suspend fun pick(allowMultiple: Boolean, allowFolders: Boolean, mimeTypes: List<String>): List<String>
}

sealed interface DriveAuthState {
    /** This build has no Drive client id (C-14): "Drive not configured for this build". */
    data object NotConfigured : DriveAuthState
    data object Disconnected : DriveAuthState
    data object Connected : DriveAuthState

    /** The grant is refused (`invalid_grant`) or the drive.file box was unticked (D-19). */
    data object NeedsReconnect : DriveAuthState

    /** The secret store is locked (Mac keychain, D-26): never read as "not connected". */
    data object Unavailable : DriveAuthState
}

/** Why a Drive auth step failed. The message is a fixed reason word, never a token, code, id or URL (T-12). */
class DriveAuthError(val reason: String) : Exception("drive auth: $reason")
