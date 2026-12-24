---
phase: 02-vault-and-import
plan: 21
subsystem: sync / plaud
status: complete
gap_closure: true
tags: [plaud-mcp, reshape, folders, d-23, d-14, windows-35, windows-40]
requires: []
provides:
  - "SyncEngine without the folder step: sync writes no folder row and no recording folder"
  - "PlaudSource / PlaudMcpClient public API = account, listPage, resolveDownload"
  - "FakePlaud without folder or probe knobs"
affects: [02-22, 02-23, 02-24]
tech-stack:
  added: []
  patterns: ["legacy PLAUD folder rows are read-only data; sync never touches folders"]
key-files:
  created:
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/sync/SyncFoldersTest.kt
  modified:
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/sync/SyncEngine.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/plaud/PlaudSource.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/plaud/PlaudMcpClient.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/plaud/PlaudConstants.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/FolderDao.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/RecordingDao.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/LibraryController.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/fakes/FakePlaud.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/library/FolderOpsTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/plaud/PlaudMcpClientTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/sync/SyncReconcileTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/vault/DownloadJobTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/vault/VaultCrashTest.kt
decisions:
  - "Folder mirror retired (D-23 amendment, WINDOWS #40): Plaud recordings land Unfiled; legacy PLAUD rows and their filing are kept untouched and stay refused by rename/delete"
  - "WINDOWS #35 probe RETIRED, not kept bounded: the real calls' FACT PLAUD <tool> shape / redacted error_text lines are the lasting diagnosis"
metrics:
  duration: "~15min (start not timestamped; commits 10:50Z-10:55Z)"
  completed: 2026-12-06
actuals:
  tokens: 13900
  tasks: 3
  commits: 7
plan_head_before: 44186051f920af002c31dfe72147624e74802d2b
---

# Phase 2 Plan 21: Plaud folder mirror retired and WINDOWS #35 probe deleted Summary

Sync no longer calls `list_folder` or writes any folder, so a reshaped Plaud server without a folder tool cannot fail it or mis-file recordings. Legacy 02-10 PLAUD folder rows survive untouched. The dead folder API (source, client, fake, five DAO methods) and the WINDOWS #35 reshaped-server probe are deleted.

## Commits (in order)

