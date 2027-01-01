package com.markxailabs.markora.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.AppConfig
import com.markxailabs.markora.settings.KeyTestResult
import com.markxailabs.markora.settings.Provider
import com.markxailabs.markora.settings.ProviderKeys
import com.markxailabs.markora.settings.SaveResult
import com.markxailabs.markora.ui.ConfirmDialog
import com.markxailabs.markora.ui.Glyphs
import com.markxailabs.markora.ui.QuietButton
import com.markxailabs.markora.ui.QuietTextButton
import com.markxailabs.markora.ui.Space
import com.markxailabs.markora.ui.TabularNumbers
import com.markxailabs.markora.ui.library.LocalDateText

enum class KeyStatusKind { NO_KEY, NOT_TESTED, TESTING, WORKS, LIMITED, REJECTED, UNREACHABLE, STORAGE_LOCKED }

/** [atMs] is when the last test finished; null when never tested. [result] picks the explanatory line under it. */
data class KeyStatus(val kind: KeyStatusKind, val atMs: Long? = null, val result: KeyTestResult? = null)

/** [last4] null = no key stored; "" = a key too short to show any of it. The full key is never here (D-28). */
data class ProviderKeyRow(val provider: Provider, val last4: String?, val status: KeyStatus)

enum class AccountState { NOT_CONNECTED, CONNECTED, NEEDS_RECONNECT }

/** The Google Drive row (02-15, D-19, C-14); each state has its own glyph and word, never hue alone. */
enum class DriveRowState { NOT_CONFIGURED, NOT_CONNECTED, CONNECTED, NEEDS_RECONNECT, STORAGE_LOCKED }

/** The Mac's watched Drive-for-desktop folder (DRIVE-BUILD: FALLBACK): [name] is its last path segment, null until chosen. */
data class WatchedFolderRow(val name: String?) {
    override fun toString() = "WatchedFolderRow(chosen=${name != null})" // T-12: never the folder's name
}

/** [maskedAccount] arrives already masked (e.g. "a•••@gmail.com"); [region] is display only (D-01). */
data class AccountRow(val state: AccountState, val maskedAccount: String? = null, val region: String? = null)

/**
 * Sync details (C-13, D-06): every number is a DB query. [plaudTotal] is what the last complete list reported
 * (null before one); [lastOutcome] the C-07 `sync_state.lastOutcome` name.
 */
data class SyncDetails(
    val plaudTotal: Int?,
    val inLibrary: Int,
    val safe: Int,
    val noLongerListed: Int,
    val duplicatesHidden: Int,
    val lastOutcome: String?,
    val lastCompletedAtMs: Long?,
)

/** UI-SPEC Settings › Sync details: the last outcome as a word. */
fun syncOutcomeWord(outcome: String?): String? = when (outcome) {
    "OK" -> "OK"
    "ZERO_ALERT" -> "Zero alert"
    "EMPTY_UNCONFIRMED" -> "Unconfirmed empty"
    "DROP_ALERT" -> "Drop alert"
    "MISMATCH" -> "Count mismatch"
    "INCOMPLETE" -> "Incomplete"
    else -> null
}

/** The five counts as numerals, in the UI-SPEC order; a total not yet known reads "–". */
fun syncCountsLine(d: SyncDetails): String =
    "Plaud lists ${d.plaudTotal ?: "–"} · In library ${d.inLibrary} · Safe ${d.safe} · " +
        "No longer listed ${d.noLongerListed} · Duplicates hidden ${d.duplicatesHidden}"

/** The Drive row's line for files that did not come in, as counts only; null when there are none. */
fun driveFilesLine(refused: Int, waiting: Int): String? {
    fun files(n: Int) = if (n == 1) "1 file" else "$n files"
    return when {
        refused > 0 && waiting > 0 -> "${files(refused)} couldn't be imported · $waiting waiting to retry"
        refused > 0 -> "${files(refused)} couldn't be imported"
        waiting > 0 -> "${files(waiting)} waiting to retry"
        else -> null
    }
}

