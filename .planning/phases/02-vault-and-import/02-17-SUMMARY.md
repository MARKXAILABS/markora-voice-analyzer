---
phase: 02-vault-and-import
plan: 17
subsystem: drive
status: complete
tags: [drive, inbox, ledger, picker, watched-folder, fallback, authorizationclient, settings, d-09, d-18, d-19, d-28, sync-04]
requires:
  - 02-14 (Android SAF import, the shared Importer and its refusal copy)
  - 02-15 (DriveAuth, LoopbackDriveAuth, DriveClient, the Settings Drive row, the D-18 spike result DRIVE-BUILD: FALLBACK)
provides:
  - importer/ImportOrigin (Local, Drive(fileId, md5, sizeBytes)) and ImportSource.origin (C-11)
  - drive/DriveInbox (importFiles = the C-14 ledger algorithm; FALLBACK callers importPicked, retryPending, scanLocalFolder)
  - DriveInboxDao byId / upsertSeen / setState / observeCounts / pendingDriveIds; DriveInboxState, DriveInboxCounts
  - DriveClient.openMedia (streamed media inside the response scope)
  - AppGraph.driveInbox and the FALLBACK wake step (watched-folder scan, then a retry of unsettled picks while Drive is connected)
  - Settings "Import from Drive" (both platforms, while connected), Mac "Watched folder: {name}" + "Choose watched folder…", and "Files are only read. Nothing in your Drive is changed."
  - LocalPrefs WATCHED_FOLDER_PATH; PlatformServices.folderChooser; the Mac folder-mode FileDialog; the Mac File menu "Open Inbox Folder"
  - drive/AndroidDriveAuth over Play services AuthorizationClient (driveStateFor, pickedIds, revokeAccess); AndroidPlatform.driveAuth; play-services-auth and its Licensee allowUrl
affects: [02-18, phase-5-backup, phase-8-identity]
actuals:
  tokens: 22148   # chars/4 over the lines the five 02-17 code/test commits and the PARTIAL add (88,595 chars); the 22 files they touch hold 275,949 chars (68,987 tokens) in full
  tasks: 3
  commits: 6      # plan-scoped, measured: git log aadf054..HEAD | grep -c '(02-17)' (before this SUMMARY commit)
plan_head_before: aadf054f46cb40c2f2c50fa6d74c9dfc59bfbc8d
# The raw instrument `git rev-list --count aadf054..HEAD` reads 21 at SUMMARY time: it also counts the 02-15, 02-18
# and phase-level commits made on the same branch between the PARTIAL and this continuation. The plan's own commits are the 6 above.
tech-stack:
  added: [play-services-auth 22.0.0 (androidApp, catalog pin unchanged)]
  patterns:
    - "One ledger (drive_inbox_item) for every Drive and watched-folder source; 'processed' never leaves the device; keys are Drive ids or local:<sha256(relativePath|size|mtimeMs)>"
    - "A source that is never listed again (a Picker pick) is retried from the ledger on wake, so a network failure cannot strand it"
    - "Host-only dialogs reach shared controllers through a nullable PlatformServices member (folderChooser); tests inject a value"
key-files:
  created:
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/drive/DriveInbox.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/drive/DriveInboxTest.kt
    - androidApp/src/main/kotlin/com/markxailabs/markora/drive/AndroidDriveAuth.kt
    - androidApp/src/test/kotlin/com/markxailabs/markora/drive/AndroidDriveAuthTest.kt
  modified:
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/importer/Importer.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/DriveInboxDao.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/drive/DriveClient.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/AppGraph.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/LocalPrefs.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/PlatformServices.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/SettingsController.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/settings/SettingsScreen.kt
    - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/DesktopPlatform.kt
    - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/Main.kt
    - androidApp/build.gradle.kts
    - androidApp/src/main/kotlin/com/markxailabs/markora/AndroidPlatform.kt
    - androidApp/src/main/kotlin/com/markxailabs/markora/MainActivity.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/fakes/FakeDrive.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/fakes/JvmTestPlatform.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/SettingsUiTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/app/AppGraphE2ETest.kt
    - .planning/phases/02-vault-and-import/02-CONTRACTS.md
