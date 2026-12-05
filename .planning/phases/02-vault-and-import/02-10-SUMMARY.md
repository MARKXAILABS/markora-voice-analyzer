---
phase: 02-vault-and-import
plan: 10
subsystem: sync
status: complete
tags: [sync, guards, mcp, folders, alerts, banners, sync-details, facts]
requires:
  - 02-08 (LibraryController, AdaptiveShell, LibraryScreen banner slot)
  - 02-20 (auth-loss notifier, SettingsController, AppLog.fact, confirm dialogs)
provides:
  - SyncGuards (zero / drop / two-miss / empty-unconfirmed / mismatch) applied in one write transaction
  - SyncOutcome + SyncFailure (INCOMPLETE with page), single-flight sync
  - AlertBanners (C-13 order, at most 2 then "{n} more alerts") wired to the library, NEEDS_RECONNECT included
  - SyncStrip and the Settings "Sync details" block, counts as DB queries (PlaudCounts)
  - PlaudSource.listFolders + Plaud folder mirror (D-23)
  - C-01 FACT producers: O-2 list_total, O-2 coverage, PAGE limit_accepted, FOLDER list_folder_shape, O-5 etag_plain_md5, O-5 range_status
affects: [02-11, 02-12, 02-13, 02-16]
tech-stack:
  added: []
  patterns:
    - "Guards decide on a known-set snapshot taken before listing; guard + markSeen/markMissed + sync_state write in ONE withWriteTransaction"
    - "Single-flight via AtomicReference<CompletableDeferred>: a concurrent wake joins the running sync"
    - "Banners are a pure function of (sync_state, last failure, counts, raised alerts); copy is fixed UI-SPEC text, never a raw error body"
    - "Bounded body read (cap + 1) plus declared Content-Length pre-check"
key-files:
  created:
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/sync/SyncGuards.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/alerts/AlertBanners.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/alerts/SyncStrip.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/sync/SyncGuardTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/sync/SyncReconcileTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/plaud/PlaudMcpClientTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/db/CountsDaoTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/SyncBannerUiTest.kt
  modified:
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/sync/SyncEngine.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/plaud/PlaudMcpClient.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/vault/DownloadJob.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/LibraryController.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/SettingsController.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/AppGraph.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/ui/shell/AdaptiveShell.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/plaud/PlaudSource.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/RecordingDao.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/FolderDao.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/SyncStateDao.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/app/Alerts.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/LibraryScreen.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/settings/SettingsScreen.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/fakes/FakePlaud.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/app/AppGraphE2ETest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/vault/DownloadJobTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/vault/VaultCrashTest.kt
requirements-completed: [SYNC-01, SYNC-05]
decisions:
  - "INCOMPLETE's page number is held in memory (SyncEngine.lastFailure); the frozen v1 schema has no column for it"
  - "DROP_ALERT's would-go count k is persisted in sync_state.lastListMetaJson.missing"
  - "sync_state.lastRemoteCount = Plaud's reported total when present, else items seen"
  - "AppAlert gained an optional secondary count (DROP: k of n; MISMATCH: seen vs total)"
  - "Folder mirror runs only after an applied list (OK/MISMATCH); a user's move (folderHlc set) always wins; a mirror failure is non-fatal and records lastErrorKind"
  - "FOLDER list_folder_shape is the FIRST item's field names exactly as C-01 says, so with no Plaud folders it names a file entry (file_id,type)"
  - "Sync strip keeps the UI-SPEC copy 'Synced {rel} · n recordings · s safe', not the plan's 'Last synced'"
metrics:
  duration: "26 min measured from the start file (23:31 to 23:57 IST); a lower bound, because the start file may have been rewritten when the session resumed"
  completed: 2026-12-05
  tasks: 3
  files: 26
coverage:
  shared_jvmTest: "231 tests, 0 failures"
  desktopApp_jvmTest: "51 tests, 0 failures"
  androidApp_testDebugUnitTest: "22 tests, 0 failures"
  ci: "pending CI"
actuals:
  tokens: 39189
  tasks: 3
  commits: 3
commits: 3
plan_head_before: fe2fb7ea8631c5102014bfd3705e6003b4534894
---