data class SettingsUiState(
    val plaud: AccountRow,
    val keys: List<ProviderKeyRow>,
    val isMac: Boolean,
    val nowMs: Long,
    /** Null while no Plaud account has ever synced on this device. */
    val syncDetails: SyncDetails? = null,
    val drive: DriveRowState = DriveRowState.NOT_CONFIGURED,
    /** Null = this host has no watched folder (Android); the Mac always offers "Choose watched folder…". */
    val watchedFolder: WatchedFolderRow? = null,
    /** Drive and watched-folder files that were refused, and those the next wake tries again: counts only (C-08). */
    val driveRefused: Int = 0,
    val driveWaiting: Int = 0,
    /** "Transcribe new recordings on this device" (D-04). */
    val transcribesNew: Boolean = false,
    /** That could not be stored yet, and the next start would find the other one (03 UI-SPEC). */
    val transcribesNewUnsaved: Boolean = false,
)

/** Every act the hosts wire (02-08 SettingsController). [onSaveKey] gets the pasted text; it never enters state. */
class SettingsActions(
    val onConnectPlaud: () -> Unit = {},
    val onReconnectPlaud: () -> Unit = {},
    val onDisconnectPlaud: () -> Unit = {},
    val onTestKey: (Provider) -> Unit = {},
    val onSaveKey: (Provider, String) -> Unit = { _, _ -> },
    val onRemoveKey: (Provider) -> Unit = {},
    val onConnectDrive: () -> Unit = {},
    val onReconnectDrive: () -> Unit = {},
    val onDisconnectDrive: () -> Unit = {},
    val onImportFromDrive: () -> Unit = {},
    val onChooseWatchedFolder: () -> Unit = {},
    val onTranscribeNew: (Boolean) -> Unit = {},
)

const val SETTINGS_COLUMN_TAG = "settings-column"
const val SYNC_DETAILS_TAG = "sync-details"
const val DRIVE_ROW_TAG = "drive-row"
const val TRANSCRIBE_SWITCH_TAG = "transcribe-switch"

/** UI-SPEC "Key status words"; TESTING is the in-flight word beside the spinner. */
fun keyStatusWord(kind: KeyStatusKind, provider: Provider): String = when (kind) {
    KeyStatusKind.NO_KEY -> "No key"
    KeyStatusKind.NOT_TESTED -> "Not tested"
    KeyStatusKind.TESTING -> "Testing…"
    KeyStatusKind.WORKS -> "Works"
    KeyStatusKind.LIMITED -> "Limited key"
    KeyStatusKind.REJECTED -> "Rejected"
    KeyStatusKind.UNREACHABLE -> "Can't reach ${provider.label}"
    KeyStatusKind.STORAGE_LOCKED -> "Keychain locked"
}

/** The UI-SPEC "Test: …" line for a finished test; null when the key works (the status word says it all). */
fun keyTestLine(result: KeyTestResult, provider: Provider): String? = when (result) {
    KeyTestResult.WORKS -> null
    KeyTestResult.LIMITED -> "This key works, with limited permissions."
    KeyTestResult.REJECTED -> "${provider.label} rejected this key. Check it was copied in full, or create a new one."
    KeyTestResult.UNREACHABLE -> "Couldn't reach ${provider.label}. Check your connection and try again."
    KeyTestResult.RATE_LIMITED -> "${provider.label} is rate-limiting this key. Try again in a minute."
    KeyTestResult.PROVIDER_ERROR -> "${provider.label} had a problem. Try again later."
}

/** UI-SPEC Glyph Table; TESTING draws the 16 dp spinner instead. No two kinds share a silhouette. */
val KeyStatusKind.glyph: ImageVector?
    get() = when (this) {
        KeyStatusKind.NO_KEY -> Glyphs.KeyOff
        KeyStatusKind.NOT_TESTED -> Glyphs.DoNotDisturbOn
        KeyStatusKind.TESTING -> null
        KeyStatusKind.WORKS -> Glyphs.CheckCircle
        KeyStatusKind.LIMITED -> Glyphs.Rule
        KeyStatusKind.REJECTED -> Glyphs.Cancel
        KeyStatusKind.UNREACHABLE -> Glyphs.CloudOff
        KeyStatusKind.STORAGE_LOCKED -> Glyphs.Lock
    }

