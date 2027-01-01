package com.markxailabs.markora.app

import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.core.Ids
import com.markxailabs.markora.db.FolderWithCount
import com.markxailabs.markora.db.LibraryRow
import com.markxailabs.markora.db.PlaudCounts
import com.markxailabs.markora.db.SyncStateEntity
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.importer.ImportOutcome
import com.markxailabs.markora.importer.ImportSource
import com.markxailabs.markora.importer.Importer
import com.markxailabs.markora.importer.RefuseReason
import com.markxailabs.markora.importer.sanitiseTitle
import com.markxailabs.markora.jobs.JobKind
import com.markxailabs.markora.library.FolderDeleted
import com.markxailabs.markora.library.FolderFilter
import com.markxailabs.markora.library.FolderResult
import com.markxailabs.markora.library.LibraryEngine
import com.markxailabs.markora.library.LibraryQuery
import com.markxailabs.markora.library.LibraryView
import com.markxailabs.markora.library.StateFilter
import com.markxailabs.markora.library.TranscriptFilter
import com.markxailabs.markora.player.Player
import com.markxailabs.markora.player.PlayerError
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.settings.KeyPresence
import com.markxailabs.markora.sync.SyncEngine
import com.markxailabs.markora.sync.SyncFailure
import com.markxailabs.markora.sync.SyncOutcome
import com.markxailabs.markora.transcribe.AutoTranscribe
import com.markxailabs.markora.transcript.TranscriptState
import com.markxailabs.markora.transcript.deriveTranscriptState
import com.markxailabs.markora.transcript.transcriptPct
import com.markxailabs.markora.ui.detail.FileDetails
import com.markxailabs.markora.ui.library.ImportNotice
import com.markxailabs.markora.ui.library.LibraryEmpty
import com.markxailabs.markora.ui.library.RecordingRowModel
import com.markxailabs.markora.ui.library.RefusedFile
import com.markxailabs.markora.drive.DriveAuthState
import com.markxailabs.markora.vault.VaultState
import com.markxailabs.markora.vault.VaultStore
import com.markxailabs.markora.vault.deriveVaultState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDate
import java.time.ZoneId