key-decisions:
  - "DRIVE-BUILD: FALLBACK built and nothing else: no inbox-folder scan, no picked-folder scan, no folder create call from the inbox (O-1 untouched)"
  - "Picked Drive files left NEW/FETCHING/NEEDS_ATTENTION are retried from the ledger on every wake while Drive is connected (Rule 2: a pick is never listed again)"
  - "The Mac watched folder works without the Drive grant, so Settings offers it on the Mac in every Drive state, including a build with no client id"
  - "Import from Drive is offered only while Drive is Connected (the Picker runs inside the grant)"
requirements-completed: []  # The plan lists SYNC-04; it stays Pending because 02-11, 02-12 and 02-18 (open) also list it.
coverage:
  - id: D1
    description: "A Drive file id reaches the vault through the shared importer with Drive's md5Checksum checked; mismatch quarantines and the ledger reads REJECTED MD5_MISMATCH"
    requirement: SYNC-04
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/drive/DriveInboxTest.kt#importOneId,md5Mismatch,noReimport,md5ChangedRetries,googleNativeSkipped,sameAudioAsImport,networkErrorNeedsAttention,onlyGetsAndOneCreate,noNamesInLogs"
        status: pass
  - id: D2
    description: "FALLBACK: Import from Drive (Picker) and the Mac watched Drive-for-desktop folder land in the vault through the ledger"
    requirement: SYNC-04
    verification:
      - kind: unit
        ref: "DriveInboxTest#pickerImport,watchedLocalFolder"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/AppGraphE2ETest.kt#driveFallbackWiring"
        status: pass
  - id: D3
    description: "Settings shows the FALLBACK inbox line and the read-only promise on the Mac and Android"
    verification:
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/SettingsUiTest.kt#driveInboxLine"
        status: pass
  - id: D4
    description: "Android authorizes drive.file through AuthorizationClient and stores no Google token"
    verification:
      - kind: unit
        ref: "androidApp/src/test/kotlin/com/markxailabs/markora/drive/AndroidDriveAuthTest.kt#grantedConnected,scopeUnticked,needsResolution,pickedIdsParsed"
        status: pass
      - kind: manual_procedural
        ref: "02-18 Task 2 on the Fold (connect, Picker, bearer, disconnect against real Play services)"
        status: unknown
  - id: D5
    description: "Mac folder dialog and File › Open Inbox Folder in a real window"
    verification:
      - kind: manual_procedural
        ref: "WINDOWS #32 (operator run on the Mac)"
        status: unknown
duration: "Tasks 1 and 3: 2026-12-06 02:04–02:22 +0530 (first session); Task 2 and this SUMMARY: ~03:15–03:40 +0530 (continuation)"
completed: 2026-12-06
---

# Phase 2 Plan 17: Drive inbox Summary

**What was built:** the shared Drive ledger that brings a Drive file into the vault through the importer, with Drive's MD5 checked by the vault. The D-18 spike's FALLBACK variant is wired to it: "Import from Drive" through the Google Picker on both platforms, a retry of unsettled picks on every wake, and on the Mac a watched Drive-for-desktop folder scanned on every wake. Android's Drive grant goes through Play services AuthorizationClient and no Google token is stored.

## DRIVE-BUILD outcome that was built

`evidence/raw/drive-spike.md` (re-read in this session) has `SPIKE-D18 a: NOT-VISIBLE`, `b: NOT-VISIBLE` and `c: READABLE`, and its one build line reads `DRIVE-BUILD: FALLBACK`. Only FALLBACK was built.
- No `<APP_NAME> Inbox` scan, no picked-folder scan, and no `LocalPrefs driveInboxFolderId`.
- The inbox never calls `findOrCreateAppFolder`.
- O-1 (the inbox-folder wording) is still parked with the operator and nothing here depends on it.

## Accomplishments

