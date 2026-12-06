package com.markxailabs.markora.app

/**
 * Lasting alerts (C-13): each kind maps to exactly one banner in the UI-SPEC Copywriting Contract, naming the
 * count and the action; never raw provider text. 02-15 adds KEYCHAIN_LOCKED (Mac, while a SecretStore read
 * answers Unavailable, D-26) and DRIVE_ACCESS_REMOVED (while DriveAuth reads NeedsReconnect, D-19).
 */
enum class AlertKind {
    ZERO_LIST, DROP_LIST, MISMATCH, INCOMPLETE, NEEDS_RECONNECT, DIFFERENT_ACCOUNT, API_CHANGED, STORAGE_FULL,
    DOWNLOADS_NEED_ATTENTION, KEYCHAIN_LOCKED, DRIVE_ACCESS_REMOVED, TOOL_MISSING,
}

/** [count] is the number the banner names; [secondary] the second one where it names two (MISMATCH: "{p} … {l} here"). */
data class AppAlert(val kind: AlertKind, val count: Int? = null, val secondary: Int? = null)

/** The platform's out-of-app channel (Android notification, Mac tray item); the banner is the in-app one. */
interface AlertNotifier {
    fun notify(alert: AppAlert)
    fun clear(kind: AlertKind)
}
