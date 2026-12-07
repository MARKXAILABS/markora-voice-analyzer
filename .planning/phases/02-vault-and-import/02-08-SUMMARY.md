---
phase: 02-vault-and-import
plan: 08
subsystem: app-shell
status: complete
tags: [kotlin, kmp, compose, adaptive, list-detail, navigation-suite, appgraph, wake, room, ui-tests]

requires:
  - phase: 02-01
    provides: VaultDatabase/RecordingDao/JobDao, HttpClients, SecretStore, FakeNet/FakePlaud/FakeS3, TestClock, AppLog
  - phase: 02-03
    provides: VaultStore (commit, pathFor, startupCheck, freeBytes), deriveVaultState
  - phase: 02-04
    provides: PlaudTokenManager, PlaudOAuth, PlaudMcpClient, SyncEngine
  - phase: 02-05
    provides: JobRunner, DownloadJob
  - phase: 02-06
    provides: Importer (import batch, adoptLegacyImports), DecodeCheck
  - phase: 02-07
    provides: ProviderKeys, KeyTestClient, SettingsScreen and its state types
  - phase: 02-02
    provides: AppTheme, QuietButton, Glyphs, PlayerBar, Player/PlayerState
provides:
  - "app/AppGraph(platform, engine, scope, clock) + AppGraph.create(platform, scope): hand-built graph, no DI framework; suspend wake(WakeReason) coalesces (Mutex.tryLock + pending flag)"
  - "app/PlatformServices (dataDir, noBackupDir, secretStore, newPlayer, decodeCheck, authBrowser, alertNotifier, isPackagedMac), LocalPrefs (PrefKey, deviceId), AppAlert/AlertKind/AlertNotifier, LibraryRoute/RecordingRoute/SettingsRoute"
  - "app/LibraryController: rows, alerts, syncing, lastSyncedAtMs, selected, empty, importResults: SharedFlow<ImportNotice>; select, syncNow, retryDownload, import, play(id, player)"
  - "app/SettingsController: key rows + save/test/remove; Plaud account acts land in 02-20 on the same class"
  - "RecordingDao.observeLibraryRows(): Flow<List<LibraryRow>> (recording LEFT audio_blob LEFT latest DOWNLOAD_AUDIO job, duplicates hidden)"
  - "ui/library/RecordingRow + RecordingRowModel, LibraryScreen + LibraryUiState/LibraryActions/ImportNotice, ui/detail/RecordingDetail + statusCardCopy, ui/shell/AdaptiveShell (+ isTwoPane, SystemDateText, LIST_PANE_TAG/DETAIL_PANE_TAG)"
  - "KeyTestResult (commonMain) gains RATE_LIMITED and PROVIDER_ERROR; KeyStatus carries the result; keyTestLine(result, provider) renders the UI-SPEC 'Test: …' line"
affects: [02-10, 02-11, 02-12, 02-13, 02-20]

actuals:
  tokens: 27763
  tasks: 2
  commits: 3

plan_head_before: 27d9be744b53e5f8739889bc3b171d4a6031d860

tech-stack:
  added:
    - "org.jetbrains.androidx.navigationevent:navigationevent-compose 1.1.0 (already transitive; now explicit for NavigationBackHandler)"
  patterns:
    - "Hosts call AppGraph.create only; tests pass a MockEngine to the constructor, so no host depends on an HTTP engine artifact"
    - "Wake coalescing: pending.set(true); while (pending && tryLock) { while (pending.getAndSet(false)) runOnce() } — no reason lost, never two syncs at once"
    - "Shell takes WindowAdaptiveInfo as a parameter so UI tests render any width; tests use runSkikoComposeUiTest(Size, Density(1f)) because the default root is 768 px tall"
    - "Mutation-checked layout tests: moving the 600 dp breakpoint to 1100 turns the 1000 and 1280 dp shell cases red"