- **Task 1 (tracer, `c5c3ac6`).**
  - Added `ImportOrigin` and `ImportSource.origin` (C-11). A Drive origin passes `Expectation(etag = md5Checksum, expectedSize = size, source = DRIVE)` and writes `sourceKind = DRIVE`, `sourceKey = fileId` and id `drive:<fileId>`.
  - Added the `DriveInboxDao` ledger verbs and `DriveInbox.importFiles` (the C-14 algorithm), plus `DriveClient.openMedia` and `AppGraph.driveInbox`.
  - On a vault reject, a Drive file's staged copy is quarantined.
- **Task 3 (`ca2caee` RED, `f6379f8` GREEN).**
  - `AndroidDriveAuth` asks for drive.file only and handles `restore`, `connect`, `bearer`, `disconnect` (with `revokeAccess`) and `pick` (the native Picker).
  - The pure functions `driveStateFor` and `pickedIds` carry the unit tests.
  - MainActivity resolves through `DriveResolutionHost`. `AndroidPlatform.driveAuth` is set.
  - Added `play-services-auth` and the Licensee `allowUrl`.
- **Task 2 (`96db69a` RED, `e9567e8` GREEN), FALLBACK only.**
  - `DriveInbox.importPicked(auth)` calls `pick(allowMultiple = true, allowFolders = false, PICKER_AUDIO_TYPES)`, then `getMeta` for each id, then `importFiles`.
  - `DriveInbox.retryPending()` uses `DriveInboxDao.pendingDriveIds()` (Drive rows in NEW, FETCHING or NEEDS_ATTENTION; `local:` keys are excluded).
  - `DriveInbox.scanLocalFolder(dir)` follows the C-14 FALLBACK rules:
    - the ledger key is `local:<sha256(relativePath|size|mtimeMs)>`;
    - a file modified in the last 60 s waits;
    - links are not followed;
    - the import uses `ImportOrigin.Local`;
    - the source is only read, never moved.
  - `AppGraph.wake` runs `runDriveInbox` after sync and the downloads. It scans the watched folder if one is set, then retries unsettled picks while DriveAuth is Connected. Errors are logged and never fail the wake.
  - `SettingsController.importFromDrive` (single-flight) and `chooseWatchedFolder` run the host chooser, save the folder in LocalPrefs, update the row's folder name and wake with `IMPORT`.
  - Settings shows these lines, all from UI-SPEC line 286:
    - "Import from Drive" `QuietButton` (only while Connected);
    - on the Mac, "Watched folder: {name}" and "Choose watched folder…";
    - "Files are only read. Nothing in your Drive is changed." (always).
  - On the Mac, `DesktopPlatform.folderChooser` opens the native FileDialog in folder mode. The File menu shows "Open Inbox Folder" once a folder exists, and it opens that folder in Finder.
  - The new LocalPrefs key `WATCHED_FOLDER_PATH` and `PlatformServices.folderChooser` are recorded in C-02 in the GREEN commit.
- **Verifier gap closed** ("DriveInbox is built and tested but nothing calls it", 02-VERIFICATION.md).
  - `AppGraphE2ETest.driveFallbackWiring` renders the real `SettingsScreen` on `graph.settings` and uses the real graph.
  - Tapping "Import from Drive" runs the Picker against FakeDrive and leaves a ledger row reading IMPORTED and a DRIVE recording holding the expected SHA-256.
  - Tapping "Choose watched folder…" saves the injected folder to LocalPrefs. The wake then imports a settled file from it as `file:<sha>`.

## Verification (every command run in this session; counts from JUnit XML)

