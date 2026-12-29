# Phase 03: Transcription - Pattern Map

**Mapped:** 2026-12-29
**Files:** 44 classification rows (several group related files); 19 rows are NEW. Every existing path below appears in `git ls-files`. **NEW** = does not exist yet; its name is a proposal from RESEARCH "Recommended structure" (planner may rename).

Path prefixes: `CM/` `shared/src/commonMain/kotlin/com/markxailabs/markora/` · `JC/` `shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/` · `JT/` `shared/src/jvmTest/kotlin/com/markxailabs/markora/` · `DM/` `desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/` · `AM/` `androidApp/src/main/kotlin/com/markxailabs/markora/`.

Out of scope (D-09): no silence detector, no sound-level interface, no Concentus move.

## File Classification

| File | Role | Data flow | Closest analog | Match |
|---|---|---|---|---|
| NEW `CM/db/TranscriptEntities.kt` | model | CRUD | `CM/db/Entities.kt` | exact |
| NEW `CM/db/TranscriptDao.kt` | model (DAO) | CRUD | `CM/db/JobDao.kt` | exact |
| `CM/db/VaultDatabase.kt` (v2, AutoMigration) | config | CRUD | itself; no migration exists yet | partial |
| `JC/db/VaultDbFactory.kt` (new triggers) | migration | event | `NoDeleteTriggers.SQL` | exact |
| NEW `shared/schemas/com.markxailabs.markora.db.VaultDatabase/2.json` | config | - | `1.json` (generated) | exact |
| `CM/db/JobDao.kt` (kind sets, `enqueueTranscript`, `retryTranscript`) | model | CRUD | itself | exact |
| `CM/db/RecordingDao.kt` (library query join) | model | CRUD | `observeLibraryRows` | exact |
| `JC/jobs/JobRunner.kt` (`TRANSCRIBE`, error kinds, progress reset) | service | event-driven | itself | exact |
| NEW `JC/transcribe/TranscribeJob.kt` | service | batch, request-response | `JC/vault/DownloadJob.kt` | role-match |
| NEW `JC/transcribe/DeepgramClient.kt` | service | file-I/O, request-response | `JC/settings/KeyTestClient.kt` | role-match |
| `JC/net/HttpClients.kt` (new audience, timeouts, guard) | middleware | request-response | itself | exact |
| `JC/app/AppGraph.kt` (second lane, startup sweep, HLC seed) | provider | event-driven | itself | exact |
| NEW `JC/audio/OggOpusWriter.kt` | utility | file-I/O | `JC/audio/OggOpusReader.kt` | partial |
| `JC/audio/OggOpusReader.kt` (expose OpusHead values) | utility | file-I/O | itself | exact |
| NEW `CM/transcript/` `Spans.kt`, `LineRule.kt`, `Join.kt`, `MatchSpeakers.kt`, `Edits.kt` | utility (pure) | transform | `CM/vault/VaultState.kt` (style only) | partial |
| NEW `CM/transcript/TranscriptState.kt` | utility | transform | `CM/vault/VaultState.kt` | exact |
| NEW `CM/player/SilenceRule.kt` | utility | transform | `opusPacketSamples` (style only) | none |
| NEW `JC/app/TranscriptController.kt` | store | CRUD, event-driven | `JC/app/LibraryController.kt` | role-match |
| `JC/app/LibraryController.kt` (badge, filter, load-without-play) | store | event-driven | itself | exact |
| `JC/app/LocalPrefs.kt` (switch, skip-silence, banner dismissed) | config | file-I/O | itself | exact |
| `JC/app/SettingsController.kt` (switch, wake on key) | store | event-driven | itself | exact |
| `CM/app/Alerts.kt` (append kinds) | model | event-driven | itself | exact |
| `CM/ui/alerts/AlertBanners.kt` | component | request-response | itself | exact |
| NEW `CM/ui/transcript/` `TranscriptList.kt`, `LineEditor.kt`, `FindBar.kt`, `TranscribeDialogs.kt` | component | CRUD | `CM/ui/detail/RecordingDetail.kt`, `NameDialog`, `ConfirmDialog` | role-match |
| NEW `CM/ui/TranscriptStateBadge.kt` | component | transform | `CM/ui/VaultStateBadge.kt` | exact |
| `CM/ui/detail/RecordingDetail.kt` (LazyColumn, keys) | component | event-driven | itself | exact |
| `CM/ui/library/RecordingRow.kt`, `CM/ui/library/FilterSheet.kt`, `CM/library/LibraryQuery.kt`, `JC/library/LibraryEngine.kt` | component / utility | transform | itself | exact |
| `CM/ui/AppTheme.kt` (`StateBadge`, `currentLineRail`, `QuietFilterChip`), `CM/ui/Glyphs.kt` (+10) | component | - | `selectedRail`, existing glyphs | exact |
| `CM/ui/settings/SettingsScreen.kt` (Transcription section) | component | CRUD | `Section`, `KeyRow` | role-match |
| `JC/ui/shell/AdaptiveShell.kt` (position read down, controller wiring, `atMs`) | component | event-driven | itself | exact |
| `CM/player/Player.kt` (`setSkipSilence` default) | model | - | itself (C-10) | exact |
| `CM/ui/player/PlayerBar.kt` (toggle) | component | event-driven | speed control in same file | exact |
| `AM/player/AndroidPlayer.kt`, `AM/player/PlaybackService.kt` | service | streaming | themselves | exact |
| `DM/player/DesktopPlayer.kt`, `DM/player/PcmDecoder.kt` | service | streaming | themselves | exact |
| `AM/work/WakeWorker.kt` (deadline) | service | event-driven | itself | exact |
| `desktopApp/build.gradle.kts` (proof runner task) | config | batch | `driveSpike` task | exact |
| NEW `desktopApp/src/jvmTest/.../desktop/transcribe/ProofRunner.kt` | utility (tool) | batch | `desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/drive/DriveSpike.kt` | role-match |
| NEW `JT/fakes/FakeDeepgram.kt` (+ long-Ogg generator, 30-hour seed) | test | streaming | `JT/fakes/FakeNet.kt` | role-match |
| `JT/db/MigrationTest.kt`, `JT/db/NoDeleteTriggerTest.kt`, `JT/net/HttpGuardTest.kt`, `JT/privacy/PrivacyLogTest.kt`, `Sentinels.kt`, `JT/library/LibraryQueryTest.kt`, `JT/fakes/FakePlayer.kt` | test | - | themselves (extend) | exact |
| NEW money tests: `TranscribeCrash/Resend/Outcome`, `TwoLane`, `AutoTranscribe`, `ProviderRequestTrigger` | test | batch | `JT/vault/VaultCrashTest.kt` | exact |
| NEW `DeepgramUploadEngineTest` | test | request-response | `DM/LoopbackAuthBrowser.kt` (JDK `HttpServer`) | partial |
| NEW Transcript UI tests (tap, list, keys) | test | - | `JT/ui/RecordingDetailUiTest.kt`, `ConfirmDialogFocusTest.kt` | exact |
| NEW pure-logic tests (LineRule, Seam, TimeMap, MatchSpeakers, SilenceRule, OggRebuild, ...) | test | transform | `JT/vault/VaultStateTest.kt`, `JT/audio/OggDemuxTest.kt` | role-match |
| NEW desktop/Android skip-silence tests | test | streaming | `desktopApp/src/jvmTest/.../player/DesktopPlayerPlaybackTest.kt`, `androidApp/src/androidTest/.../player/PlaybackServiceTest.kt` | role-match |

