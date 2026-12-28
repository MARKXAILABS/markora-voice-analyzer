---
phase: 02-vault-and-import
plan: 20
subsystem: app-account-privacy
status: complete
tags: [plaud-oauth, auth-loss, alerts, fact-lines, app-entry, privacy-sweep, evidence-helpers, confirm-dialog, focus]

requires:
  - phase: 02-vault-and-import (02-03)
    provides: PlaudOAuth.connect, PlaudTokenManager (state, disconnect, invalid_grant → NeedsReconnect)
  - phase: 02-vault-and-import (02-07)
    provides: SettingsScreen with the "Disconnect Plaud?" dialog, SettingsActions, Sentinels, PrivacyLogTest
  - phase: 02-vault-and-import (02-08)
    provides: AppGraph, LibraryController, SettingsController with every C-13 dependency, JvmTestPlatform
provides:
  - "SettingsController.connectPlaud/reconnectPlaud (PlaudOAuth.connect, single-flight) and disconnectPlaud (PlaudTokenManager.disconnect, no DAO or vault call), wired into SettingsActions"
  - "Auth-loss alerting: NeedsReconnect → LibraryController NEEDS_RECONNECT alert + AlertNotifier.notify; leaving it → clearAlert + AlertNotifier.clear"
  - "Plaud account row state: Connected · Region <region> / Plaud not connected / Plaud sign-in expired (region from source_account via SourceAccountDao.observeActiveByKind)"
  - "LibraryController.raiseAlert/clearAlert (internal) merged ahead of the derived alerts; internal plaudRegion StateFlow"
  - "LibraryController.play writes FACT PLAY started: source=<SourceKind> ext=<ext> once per load, at the first PLAYING with position > 0"
  - "AppLog.fact(name, value) → FACT <name>: <value>"
  - "App(consentAccepted, onAccept, content) inside AppTheme; both hosts pass their heading + status Column as the slot"
  - "tools/evidence-block.sh, tools/secret-shape-count.sh, tools/test_evidence_tools.py; CI secrets-job step 'evidence helpers self-test'"
  - "AppTheme.ConfirmDialog: the one destructive-confirm dialog, initial focus on the safe button (WINDOWS #5)"
affects: [02-10, 02-11, 02-12, 02-13, 02-15, 02-16, 02-18]

actuals:
  tokens: 17315
  tasks: 3
  commits: 5
plan_head_before: aba1c6cc56fff52d1157ad2404f5cf5a499be783

tech-stack:
  added:
    - "androidApp compiles against compose foundation + material3 (libs.compose.foundation, libs.material3): already in :shared's runtime closure, so the shipped classpath is unchanged (licensee tasks stayed UP-TO-DATE in the full check)"
  patterns:
    - "Controller state that holds user data overrides toString (RecordingRowModel, ImportNotice, RefusedFile print title/name as ****), like Secret and ImportSource already did"
    - "Destructive confirms go through AppTheme.ConfirmDialog only; ConfirmDialogFocusTest pins the AlertDialog census"
    - "Evidence gates read tool-captured blocks via tools/evidence-block.sh and secret counts via tools/secret-shape-count.sh, never typed verdicts"

key-files:
  created:
    - tools/evidence-block.sh
    - tools/secret-shape-count.sh
    - tools/test_evidence_tools.py
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/ConfirmDialogFocusTest.kt
  modified:
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/SettingsController.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/LibraryController.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/core/AppLog.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/SourceAccountDao.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/App.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/AppTheme.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/settings/SettingsScreen.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/RecordingRow.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/LibraryScreen.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/app/AppGraphE2ETest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ConsentScreenTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/privacy/PrivacyLogTest.kt
    - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/Main.kt
    - androidApp/src/main/kotlin/com/markxailabs/markora/MainActivity.kt
    - androidApp/build.gradle.kts
    - .github/workflows/ci.yml