/** "just now", "2 min ago", "3 h ago", "4 d ago". */
fun relativeTime(atMs: Long, nowMs: Long): String {
    val s = ((nowMs - atMs) / 1000).coerceAtLeast(0)
    return when {
        s < 60 -> "just now"
        s < 3_600 -> "${s / 60} min ago"
        s < 86_400 -> "${s / 3_600} h ago"
        else -> "${s / 86_400} d ago"
    }
}

/** Test-only handle on a rendered glyph (unmerged tree): `glyph:<Symbols name>`. */
internal fun glyphTag(g: ImageVector) = "glyph:${g.name}"

/**
 * Glyph + word + time at rest ("Works · tested 2 min ago"), never hue alone (D-28, measured-interface).
 * Hue never ranks here: the glyph is `onSurfaceVariant`, the word full ink except the quiet resting norm.
 */
@Composable
fun KeyStatusBadge(status: KeyStatus, provider: Provider, nowMs: Long, modifier: Modifier = Modifier) {
    val word = keyStatusWord(status.kind, provider)
    val tested = status.atMs != null && status.kind in TESTED_KINDS
    val time = if (tested) " · tested ${relativeTime(status.atMs!!, nowMs)}" else ""
    val c = MaterialTheme.colorScheme
    Row(
        modifier.semantics(mergeDescendants = true) { contentDescription = word + time },
        horizontalArrangement = Arrangement.spacedBy(Space.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val g = status.kind.glyph
        if (g == null) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
        } else {
            Icon(g, contentDescription = null, tint = c.onSurfaceVariant, modifier = Modifier.size(16.dp).testTag(glyphTag(g)))
        }
        val ink = if (status.kind == KeyStatusKind.WORKS) c.onSurfaceVariant else c.onSurface
        Text(word, color = ink, style = MaterialTheme.typography.bodyMedium)
        if (time.isNotEmpty()) Text(time, color = c.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium.merge(TabularNumbers))
    }
}

private val TESTED_KINDS = setOf(KeyStatusKind.WORKS, KeyStatusKind.LIMITED, KeyStatusKind.REJECTED, KeyStatusKind.UNREACHABLE)

/**
 * Settings (UI-SPEC Layout › Settings, E7): one scrolling column, max 640 dp, centred; one card per
 * section. Stateless: only dialog visibility and the key being typed live here, so a pasted key never
 * reaches [SettingsUiState] (D-28). Sync details (02-10) sit under the Plaud row, then the Google Drive row (02-15).
 */