## Pattern Assignments

### Entities: NEW `CM/db/TranscriptEntities.kt`
**Analog:** `CM/db/Entities.kt`. TEXT ids, enums stored by `name`, every FK column indexed, FK `RESTRICT`, `toString()` hides user text.

```kotlin
@Entity(
    tableName = "job",
    indices = [Index(value = ["kind", "dedupeKey"], unique = true), ..., Index(value = ["recordingId"])],
    foreignKeys = [ForeignKey(RecordingEntity::class, ["id"], ["recordingId"], onDelete = ForeignKey.RESTRICT)],
)
data class JobEntity(@PrimaryKey val id: String, val kind: String, val recordingId: String?, ...
```
```kotlin
// FolderEntity
// T-12: a folder name is user data; never in a log line or crash report.
override fun toString() = "FolderEntity(id=$id, sourceKind=$sourceKind, deletedAtMs=$deletedAtMs)"
```
Differences (RESEARCH Pattern 1): classes with a `ByteArray` (`words`, `responseGz`) are plain classes, not data classes; `transcript_segment` uses `@PrimaryKey(autoGenerate = true) val id: Long`; `provider_request.agreedAtMs` is nullable.

### DAO: NEW `TranscriptDao.kt`, `JobDao.kt` edits
**Analog:** `CM/db/JobDao.kt`. `@Transaction suspend fun` composes insert-ignore plus update; state changes are one guarded `UPDATE` returning the row count.