key-decisions:
  - "SettingsController takes plaudAuth as PlaudTokenManager (the production PlaudAuth) instead of the PlaudAuth interface: disconnect exists only on the manager, and AppGraph (the only caller) already passed it. Same position and name as C-13, narrower type; no runtime cast"
  - "Auth-loss alerting acts on transitions only (entering / leaving NeedsReconnect), so startup never posts a spurious clear and a second NeedsReconnect emission never re-notifies"
  - "A disconnect while NeedsReconnect also clears the alert: the user chose to disconnect, the row reads 'Plaud not connected' and the 'sign-in expired' banner no longer applies"
  - "The PLAY started watcher starts after load() returns and collects player.state until PLAYING with position > 0; a new play() cancels the previous watcher. Real engines reset their state on load, so a stale PLAYING from the last item cannot fire it"
  - "The host slot keeps the status line at bodyMedium (the plan's snippet had a bare Text(status), which is bodyLarge), so each host looks as it did before"
  - "Region on the account row comes from a new SourceAccountDao Flow query (same SQL as activeByKind, no schema change), exposed through LibraryController because SettingsController's C-13 constructor has no DB"
  - "evidence-block.sh closes a fence only on a ``` line directly followed by exit=<n>, so an output line that is itself ``` or '### <claim>' stays output and can never make the reader fall back to an older (stale) block"
  - "secret-shape-count.sh finds unreadable files by count shortfall (grep -c -H prints one line per readable file) and drops grep's stderr, which names files"

patterns-established:
  - "FACT lines come only from AppLog.fact (02-10 emitters and the hosts' WINDOW lines call it)"

requirements-completed: []  # SYNC-01/SET-01 advanced, not complete: real-account sync (02-11/02-12/02-16) and the Keychain/Keystore SecretStores (02-11/02-12) are still to come

duration: 14min
completed: 2026-12-05
---

# Phase 2 Plan 20: Plaud account actions, auth loss that is never silent, the PLAY fact, App(content), full-graph privacy sweep and evidence helpers Summary

**Settings now connects and disconnects Plaud through the real OAuth and token manager. An `invalid_grant` raises a lasting NEEDS_RECONNECT alert and a notifier call, and a reconnect clears both. Disconnect keeps every recording, blob row and vault file byte for byte. Playback writes `FACT PLAY started`. The shared `App` takes a content slot inside AppTheme. A full-graph sentinel sweep runs over logs, state strings, DB, prefs and data files. Two evidence helpers are tested in the CI secrets job. Every confirm dialog now opens with focus on its safe button.**

## Performance

- **Duration:** about 14 min (2026-12-05T17:37:41Z → 2026-12-05T17:52Z)
- **Tasks:** 3 of 3, plus the WINDOWS #5 fix the orchestrator assigned
- **Files:** 20 changed (896 insertions, 73 deletions)

## Accomplishments

- **Auth loss end to end (tracer):** `authLossIsVisible` runs the real `PlaudTokenManager` behind `AppGraph`. The access token runs out, FakePlaud refuses the refresh (`invalid_grant`, exactly one `/token` call), and `library.alerts` then holds `AppAlert(NEEDS_RECONNECT, null)`. The notifier sees exactly one `notify:NEEDS_RECONNECT:null`. The waiting download job is `WAITING_REMOTE` / `AUTH`, the row reads WAITING_FOR_PLAUD, the account row reads NEEDS_RECONNECT, and both recording rows are unchanged. `settings.connectPlaud()` through FakeAuthBrowser then clears the alert, posts `clear:NEEDS_RECONNECT`, makes no second notify, and the row reads CONNECTED.
- **Disconnect keeps data:** `disconnectKeepsRecordings` checks one `/revoke`, PLAUD_GRANT Missing and state Disconnected. The recording entity, the audio_blob entity, the vault file bytes and their SHA-256 are all equal to before, and the row still reads Safe.
- **PLAY fact:** `playFactEmitted` emits nothing at position 0, then exactly `FACT PLAY started: source=PLAUD ext=ogg` at 250 ms with no repeat at 500 ms. A second load writes exactly one more.
- **App(content):** the status parameter and the built-in heading are gone. `AppTheme` replaces bare `MaterialTheme`, and both hosts pass the old heading and status as their slot.
- **fullGraphSweep:** connect → sync → a download whose first S3 GET is a 403 → import of `SENTINEL_NAME` → key save and test with `SENTINEL_KEY` → disconnect. It checks every sentinel, plus the import's name stem and FakePlaud's `code_SENTINEL` codes, against log lines, throwables, every LibraryController/SettingsController state `toString()` and the import notices. The DB bytes are checked too, with the title and import title allowed (the control asserts the title is present). So are `prefs.properties` and every other file under `dataDir` and `noBackupDir`, except vault audio and the DB.
- **Evidence helpers:** all nine C-01 cases print `ok`, plus `count_unreadable`, under both `bash` and macOS `/bin/bash` 3.2. The CI secrets job runs `python3 -I tools/test_evidence_tools.py`.
- **WINDOWS #5 fixed** in the shared layer (see Deviations 3).