# Phase 02 Plan 10: Sync trust Summary

**A Plaud list that comes back empty, shrunken, short or broken now changes no row and raises a lasting banner that names the count and the next step. Every sync lists all pages, saves each page before asking for the next, and runs one at a time. The MCP client refuses every kind of API drift and any reply over 16 MiB, and Plaud's folders are mirrored without overriding the user's own moves.**

## What was built

| Task | Commit | Result |
|------|--------|--------|
| 1 (tracer): zero list changes nothing + lasting banner | 9292d33 | SyncGuards + transactional apply; AlertBanners wired into the library; the NEEDS_RECONNECT banner is proven through the real auth-loss notifier path |
| 2: full guard set, page reconcile, counts, strip, Sync details | 13e02d3 | DROP (max(3, ceil 20%)), two-miss, EMPTY_UNCONFIRMED, MISMATCH, INCOMPLETE, DIFFERENT_ACCOUNT; single-flight; PlaudCounts queries; SyncStrip; Settings Sync details; C-01 FACT producers |
| 3: MCP client hardening + folder mirror | 8869676 | SSE/session/protocol/drift/cap/tool-error cases; listFolders; Plaud folder mirror (non-fatal) |

## Handover items from the orchestrator

1. **The auth-loss banner is on screen.** `SyncBannerUiTest.authLossBannerFromNotifier` drives the real path: the AppGraph with a FakePlaud that returns 401, then the 02-20 notifier, then `LibraryController.alerts`, then AlertBanners. It asserts the NEEDS_RECONNECT copy and the "Reconnect Plaud" act. No state is hand-set.
2. **WINDOWS #9 is partly fixed and stays open.** AdaptiveShell now shows the empty-state "Connect Plaud" act when `AccountState.NOT_CONNECTED` (Reconnect goes to `settings::reconnectPlaud`). #9 also covers playback-speed persistence and Filters, which belong to 02-13. `windows fixed 9` was **not** run; 02-13 closes it.

## Verification (re-run this session)

| Command | Result |
|---------|--------|
| `scripts/gw :shared:jvmTest --tests '…PlaudMcpClientTest'` (×3 with `--rerun`) | 11/11, 0 failures each run |
| `scripts/gw :shared:jvmTest` | 231 tests, 0 failures. All 11 PlaudMcpClientTest names present; SyncGuardTest 8, SyncReconcileTest 6, SyncBannerUiTest 8, CountsDaoTest 1, AppGraphE2ETest 7, TracerE2ETest 3, PrivacyLogTest 4 |
| `scripts/gw check :androidApp:assembleDebug` | EXIT 0. 304 tests (shared 231, desktopApp 51, androidApp 22), 0 failures; lint reports written; debug APK built. Every result file postdates the Task 3 commit |
| `scripts/privacy-scan.sh` | hits=0 |
| `scripts/no-delete-scan.sh` | ok (9 allowed, 0 pending) |
| pre-commit (detect-secrets, gitleaks, large files, no-audio) | Passed on all three commits |
| CI (`./gradlew check :androidApp:assembleDebug` on the remote) | **pending CI**: the executor does not push |

### Mutation proofs (each restored afterwards; `cmp` confirmed byte-identical)

| Mutation | Caught by |
|----------|-----------|
| Zero guard returns Apply | zeroListChangesNothing, zeroBannerNamesCountAndAction |
| Drop limit `>` changed to `>=` | dropAtThreshold |
| Two-miss SQL at the first miss | twoMissRule, dropAtThreshold |
| Single-flight join removed | singleFlight |
| Only the last page saved | lateUploadOlderDate, restartAtPageOne, pageSavedBeforeNext |
| Different-account check disabled | differentAccount |
| `folderHlc IS NULL` dropped from setPlaudFolder | folderMirror ("a user's move always wins") |
| Body read unbounded (`readRemaining()`) | oversized (the producer drained 67,108,864 bytes) |

Not mutation-proven: the declared Content-Length pre-check alone (when removed, the bounded read still refuses the same reply, so it is defence in depth), and the banner-act truncation backstop in compactActionsStackUnderBody.

## Deviations from Plan

### Auto-fixed issues