```kotlin
@Query(
    """UPDATE job SET state = 'RUNNING', leaseOwner = :owner, leaseUntilMs = :leaseUntilMs, updatedAtMs = :nowMs
       WHERE id = :id AND nextRunAtMs <= :nowMs
         AND (state IN ('QUEUED', 'WAITING_REMOTE') OR (state = 'RUNNING' AND leaseUntilMs < :nowMs))""",
)
suspend fun claim(id: String, owner: String, nowMs: Long, leaseUntilMs: Long): Int
```
What must change:
- `enqueue` hard-codes `dedupeKey = recordingId` and calls `requeueIfNotSafe` (lines 33-62); it never re-queues a safe recording. `enqueueTranscript` uses `dedupeKey = transcript id`.
- `due` (80-85), `nextWakeAt` (91-95) and `runNow` (101-105) have no kind filter. Add `kind IN (:kinds)`.
- Multi-statement writes elsewhere use `db.withWriteTransaction { }` (`JC/vault/DownloadJob.kt` 139-164).

### Triggers and migration: `JC/db/VaultDbFactory.kt`, `VaultDatabase.kt`
```kotlin
internal object NoDeleteTriggers : RoomDatabase.Callback() {
    val SQL = listOf(
        """CREATE TRIGGER IF NOT EXISTS no_delete_recording BEFORE DELETE ON recording
           BEGIN SELECT RAISE(ABORT, 'no-delete: recording rows are never deleted'); END""",
        """CREATE TRIGGER IF NOT EXISTS recording_never_unsafe BEFORE UPDATE OF audioSha256 ON recording
           WHEN OLD.audioSha256 IS NOT NULL AND (...)
           BEGIN SELECT RAISE(ABORT, 'no-delete: ...'); END""",
    )
    override suspend fun onOpen(connection: SQLiteConnection) { for (sql in SQL) connection.execSQL(sql) }
}
```
Append the new triggers to this list (money-guard SQL: RESEARCH "The amended guard"). The one `BEFORE DELETE ON` spelling is what the no-delete scan lets through. `VaultDatabase` is `@Database(entities = [...], version = 1, exportSchema = true)`: bump to 2, add six entities, one `abstract fun transcriptDao()`, `autoMigrations = [AutoMigration(from = 1, to = 2)]`. No `fallbackToDestructiveMigration` (scan bans it).

### Job handler: NEW `JC/transcribe/TranscribeJob.kt`
**Analog:** `JC/vault/DownloadJob.kt`. Constructor-injected `db, vault, http, clock`; `JobHandler`; returns a `JobOutcome`, never throws for expected failures; idempotent early return.

```kotlin
class DownloadJob(private val db: VaultDatabase, private val vault: VaultStore, private val plaud: PlaudSource,
                  private val http: HttpClients, private val clock: Clock) : JobHandler {
    override suspend fun run(job: JobEntity): JobOutcome {
        val recordingId = job.recordingId ?: return JobOutcome.Failed(JobErrorKind.API_CHANGED)
        val rec = db.recordingDao().getById(recordingId) ?: return JobOutcome.Failed(JobErrorKind.API_CHANGED)
        rec.audioSha256?.let { sha -> if (db.audioBlobDao().get(sha)?.localLostAtMs == null) return JobOutcome.Done(sha) }
```
Errors and logging (lines 89-92, 179-194, 223-225, 256-257):
```kotlin
} catch (e: IOException) { Fetch.Stop(JobOutcome.Retry(JobErrorKind.NETWORK), null) }
status >= 500 -> return Fetch.Stop(JobOutcome.Retry(JobErrorKind.HTTP_5XX), status)
is PlaudError.RateLimited -> JobOutcome.RateLimited(clock.nowMs() + (e.retryAfterMs ?: 0)
    .coerceIn(JobRunner.BASE_BACKOFF_MS, JobRunner.MAX_BACKOFF_MS))
AppLog.event("download", "outcome" to "Failed", "error" to JobErrorKind.VERIFY_FAILED.name, "reason" to r.reason.name)
```
URL- or body-carrying types override `toString()` (`"Resolved.Url(****)"`, line 173). Differs from the analog: an `IOException` after `SENT` is `LOST`, not a plain retry.