| Gate | Result |
|---|---|
| RED proof, Task 2: `scripts/gw :shared:compileTestKotlinJvm` before the GREEN code existed | failed with `Unresolved reference 'importPicked'`, `'retryPending'`, `'scanLocalFolder'`, `'WatchedFolderRow'`, `'watchedFolder'`; `'folderChooser' overrides nothing` |
| **Task 2 `<verify>` exactly as written** (extracted verbatim to `scratchpad/t2-gate.sh`) | exit 0; no `FAIL:`/`MISSING:` lines. `:shared:jvmTest` (executed, not cached) 324 tests, 0 failures, 0 errors, 0 skipped; `:desktopApp:jvmTest` 65, 0 failures. Variant cases `pickerImport[jvm]`, `watchedLocalFolder[jvm]` and `driveInboxLine[jvm]` are present |
| Task 1 `<verify>` as written, re-run (not taken from the PARTIAL) | exit 0. `:shared:jvmTest` executed with filters: DriveInboxTest 11/11 (the 9 Task-1 cases plus the 2 FALLBACK cases), ImporterTest 9/9, DriveClientTest 8/8 (XML timestamps 2026-12-05T22:02Z) |
| Task 3 `<verify>` as written, re-run | exit 0. assembleDebug and testDebugUnitTest UP-TO-DATE on the inputs the full check had just executed; licenseeAndroidDebug passed; the no-token grep is clean. AndroidDriveAuthTest 4/4 (XML 22:00:30Z) |
| `scripts/gw check :androidApp:assembleDebug` (full) | exit 0. shared jvmTest 324/0 failures; desktopApp jvmTest 65/0; Android testDebugUnitTest 37/0; `no-delete: ok (4 allowed hits, 0 pending)`; appNameScan and licenceHeaderScan ran |
| Python self-tests | `scripts/test_privacy_scan.py`, `scripts/test_run_sdk_spike.py`, `scripts/test_licence_header_scan.py`, `scripts/test_ignore_rules.py`, `tools/test_evidence_tools.py`, `scripts/test_no_delete_scan.py`, `tools/stt-eval/test_fetch.py`, `tools/plaud-probe/test_probe.py`: all exit 0 |
| `bash scripts/privacy-scan.sh` | `PRIVACY-SCAN hits=0 revs=265` |
| Pre-commit hooks on both Task 2 commits | detect-secrets, hardcoded-secrets, large-file and no-audio passed |

**Mutation proofs for Task 2.** Each source was restored from a byte copy, and `cmp` confirmed the restore.
- **Run A**, with three mutations at once:
  - the 60 s settle check removed;
  - `retryPending` returning zero;
  - `onImportFromDrive = {}` in the controller.

  Result: `pickerImport`, `watchedLocalFolder` and `driveFallbackWiring` failed, 3 of 21. Each mutation is caught by its own test.
- **Run B**, with the wake's `runDriveInbox` call removed: `driveFallbackWiring` failed with "timed out waiting for: the watched file imported on the wake".

**Mutation proofs for Tasks 1 and 3** were taken in the first session and are recorded in 02-17-PARTIAL.md. They were not re-run here.
- Drive MD5 dropped: 3 of 9 failed.
- Ledger skip disabled: noReimport failed.
- `allowUrl` removed: Licensee rejected Play services.
- `hasResolution` ignored: needsResolution failed.