**1. [Rule 1 - Bug, test] The oversized bound could not fail.**
- **Found during:** Task 3 mutation proof.
- **Issue:** with a 17 MiB stream and a "< cap + 2 MiB" bound, an unbounded reader also passed. Ktor's channels buffer about 3.5 MiB ahead of the reader (measured: a bounded client let the producer reach 20,250,624 bytes of a 40 MiB stream).
- **Fix:** the streamed case uses 64 MiB with a "< cap + 8 MiB" bound: bounded passes 3/3, unbounded fails at 64 MiB. The declared case keeps the plan's 17 MiB.
- **Files:** PlaudMcpClientTest.kt. **Commit:** 8869676.

**2. [Rule 3 - Blocking] AppGraphE2ETest.playFactEmitted captured the new C-01 sync and download facts.**
- **Fix:** the test clears the captured lines after the wake. The source follows the contract. **Commit:** 13e02d3.

**3. [Rule 3 - Blocking] SyncReconcileTest.factLines asserts the exact fact list.**
- **Fix:** the Task 3 FOLDER fact was added to it. That fact is a C-01 producer added by this same plan; with no Plaud folders the first list_folder item is a file, so its value is `file_id,type`. **Commit:** 8869676.

**4. [Rule 3] FakePlaud declared-oversize reply had no Content-Length header.**
- **Fix:** the header is now set explicitly, so the pre-check path is exercised. **Commit:** 8869676.

### Plan-shape deviations (recorded in .planning/WINDOWS.md)

- **#12** DIFFERENT_ACCOUNT banner copy has no masked e-mail. get_current_user has none; same root as #10.
- **#13** INCOMPLETE page is held in memory only (no schema column), so after a restart that banner waits for the next sync.
- **#14** The sync strip's Offline / 429 / Not-connected lines are not built.
- **#15** The "Show affected" act is not wired by any host until 02-13, so it stays hidden: unwired acts never render (unwiredActHidden).
- **#16** Sync details is always shown, not expandable.
- **#17** unrun-verify: the full CI lane has not run on a head containing 02-10.
- Files outside the plan's `files_modified` that the wiring needed: AdaptiveShell.kt, AppGraph.kt, Alerts.kt, AppGraphE2ETest.kt, and the PlaudSource test doubles in DownloadJobTest.kt and VaultCrashTest.kt (new `listFolders` member).
- `PlaudFolder` carries `fileIds` (the plan sketched `PlaudFolder(id, name)`), because the mirror needs folder membership.
- `knownPlaudIds` returns Plaud file ids (sourceKey) rather than recording ids, so the guards compare like with like.

## Known Stubs

| File | What | Resolved by |
|------|------|-------------|
| ui/alerts/SyncStrip.kt | Offline / 429 / Not-connected strip lines | WINDOWS #14 (follow-up) |
| ui/library/LibraryScreen.kt | "Show affected" act unwired by hosts | 02-13 (WINDOWS #15) |
| sync/SyncEngine.kt | INCOMPLETE page not persisted | WINDOWS #13 (needs a schema change, which is outside v1's freeze) |

None of these blocks the plan's goal. Every guard, banner and count in the must-haves is live and tested.

Ponytail ceilings, noted and not fixed: a folder deleted on Plaud's side keeps its PLAUD row (its recordings are unfiled). A transient empty `list_folder` reply unfiles mirrored recordings until the next sync. Folders are flat: a sub-folder's recordings are not attributed.

## Threat Flags

None. No new endpoint, auth path or trust boundary. `list_folder` is one of the four read-only PlaudTool names (proven by readOnlyEnum). Folder names are user content: they are never logged (folderMirror asserts no sentinel name or title reaches the log) and `PlaudFolder.toString` masks them.

## Self-Check: PASSED

- Created files exist: SyncGuards.kt, AlertBanners.kt, SyncStrip.kt, SyncGuardTest.kt, SyncReconcileTest.kt, PlaudMcpClientTest.kt, CountsDaoTest.kt, SyncBannerUiTest.kt.
- Commits exist: 9292d33, 13e02d3, 8869676 (`git rev-list --count fe2fb7e..HEAD` = 3 before this docs commit).