### Runner: `JC/jobs/JobRunner.kt`
```kotlin
enum class JobKind { DOWNLOAD_AUDIO }
enum class JobErrorKind { NETWORK, HTTP_4XX, ..., AUTH, API_CHANGED }   // append MAYBE_CHARGED, NO_CREDIT, REJECTED_AUDIO
class JobRunner(private val db: VaultDatabase, private val handlers: Map<JobKind, JobHandler>, private val clock: Clock,
                private val owner: String = Ids.newV7(), private val freeBytes: () -> Long = { Long.MAX_VALUE })
```
- `runOne` computes `attempt` from the row read at claim time (`job.attempt + 1`), then `finish` writes it back: a mid-run DB reset is lost. Carry it in the outcome, e.g. `Retry(kind, madeProgress = true)`.
- `runHandler` turns a missing handler into `Failed` and any `Exception` into `Retry(NETWORK)`, recording the class name only. Tests simulate a kill with an `Error`.
- `runDue` calls `unblockIfSpace()` (no kind filter).

### Second lane: `JC/app/AppGraph.kt`
```kotlin
val jobRunner = JobRunner(db, mapOf(JobKind.DOWNLOAD_AUDIO to DownloadJob(db, vault, plaudSource, http, clock)),
    clock, freeBytes = vault::freeBytes)                                   // lines 90-95
private val wakeMutex = Mutex(); private val pending = AtomicBoolean(false)
private val nextWake = AtomicReference<Job?>(null)
private suspend fun armNextWake() { val at = db.jobDao().nextWakeAt(); ... scope.launch(start = LAZY) { delay(...); wake(TIMER) } }
```
Every step is isolated by `step(reason, name) { }` (catch, rethrow cancellation, log class name). The download step is skipped on `DIFFERENT_ACCOUNT` (line 190): the transcribe lane must sit outside that gate, with its own mutex and timer. One-time startup work goes in the `if (!started)` block of `runOnce` (the `UPLOADING -> FAILED`, `SENT -> LOST` sweep). `wake` and `wakeAndWait` run the pass in `scope.async`; `wakeAndWait` must cover both lanes. HLC: `lastHlc` starts null (line 110); seed from the greatest stored HLC, keep `nextHlc()` (`Hlc.next(prev, nowMs, deviceId)`, `JC/core/Hlc.kt`).

### HTTP audience: `JC/net/HttpClients.kt`
```kotlin
enum class Audience { PLAUD_AUTH, PLAUD_MCP, S3_DOWNLOAD, PROVIDER_TEST, GOOGLE_AUTH, GOOGLE_DRIVE }
private val clients = Audience.entries.associateWith { a ->
    HttpClient(engine) { expectSuccess = false; followRedirects = false
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }; install(guard(a)) } }
// check(): exhaustive `when (a)` host allowlist, then per-audience shape rules
if (!allowed) throw HttpGuardViolation("host-not-allowed-for-$a")
```
Add the audience, `install(HttpTimeout)` only for it (60 s connect, 15 min socket), and the shape rule (POST, `/v1/listen`, `mip_opt_out=true`, no `ByteArrayContent`: RESEARCH "Guard for the new audience"). This is the only file allowed to build an `HttpClient` (`HttpGuardTest`).

### Deepgram client: NEW `JC/transcribe/DeepgramClient.kt`
**Analog:** `JC/settings/KeyTestClient.kt`.
```kotlin
http.client(Audience.PROVIDER_TEST).prepareGet(urlOf(p)) {
    header(HttpHeaders.Authorization, "Token ${key.reveal()}")
}.execute { it.status.value }
...
} catch (e: IOException) { AppLog.event("KEY_TEST", ..., "error" to e::class.simpleName) }
  catch (e: IllegalArgumentException) { /* message can hold the whole key: class name only */ }
```
Constant URL, pure `classify(status)`, error bodies never read. Use `preparePost(...).execute { }` with the `HeldUpload` body (RESEARCH "Upload body"). Read the key as `ProviderKeys.read(Provider.DEEPGRAM): Secret?` (`CM/settings/ProviderKeys.kt`, `internal`, visible inside `:shared`).

