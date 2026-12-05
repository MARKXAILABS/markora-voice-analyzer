package com.markxailabs.markora.app

import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.db.LibraryRow
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.importer.ImportOutcome
import com.markxailabs.markora.importer.ImportSource
import com.markxailabs.markora.importer.Importer
import com.markxailabs.markora.importer.sanitiseTitle
import com.markxailabs.markora.jobs.JobKind
import com.markxailabs.markora.player.Player
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.ui.library.ImportNotice
import com.markxailabs.markora.ui.library.LibraryEmpty
import com.markxailabs.markora.ui.library.RecordingRowModel
import com.markxailabs.markora.ui.library.RefusedFile
import com.markxailabs.markora.vault.VaultState
import com.markxailabs.markora.vault.VaultStore
import com.markxailabs.markora.vault.deriveVaultState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The library's state holder (C-13, D-24, D-29): ONE Room Flow (recording ⋈ audio_blob ⋈ job) mapped through
 * [deriveVaultState] into row models, so every change in the DB reaches the screen with nothing cached beside
 * it. Built by [AppGraph]; it never owns a player engine — the shell hands one to [play].
 */
class LibraryController(
    private val db: VaultDatabase,
    private val vault: VaultStore,
    private val importer: Importer,
    private val scope: CoroutineScope,
    private val clock: Clock,
    private val wake: suspend (WakeReason) -> Unit,
) {
    private val stored: StateFlow<List<LibraryRow>> =
        db.recordingDao().observeLibraryRows().stateIn(scope, SharingStarted.Eagerly, emptyList())

    // ponytail: newest first then id; 02-13 adds the other sort keys and the filters over this same list.
    val rows: StateFlow<List<RecordingRowModel>> = stored
        .map { list -> list.map(::toModel).sortedWith(compareByDescending<RecordingRowModel> { it.recordedAtMs }.thenBy { it.id }) }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** Lasting alerts raised by other controllers (NEEDS_RECONNECT from Settings, 02-20); one per kind. */
    private val raised = MutableStateFlow<List<AppAlert>>(emptyList())

    /** Raised alerts first, then the ones derived from the rows; 02-10 merges the sync outcome alerts in. */
    val alerts: StateFlow<List<AppAlert>> = combine(raised, rows) { up, list ->
        val n = list.count { it.vaultState in ATTENTION }
        if (n > 0) up + AppAlert(AlertKind.DOWNLOADS_NEED_ATTENTION, n) else up
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** The connected Plaud account's region (display only, D-01): Settings' account row reads it. */
    internal val plaudRegion: StateFlow<String?> = db.sourceAccountDao().observeActiveByKind(SourceKind.PLAUD.name)
        .map { it.firstOrNull()?.region }
        .stateIn(scope, SharingStarted.Eagerly, null)

    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing.asStateFlow()

    private val _lastSyncedAtMs = MutableStateFlow<Long?>(null)
    val lastSyncedAtMs: StateFlow<Long?> = _lastSyncedAtMs.asStateFlow()

    private val _selected = MutableStateFlow<String?>(null)
    val selected: StateFlow<String?> = _selected.asStateFlow()

    /** What an empty list says: "Bringing in your recordings" while the first sync runs. */
    val empty: StateFlow<LibraryEmpty> = combine(rows, syncing) { r, s ->
        if (r.isEmpty() && s) LibraryEmpty.FIRST_SYNC else LibraryEmpty.NO_RECORDINGS
    }.stateIn(scope, SharingStarted.Eagerly, LibraryEmpty.NO_RECORDINGS)

    private var playWatch: Job? = null

    private val _importResults = MutableSharedFlow<ImportNotice>(extraBufferCapacity = 8)
    val importResults: SharedFlow<ImportNotice> = _importResults.asSharedFlow()

    fun select(id: String?) {
        _selected.value = id
    }

    fun syncNow() {
        scope.launch { wake(WakeReason.SYNC_NOW) }
    }

    /** "Retry download" / "Download audio again": back to QUEUED with attempt 0 (C-05), then run the jobs. */
    fun retryDownload(id: String) {
        scope.launch {
            db.jobDao().enqueue(JobKind.DOWNLOAD_AUDIO.name, id, clock.nowMs())
            wake(WakeReason.SYNC_NOW)
        }
    }

    /** Copies [sources] into the vault (C-11) and posts one [ImportNotice] for the batch (E9). */
    fun import(sources: List<ImportSource>) {
        scope.launch {
            val result = importer.import(sources)
            _importResults.emit(notice(sources, result.outcomes))
        }
    }

    /**
     * Loads the recording's vault file (hash-named, C-04) into [player] and starts it. Only safe audio has a file.
     * Once the player first reports PLAYING past position 0 after this load, writes `FACT PLAY started` (C-01):
     * the source enum word and the extension only, never an id, title or path. A new load replaces the watcher.
     */
    fun play(id: String, player: Player) {
        val row = stored.value.firstOrNull { it.id == id } ?: return
        val sha = row.audioSha256 ?: return
        val ext = row.ext ?: return
        val source = SourceKind.valueOf(row.sourceKind)
        playWatch?.cancel()
        playWatch = scope.launch {
            player.load(vault.pathFor(sha, ext).toString(), row.blobDurationMs ?: row.durationMs)
            player.play()
            player.state.first { it.status == PlayerStatus.PLAYING && it.positionMs > 0 }
            AppLog.fact("PLAY started", "source=$source ext=$ext")
        }
    }

    internal fun raiseAlert(alert: AppAlert) {
        raised.update { list -> list.filterNot { it.kind == alert.kind } + alert }
    }

    internal fun clearAlert(kind: AlertKind) {
        raised.update { list -> list.filterNot { it.kind == kind } }
    }

    internal fun syncStarted() {
        _syncing.value = true
    }

    internal fun syncFinished(completedAtMs: Long?) {
        _syncing.value = false
        if (completedAtMs != null) _lastSyncedAtMs.value = completedAtMs
    }

    private suspend fun notice(sources: List<ImportSource>, outcomes: List<ImportOutcome>): ImportNotice {
        val landed = outcomes.firstNotNullOfOrNull {
            when (it) {
                is ImportOutcome.Imported -> it.recordingId
                is ImportOutcome.AlreadyInLibrary -> it.recordingId
                is ImportOutcome.Refused -> null
            }
        }
        val title = landed?.let { db.recordingDao().getById(it) }?.let { it.userTitle ?: it.title }
        val refused = outcomes.mapIndexedNotNull { i, o ->
            (o as? ImportOutcome.Refused)?.let { RefusedFile(sanitiseTitle(sources.getOrNull(i)?.displayName), it.reason.copy) }
        }
        AppLog.event("import.batch", "files" to outcomes.size, "refused" to refused.size)
        return ImportNotice(
            total = outcomes.size,
            imported = outcomes.count { it is ImportOutcome.Imported },
            alreadyInLibrary = outcomes.count { it is ImportOutcome.AlreadyInLibrary },
            title = title,
            recordingId = landed,
            refused = refused,
        )
    }

    private fun toModel(r: LibraryRow): RecordingRowModel {
        val state = deriveVaultState(r.audioSha256, r.localLostAtMs, r.decodeStatus, r.jobState, r.jobPhase, r.jobErrorKind)
        val total = r.progressTotal
        val pct = if (state == VaultState.DOWNLOADING && total != null && total > 0) {
            ((r.progressDone ?: 0L) * 100 / total).toInt().coerceIn(0, 100)
        } else {
            null
        }
        val safe = state == VaultState.SAFE || state == VaultState.CANT_PLAY_HERE
        return RecordingRowModel(
            id = r.id,
            title = r.userTitle ?: r.title,
            recordedAtMs = r.recordedAtMs,
            // D-10: the verified file's duration once safe, else Plaud's.
            durationMs = (if (safe) r.blobDurationMs else null) ?: r.durationMs,
            source = SourceKind.valueOf(r.sourceKind),
            vaultState = state,
            progressPct = pct,
            remoteGone = r.remoteGoneAtMs != null,
            folderId = r.folderId,
        )
    }

    private companion object {
        val ATTENTION = setOf(VaultState.NEEDS_ATTENTION, VaultState.DAMAGED, VaultState.MISSING)
    }
}