@Composable
fun SettingsScreen(state: SettingsUiState, actions: SettingsActions, modifier: Modifier = Modifier) {
    var entryFor by remember { mutableStateOf<ProviderKeyRow?>(null) }
    var removeFor by remember { mutableStateOf<Provider?>(null) }
    var confirmDisconnect by remember { mutableStateOf(false) }
    var confirmDriveDisconnect by remember { mutableStateOf(false) }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier.widthIn(max = 640.dp).fillMaxWidth().testTag(SETTINGS_COLUMN_TAG).padding(Space.md),
            verticalArrangement = Arrangement.spacedBy(Space.xl),
        ) {
            Section("Accounts") {
                PlaudRow(state.plaud, actions, onDisconnect = { confirmDisconnect = true })
                state.syncDetails?.let { SyncDetailsBlock(it) }
                DriveRow(state.drive, state.watchedFolder, driveFilesLine(state.driveRefused, state.driveWaiting), actions, onDisconnect = { confirmDriveDisconnect = true })
            }
            Section("Provider keys") {
                for (row in state.keys) {
                    KeyRow(row, state.nowMs, actions, onEnter = { entryFor = row }, onRemove = { removeFor = row.provider })
                }
            }
            Section("Transcription") {
                TranscribeNewRow(state.transcribesNew, actions.onTranscribeNew)
                val noKey = state.keys.any { it.provider == Provider.DEEPGRAM && it.status.kind == KeyStatusKind.NO_KEY }
                if (state.transcribesNewUnsaved) {
                    Text(
                        "Couldn't save this yet. If the app closes now, it turns ${if (state.transcribesNew) "off" else "on"} again.",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                } else {
                    Text(
                        transcribeNewHelper(watchesFolder = state.watchedFolder != null) + if (noKey) " Starts once a Deepgram key is saved." else "",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            Section("Background") {
                Text(
                    if (state.isMac) {
                        "Closing the window keeps ${AppConfig.APP_NAME} syncing from the menu bar. " +
                            "Quit stops syncing; Plaud keeps your audio until the next sync."
                    } else {
                        "Syncs every 30 minutes in the background."
                    },
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
    }

    entryFor?.let { row ->
        KeyEntryDialog(
            provider = row.provider,
            replacing = row.last4 != null,
            isMac = state.isMac,
            onDismiss = { entryFor = null },
            onSave = { raw ->
                entryFor = null
                actions.onSaveKey(row.provider, raw)
            },
        )
    }
    removeFor?.let { p ->
        ConfirmDialog(
            title = "Remove ${p.label} key?",
            body = "Transcription with ${p.label} stops until you add a key again. The key is erased from this device.",
            safeLabel = "Keep key",
            confirmLabel = "Remove key",
            onSafe = { removeFor = null },
            onConfirm = { removeFor = null; actions.onRemoveKey(p) },
        )
    }
    if (confirmDisconnect) {
        ConfirmDialog(
            title = "Disconnect Plaud?",
            body = "New recordings stop arriving. Every recording already here stays, with its audio. You can reconnect any time.",
            safeLabel = "Stay connected",
            confirmLabel = "Disconnect Plaud",
            onSafe = { confirmDisconnect = false },
            onConfirm = { confirmDisconnect = false; actions.onDisconnectPlaud() },
        )
    }
    if (confirmDriveDisconnect) {
        ConfirmDialog(
            title = "Disconnect Google Drive?",
            body = "Drive imports stop. Files already imported stay. Nothing in your Drive is changed.",
            safeLabel = "Keep Drive connected",
            confirmLabel = "Disconnect Drive",
            onSafe = { confirmDriveDisconnect = false },
            onConfirm = { confirmDriveDisconnect = false; actions.onDisconnectDrive() },
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = MaterialTheme.shapes.medium) {
        Column(Modifier.padding(Space.md), verticalArrangement = Arrangement.spacedBy(Space.md)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

/** [watchesFolder]: this device has a row for a watched folder, whose files go like those of Import. */
private fun transcribeNewHelper(watchesFolder: Boolean) =
    "New recordings go to Deepgram as soon as their audio is safe. Older ones wait until you ask. Turn this on for one device only: " +
        "each device pays for its own transcripts. Files you add with Import ${if (watchesFolder) "or put in the watched folder " else ""}" +
        "are sent to Deepgram, on your account, even when this is off."

/**
 * UI-SPEC Surface 9: the whole row is the switch. On is a track filled with `onSurface` and a check in the thumb, off an empty
 * track without one, so the state needs no hue; Material would fill the track with `primary`, which is never more than a mark.
 */
@Composable
private fun TranscribeNewRow(on: Boolean, onChange: (Boolean) -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(on, role = Role.Switch, onValueChange = onChange),
        horizontalArrangement = Arrangement.spacedBy(Space.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Transcribe new recordings on this device", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(
            checked = on,
            onCheckedChange = null,
            modifier = Modifier.testTag(TRANSCRIBE_SWITCH_TAG),
            thumbContent = if (on) {
                { Icon(Glyphs.Check, contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
            } else {
                null
            },
            colors = SwitchDefaults.colors(
                checkedThumbColor = c.surface, checkedTrackColor = c.onSurface, checkedBorderColor = c.onSurface, checkedIconColor = c.onSurface,
                uncheckedThumbColor = c.outline, uncheckedTrackColor = Color.Transparent, uncheckedBorderColor = c.outline,
            ),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlaudRow(row: AccountRow, actions: SettingsActions, onDisconnect: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val (glyph, word) = when (row.state) {
        AccountState.CONNECTED -> Glyphs.Link to "Connected"
        AccountState.NOT_CONNECTED -> Glyphs.LinkOff to "Plaud not connected"
        AccountState.NEEDS_RECONNECT -> Glyphs.Warning to "Plaud sign-in expired"
    }
    val detail = listOfNotNull(row.maskedAccount, row.region?.let { "Region $it" })
        .takeIf { row.state != AccountState.NOT_CONNECTED && it.isNotEmpty() }
        ?.joinToString(" · ", prefix = " · ")
    Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
        Text("Plaud", style = MaterialTheme.typography.bodyLarge)
        Row(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = word + (detail ?: "") },
            horizontalArrangement = Arrangement.spacedBy(Space.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(glyph, contentDescription = null, tint = c.onSurfaceVariant, modifier = Modifier.size(16.dp).testTag(glyphTag(glyph)))
            Text(word, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
            if (detail != null) {
                Text(
                    detail,
                    color = c.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.sm), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
            if (row.state == AccountState.NOT_CONNECTED) {
                QuietButton(onClick = actions.onConnectPlaud, label = "Connect Plaud")
            } else {
                QuietButton(onClick = actions.onReconnectPlaud, label = "Reconnect Plaud")
                QuietButton(onClick = onDisconnect, label = "Disconnect Plaud", destructive = true)
            }
        }
        if (row.state != AccountState.NOT_CONNECTED) {
            Text("Disconnecting keeps every recording and its audio.", color = c.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/**
 * UI-SPEC Settings item 2 (Google Drive): status glyph + word, then the act the state allows. Not configured and Keychain
 * locked offer no account act: neither is fixable from here. The inbox line is the D-18 spike's FALLBACK (02-17): "Import
 * from Drive" (the Picker needs the grant, so only while connected) and, on the Mac, the watched Drive-for-desktop folder,
 * which needs no grant. The read-only promise always shows.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DriveRow(state: DriveRowState, watched: WatchedFolderRow?, filesLine: String?, actions: SettingsActions, onDisconnect: () -> Unit) {
    val (glyph, word) = when (state) {
        DriveRowState.NOT_CONFIGURED -> Glyphs.CloudOff to "Drive not configured for this build"
        DriveRowState.NOT_CONNECTED -> Glyphs.LinkOff to "Google Drive not connected"
        DriveRowState.CONNECTED -> Glyphs.Link to "Connected"
        DriveRowState.NEEDS_RECONNECT -> Glyphs.Warning to "Google Drive access removed"
        DriveRowState.STORAGE_LOCKED -> Glyphs.Lock to "Keychain locked"
    }
    Column(Modifier.testTag(DRIVE_ROW_TAG), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
        Text("Google Drive", style = MaterialTheme.typography.bodyLarge)
        Row(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = word },
            horizontalArrangement = Arrangement.spacedBy(Space.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(glyph, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp).testTag(glyphTag(glyph)))
            Text(word, style = MaterialTheme.typography.bodyMedium)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.sm), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
            when (state) {
                DriveRowState.NOT_CONNECTED -> QuietButton(onClick = actions.onConnectDrive, label = "Connect Google Drive")
                DriveRowState.CONNECTED -> {
                    QuietButton(onClick = actions.onImportFromDrive, label = "Import from Drive")
                    QuietButton(onClick = onDisconnect, label = "Disconnect Drive", destructive = true)
                }
                DriveRowState.NEEDS_RECONNECT -> {
                    QuietButton(onClick = actions.onReconnectDrive, label = "Reconnect Google Drive")
                    QuietButton(onClick = onDisconnect, label = "Disconnect Drive", destructive = true)
                }
                DriveRowState.NOT_CONFIGURED, DriveRowState.STORAGE_LOCKED -> Unit
            }
        }
        if (watched != null) {
            watched.name?.let { Text("Watched folder: $it", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            QuietButton(onClick = actions.onChooseWatchedFolder, label = "Choose watched folder…")
        }
        filesLine?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        Text("Files are only read. Nothing in your Drive is changed.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}

/** UI-SPEC Settings › Sync details: the five counts as numerals, the last complete list's time and the outcome word. */
@Composable
private fun SyncDetailsBlock(d: SyncDetails) {
    val c = MaterialTheme.colorScheme
    val label = MaterialTheme.typography.bodyMedium.merge(TabularNumbers)
    Column(Modifier.fillMaxWidth().testTag(SYNC_DETAILS_TAG), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        Text("Sync details", style = MaterialTheme.typography.bodyLarge)
        Text(syncCountsLine(d), style = label)
        d.lastCompletedAtMs?.let {
            Text("Last complete list: ${LocalDateText.current.dateTime(it)}", style = label, color = c.onSurfaceVariant)
        }
        syncOutcomeWord(d.lastOutcome)?.let { Text("Last outcome: $it", style = label, color = c.onSurfaceVariant) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeyRow(row: ProviderKeyRow, nowMs: Long, actions: SettingsActions, onEnter: () -> Unit, onRemove: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
        Text(row.provider.label, style = MaterialTheme.typography.bodyLarge)
        if (row.last4 != null) {
            Text(
                if (row.last4.isEmpty()) "••••" else "•••• ${row.last4}",
                style = MaterialTheme.typography.bodyMedium.merge(TabularNumbers),
            )
        }
        KeyStatusBadge(row.status, row.provider, nowMs)
        row.status.result?.let { keyTestLine(it, row.provider) }?.let {
            Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.sm), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
            when {
                // Locked: nothing can be read or written until the keychain opens; the status says so.
                row.status.kind == KeyStatusKind.STORAGE_LOCKED -> Unit
                row.last4 == null -> QuietButton(onClick = onEnter, label = "Add key")
                else -> {
                    QuietButton(onClick = { actions.onTestKey(row.provider) }, label = "Test key")
                    QuietButton(onClick = onEnter, label = "Replace key")
                    QuietButton(onClick = onRemove, label = "Remove key", destructive = true)
                }
            }
        }
    }
}

/**
 * Key entry (UI-SPEC): a masked field (paste allowed, reveal toggle, password keyboard with autocorrect off
 * by default), and an inline error instead of a disabled Save. The text is cleared as soon as it is handed on.
 */
@Composable
private fun KeyEntryDialog(provider: Provider, replacing: Boolean, isMac: Boolean, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    val field = rememberTextFieldState()
    var error by remember { mutableStateOf<String?>(null) }
    var reveal by remember { mutableStateOf(false) }
    val helper = if (isMac) {
        "Stored only in your macOS Keychain. Never in the database or backups."
    } else {
        "Stored only in Android Keystore. Never in the database or backups."
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${provider.label} API key") },
        text = {
            OutlinedSecureTextField(
                state = field,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "${provider.label} API key" },
                textObfuscationMode = if (reveal) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
                trailingIcon = { QuietTextButton(onClick = { reveal = !reveal }, label = if (reveal) "Hide key" else "Show key") },
                isError = error != null,
                supportingText = { Text(error ?: helper) },
            )
        },
        dismissButton = { QuietTextButton(onClick = onDismiss, label = if (replacing) "Keep current key" else "Don't add key") },
        confirmButton = {
            QuietTextButton(
                onClick = {
                    val raw = field.text.toString()
                    when (ProviderKeys.check(raw)) {
                        SaveResult.EMPTY -> error = "Paste a key first."
                        SaveResult.MALFORMED -> error = "Paste the key on its own, with no spaces or line breaks."
                        SaveResult.SAVED -> {
                            field.clearText()
                            onSave(raw)
                        }
                    }
                },
                label = "Save and test key",
            )
        },
    )
}