### Ogg writer: NEW `JC/audio/OggOpusWriter.kt`
**Analog:** `JC/audio/OggOpusReader.kt` (read side; no writer exists). Reuse, do not copy:
```kotlin
fun crc(start: Int, bytes: ByteArray): Int                       // companion, polynomial 0x04c11db7
fun opusPacketSamples(packet: ByteArray): Int                    // 48 kHz samples, 0 if invalid
fun packets(fromPage: Int = 0): Sequence<Packet>                 // Packet(data, pageIndex)
class Page(val offset: Long, val granule: Long, val headerType: Int, val lacing: IntArray, val dataOffset: Long)
```
Page layout to mirror (`readPage`): 27-byte header `OggS`, type at 5, granule LE64 at 6, serial LE32 at 14, CRC LE32 at 22 computed with those 4 bytes zeroed, segment count at 26. Writer rules: RESEARCH Pattern 5. Use a sized `ByteBuffer`, never `ByteArrayOutputStream(`.

### Pure transcript logic and `TranscriptState`
**Analog:** `CM/vault/VaultState.kt`: a doc comment that states the order of precedence, then one pure top-level function over primitives, no Room types in `commonMain` UI.
```kotlin
enum class VaultState { SAFE, WAITING, ..., CANT_PLAY_HERE }
/** Always derived, never stored (T-03). ... Strings, not DB enums */
fun deriveVaultState(audioSha256: String?, localLostAtMs: Long?, decodeStatus: String?,
    jobState: String?, jobPhase: String?, jobErrorKind: String?): VaultState = when { ... }
```

### NEW `JC/app/TranscriptController.kt`, `LibraryController.kt` edits
**Analog:** `JC/app/LibraryController.kt`.
```kotlin
private val stored: StateFlow<List<LibraryRow>> =
    db.recordingDao().observeLibraryRows().stateIn(scope, SharingStarted.Eagerly, emptyList())
private val _selected = MutableStateFlow<String?>(null)
val selected: StateFlow<String?> = _selected.asStateFlow()
// DB flows switched by id:
plaudAccountId.flatMapLatest { id -> if (id == null) flowOf(null) else db.syncStateDao().observe(id) }
```
User writes go through `saving(refused) { }` (lines 253-263) so a refused write raises the storage alert. Observe only the "current run" row; load lines once. `play()` (373-390) always starts sound: tap-to-go needs a load-without-play path beside it. `toModel` (447-482) is where the second state is derived per row. New alert kinds also go in `ALERT_ORDER` (499-505).

### Library join: `CM/db/RecordingDao.kt` 155-169
```sql
LEFT JOIN job j ON j.kind = 'DOWNLOAD_AUDIO' AND j.dedupeKey = r.id
WHERE r.duplicateOfId IS NULL
```
Add the newest-TRANSCRIBE-job subquery join (RESEARCH Pattern 8) and new columns on `LibraryRow`. Room only re-emits for tables named in the query.

### Prefs: `JC/app/LocalPrefs.kt`
```kotlin
enum class PrefKey { DEVICE_ID, SORT_KEY, ..., PLAYBACK_SPEED, CALENDAR_OPEN, WATCHED_FOLDER_PATH }
var calendarOpen: Boolean
    get() = get(PrefKey.CALENDAR_OPEN) == "true"
    set(v) = set(PrefKey.CALENDAR_OPEN, v.toString())
```
The transcribe switch defaults by host (`platform.isMac`), so an absent value must not read as `false` on the Mac.

### Wake on key saved: `JC/app/SettingsController.kt`
`saveKey` (278-285) runs `runTest` (320-326); `wake: suspend (WakeReason) -> Unit` is already injected (`scope.launch { wake(WakeReason.IMPORT) }`, line 266). Wake the lane after a WORKS/LIMITED result.

### Alerts: `CM/app/Alerts.kt`, `AlertBanners.kt`
```kotlin
enum class AlertKind { ZERO_LIST, ..., DRIVE_ACCESS_REMOVED, TOOL_MISSING }   // APPEND ONLY: Android id = ordinal
AlertKind.API_CHANGED -> AlertCopy("Plaud's API changed", "...", listOf(AlertAction.SHOW_SYNC_DETAILS), actionNeeded = true)
```
`alertCopy` is an exhaustive `when`; `AM/AndroidAlertNotifier.kt:43` uses `notify(alert.kind.ordinal, ...)`; `JT/ui/SyncBannerUiTest.kt` needs a row per kind. S-4 (button border `onErrorContainer`) lands in this file.