/**
 * The library's state holder (C-13, D-24, D-29): ONE Room Flow (recording ⋈ audio_blob ⋈ job ⋈ transcript) mapped through
 * [deriveVaultState] and [deriveTranscriptState] into row models, so every change in the DB reaches the screen with nothing cached beside
 * it. Built by [AppGraph]; it never owns a player engine — the shell hands one to [play]. [syncFailure] is the
 * engine's in-memory failure (the stopped page is not a v1 column, C-07).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryController(
    private val db: VaultDatabase,
    private val vault: VaultStore,
    private val importer: Importer,
    private val scope: CoroutineScope,
    private val clock: Clock,
    private val wake: suspend (WakeReason) -> Unit,
    syncFailure: StateFlow<SyncFailure?> = MutableStateFlow(null),
    private val prefs: LocalPrefs,
    /** HLC stamps for user edits (C-03): [AppGraph.nextHlc], whose first stamp waits for the greatest stored one (#c-07-lane). */
    private val hlc: suspend () -> String,
    val engine: LibraryEngine = LibraryEngine(clock),
    /** The Mac host: a locked keychain raises KEYCHAIN_LOCKED only there (D-26). */
    private val isMac: Boolean = false,
    /** AppGraph's SecretStore health: true while the last read answered Unavailable. */
    secretsUnavailable: StateFlow<Boolean> = MutableStateFlow(false),
    /** The platform's Drive grant state; null when the platform has no Drive. */
    driveState: StateFlow<DriveAuthState>? = null,
    /** The transcript of the selected recording (#c-10-screen); it comes this way, so no host has to hand it to the shell. */
    val transcript: TranscriptController? = null,
    /** What waits for the user's yes, and the way to send it (D-05); null: nothing is asked. */
    private val autoTranscribe: AutoTranscribe? = null,
    /** The runs held for missing credit go on (`TranscribeRequests.tryNow`). */
    private val tryHeldAgain: suspend () -> Unit = {},
) {
    init {
        transcript?.stampWith(hlc)
    }

    /** Goes up with each wake and each "Try again": what could not be read is read once more. */
    private val readAgain = MutableStateFlow(0)

    /**
     * A flow from the database that starts with the app (C-07). One that fails, as when a full disk refuses the upgrade of the
     * file, would end the phone app, and stay silent for ever on the Mac. So it waits here, with what it read before still shown.
     */
    internal fun <T> surviving(reads: Flow<T>, failed: () -> Unit = {}): Flow<T> = flow {
        var turn = 0
        emitAll(
            reads.onStart { turn = readAgain.value }.retryWhen { e, _ ->
                if (e !is Exception || e is CancellationException) return@retryWhen false
                AppLog.event("library.read", "outcome" to "UNREADABLE", "error" to e::class.simpleName)
                failed()
                readAgain.first { it != turn }
                true
            },
        )
    }

    /** The library could not be read. Until it is, nobody knows whether it is empty. */
    private val unread = MutableStateFlow(false)

    private val stored: StateFlow<List<LibraryRow>> =
        surviving(db.recordingDao().observeLibraryRows().onEach { unread.value = false }) { unread.value = true }
            .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** Every library row, newest first then id: the alerts, the sync strip and the calendar counts read all of them. */
    val rows: StateFlow<List<RecordingRowModel>> = stored
        .map { list -> list.map(::toModel).sortedWith(compareByDescending<RecordingRowModel> { it.recordedAtMs }.thenBy { it.id }) }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    private val _query = MutableStateFlow(prefs.libraryQuery)

    /** The sort and filters the user picked (D-24), loaded from and saved to LocalPrefs (per device, never synced). */
    val query: StateFlow<LibraryQuery> = _query.asStateFlow()

    /** Live folders with their counts (D-23), for the drawer, the detail and Move to folder. */
    val folders: StateFlow<List<FolderWithCount>> = surviving(db.folderDao().observeFolders()).stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** Soft-deleted folder ids: their recordings show as Unfiled (D-23). */
    private val deletedFolderIds = surviving(db.folderDao().observeDeletedIds()).map { it.toSet() }

    /** Today and the zone it is in, looked up every minute: midnight or a flight changes the groups with no row changed. */
    val day: StateFlow<Pair<LocalDate, ZoneId>> = flow {
        while (true) {
            emit(engine.today() to engine.zone())
            delay(60_000)
        }
    }.stateIn(scope, SharingStarted.Eagerly, engine.today() to engine.zone())

    /** What the list pane shows: [rows] filtered, sorted and grouped by [query] and [day], in memory (D-24). */
    val visible: StateFlow<LibraryView> = combine(rows, deletedFolderIds, _query, day) { all, deleted, q, _ -> engine.view(all, deleted, q) }
        .stateIn(scope, SharingStarted.Eagerly, LibraryView(emptyList(), emptyList(), isEmpty = true, isFolderEmpty = false, isFilteredEmpty = false))

    /** Lasting alerts raised by other controllers (NEEDS_RECONNECT from Settings, 02-20); one per kind. */
    private val raised = MutableStateFlow<List<AppAlert>>(emptyList())

    /** The connected Plaud account's id (the C-07 different-account rule keeps it to one). */
    private val plaudAccountId = db.sourceAccountDao().observeActiveByKind(SourceKind.PLAUD.name)
        .map { it.firstOrNull()?.id }
        .distinctUntilChanged()

    /** That account's `sync_state` row, live (C-07 writes it after every attempt). */
    internal val syncState: StateFlow<SyncStateEntity?> =
        surviving(plaudAccountId.flatMapLatest { id -> if (id == null) flowOf(null) else db.syncStateDao().observe(id) })
            .stateIn(scope, SharingStarted.Eagerly, null)

    /** That account's Sync details row counts, live (all DB queries, D-06). */
    internal val plaudCounts: StateFlow<PlaudCounts?> =
        surviving(plaudAccountId.flatMapLatest { id -> if (id == null) flowOf(null) else db.recordingDao().observePlaudCounts(id) })
            .stateIn(scope, SharingStarted.Eagerly, null)

    private val syncAlerts = combine(syncState, syncFailure, plaudCounts) { state, failure, counts ->
        syncAlerts(state, failure, counts?.inLibrary ?: 0)
    }

    /** The platform's two lasting conditions (02-15): a locked Mac keychain, a Drive grant without drive.file. */
    private val platformAlerts = combine(secretsUnavailable, driveState ?: flowOf(null)) { locked, drive ->
        buildList {
            if (isMac && locked) add(AppAlert(AlertKind.KEYCHAIN_LOCKED))
            if (drive == DriveAuthState.NeedsReconnect) add(AppAlert(AlertKind.DRIVE_ACCESS_REMOVED))
        }
    }

    /** When the database last refused something the user asked for ([saving]); null once a later one went through. */
    private val refusedAtMs = MutableStateFlow<Long?>(null)

    /**
     * Downloads paused for space, or a refused save (0 downloads then: a full disk is what refuses one in practice, and
     * the UI-SPEC has no other words for it). A complete sync after the refusal wrote to the database, so it ends it too.
     */
    private val storageAlert = combine(stored, refusedAtMs, syncState) { raw, refused, sync ->
        // Safe audio needs no download, whatever an old job says (T-03, as in deriveVaultState).
        val paused = raw.count { it.jobState == "BLOCKED" && it.jobErrorKind == "DISK_FULL" && (it.audioSha256 == null || it.localLostAtMs != null) }
        val refusing = refused != null && (sync?.lastCompletedAtMs ?: 0) <= refused
        if (paused > 0 || refusing) AppAlert(AlertKind.STORAGE_FULL, paused) else null
    }

    /** The two things that the rows do not say. No `data` class: each [judged] counts as news, also with the same values. */
    private class KeyAndSwitch(val key: KeyPresence, val transcribesNew: Boolean)

    /** Null until [AppGraph] has looked for the key: until then nothing is said about it. */
    private val keyAndSwitch = MutableStateFlow<KeyAndSwitch?>(null)

    /** What the user put off with "Not now" (D-05), by id: the recordings of one sync share their time of discovery. */
    private val putOff = MutableStateFlow(prefs.putOffIds)

    /** What the user said yes to and is being queued. */
    private val sending = MutableStateFlow<Set<String>>(emptySet())

    /**
     * The recordings that the question is about: on a device that transcribes new ones, once it has a key (D-05, D-20). Asked of
     * the rule at every change, because its own list changes with a held recording too, which no row shows. The listed length is a
     * price only for `ogg`, which goes whatever its length is; another file that nobody has measured may yet be refused.
     */
    private val backlog = combine(stored, keyAndSwitch, putOff, sending) { raw, now, off, going ->
        if (autoTranscribe == null || now == null || !now.transcribesNew || now.key !is KeyPresence.Present) return@combine null
        val known = raw.associateBy { it.id }
        reading(emptyList()) { autoTranscribe.backlog() }.filter { it !in off && it !in going }.mapNotNull(known::get)
            .takeIf { it.isNotEmpty() }?.let { old -> backlogOf(old.map { it.id to (it.blobDurationMs ?: it.durationMs.takeIf { _ -> it.ext == "ogg" }) }) }
    }

    /** The five about transcripts (03 UI-SPEC Surface 7), from the rows of the list: what one cause holds or fails is one banner. */
    private val transcriptAlerts = combine(stored, keyAndSwitch, backlog) { raw, now, old ->
        fun held(cause: String) = raw.filter { it.transcriptJobState == "BLOCKED" && it.transcriptErrorKind == cause }
        buildList {
            if (now != null) keyAlert(now, held("AUTH"), raw)?.let(::add)
            if (held("NO_CREDIT").isNotEmpty()) add(AppAlert(AlertKind.NO_CREDIT))
            val failed = raw.filter { transcriptStateOf(it) == TranscriptState.FAILED }
            // One that waits for a new version of the app, or is too long, has nothing to tap, so those alone are no reason for a banner.
            if (failed.any { it.transcriptErrorKind != "API_CHANGED" && it.transcriptErrorKind != "TOO_LONG" }) add(AppAlert(AlertKind.TRANSCRIPTS_FAILED, failed.size))
            if (old != null) add(AppAlert(AlertKind.BACKLOG, old.ids.size, backlog = old))
        }
    }

    /** What is said about the Deepgram key: that it was refused or that it is missing, never both. */
    private suspend fun keyAlert(now: KeyAndSwitch, waiting: List<LibraryRow>, raw: List<LibraryRow>): AppAlert? {
        if (now.key == KeyPresence.StorageUnavailable) return null // no answer (D-26); a locked Mac keychain has its own banner
        // As on the card: refused only with Deepgram's own answer. A key that is saved and not proved yet has not been refused.
        if (now.key is KeyPresence.Present && waiting.any { wasRefused(it.id) }) return AppAlert(AlertKind.KEY_REFUSED)
        val note = when {
            waiting.isNotEmpty() -> NoKeyNote.ON_HOLD
            now.key is KeyPresence.Present -> null
            now.transcribesNew -> if (prefs.hadKey) NoKeyNote.NEW_ONES_WAIT else NoKeyNote.NEW_ONES_GO
            prefs.hadKey -> null
            else -> (if (isMac) NoKeyNote.IMPORTS_AND_FOLDER_GO else NoKeyNote.IMPORTS_GO).takeIf { raw.any { it.sourceKind == SourceKind.IMPORT.name && transcriptStateOf(it) == TranscriptState.NOT_TRANSCRIBED } }
        }
        return note?.let { AppAlert(AlertKind.NO_KEY, noKey = it) }
    }

    // ponytail: one read for each held recording, and only with a key saved; a query over all of them if hundreds are ever held.
    private suspend fun wasRefused(recordingId: String): Boolean =
        reading(null) { db.transcriptDao().observeRuns(recordingId).first().firstOrNull()?.requestHttpStatus } in setOf(401, 403)

    /** One read beside the rows, for a banner. When it fails the banner is not there ([otherwise]), and the next change reads again. */
    private suspend fun <T> reading(otherwise: T, read: suspend () -> T): T = try {
        read()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AppLog.event("library.read", "outcome" to "UNREADABLE", "error" to e::class.simpleName)
        otherwise
    }

    /**
     * Every lasting alert (C-13), at most one per [AlertKind], in the UI-SPEC order: account/auth (Plaud, a locked
     * Mac keychain, Drive access removed) → API changed →
     * zero/drop → mismatch/incomplete → storage → needs attention → transcripts. NEEDS_RECONNECT is only ever the one Settings
     * raises (02-20), never derived a second time here; the sync ones come from `sync_state`; storage, needs
     * attention and the transcripts from the same row Flow the list shows.
     */
    val alerts: StateFlow<List<AppAlert>> = combine(
        raised, syncAlerts, storageAlert, rows, combine(platformAlerts, transcriptAlerts) { platform, transcripts -> platform + transcripts },
    ) { up, sync, storage, list, others ->
        val derived = buildList {
            addAll(others)
            addAll(sync)
            storage?.let(::add)
            val n = list.count { it.vaultState in ATTENTION }
            if (n > 0) add(AppAlert(AlertKind.DOWNLOADS_NEED_ATTENTION, n))
        }
        (up + derived).distinctBy { it.kind }.sortedBy { a -> ALERT_ORDER.indexOf(a.kind).let { if (it < 0) Int.MAX_VALUE else it } }
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** The connected Plaud account's region (display only, D-01): Settings' account row reads it. */
    internal val plaudRegion: StateFlow<String?> = surviving(db.sourceAccountDao().observeActiveByKind(SourceKind.PLAUD.name))
        .map { it.firstOrNull()?.region }
        .stateIn(scope, SharingStarted.Eagerly, null)

    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing.asStateFlow()

    /** The last COMPLETE list's time, from `sync_state` (survives a restart; C-07). */
    val lastSyncedAtMs: StateFlow<Long?> = syncState.map { it?.lastCompletedAtMs }
        .stateIn(scope, SharingStarted.Eagerly, null)

    private val _selected = MutableStateFlow<String?>(null)
    val selected: StateFlow<String?> = _selected.asStateFlow()

    /**
     * What an empty list says: "Bringing in your recordings" while the first sync runs; "No recordings in your Plaud
     * account" after a complete empty list with nothing known (EMPTY_UNCONFIRMED). One that could not be read is not called empty.
     */
    val empty: StateFlow<LibraryEmpty> = combine(rows, syncing, syncState, visible, unread) { r, s, st, v, unread ->
        when {
            unread && r.isEmpty() -> LibraryEmpty.UNREADABLE
            v.isFolderEmpty -> LibraryEmpty.FOLDER_EMPTY
            v.isFilteredEmpty -> LibraryEmpty.FILTERED_EMPTY
            r.isNotEmpty() -> LibraryEmpty.NO_RECORDINGS
            s -> LibraryEmpty.FIRST_SYNC
            st?.lastOutcome == SyncOutcome.EMPTY_UNCONFIRMED.name -> LibraryEmpty.PLAUD_EMPTY
            else -> LibraryEmpty.NO_RECORDINGS
        }
    }.stateIn(scope, SharingStarted.Eagerly, LibraryEmpty.NO_RECORDINGS)

    private var playWatch: Job? = null
    private var moveWatch: Job? = null

    /**
     * One notice per batch, delivered once. Buffered until the library collects it: a share into a cold app (02-14)
     * or an import that ends while another screen is in front would otherwise post it to nobody. The 8 newest wait.
     */
    private val _importResults = Channel<ImportNotice>(capacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val importResults: Flow<ImportNotice> = _importResults.receiveAsFlow()

    fun select(id: String?) {
        _selected.value = id
        transcript?.open(id)
    }

    /** Applies and remembers a sort/filter choice (D-24). */
    fun setQuery(q: LibraryQuery) {
        _query.value = q
        prefs.libraryQuery = q
    }

    /** The DOWNLOADS_NEED_ATTENTION banner's "Show affected": every recording that needs attention, nothing else hiding them. */
    fun showAffected() = setQuery(_query.value.cleared().copy(states = setOf(StateFilter.NEEDS_ATTENTION), folder = FolderFilter.All))

    /** The same words on the TRANSCRIPTS_FAILED banner: every recording that says "Transcript failed". */
    fun showFailed() = setQuery(_query.value.cleared().copy(transcripts = setOf(TranscriptFilter.FAILED), folder = FolderFilter.All))

    /** The user's yes to the question [asked], which named count, hours and cost: these recordings are queued and no others. It spends money. */
    fun transcribeAll(asked: Backlog) {
        val rule = autoTranscribe ?: return
        val ids = asked.ids.toSet()
        sending.update { it + ids }
        scope.launch {
            saving(Unit) { rule.send(asked.ids) }
            sending.update { it - ids } // what was refused is asked about again
        }
    }

    /** "Not now": an answer for the recordings that were [asked] about, kept over a restart. Any other one asks again. */
    fun notNow(asked: Backlog) {
        putOff.update { it + asked.ids }
        prefs.putOffIds = putOff.value
    }

    private var trying: Job? = null

    /** "Try now" on the NO_CREDIT banner. A tap while the first one is at work starts nothing more. */
    fun tryNow() {
        if (trying?.isActive != true) trying = scope.launch { saving(Unit, tryHeldAgain) }
    }

    /**
     * [AppGraph] says what it found out about the key and the switch, and that the rule may have held something back. With a
     * database that does not open it says so after every wake, so this is also where the library is read again.
     */
    internal fun judged(key: KeyPresence, transcribesNew: Boolean) {
        keyAndSwitch.value = KeyAndSwitch(key, transcribesNew)
        woken()
    }

    /** A wake: what could not be read is read again (C-07). */
    internal fun woken() {
        readAgain.update { it + 1 }
    }

    /** "Try again" on a library that could not be opened. The wake is for the steps of the start, which failed with it. */
    fun tryReading() {
        woken()
        syncNow()
    }

    private val _folderDeletes = MutableSharedFlow<FolderDeleted>(extraBufferCapacity = 8)

    /** One per folder delete: the Undo snackbar's message and token (UI-SPEC "Delete folder"). */
    val folderDeletes: SharedFlow<FolderDeleted> = _folderDeletes.asSharedFlow()

    /**
     * Runs one change the user asked for. A database that refuses it (a full disk) must not end the app: these run in the
     * screen's own scopes, where an uncaught exception is a crash. The storage alert says so and the answer is [refused].
     */
    private suspend fun <T> saving(refused: T, change: suspend () -> T): T = try {
        change().also { refusedAtMs.value = null }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AppLog.event("library.save", "outcome" to "REFUSED", "error" to e::class.simpleName)
        refusedAtMs.value = clock.nowMs()
        refused
    }

    /** "Create folder" (D-23): a flat USER folder; empty or duplicate names are refused for the dialog's inline copy. */
    suspend fun createFolder(name: String): FolderResult {
        val n = name.trim()
        if (n.isEmpty()) return FolderResult.EmptyName
        return saving(FolderResult.NotEditable) {
            val dao = db.folderDao()
            if (dao.liveUserNamed(n, null) != null) return@saving FolderResult.DuplicateName
            val id = Ids.newV7()
            // The check above is for the copy; this one, in the insert's own transaction, decides (P4-WR-03).
            if (dao.insertUser(id, n, hlc(), clock.nowMs()) == -1L) FolderResult.DuplicateName else FolderResult.Ok(id)
        }
    }

    /** "Rename folder": USER folders only (a PLAUD folder is read-only, UI-SPEC assumption 8). */
    suspend fun renameFolder(id: String, name: String): FolderResult = saving(FolderResult.NotEditable) {
        val n = name.trim()
        val dao = db.folderDao()
        val f = dao.byId(id)
        if (f == null || f.sourceKind != "USER" || f.deletedAtMs != null) return@saving FolderResult.NotEditable
        if (n.isEmpty()) return@saving FolderResult.EmptyName
        if (dao.liveUserNamed(n, id) != null) return@saving FolderResult.DuplicateName
        if (n != f.name && dao.rename(id, n, hlc()) == 0) return@saving FolderResult.DuplicateName
        FolderResult.Ok(id)
    }

    /**
     * "Delete" (D-23, T-02-13-2): a soft delete. The folder row and every recording's `folderId` stay, so its
     * recordings show as Unfiled and [undoDeleteFolder] restores them; no recording, audio_blob or file is written.
     * Posts the Undo token on [folderDeletes] and returns it; null when the folder is not a live USER folder.
     */
    suspend fun deleteFolder(id: String): FolderDeleted? = saving(null) {
        val count = db.recordingDao().countInFolder(id)
        if (db.folderDao().softDelete(id, clock.nowMs(), hlc()) == 0) return@saving null
        if (_query.value.folder == FolderFilter.Id(id)) setQuery(_query.value.copy(folder = FolderFilter.All))
        FolderDeleted(id, count).also { _folderDeletes.emit(it) }
    }

    suspend fun undoDeleteFolder(token: FolderDeleted) = saving(Unit) {
        db.folderDao().undoDelete(token.folderId)
        Unit
    }

    /** "Move recording" (D-23): [folderId] null = Unfiled, stamped with an HLC. Sync never writes a recording's folder. */
    suspend fun moveRecording(id: String, folderId: String?) = saving(Unit) {
        db.recordingDao().moveToFolder(id, folderId, hlc())
        Unit
    }

    /** "Save title" (D-10): sync never overwrites it. An empty title means the original one. */
    suspend fun renameRecording(id: String, title: String) {
        val t = title.trim()
        if (t.isEmpty()) useOriginalTitle(id) else saving(Unit) { db.recordingDao().setUserTitle(id, t, hlc()); Unit }
    }

    /** "Use original title" (D-10). */
    suspend fun useOriginalTitle(id: String) = saving(Unit) {
        db.recordingDao().clearUserTitle(id, hlc())
        Unit
    }

    private val _calendarOpen = MutableStateFlow(prefs.calendarOpen)

    /** The inline calendar is expanded (medium/expanded widths), kept per device. */
    val calendarOpen: StateFlow<Boolean> = _calendarOpen.asStateFlow()

    fun toggleCalendar() {
        _calendarOpen.update { !it }
        prefs.calendarOpen = _calendarOpen.value
    }

    private val _speed = MutableStateFlow(prefs.playbackSpeed)

    /** The last playback speed, kept per device (UI-SPEC assumption 12). */
    val playbackSpeed: StateFlow<Float> = _speed.asStateFlow()

    fun setPlaybackSpeed(speed: Float) {
        _speed.value = speed
        prefs.playbackSpeed = speed
    }

    private val _skipSilence = MutableStateFlow(prefs.skipSilence)

    /** "Skip silence", kept per device like the speed (D-18); the shell tells the player. */
    val skipSilence: StateFlow<Boolean> = _skipSilence.asStateFlow()

    fun setSkipSilence(on: Boolean) {
        _skipSilence.value = on
        prefs.skipSilence = on
    }

    fun syncNow() {
        scope.launch { wake(WakeReason.SYNC_NOW) }
    }

    /** "Retry download" / "Download audio again": back to QUEUED with attempt 0 (C-05), then run the jobs. */
    fun retryDownload(id: String) {
        scope.launch {
            val queued = saving(false) { db.jobDao().enqueue(JobKind.DOWNLOAD_AUDIO.name, id, clock.nowMs()); true }
            if (queued) wake(WakeReason.SYNC_NOW)
        }
    }

    /**
     * Copies [sources] into the vault (C-11) and posts one [ImportNotice] for the batch (E9). [refused] are files the
     * host turned away before opening them (an own-app URI, past the batch cap; 02-14): they count in the same
     * notice, after the sources, with no name. Nothing to import and nothing refused posts nothing.
     */
    fun import(sources: List<ImportSource>, refused: List<RefuseReason> = emptyList()) {
        if (sources.isEmpty() && refused.isEmpty()) return
        scope.launch {
            val result = importer.import(sources)
            _importResults.trySend(notice(sources, result.outcomes + refused.map { ImportOutcome.Refused(it) }))
        }
    }

    /**
     * Loads the recording's vault file (hash-named, C-04) into [player] and starts it. Only safe audio has a file.
     * Once the player first reports PLAYING past position 0 after this load, writes `FACT PLAY started` (C-01):
     * the source enum word and the extension only, never an id, title or path. A new load replaces the watcher.
     */
    @Synchronized
    fun play(id: String, player: Player) {
        val now = load(id, player) ?: return
        playWatch = scope.launch { if (now.ready.await()) start(now) }
    }

    /**
     * Moves [player] to [atMs] of a recording (#c-10-screen, D-15). What plays keeps playing and what is paused stays
     * paused; a recording that [player] has not loaded is loaded first and left paused. Only [play] starts sound. During a
     * load it waits, because an engine drops a move then, and the last of several moves wins.
     */
    @Synchronized
    fun goTo(id: String, player: Player, atMs: Long, play: Boolean = false) {
        val now = loaded?.takeIf { it.id == id && it.player === player && (it.ready.isActive || player.state.value.status !in UNLOADED) }
            ?: load(id, player) ?: return
        moveWatch?.cancel()
        moveWatch = scope.launch {
            if (!now.ready.await()) return@launch
            player.seekTo(atMs)
            if (play) start(now)
        }
    }

    /**
     * The shell's player, once per shell. A new engine has nothing loaded, whatever the one before it had. Android's service
     * plays on without a screen though, and its next player says so once it is connected: then it has what was loaded before.
     */
    @Synchronized
    fun attach(player: Player) {
        val before = loaded
        _loadedId.value = null
        transcript?.attach(player, loadedId)
        joining?.cancel()
        // A load that was cut off says nothing about what the service holds, so it is loaded again.
        if (before == null || !before.ready.isCompleted || before.ready.isCancelled || !before.ready.getCompleted()) return
        joining = scope.launch {
            player.state.first { it.status != PlayerStatus.IDLE }
            synchronized(this@LibraryController) {
                if (!isActive || loaded !== before) return@launch // a newer screen, or the user has started something else
                loaded = Load(before.id, player, before.fact, before.ready)
                _loadedId.value = before.id
            }
        }
    }

    private var joining: Job? = null

    /** What a player was last asked to load; [ready] says true when the engine can play it, false when its file is gone. */
    private class Load(val id: String, val player: Player, val fact: String, val ready: Deferred<Boolean>)

    private var loaded: Load? = null
    private val _loadedId = MutableStateFlow<String?>(null)

    /** The recording in the shell's player; null at first. */
    val loadedId: StateFlow<String?> = _loadedId.asStateFlow()

    /** The step [play] and [goTo] share; null when the recording has no audio here. What waited for the load before it is dropped. */
    private fun load(id: String, player: Player): Load? {
        val row = stored.value.firstOrNull { it.id == id } ?: return null
        val sha = row.audioSha256 ?: return null
        val ext = row.ext ?: return null
        for (job in listOf(loaded?.ready, playWatch, moveWatch)) job?.cancel()
        val ready = scope.async {
            player.load(vault.pathFor(sha, ext).toString(), row.blobDurationMs ?: row.durationMs)
            val state = player.state.first { it.status != PlayerStatus.LOADING }
            if (state.error == PlayerError.FILE_MISSING) {
                vault.startupCheck(db) // the file went after the last check: marked lost, its Plaud download queued again (P4-WR-02)
                wake(WakeReason.SYNC_NOW)
            }
            state.error != PlayerError.FILE_MISSING
        }
        _loadedId.value = id
        return Load(id, player, "source=${SourceKind.valueOf(row.sourceKind)} ext=$ext", ready).also { loaded = it }
    }

    private suspend fun start(now: Load) {
        now.player.play()
        now.player.state.first { it.status == PlayerStatus.PLAYING && it.positionMs > 0 }
        AppLog.fact("PLAY started", now.fact)
    }

    /** "Show file details": the stored file's facts, never its path or name; null when no file is here. */
    suspend fun fileDetails(id: String): FileDetails? {
        val sha = db.recordingDao().getById(id)?.audioSha256 ?: return null
        return db.audioBlobDao().get(sha)?.takeIf { it.localLostAtMs == null }?.let { FileDetails(it.ext, it.sizeBytes, it.sha256) }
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

    internal fun syncFinished() {
        _syncing.value = false
    }

    private suspend fun notice(sources: List<ImportSource>, outcomes: List<ImportOutcome>): ImportNotice {
        val landed = outcomes.firstNotNullOfOrNull {
            when (it) {
                is ImportOutcome.Imported -> it.recordingId
                is ImportOutcome.AlreadyInLibrary -> it.recordingId
                is ImportOutcome.Refused -> null
            }
        }
        val title = landed?.let { id ->
            val row = try {
                db.recordingDao().getById(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) { // the audio is in the vault: say so, with the name the file came with
                AppLog.event("import.batch", "title" to "UNREADABLE", "error" to e::class.simpleName)
                null
            }
            row?.let { it.userTitle ?: it.title } ?: sanitiseTitle(sources.getOrNull(outcomes.indexOfFirst { it !is ImportOutcome.Refused })?.displayName)
        }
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

    private fun vaultStateOf(r: LibraryRow) = deriveVaultState(r.audioSha256, r.localLostAtMs, r.decodeStatus, r.jobState, r.jobPhase, r.jobErrorKind)

    /** The word of the row, for its badge, its filter and the banner that counts the same rows. */
    private fun transcriptStateOf(r: LibraryRow): TranscriptState? =
        deriveTranscriptState(vaultStateOf(r) in HERE, r.hasCurrentRun, r.currentRunHasWords, r.transcriptJobState, r.transcriptErrorKind)

    private fun toModel(r: LibraryRow): RecordingRowModel {
        val state = vaultStateOf(r)
        val total = r.progressTotal
        val pct = if (state == VaultState.DOWNLOADING && total != null && total > 0) {
            ((r.progressDone ?: 0L) * 100 / total).toInt().coerceIn(0, 100)
        } else {
            null
        }
        val safe = state in HERE
        val transcript = transcriptStateOf(r)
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
            addedAtMs = r.addedAtMs,
            verifiedAtMs = if (safe) r.verifiedAtMs else null,
            userTitled = r.userTitle != null,
            transcriptState = transcript,
            transcriptPct = if (transcript == TranscriptState.TRANSCRIBING) transcriptPct(r.transcriptPartsDone, r.transcriptPartsTotal) else null,
        )
    }

    internal companion object {
        /** Nothing to move in: never loaded, emptied by the system, or failed (a new load is the retry). */
        private val UNLOADED = setOf(PlayerStatus.IDLE, PlayerStatus.ERROR)

        val ATTENTION = setOf(VaultState.NEEDS_ATTENTION, VaultState.DAMAGED, VaultState.MISSING)

        /** The verified audio is in this device's vault. */
        private val HERE = setOf(VaultState.SAFE, VaultState.CANT_PLAY_HERE)

        /** UI-SPEC Library list pane › Alert banners order, then 03's Surface 7; a kind not listed sorts last. */
        val ALERT_ORDER = listOf(
            AlertKind.NEEDS_RECONNECT, AlertKind.DIFFERENT_ACCOUNT, AlertKind.KEYCHAIN_LOCKED, AlertKind.DRIVE_ACCESS_REMOVED,
            AlertKind.API_CHANGED, AlertKind.TOOL_MISSING,
            AlertKind.ZERO_LIST, AlertKind.DROP_LIST, AlertKind.MISMATCH, AlertKind.INCOMPLETE,
            AlertKind.STORAGE_FULL, AlertKind.DOWNLOADS_NEED_ATTENTION,
            AlertKind.KEY_REFUSED, AlertKind.NO_CREDIT, AlertKind.NO_KEY, AlertKind.TRANSCRIPTS_FAILED, AlertKind.BACKLOG,
        )

        /** Kinds whose own banner already explains a stopped list; INCOMPLETE stays quiet beside them. */
        private val OWN_BANNER = setOf("AUTH", "API_CHANGED", SyncEngine.TOOL_MISSING, SyncEngine.DIFFERENT_ACCOUNT)

        /**
         * The sync alerts one `sync_state` row (plus the engine's in-memory failure) implies (C-07, D-06). Counts are
         * DB values: ZERO names the recordings still listed here, DROP the known ones the list lacked (stored in
         * `lastListMetaJson.missing`), MISMATCH Plaud's total and the count here. A STORAGE [failure] wins over the
         * row: the database that failed the sync may have refused the row too, which then shows an older result. Pure.
         */
        fun syncAlerts(state: SyncStateEntity?, failure: SyncFailure?, inLibrary: Int): List<AppAlert> = buildList {
            val storage = failure?.errorKind == SyncEngine.STORAGE
            val error = if (storage) SyncEngine.STORAGE else state?.lastErrorKind ?: failure?.errorKind
            if (error == SyncEngine.DIFFERENT_ACCOUNT) add(AppAlert(AlertKind.DIFFERENT_ACCOUNT))
            if (error == "API_CHANGED") add(AppAlert(AlertKind.API_CHANGED))
            if (error == SyncEngine.TOOL_MISSING) add(AppAlert(AlertKind.TOOL_MISSING))
            when (if (storage) SyncOutcome.INCOMPLETE.name else state?.lastOutcome ?: failure?.let { SyncOutcome.INCOMPLETE.name }) {
                SyncOutcome.ZERO_ALERT.name -> add(AppAlert(AlertKind.ZERO_LIST, inLibrary))
                SyncOutcome.DROP_ALERT.name -> add(AppAlert(AlertKind.DROP_LIST, missing(state?.lastListMetaJson)))
                SyncOutcome.MISMATCH.name -> add(AppAlert(AlertKind.MISMATCH, state?.lastRemoteCount, inLibrary))
                SyncOutcome.INCOMPLETE.name -> if (error !in OWN_BANNER && failure != null) add(AppAlert(AlertKind.INCOMPLETE, failure.page))
            }
        }

        private fun missing(metaJson: String?): Int? = try {
            metaJson?.let { Json.parseToJsonElement(it).jsonObject["missing"]?.jsonPrimitive?.intOrNull }
        } catch (e: IllegalArgumentException) {
            null
        }
    }
}