key-files:
  created:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/app/Alerts.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/app/Routes.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/RecordingRow.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/LibraryScreen.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/detail/RecordingDetail.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/AppGraph.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/PlatformServices.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/LocalPrefs.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/LibraryController.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/SettingsController.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/ui/shell/AdaptiveShell.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/app/AppGraphE2ETest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/fakes/JvmTestPlatform.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/AdaptiveShellUiTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/LibraryScreenUiTest.kt
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/HostApiTest.kt
    - androidApp/src/test/kotlin/com/markxailabs/markora/HostApiTest.kt
  modified:
    - shared/build.gradle.kts
    - gradle/libs.versions.toml
    - THIRD_PARTY.md
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/RecordingDao.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/settings/ProviderKeys.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/settings/SettingsScreen.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/settings/KeyTestClient.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/fakes/FakePlayer.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/settings/KeyTestClientTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/SettingsUiTest.kt

key-decisions:
  - "WINDOWS #4: KeyTestResult splits 429 (RATE_LIMITED) and 5xx (PROVIDER_ERROR); both still map to KeyStatusKind.UNREACHABLE, so the status word stays \"Can't reach {Provider}\" and KeyStatus carries the result so the 'Test: …' cause line renders"
  - "importResults emits commonMain ImportNotice (sanitised refused names), not the jvmCommon ImportBatchResult, because the commonMain screen cannot see JC types"
  - "The shell owns the one Player (remember + DisposableEffect close); LibraryController.play(id, player) loads it on the Play click"
  - "Acts with no implementation yet (Filters, Connect Plaud) are null in LibraryActions so their buttons are hidden, never dead"
  - "Single-pane system Back uses navigationevent NavigationBackHandler (the CMP BackHandler is deprecated)"

requirements-completed: [SYNC-01, UI-02]

duration: 22min
completed: 2026-12-05
---

# Phase 02 Plan 08: App graph, library controller and adaptive shell Summary

**A hand-built AppGraph with one coalescing `wake()` (startup check, legacy adoption, sync, due jobs), a Room-backed LibraryController and a NavigationSuite plus ListDetail shell. The shell shows one pane on the 400 dp Fold cover and two panes (a 360 dp list) from 600 dp. It is proven end to end on the JVM from wake to playing the verified blob. WINDOWS #4 is fixed: 429 and 5xx now render distinct "Test: …" lines.**

## Performance

- **Duration:** 22 min (start 2026-12-05T16:55:59Z, SUMMARY 2026-12-05T17:18Z)
- **Tasks:** 2/2, plus one fix commit for WINDOWS #4
- **Files:** 27 changed (17 created, 10 modified), +2323 / -12

## Accomplishments

- `AppGraph` builds every service once with no DI framework. Hosts call `AppGraph.create(platform, scope)`, and tests pass a MockEngine. `wake(reason)` runs the vault startup check and the Phase-1 import adoption once, then one sync (only if a Plaud grant exists), then `jobRunner.runDue()`. Concurrent wakes coalesce, and failures are logged by class name and never escape.
- `RecordingDao.observeLibraryRows()` is one Flow query. `LibraryController` maps its rows through `deriveVaultState` into `RecordingRowModel`, using the verified blob duration once the audio is safe (D-10).
- `AdaptiveShell` puts a NavigationSuiteScaffold (bottom bar below 600 dp, rail from 600) around a type-safe NavHost (Library, Recording, Settings). Inside it, ListDetailPaneScaffold shows two panes with a 360 dp list from 600 dp. Below 600 dp it shows one pane, with the detail covering the list and Back returning to it. Settings renders 02-07's `SettingsScreen` from `SettingsController`.
- LibraryScreen, RecordingRow and RecordingDetail cover every E1, E6 and E9 state with a word and a glyph (never hue alone). Play is the only L2 control; everything else is a QuietButton. The bare `TextButton(`/`OutlinedButton(` census outside AppTheme.kt is 0.

## Task Commits