### Badge: NEW `CM/ui/TranscriptStateBadge.kt`
**Analog:** `CM/ui/VaultStateBadge.kt`: a word function, a `val State.glyph` extension, then:
```kotlin
Row(modifier.semantics(mergeDescendants = true) { contentDescription = word },
    horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalAlignment = Alignment.CenterVertically) {
    Icon(state.glyph, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
    Text(word, color = ink, style = MaterialTheme.typography.bodyMedium.merge(TabularNumbers))
}
```
S-1: move this body into `internal fun StateBadge(glyph, word, ink, tint)` in `AppTheme.kt`; both badges call it. Row placement: `RecordingRow.kt:163` (`VaultStateBadge(row.vaultState, row.progressPct)`) inside the end `Column`; detail placement in `Metadata` (`RecordingDetail.kt:457`).

### Theme: `CM/ui/AppTheme.kt`
S-2 `currentLineRail()` sits beside:
```kotlin
@Composable
fun Modifier.selectedRail(): Modifier {
    val rail = MaterialTheme.colorScheme.primary
    return drawWithContent { drawContent(); val w = 2.dp.toPx()
        val x = if (layoutDirection == LayoutDirection.Rtl) size.width - w else 0f
        drawRect(rail, topLeft = Offset(x, 0f), size = Size(w, size.height)) }
}
```
Glyphs: `val Schedule: ImageVector by lazy { glyph("Schedule", "M520-496v...") }` with a source-path comment above each (`Glyphs.kt:17-18`). `AppThemeTest` rejects duplicate paths.

### Filter group: `FilterSheet.kt`, `LibraryQuery.kt`
```kotlin
Section("Vault state")
ChipGroup(StateFilter.entries, query.states, ::stateLabel) { onChange(query.copy(states = it)) }
// ChipGroup
FilterChip(selected = selected, onClick = { onChange(if (selected) chosen - v else chosen + v) },
    label = { Text(label(v), fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal) },
    leadingIcon = if (selected) ({ Icon(Glyphs.Check, ...) }) else null)
```
A new set in `LibraryQuery` also needs `activeCount`, `cleared()` (48-54), the engine filter, the active chip row, and `LocalPrefs.Filters` (serializable, default empty). `FilterChip(` here becomes `QuietFilterChip` (S-3).

### Dialogs and rename
`NameDialog` (`CM/ui/library/FolderPane.kt:151`): `NameDialog(title, fieldLabel, initial, confirmLabel, dismissLabel, onDismiss, extra) { name -> FolderResult }`; usage at `RecordingDetail.kt:~295-312`; focuses its field, guards double clicks with `saving`. Speaker rename returns `FolderResult.Ok` for an empty name.

`ConfirmDialog(title, body, safeLabel, confirmLabel, onSafe, onConfirm, destructive = true)` (`AppTheme.kt:193`): safe button gets focus. Backlog confirmation passes `destructive = false`. `ConfirmDialogFocusTest.censusOfConfirmDialogs` counts every `AlertDialog(` per file and lists each `ConfirmDialog` (`Confirm(open, title, safe, destructive)`): extend it in the same plan.

Snackbar (S-6), `LibraryScreen.kt:221-236` and `286-288`:
```kotlin
val result = snackbars.showSnackbar(msg, actionLabel = "Undo", duration = SnackbarDuration.Long)
if (result == SnackbarResult.ActionPerformed) actions.onUndoFolderDelete(d)
SnackbarHost(snackbars) { data -> Snackbar(data, actionColor = MaterialTheme.colorScheme.inverseOnSurface) }
```

### Detail, transcript list, editor, find bar
**Analog:** `CM/ui/detail/RecordingDetail.kt`.
- Actions are one holder class with no-op defaults; "no act, no control" is a null lambda (`DetailActions`, line 99). Put transcript actions in a second holder, and keep it stable: `LibraryPanes` rebuilds `DetailActions` on every player tick.
- Replace at 267-271: `Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(Space.lg), ...)` with `LazyColumn`; keep `widthIn(max = 720.dp)`; `PlayerBar(...)` / `StatusCard` stay below it.
- `StatusCard` (line 492, `private` -> `internal`, S-5): `Surface(color = surfaceContainerHighest) { Row { Icon(24.dp); Column { titleSmall; bodyLarge; QuietButton } } }`, driven by `StatusCardCopy(glyph, headline, body, action)` and a pure `statusCardCopy(row, player)` (149). Follow that for the transcript card.
- `Modifier.playerKeys` (319-365): `onKeyEvent` takes Space and arrows when no modifier key is down, and focus is requested on mouse press. Cmd+F and Cmd+Z fall outside `plain`. Both Space/arrow handling and focus grab must be off while a text field has focus (test first).

