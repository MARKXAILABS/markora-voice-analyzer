package com.markxailabs.markora.app

import com.markxailabs.markora.transcript.SttPrice

/**
 * Lasting alerts (C-13): each kind maps to exactly one banner in the UI-SPEC Copywriting Contract, naming the
 * count and the action; never raw provider text. 02-15 adds KEYCHAIN_LOCKED (Mac, while a SecretStore read
 * answers Unavailable, D-26) and DRIVE_ACCESS_REMOVED (while DriveAuth reads NeedsReconnect, D-19).
 * 03-34 adds the five of the transcripts, which are banners only. New kinds go to the end: Android's notification
 * ids are the ordinals (03 D-19).
 */
enum class AlertKind {
    ZERO_LIST, DROP_LIST, MISMATCH, INCOMPLETE, NEEDS_RECONNECT, DIFFERENT_ACCOUNT, API_CHANGED, STORAGE_FULL,
    DOWNLOADS_NEED_ATTENTION, KEYCHAIN_LOCKED, DRIVE_ACCESS_REMOVED, TOOL_MISSING,
    KEY_REFUSED, NO_CREDIT, NO_KEY, TRANSCRIPTS_FAILED, BACKLOG,
}

/** What a missing Deepgram key means on this device right now: the body of the NO_KEY banner (UI-SPEC "No key", a to d). */
enum class NoKeyNote {
    /** Never a key, and the switch is on: after one, new recordings go by themselves. */
    NEW_ONES_GO,

    /** Never a key, and the switch is off: after one, only imports go by themselves. */
    IMPORTS_GO,

    /** Transcripts were asked for and wait for a key. */
    ON_HOLD,

    /** The key was removed, the switch is on and nothing waits yet. */
    NEW_ONES_WAIT,

    /** [IMPORTS_GO] on the Mac, where the files of the watched folder go like imports. */
    IMPORTS_AND_FOLDER_GO,
}

/**
 * Older recordings that wait for the user's yes (D-05). The question names them and the yes sends exactly [ids], so what
 * came in between was never agreed to. [audioMs] and [uploadMs] leave out the [unknown] ones, whose length is not known.
 */
data class Backlog(val ids: List<String>, val audioMs: Long, val uploadMs: Long, val unknown: Int)

/** The question about [recordings]: each one's id and its length, null when that is not known. */
fun backlogOf(recordings: List<Pair<String, Long?>>): Backlog {
    val lengths = recordings.mapNotNull { (_, ms) -> ms?.takeIf { it > 0 } }
    return Backlog(recordings.map { it.first }, lengths.sum(), lengths.sumOf { SttPrice.uploadMsOf(it) }, recordings.size - lengths.size)
}

/**
 * [count] is the number the banner names; [secondary] the second one where it names two (MISMATCH: "{p} … {l} here").
 * [noKey] belongs to NO_KEY and [backlog] to BACKLOG.
 */
data class AppAlert(
    val kind: AlertKind,
    val count: Int? = null,
    val secondary: Int? = null,
    val noKey: NoKeyNote? = null,
    val backlog: Backlog? = null,
)

/** The platform's out-of-app channel (Android notification, Mac tray item); the banner is the in-app one. */
interface AlertNotifier {
    fun notify(alert: AppAlert)
    fun clear(kind: AlertKind)
}