## Task Commits

1. **Task 1: auth loss, disconnect, PLAY fact** — `66a2853` (feat)
2. **Task 2: App(content) and host call sites** — `b8cbbef` (feat; RED was a compile failure of the new ConsentScreenTest against the old `App`)
3. **Source fix the sweep found** — `6f5a65f` (fix)
4. **Task 3: fullGraphSweep, evidence helpers, CI step** — `6f66e81` (feat)
5. **WINDOWS #5: confirm dialogs focus the safe button** — `66d6a9e` (fix; RED: safe button `Focused = 'false'`, census found 3 AlertDialogs in SettingsScreen)

**Plan metadata:** the docs commit that follows this SUMMARY.

## Verification (re-run in this session)

| Command | Result |
|---|---|
| Task 1 `<verify>` (verbatim) | exit 0; AppGraphE2ETest 7/7 (wakeToPlay, authLossIsVisible, disconnectKeepsRecordings, playFactEmitted, concurrentWakesCoalesce, wakeWithoutGrantNeverCallsPlaud, prefsKeepTheDeviceId) |
| Task 2 `<verify>` (verbatim) | exit 0; ConsentScreenTest 3/3; desktop and Android unit suites green; `androidApp-debug.apk` built |
| Task 3 `<verify>` (verbatim) | exit 0; 9 helper `ok` lines (+ count_unreadable); secrets job holds the step; PrivacyLogTest 4/4 incl. fullGraphSweep; `PRIVACY-SCAN hits=0` |
| `scripts/gw :shared:jvmTest --tests '*ConfirmDialogFocusTest*' --tests '*SettingsUiTest*' --tests '*AppThemeTest*'` | 2/2, 10/10, 7/7 |
| `scripts/gw check :androidApp:assembleDebug` (full, once, before SUMMARY) | BUILD SUCCESSFUL, EXIT=0. Result XML totals: shared jvmTest 197 tests 0 failures; desktopApp jvmTest 51 / 0; androidApp testDebugUnitTest 22 / 0. lintDebug ran; licensee UP-TO-DATE |
| `bash scripts/privacy-scan.sh` (before the final commit) | `PRIVACY-SCAN hits=0 revs=202` |
| CI full lane on a head containing this plan (`done_requires_ci_gate: true`, hub files App.kt + ci.yml) | **pending CI**: the orchestrator pushes after this return; the 02-18 phase-PR run is the gate of record |

## Deviations from Plan

### Auto-fixed Issues

**1. [Rule 1 - Bug] Library state strings carried the recording title and import file names**
- **Found during:** Task 3 (fullGraphSweep RED: `RecordingRowModel(… title=TITLE_SENTINEL_7b …)` and the import stem `NAME_SENTINEL_e2` in `LibraryController.rows`)
- **Issue:** data-class `toString` of `RecordingRowModel`, `ImportNotice` and `RefusedFile` printed user data (T-12: state strings reach logs and crash reports)
- **Fix:** each overrides `toString` and prints those fields as `****`; equality and copy are unchanged. A source fix in its own commit; the test was not changed to pass
- **Files modified:** `ui/library/RecordingRow.kt`, `ui/library/LibraryScreen.kt`
- **Commit:** `6f5a65f`

**2. [Rule 3 - Blocking] androidApp could not compile the host content slot**
- **Found during:** Task 2 (`Unresolved reference 'foundation'`, `'MaterialTheme'`, `'Text'` in MainActivity.kt)
- **Issue:** `:shared` exposes material3 as `implementation`, so `:androidApp` had no compose foundation or material3 on its compile classpath
- **Fix:** `implementation(libs.compose.foundation)` and `implementation(libs.material3)` in `androidApp/build.gradle.kts`. Both were already in the runtime closure; licensee stayed UP-TO-DATE in the full check
- **Commit:** `b8cbbef`