### Shell: `JC/ui/shell/AdaptiveShell.kt`
```kotlin
val playerState by player.state.collectAsState()                 // line ~227: move this read into PlayerBar
LaunchedEffect(player) { val saved = library.playbackSpeed.value
    if (player.state.value.speed != saved) player.setSpeed(saved) }   // ~137-140: add setSkipSilence here
composable<RecordingRoute> { e -> val id = e.toRoute<RecordingRoute>().id ... }   // atMs is ignored today
```

### Player: `Player.kt`, Android, Mac
`Player.kt` is frozen: add only `fun setSkipSilence(on: Boolean) {}`. `JT/fakes/FakePlayer.kt` records calls (`override fun setSpeed(speed: Float) { calls += "setSpeed($speed)" }`); override the new member or tests cannot see it.

Android (`AM/player/AndroidPlayer.kt`): commands are dropped before connect:
```kotlin
private fun control(block: (MediaController) -> Unit) = onMain { controller?.let { block(it); refresh() } }
init { future.addListener({ controller = runCatching { future.get() }.getOrNull(); controller?.addListener(listener); refresh() }, onMainExecutor) }
```
Remember speed and skip-silence in fields and apply them in that listener. `AM/player/PlaybackService.kt` `onCreate`:
```kotlin
val player = ExoPlayer.Builder(this).setMediaSourceFactory(DefaultMediaSourceFactory(this, playerExtractors()))
    .forRecordings().build()
session = MediaSession.Builder(this, player).build()     // add renderers factory + callback here
```
Pure decisions are `internal` top-level functions so `androidApp/src/test` covers them (`mayPlay`, `mapExoState`).

Mac: `DM/player/PcmDecoder.kt` `stream()` is where the rule goes, between `var pcm = read()` and `sonic.writeShortToStream(pcm, ...)`. Position in `DM/player/DesktopPlayer.kt` `run`:
```kotlin
val played = written - (out?.queuedFrames() ?: 0)
return (anchor + (played * streamSpeed).toLong()).coerceIn(0, dec.totalFrames)
```
A speed change restarts the stream through `seek != null || chunks == null || want != streamSpeed`; a skip toggle needs the same path.

### Worker: `AM/work/WakeWorker.kt:69-71`
```kotlin
internal suspend fun wakeIfConsented(accepted: Boolean, limit: Duration = 9.minutes, wake: suspend () -> Unit) {
    if (accepted) withTimeoutOrNull(limit) { wake() }
```

### Proof runner: `desktopApp/build.gradle.kts`
```kotlin
tasks.register<JavaExec>("driveSpike") {
    group = "verification"
    val main = kotlin.jvm().compilations.getByName("main"); val test = kotlin.jvm().compilations.getByName("test")
    classpath = files(test.output.allOutputs, main.output.allOutputs, test.runtimeDependencyFiles)
    mainClass.set("com.markxailabs.markora.desktop.drive.DriveSpikeKt")
    standardInput = System.`in`
}
```
Never part of `check`. `DriveSpike.kt` convention: prompts to stderr; numbers only to stdout and `~/<APP_NAME>-private/<phase dir>/` (line 117). A `-P` argument follows `audioCheck` (same file, `providers.gradleProperty("file")`).

### Tests
**Crash and money tests:** `JT/vault/VaultCrashTest.kt`, one inner class per process lifetime.
```kotlin
class SimulatedCrash(val step: CommitStep) : Error("simulated crash at $step")   // Error: JobRunner does not catch it
private inner class Process(...) {
    val db = openVaultDatabase(dir.resolve("vault.db"))
    val runner = JobRunner(db, mapOf(JobKind.DOWNLOAD_AUDIO to DownloadJob(...)), clock)
}
private fun process(..., block: suspend Process.() -> Unit) = runBlocking { val p = Process(...); try { p.block() } finally { p.db.close() } }
```
**Fake server:** `JT/fakes/FakeNet.kt` is one `MockEngine` routing by host and logging `Request(method, host, path, query, headers, body)`. It reads the whole body (`req.body.toByteArray().decodeToString()`): `FakeDeepgram` must stream it, count bytes, and use bodies over 1 MB.

**Migration:** `JT/db/MigrationTest.kt`: `helper.createDatabase(1).use { c -> c.execSQL("INSERT ...") }`, then `openVaultDatabase(dbFile)`, assert `sqlite_master` tables, unique indices and rows (`TABLES`, `UNIQUE_INDICES` lists). Add rows in all seven v1 tables and the generated-class check for `DROP/ALTER/RENAME`.