| # | Hash | Subject |
|---|------|---------|
| 1 | 88f8f39 | test(02-21): RED — sync calls no folder tool, writes no folder, keeps legacy PLAUD rows (WINDOWS #40) |
| 2 | d00e963 | test(02-21): contract — folder mirror retired (D-23 amendment 2026-12-06) |
| 3 | 426b6b7 | feat(02-21): retire the Plaud folder mirror — sync writes no folder (D-23 amendment, WINDOWS #40) |
| 4 | 815841c | test(02-21): contract — readOnlyEnum: tools called are enum tools, never get_note/get_transcript; API without listFolders (D-14 amendment) |
| 5 | 292a4fb | refactor(02-21): delete the dead folder API (PlaudSource.listFolders, PlaudFolder, list_folder client and fake code, five mirror-only DAO methods) |
| 6 | d430687 | test(02-21): contract — WINDOWS #35 probe retired: no probe line, only get_current_user called on a server lacking the list tool |
| 7 | 2303998 | refactor(02-21): delete the WINDOWS #35 reshaped-server probe (shapes captured; real calls log shape and redacted error text) |

## RED evidence (from build/test-results XML)

**Task 1** (`SyncFoldersTest` at 88f8f39, 3 tests, 3 failures):
- `syncWritesNoFolder`: `AssertionError: a folder tool was called`
- `missingFolderToolIsNotAnError`: `the missing folder tool was recorded as an error expected null, but was:<TOOL_MISSING>`
- `legacyPlaudFolderKept`: `sync unfiled the recording from its legacy folder expected:<…> but was:<null>`
- At the contract commit d00e963, `SyncReconcileTest.factLines` was red too: the mirror still printed `FACT FOLDER`. It went green with 426b6b7.

**Task 2** (`readOnlyEnum` at 815841c): `expected:<[account, listPage, resolveDownload]> but was:<[account, resolveDownload, listPage, listFolders]>`

**Task 3** (`toolsListLoggedAndMissingToolGated` at d430687): the captured lines contained `FACT PLAUD probe list_files args={page=1,page_size=3}: …`, the three other argument sets and `FACT PLAUD probe id: from json`.

## Gates (each `<automated>` block run verbatim)

| Gate | Result | XML counts |
|------|--------|-----------|
| Task 1 | exit 0, BUILD SUCCESSFUL; `mirrorFolders` grep empty | SyncFoldersTest 3/0, FolderOpsTest 7/0, SyncReconcileTest 6/0, PlaudMcpClientTest 17/0 (tests/failures) |
| Task 1 tracer re-verify | same gate re-run green before any expansion | as above |
| Task 2 | exit 0; dead-API grep empty; no `DELETE FROM` in the db package | PlaudMcpClientTest 17/0, DownloadJobTest 12/0, VaultCrashTest 8/0, FolderOpsTest 7/0, SyncFoldersTest 3/0 |
| Task 3 | exit 0; probe grep empty; no `reshapedServerProbe*` case | PlaudMcpClientTest 15/0, PrivacyLogTest 4/0 |
| `scripts/gw check --rerun-tasks` | exit 0, BUILD SUCCESSFUL in 22s, 85 tasks executed; noDeleteScan `ok (4 allowed hits, 0 pending)`, noDeleteScanSelfTest, appNameScan, licenceHeaderScan ran | **436 tests, 0 failures, 0 errors, 0 skipped** (shared:jvmTest 334, desktopApp:jvmTest 65, androidApp:testDebugUnitTest 37); 0 result XML files older than the run |
| `bash scripts/privacy-scan.sh` | `PRIVACY-SCAN hits=0 revs=300` | n/a |

No packaging task was run. `assembleDebug` is left to CI.

## Deviations from Plan

### Auto-fixed Issues

**1. [Rule 1 - Stale KDoc] Comments that described the retired mirror as live behaviour**
- **Found during:** Task 2 and Task 3
- **Issue:** after the mirror and the probe were deleted, the KDoc on `FolderDao.rename`, `RecordingDao.moveToFolder`, `LibraryController` (rename folder and move recording) and the reshaped-server entries of `PlaudConstants.PlaudTool` still said "Plaud folders are sync's", "the folder mirror never moves it back" and "diagnostic probe only".
- **Fix:** each comment now states the amended behaviour (a PLAUD folder is read-only; sync never writes a recording's folder; the reshaped-server entries are not called yet and the enum is settled in 02-23). Comments only, no code change. `LibraryController.kt` and `PlaudConstants.kt` are outside the plan's `files_modified` list.
- **Commits:** 292a4fb, 2303998

**2. [Rule 3 - Unused code] FakePlaud's text-reply helper**
- The private `textReply` helper served only the deleted text handlers, so it was deleted with them in 2303998.

No assertion was weakened. The expected-contract test changes are the ones the plan names, each in its own `test(02-21): contract — …` commit.

### Not done here on purpose

- `requirements.mark-complete` for SYNC-01, SYNC-02 and UI-02 was **not** run. The plan carries `done_requires_ci_gate: true`, and these are phase-level requirements, so they stay Pending until the phase PR is green in CI and the phase is verified.
- WINDOWS #40 stays open until the phase PR is green in CI, as the plan's ledger says.

## Known Stubs

None.

## Notes for 02-22 / 02-23

- `PlaudTool` still has `LIST_FOLDER`, `LIST_FILES`, `GET_FILE`, `GET_NOTE` and `GET_TRANSCRIPT`. `FakePlaud.PHASE1_TOOLS` keeps its 16 names. HttpGuardTest still pins the exact enum list, and its comment still says the list_files/get_file entries exist for the probe. 02-23 changes all of these once.
- `FakePlaud.RESHAPED_TOOLS` still exists but no test uses it any more. It is kept for 02-22/02-23 to reuse or delete.
- FakePlaud now answers any tool without a handler (list_files, get_file, get_note, get_transcript, list_folder) with `isError` + `UNSUPPORTED`. 02-22/02-23 add structuredContent replay handlers built from the live shapes in `02-GAP-PLAUD-RESHAPE.md`.
- `redactToolText(s)` takes one argument now: one line, redacted, then cut to 200 chars. `PlaudMcpClient.shape` and `KEY` stay. `logShape` and the `FACT PLAUD <tool> error_text` path are unchanged.
- `FolderOpsTest.userMoveSurvivesSync` proves the sync ran by counting `tools/call` requests of any tool, so it does not depend on which list tool 02-23 picks.
- `SyncFoldersTest.missingFolderToolIsNotAnError` filters `list_folder` out of the instance default `toolNames`, so it stays valid when 02-23 changes the default.
- A pre-existing deprecation warning (`readRemaining`, PlaudMcpClient.kt) is untouched.

## Threat Flags

None. This plan only removes surface: no extra tool calls, no held file id, no logged URL host.

## Self-Check: PASSED

- FOUND: shared/src/jvmTest/kotlin/com/markxailabs/markora/sync/SyncFoldersTest.kt
- FOUND: 88f8f39, d00e963, 426b6b7, 815841c, 292a4fb, d430687, 2303998
- `git rev-list --count 4418605..HEAD` = 7 before this docs commit