**3. [Orchestrator-assigned, WINDOWS #5] Confirm dialogs did not focus the safe button**
- **Census:** the main code holds 3 `AlertDialog(` calls before the fix (2 destructive confirms, Remove key and Disconnect Plaud, plus the key-entry dialog in SettingsScreen) and 1 in LibraryScreen (refused-files list, one button). The confirms are the 2 destructive ones in the UI-SPEC table; Disconnect Drive arrives with 02-15
- **Fix:** `AppTheme.ConfirmDialog`. Its dismiss (safe) button requests focus when it appears, Esc or an outside tap is the safe act, and the confirm keeps `error` ink. Both confirms route through it
- **Proof:** `ConfirmDialogFocusTest.everyConfirmDialogFocusesItsSafeButton` opens each confirm and asserts the safe button is focused and the destructive one is not. `censusOfConfirmDialogs` pins the AlertDialog map {AppTheme 1, SettingsScreen 1, LibraryScreen 1} and requires ConfirmDialog call sites (2) to equal the focus-checked cases (2), so a new confirm without a focus check fails
- **Scope note:** focus is proven through semantics (`Focused = true`). The visible focus indication on `QuietTextButton` is M3 TextButton's own focus state layer (unchanged, not re-rendered here)
- **Ledger:** `gsd-tools windows fixed 5` → status fixed
- **Commit:** `66d6a9e`

**4. [Rule 2 - Missing critical] Connect and disconnect never throw into the app scope**
- `connectPlaud`/`disconnectPlaud` catch non-cancellation exceptions and log only the class name (`settings.plaud connect=…`). An escaped exception in the app scope would crash Android. A second Connect tap while a sign-in is open does nothing (single-flight Job)
- **Commit:** `66a2853`

### Narrower than written

- **SettingsController `plaudAuth: PlaudTokenManager`** (C-13 lists `plaudAuth`). See key-decisions.
- **Account row without a masked e-mail:** C-06 `get_current_user` returns `id` and `region` only, so there is no e-mail to mask. The row shows "Connected · Region ap-southeast-1". Recorded as WINDOWS #10 (deviation, open).

## Known Stubs

None added. Two open windows were left alone because they are outside this plan:
- **#9:** AdaptiveShell still hides the library empty-state Connect/Reconnect acts. `SettingsController.connectPlaud` now exists to wire them, but showing "Connect Plaud" correctly needs the 02-10/02-13 empty-state kinds (PLAUD_EMPTY vs NO_RECORDINGS by auth state).
- **#3, #7, #8:** belong to 02-07 and 02-08 and are untouched.

The NEEDS_RECONNECT alert is in `library.alerts`, but no banner composable renders alerts yet (02-10/02-13 own the banner row). The out-of-app channel (AlertNotifier) does fire.

## Threat Flags

None. No new endpoint, auth path or trust-boundary schema. `observeActiveByKind` is a read-only Flow over an existing table.

## Issues Encountered

None beyond the deviations above.

## Requirements

SYNC-01 and SET-01 are left **Pending** in REQUIREMENTS.md on purpose. `requirements.mark-complete` flipped both, and the flip was reverted before commit. SYNC-01 needs the real-account connect + sync on both devices (02-11, 02-12, 02-16). SET-01 needs the macOS Keychain and Android Keystore SecretStores (02-11, 02-12). This plan adds the account acts and the test-side proofs only.

## Next Phase Readiness

- 02-10 can call `AppLog.fact` for the O-2/O-5/PAGE/FOLDER lines and merge sync alerts next to `raiseAlert`.
- 02-11/02-12 replace the host slot with `AdaptiveShell(graph.library, graph.settings, graph.platform::newPlayer)`. They capture FACT lines from the host sink and parse evidence with `tools/evidence-block.sh` and `tools/secret-shape-count.sh`.
- 02-15 adds "Disconnect Google Drive?" through `ConfirmDialog` and must extend `ConfirmDialogFocusTest.confirms` (the census fails otherwise).

## Self-Check: PASSED

- Files: tools/evidence-block.sh (100755), tools/secret-shape-count.sh (100755), tools/test_evidence_tools.py, ConfirmDialogFocusTest.kt: FOUND
- Commits 66a2853, b8cbbef, 6f5a65f, 6f66e81, 66d6a9e: FOUND in `git log`
- `git rev-list --count aba1c6c..HEAD` = 5 (before this SUMMARY's docs commit)