**Triggers:** `NoDeleteTriggerTest.kt` asserts the exact trigger set (`assertEquals(setOf("no_delete_recording", ...), triggers)`) and `refused()` requires `"no-delete"` in the message. Money triggers say `no-double-submit`, so parameterise that check.

**Privacy:** `PrivacyLogTest.kt` captures `AppLog.sink` in `@BeforeTest`, restores it after, and asserts every `ALL_SENTINELS` value absent. Add sentinels to `Sentinels.kt` with the `// pragma: allowlist secret gitleaks:allow` suffix.

**UI:** `ConfirmDialogFocusTest` shape (`runComposeUiTest { setContent { AppTheme(darkTheme = false) { ... } } }`), v2 `runComposeUiTest` for new tests. Window, focus and sound tests run on CI only.

## Shared Patterns

**Logging** (`JC/core/AppLog.kt`, all new `JC`, `AM`, `DM` code):
```kotlin
AppLog.event("job", "kind" to job.kind, "state" to state.name, "error" to error?.name, "attempt" to attempt)
```
Enum names, counts, sizes, durations, status, exception class simple name. D-20 also forbids request ids, payload keys, recording ids and URLs.

**Error handling:** expected failures are sealed results or `JobOutcome`; always rethrow `CancellationException` before `catch (e: Exception)`; never log `e.message`.

**Text privacy:** override `toString()` on every type carrying transcript text, a speaker name, an edit or an answer (`JT/privacy/ToStringPrivacyTest.kt` is the gate to extend).

**Ids, time, HLC:** `Ids.newV7()` / `Uuid.generateV7()`; `clock.nowMs()` injected, never `System.currentTimeMillis()`; `nextHlc()` for user edits.

## Gates a New File Must Satisfy

| Gate | Traps for this phase |
|---|---|
| `scripts/no-delete-scan.sh` (main source sets, comment lines skipped) | Bans any `OutputStream(` (so `GZIPOutputStream(`, `ByteArrayOutputStream(`: use `Deflater`/`Inflater`), `writeBytes(`, `writeText(`, `Files.write(`, `setLength(` (also `StringBuilder`), `.moveTo(` (also Canvas `Path`), `.delete(`, the bare word `DELETE` in strings, and "or replace" / "replace into" in any case: write "Find and replace". A needed exception takes `// no-delete-allow: <site-id>` plus a row `<site-id> <path> <count>` in `scripts/no-delete-allowlist.txt`. |
| `scripts/licence-header-scan.sh` | No copyleft licence names or SPDX ids in any non-Markdown file, comments included. |
| `scripts/schema-freeze-check.sh`, `ci.yml` | `1.json` unchanged; `git diff --exit-code -- shared/schemas` and no untracked schema, so commit `2.json`. |
| `ci.yml` fixtures step | Every tracked file under `fixtures/` needs a `SHA256SUMS` line: generate long audio in test code. |
| `scripts/privacy-scan.sh`, `scripts/app-name-scan.sh` | Public repository: numbers only in evidence; product name only from `APP_NAME`. |
| `licensee` | No new dependency. |

## No Analog Found

| File | Role | Data flow | Use instead |
|---|---|---|---|
| NEW `CM/player/SilenceRule.kt` and its wrapper as a Media3 `BaseAudioProcessor` / custom `AudioProcessorChain` | utility / service | streaming | RESEARCH Pattern 7 |
| Custom `SessionCommand` in `PlaybackService` | service | request-response | RESEARCH Pattern 7 (`onConnectAsync`, package check) |
| `HeldUpload` (`OutgoingContent.WriteChannelContent`) | service | streaming | RESEARCH "Upload body", Patterns 2 and 3 |
| `Join.kt`, `MatchSpeakers.kt`, `Edits.kt` algorithms | utility | transform | CONTEXT D-07, D-08, D-12 |
| Schema `AutoMigration` | migration | - | RESEARCH Pattern 1 |
| Tap-on-a-word (`TextLayoutResult.getOffsetForPosition`), find bar, inline line editor | component | event-driven | RESEARCH Pattern 6, UI-SPEC surfaces 1-3 |
| `Switch` settings row | component | CRUD | UI-SPEC surface 9 |

## Metadata

Search scope: `shared/src`, `androidApp/src`, `desktopApp/src` (Kotlin), `scripts/`, `.github/workflows/ci.yml`, build files. Line numbers are as of commit 6f68481's tree. No code was run.