1. **WINDOWS #4 fix**: `44cdc1e` fix(02-08): key test tells 429 and 5xx apart and Settings shows the cause line
2. **Task 1 (tracer)**: `1b77178` feat(02-08): one hand-built AppGraph, library controller and adaptive shell, wake to play on the JVM
3. **Task 2**: `1e2f043` test(02-08): adaptive shell widths and every library, detail and import state

The tracer gate ran in auto mode with human_verify_mode end-of-phase. The Task 1 `<verify>` re-ran end to end with exit 0 before expansion ("Tracer verified end-to-end — expanding").

## Verification (all run in this session)

| Command | Result |
|---|---|
| Task 1 `<verify>` verbatim | exit 0. AppGraphE2ETest 4/4 (wakeToPlay, concurrentWakesCoalesce, wakeWithoutGrantNeverCallsPlaud, prefsKeepTheDeviceId); HostApiTest desktop 1/1, android 1/1 |
| Task 2 `<verify>` verbatim | exit 0. AdaptiveShellUiTest 6/6, LibraryScreenUiTest 15/15 (≥ 10, noHueOnlyStates present) |
| `scripts/gw :shared:jvmTest --tests '*KeyTestClientTest*' --tests '*SettingsUiTest*'` | KeyTestClientTest 7/7, SettingsUiTest 10/10 |
| `scripts/gw :shared:jvmTest :desktopApp:jvmTest :androidApp:testDebugUnitTest :androidApp:assembleDebug` | BUILD SUCCESSFUL |
| `scripts/gw check :androidApp:assembleDebug` (full, once) | BUILD SUCCESSFUL. 34 suites, 256 tests, 0 failures, 0 errors, 0 skipped. DropImportTest 12/12, ImportCopierTest 14/14, ConsentScreenTest 2/2 stay green |
| Mutation: `isWidthAtLeastBreakpoint(600)` → `1100` | 2 of 6 shell cases red (innerScreenTwoPanesRailList360, wideMacWindowTwoPanes); source restored, `git diff` empty |
| `scripts/privacy-scan.sh` | hits=0 (190 revs) |
| `scripts/no-delete-scan.sh` | ok (9 allowed, 0 pending) |
| Bare-button census outside AppTheme.kt | 0 |
| **CI gate (`done_requires_ci_gate: true`)** | **pending CI**. The executor does not push; the full lane must go green on a head containing 1e2f043 (WINDOWS entry appended) |

## Scaffold API as compiled (javap against material3-adaptive 1.3.0 / navigation-suite 1.13.0)

- `ListDetailPaneScaffold(PaneScaffoldDirective, ThreePaneScaffoldValue | ThreePaneScaffoldState, listPane: ThreePaneScaffoldPaneScope.() -> Unit, detailPane, Modifier, extraPane?, paneExpansionDragHandle: ThreePaneScaffoldScope.(PaneExpansionState) -> Unit, PaneExpansionState)`
- `NavigationSuiteScaffold(navigationSuiteItems: NavigationSuiteScope.() -> Unit, Modifier, layoutType: NavigationSuiteType, NavigationSuiteColors, containerColor, contentColor, NavigationSuiteScaffoldState, content)`. A newer overload takes `navigationItems` as a composable plus `primaryActionContent`.
- `calculatePaneScaffoldDirective(WindowAdaptiveInfo, HingePolicy)`, `currentWindowAdaptiveInfo(supportLargeAndXLargeWidth = false)`, `NavigationSuiteScaffoldDefaults.navigationSuiteType(adaptiveInfo)`.
- `NavigableListDetailPaneScaffold` does not exist in 1.3.0, so the shell computes `ThreePaneScaffoldValue` itself from `twoPane` and `selectedId`.

## WINDOWS.md #4: fixed

`node ~/.claude/gsd-core/bin/gsd-tools.cjs windows fixed 4` ran and set the entry to `status: fixed` (resolved 2026-12-05T17:17:39Z).