**Not proven here:**
- **CI on a head containing Task 2.** The plan has `done_requires_ci_gate: true` (hub file `androidApp/build.gradle.kts`). Tasks 1 and 3 already went through CI (window #24, fixed). Task 2 is **pending CI**, window #31, and the orchestrator pushes.
- **Real Play services on the Fold** (02-18 Task 2).
- **The Mac folder dialog and the Finder menu item in a real window** (window #32).

## Task Commits

| Task | Commit | Subject |
|---|---|---|
| 1 | `c5c3ac6` | feat(02-17): Drive inbox tracer: file id -> ledger -> importer with Drive MD5 -> vault row |
| 3 RED | `ca2caee` | test(02-17): AndroidDriveAuth pure mapping and Picker ids (RED) |
| 3 GREEN | `f6379f8` | feat(02-17): Android DriveAuth over Play services AuthorizationClient (GREEN) |
| — | `5f35af7` | docs(02-17): PARTIAL — Tasks 1 and 3 done, Task 2 waits on the 02-15 D-18 spike |
| 2 RED | `96db69a` | test(02-17): FALLBACK Drive inbox — Picker import, watched local folder, Settings line and graph wiring (RED) |
| 2 GREEN | `e9567e8` | feat(02-17): DRIVE-BUILD FALLBACK — Import from Drive, the Mac watched folder, Settings line and menu (GREEN) |

## Deviations from Plan

### Tasks 1 and 3 (from the first session; carried from 02-17-PARTIAL.md)

1. **[Rule 3] `DriveClient.openMedia(id) { input -> … }` instead of returning an `InputStream`.** Ktor streams a body only inside `execute { }`. Returning a bare stream would buffer up to 2 GiB or leak a coroutine. A non-2xx status throws `DriveError`, so the file goes to NEEDS_ATTENTION. ⚡ Council-selected (Tier 1).
2. **A Drive file whose bytes changed in Drive becomes its own recording**, under `file:<sha256>` with `sourceKind = DRIVE`. `drive:<fileId>` stays with the first version (D-09, the C-03 trigger). This is still open with the operator as window #26 and was not changed here.
3. **`ImportOutcome.Refused(reason, vaultReason = null)`** carries the vault reason, so the ledger can record `MD5_MISMATCH` without a new `RefuseReason` (a new reason would need new UI copy).
4. **A Drive origin quarantines its staged copy on a vault reject** (C-04). Local imports still discard theirs.
5. **DriveInbox rules beyond the plan text:**
   - a listed size over 2 GiB is REJECTED `TOO_LARGE` without a download;
   - any other `TOO_LARGE` (the disk refused the staging write) is NEEDS_ATTENTION;
   - `GRANT_LOST` is NEEDS_ATTENTION `NETWORK`;
   - other vault rejects are REJECTED with the vault reason;
   - folders are REJECTED `NOT_AUDIO`.
6. **`DriveInboxDao.get` was renamed to `byId`** (it had no callers). Added `resetIfChanged`, used by the transactional `upsertSeen`.
7. **[Rule 1] The Android Picker request adds `PICKER_OAUTH_TRIGGER = "true"` and `Prompt.CONSENT`.** Google's Android Picker guide requires both. The pinned 22.0.0 has every Picker parameter, `revokeAccess` and `clearToken` (checked with `javap`), so there is no SAF fallback and no catalog change.
8. **`revokeAccess` needs the `Account`,** which only the deprecated `toGoogleSignInAccount()` provides. That line carries `@Suppress("DEPRECATION")`.
9. **[Rule 2] Android `restore()`** does a silent authorize at Settings init. A pending resolution maps to NeedsReconnect only when the state was Connected.
10. **The `DriveResolutionHost` interface plus a static `deliver`,** so a recreated activity still completes the waiting call.
11. **Task 3's RED was produced by moving a drafted implementation out of the tree** and restoring it byte for byte for GREEN.
12. **Extra assertions:**
    - FETCHING is observed while the bytes are staged;
    - every DriveInboxTest checks it sent GETs plus at most one folder create;
    - `pickedIds` drops values that are not Drive-id shaped.
13. **Android's Settings Drive row now reads "Connect Google Drive".** Until the operator's Android OAuth client matches (it is reported created), a tap ends in `DriveAuthError("authorize-failed")`, which is logged as the status word only.

### Task 2 (this session)

14. **[Rule 2] `DriveInbox.retryPending` and `DriveInboxDao.pendingDriveIds`.**
    - With FALLBACK, a picked file is never listed again. A pick that hits a network error would sit in NEEDS_ATTENTION forever and nothing would ever retry it: a silent miss.
    - The wake now retries Drive rows in NEW, FETCHING or NEEDS_ATTENTION while DriveAuth is Connected.
    - The check is inside `pickerImport`, so the variant still adds exactly its two named cases.
15. **[Rule 2] A failed `getMeta` for a picked id writes a NEEDS_ATTENTION row** (`insertIgnore`, so an existing row is untouched). The retry then finds it, and the pick is not lost.
16. **[Rule 3] `PlatformServices.folderChooser`** (a nullable member, recorded in C-02) carries the Mac directory dialog to `SettingsController`, which runs in jvmCommon and cannot use AWT.
    - Files touched outside Task 2's `<files>` list: `PlatformServices.kt`, `DesktopPlatform.kt`, `DriveInboxDao.kt`, `JvmTestPlatform.kt` (new optional `driveAuth` and `chosenFolder`), and `AppGraphE2ETest.kt` (the wiring test).
17. **`scanLocalFolder` goes beyond the C-14 text in three ways:**
    - it skips hidden files and folders (Drive for desktop's `.tmp.drivedownload` staging, `.DS_Store`), so a half-written temp file or Finder metadata never becomes a REJECTED row on each change;
    - it passes over an unreadable subfolder instead of aborting the scan;
    - a missing folder (Drive for desktop not running) scans as empty.
18. **Where the inbox line shows:**
    - "Import from Drive" shows only while Connected, because the Picker needs the grant.
    - The Mac watched-folder lines show in every Drive state, including a build with no client id, because Drive for desktop needs no grant.
    - The read-only line always shows. This adds no copy beyond UI-SPEC line 286.
    - `SettingsUiState.watchedFolder` is null on a host without a chooser. The 02-15 `driveNotConfigured` test was not changed.
19. **The wake runs the Drive step after `jobRunner.runDue()`, not straight after sync.** Plaud downloads keep priority, and the step has its own `try`, so an error cannot stop the jobs.
20. **The Mac "Open Inbox Folder" opens the folder in Finder** (`Desktop.open`), where the plan said "reveals". If it fails, only the exception class is logged. There is no "stop watching" act, because UI-SPEC has no copy for one.
21. **The Picker MIME list is explicit (`PICKER_AUDIO_TYPES`).** It covers m4a, mp3, wav, ogg and opus, and the sniffer still decides what is audio (D-16).
22. **Extra test `AppGraphE2ETest.driveFallbackWiring`** (not in the plan's case list). It is the proof the orchestrator asked for, that the verifier's gap is closed by real wiring.

## Known Stubs

None in the code paths this plan built.

**Known gap: there is no import notice for Drive imports** (window #33).
- After "Import from Drive" or a watched-folder import, the user sees new rows appear but gets no batch snackbar.
- Refusals live only in the `drive_inbox_item` ledger and in logs that hold counts only. `DriveInboxDao.observeCounts` has no UI.
- A visible per-pick result needs UI-SPEC copy the operator has not approved.

## Threat Flags

None new. The watched folder is the plan's own trust boundary ("Drive for desktop folder → importer (FALLBACK)"):
- symlinks are not followed, and only regular files are read;
- names never reach a path or a log, and only the folder's last segment is shown;
- the sniffer decides what is audio.

The Drive traffic is still GET-only plus at most one folder create. `onlyGetsAndOneCreate` and every other DriveInboxTest check this, and the inbox itself issues no create.

## Windows ledger

- **#25 fixed** (Task 2 built, and its gate passed).
- **#24** was already fixed (CI ran on Tasks 1 and 3).
- **New:**
  - #31: CI pending on a head containing Task 2;
  - #32: the Mac folder dialog and the Finder menu item need one operator run;
  - #33: no import notice for Drive imports.
- **Still open, as instructed:**
  - #26: identity of a changed Drive file, parked with the operator;
  - #30: the consent screen is still in Testing, so refresh tokens expire after 7 days. The Settings copy is unaffected: a lapsed grant shows the existing "Google Drive access removed" / "Reconnect Google Drive" state from UI-SPEC.

## Next

- The orchestrator pushes; CI must go green on a head containing `e9567e8` before window #31 closes.
- 02-18 Task 2 proves Drive on the Fold.
- SYNC-04 stays Pending until 02-11, 02-12 and 02-18 close.

## Self-Check: PASSED

- Files: DriveInbox.kt, DriveInboxTest.kt, AndroidDriveAuth.kt, AndroidDriveAuthTest.kt all FOUND.
- Commits: c5c3ac6, ca2caee, f6379f8, 5f35af7, 96db69a, e9567e8 all FOUND (`git cat-file -e`).
- `bash scripts/privacy-scan.sh` re-run after writing this file: `PRIVACY-SCAN hits=0`.