- **What changed:** `KeyTestResult` moved to commonMain and gained `RATE_LIMITED` (429) and `PROVIDER_ERROR` (≥ 500).
- **What stayed the same:** `statusKind` still maps both to `UNREACHABLE`, so the status word, the zero-spend constant-URL request and the body-blind classification from 02-07 are unchanged.
- **Tests:** `KeyTestClientTest.statusClassification` now asserts the finer result for 429/500/503 and still asserts `statusKind == UNREACHABLE`. This is a deliberate contract widening, not a loosened assertion. `SettingsUiTest.testLineNamesTheCause` proves both lines render.

## Deviations from Plan

### Auto-fixed Issues

**1. [Rule 2 - Missing functionality] WINDOWS #4: 429/5xx carried through to the UI**
- **Found during:** pre-Task 1 (orchestrator-named open item)
- **Fix:** see the WINDOWS #4 section above
- **Files modified (outside files_modified):** ProviderKeys.kt, KeyTestClient.kt, SettingsScreen.kt, KeyTestClientTest.kt, SettingsUiTest.kt
- **Commit:** 44cdc1e

**2. [Rule 3 - Blocking] navigationevent-compose made explicit**
- **Issue:** `NavigationBackHandler` did not resolve because the artifact was only transitive.
- **Fix:** a catalog entry and `implementation(libs.navigationevent.compose)`, pinned to the already-resolved 1.1.0, plus a THIRD_PARTY.md line (Apache-2.0)
- **Commit:** 1b77178

**3. [Rule 1 - Interface] `importResults` and `play` shapes differ from the plan text**
- **Plan:** `importResults: SharedFlow<ImportBatchResult>`; `play(id)`
- **Built:** `SharedFlow<ImportNotice>`, because the commonMain LibraryScreen cannot see the jvmCommon `ImportBatchResult` and needs sanitised refused names. Also `play(id, player)`, because the shell owns the Player's lifetime.
- **Impact:** 02-11 and 02-12 hosts consume these shapes; recorded in WINDOWS (deviation).
- **Commit:** 1b77178

**4. Test-expectation fix (not a source bug)**
- The first draft of `wakeToPlay` asserted `load(…, 5006)` (Plaud's listed duration). The source correctly passes the verified blob duration (D-10). The test now reads the blob duration from the DB.

**5. FakePlayer gains a `loads` list** so the E2E test can assert which path was loaded (test fake only).

Council log: all choices were Tier 1 (reversible, local) and taken by the Permanence Rule; they are recorded under key-decisions above. No Tier 2 decision came up and there were no checkpoints.

## Known Stubs

| File | What | Resolved by |
|---|---|---|
| ui/detail/RecordingDetail.kt | metadata lacks the UI-SPEC "· verified {date}" suffix (LibraryRow has no verifiedAt yet) | open (WINDOWS stub) |
| ui/shell/AdaptiveShell.kt | playback speed is not persisted (PrefKey.PLAYBACK_SPEED unused) | 02-13 LibraryPrefs |
| ui/shell/AdaptiveShell.kt | Filters and empty-state Connect Plaud acts are null, so their buttons are hidden | 02-13 / 02-20 |
| app/SettingsController.kt | Plaud account connect/reconnect/disconnect are no-op defaults; the account row reads NOT_CONNECTED until PlaudTokenManager first reads the grant | 02-20 |
| ui/library/LibraryScreen.kt | sync strip shows only Syncing… / Synced …; folder names and the drawer are absent | 02-10 / 02-13 |

None of these block the plan goal (wake → sync → download → list → play on the JVM, adaptive at all three widths). WINDOWS entries 6 to 9 were appended: the CI unrun-verify, the interface deviation and two stubs.

## Threat Flags

None. No new network endpoint, auth path or trust-boundary schema. Row models carry title, times, state and ids only (T-02-08-1); the full-graph sentinel sweep is 02-20's.

## Self-Check: PASSED

- All 17 created files exist on disk.
- Commits 44cdc1e, 1b77178 and 1e2f043 are present in `git log`.
- The commit count is 3, measured with `git rev-list --count 27d9be7..HEAD`.
