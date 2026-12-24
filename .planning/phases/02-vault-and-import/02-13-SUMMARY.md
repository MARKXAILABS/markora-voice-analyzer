---
phase: 02-vault-and-import
plan: 13
subsystem: library
status: complete
tags: [library, sort, filter, timeline, calendar, folders, prefs, ui-02]
requires:
  - 02-10 (LibraryController, Plaud folder mirror, alert banners, DOWNLOADS_NEED_ATTENTION)
  - 02-12 (committed code only; its operator Fold run is still pending and was not attempted here)
provides:
  - LibraryQuery (sort key/dir, source/state/duration/folder/day filters) persisted per device in LocalPrefs
  - LibraryEngine: in-memory filter + total sort (ties by id) + local-day grouping over the one Room Flow (D-24)
  - Timeline with sticky day headers ("Today · 3 recordings"), flat for duration and title sorts
  - CalendarMonth grid (locale first day, counts, today ring, selected ring) and FilterSheet / FilterPanel / ActiveFilters
  - Flat folders (D-23) with live counts, create/rename (USER only), soft delete + Undo snackbar, user move wins over sync
  - Recording rename (userTitle + HLC) and "Use original title" (D-10), Move to folder dialog
  - Folder drawer below 1200 dp, persistent 240 dp folder column at >= 1200 dp (Material3 adaptive V2 breakpoints)
  - Playback speed persisted per device; "Show affected" wired; detail shows "· verified {date}" on Safe
affects: [02-14, 02-16, 03-*]
tech-stack:
  added: []
  patterns:
    - "D-24: one Room Flow -> stateIn -> combine(rows, deletedFolderIds, query) -> engine.view; ponytail ceiling ~10k recordings, push filters into SQL above that"
    - "LibraryEngine takes Clock + ZoneId + Locale so day grouping and month grids are testable in any zone and locale"
    - "Folder delete is UPDATE-only (deletedAtMs + hlc); a recording in a soft-deleted folder reads as Unfiled, so undo is one UPDATE"
    - "Folder/title dialogs return a FolderResult and keep themselves open with inline copy; never a disabled confirm button"
    - "WindowSizeClass V2 breakpoints (currentWindowAdaptiveInfoV2) because V1 tops out at 840 dp and cannot express 1200 dp"
key-files:
  created:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/library/LibraryQuery.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/library/LibraryEngine.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/Timeline.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/CalendarMonth.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/FilterSheet.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/FolderPane.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/library/LibraryQueryTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/library/FolderOpsTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/LibraryUiTest.kt
  modified:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/RecordingDao.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/FolderDao.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/LibraryScreen.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/RecordingRow.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/detail/RecordingDetail.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/LibraryController.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/LocalPrefs.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/AppGraph.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/ui/shell/AdaptiveShell.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/fakes/JvmTestPlatform.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/AdaptiveShellUiTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/ConfirmDialogFocusTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/privacy/PrivacyLogTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/app/AppGraphE2ETest.kt
decisions:
  - "Folder column breakpoint uses Material3 adaptive WindowSizeClass V2 (currentWindowAdaptiveInfoV2): V1 has no 1200 dp class"
  - "A recording whose folder is soft-deleted reads as Unfiled in the view; folderId is never rewritten, so Undo is a single UPDATE"
  - "Playback speed is re-applied to a new player only when the saved value differs from the player's (no spurious setSpeed(1.0))"
  - "E2E tests wait for the settled library snapshot after wake(); rows follow Room invalidation asynchronously by design"
requirements-completed: [UI-02]
metrics:
  duration: "~32 min wall between the ledger commit and the last task commit (git commit times); plan began before a context relay"
  completed: 2026-12-06
plan_head_before: f29b94bc1041ff3332307f0eda192465d1f4c156
actuals:
  tokens: 44000    # chars/4 over the realized diff (git diff f29b94b..f53567b | wc -c = 176537)
  tasks: 3
  commits: 4       # git rev-list --count f29b94b..HEAD before the SUMMARY commit
---

# Phase 02 Plan 13: Library sort, filters, timeline, calendar and folders Summary

The library is now a per-device sort-and-filter timeline grouped by local day. It runs in memory over the one Room Flow and has sticky day headers, a locale-aware month calendar, filter chips and a filters sheet/panel. Folders are flat, with soft delete + Undo, rename and move. Below 1200 dp they live in a drawer; at 1200 dp and up they get a persistent 240 dp column.

## Tasks

| Task | Name | Commit | Key files |
|------|------|--------|-----------|
| 1 (tracer) | Query -> prefs -> controller -> engine -> day-grouped timeline | 23c502a | LibraryQuery.kt, LibraryEngine.kt, Timeline.kt, LocalPrefs.kt, LibraryController.kt, LibraryQueryTest.kt |
| 2 | Calendar month grid, filters surface, active-filter chips | 7bf85c7 | CalendarMonth.kt, FilterSheet.kt, LibraryScreen.kt, AdaptiveShell.kt, LibraryUiTest.kt |
| - | E2E race fix (test timing; see Deviations) | d4a3de0 | AppGraphE2ETest.kt |
| 3 | Folders: DAO ops, controller ops, FolderPane, dialogs, 240 dp column | f53567b | FolderDao.kt, RecordingDao.kt, FolderPane.kt, RecordingDetail.kt, AdaptiveShell.kt, FolderOpsTest.kt |

Tracer gate (Task 1): the verify was re-run end-to-end before expanding and passed (TRACER-VERIFY-OK).

## Verification (all run in this session)

| Check | Command | Result |
|-------|---------|--------|
| Task 1 verify (verbatim) | plan `<verify>` | exit 0, LibraryQueryTest 17/17 |
| Task 2 verify (verbatim) | plan `<verify>` | exit 0, LibraryUiTest Task-2 cases 9/9 |
| Task 3 verify (verbatim) | plan `<verify>` incl. `scripts/gw :shared:jvmTest` + `bash scripts/no-delete-scan.sh` | exit 0; shared 273 tests, 0 failed, 0 skipped; all 7 FolderOpsTest + 6 named LibraryUiTest cases present; `no-delete: ok (6 allowed hits, 0 pending)` |
| E2E stability | `scripts/gw :shared:jvmTest --tests '*AppGraphE2ETest*' --rerun` x6 after the fix | 6/6 runs 7/7 (before the fix: 1 failure in 4 runs) |
| Full gate | `scripts/gw check :androidApp:assembleDebug` | BUILD SUCCESSFUL; shared jvmTest 273/0 failed, desktopApp jvmTest 64/0, androidApp testDebugUnitTest 31/0, androidApp lint passed, debug APK assembled |
| Privacy | `bash scripts/privacy-scan.sh` | `PRIVACY-SCAN hits=0 revs=226` |
| CI | GitHub Actions on the pushed branch | **pending CI** (the orchestrator pushes; not observed here) |

Named-case coverage:
- LibraryQueryTest (17): defaultSort, eachSortKey, tiesById, sameInstantSeparate, midnightAdjacency, dstDay, emptyInput, filteredEmpty, folderEmpty, singleRow, manyRows, todayYesterday, flatForDurationAndTitle, filters, dayFilterInLocalZone, countsByDay, prefsRoundTrip. These cover UI-02 adjacency, empty and ordering.
- FolderOpsTest (7): createUserFolder, renameUser, renamePlaudRefused, softDeleteAndUndo (audio files + audio_blob rows byte-identical), moveWinsOverSync, renameRecording, noDestructiveDao.
- LibraryUiTest (17): 9 Task-2 cases plus drawerEmpty, drawerCounts, longFolderName, deleteUndoSnackbar, renameEmptyInline, detailRenameMoveAndVerified, columnAt1200 and showAffectedAndSpeedPersist.

## Windows ledger

| # | Was | Settled by |
|---|-----|-----------|
| 8 | Detail metadata lacked "· verified {date}" | LibraryRow.verifiedAtMs → RecordingRowModel.verifiedAtMs (Safe only); RecordingDetail renders it; asserted in `detailRenameMoveAndVerified` |
| 9 | Playback speed not persisted; Filters / Connect Plaud acts hidden | `LocalPrefs.playbackSpeed` (0.75..2.0) saved on change and re-applied to a new player (`showAffectedAndSpeedPersist`); Filters button wired to `onQuery`; Connect Plaud was already wired by 02-20 (`onConnectPlaud` in AdaptiveShell) |
| 15 | "Show affected" not wired by any host | `LibraryController.showAffected()` (clears chips, Needs attention, All recordings) wired in AdaptiveShell; asserted in `showAffectedAndSpeedPersist` |

## Deviations from Plan

### Auto-fixed Issues

**1. [Rule 1 - Bug] Spurious `setSpeed(1.0)` on every new player**
- **Found during:** Task 2 (AppGraphE2ETest.wakeToPlay expected `[load, play]`)
- **Fix:** the shell re-applies the saved speed only when it differs from the player's current speed. The test was not changed.
- **Commit:** 7bf85c7

**2. [Rule 3 - Blocking] 1200 dp breakpoint unreachable with V1 window size classes**
- **Found during:** Task 3 (`columnAt1200`)
- **Fix:** the shell defaults to `currentWindowAdaptiveInfoV2()`, and the JvmTestPlatform fake computes its class with `WindowSizeClass.BREAKPOINTS_V2`, so tests and production use the same breakpoints. The existing 840 dp checks behave identically under V2.
- **Commit:** f53567b

**3. [Rule 1 - Test timing] Race in two AppGraphE2ETest cases**
- **Found during:** Task 3 full suite (`disconnectKeepsRecordings`: expected SAFE but was VERIFYING; 1 in 4 isolated runs).
- **Cause:** the test read `library.rows.value` right after `wake()` returned. `rows` follows Room invalidation asynchronously, and `wake()` does not promise (or document) that the flow has caught up, so it could read an intermediate VERIFYING snapshot. The race already existed in the test; 02-13 added two more Room observers (folders, deleted folder ids), which made it show up more often. `concurrentWakesCoalesce` had the same read and got the same fix.
- **Fix:** each case first waits (`eventually`, 5 s, the file's existing helper) for the Safe row, then asserts the same values exactly. No assertion was weakened or removed.
- **Commit:** d4a3de0 (separate, test-only)

**4. [Spec-driven test update] AdaptiveShellUiTest.wideMacWindowTwoPanes**
- The 240 dp folder column at ≥ 1200 dp is new, spec'd layout, so at 1280 dp the detail pane measures 575 dp, not > 600 dp. The test now asserts the spec'd geometry: column 240 dp, order column → list → detail, detail right edge ≈ 1280, detail > 500 dp. Commit f53567b.

**5. [Census updates]**
- ConfirmDialogFocusTest's AlertDialog census adds FolderPane.kt (NameDialog) and RecordingDetail.kt (MoveDialog), one each.
- PrivacyLogTest.fullGraphSweep adds the new surfaces `visible`, `query` and `folders`. It stays green.

## Known Stubs

None. The stub scan of every changed file found no TODO, FIXME, placeholder or empty-data stubs.

## Threat Flags

None. There are no new network endpoints, auth paths or schema changes. The folder and title writes are UPDATE/INSERT on existing v1 columns, and the no-delete scan stays clean.

## Self-Check: PASSED

- The created files exist: LibraryQuery.kt, LibraryEngine.kt, Timeline.kt, CalendarMonth.kt, FilterSheet.kt, FolderPane.kt, LibraryQueryTest.kt, FolderOpsTest.kt, LibraryUiTest.kt.
- Commits 23c502a, 7bf85c7, d4a3de0 and f53567b are present in `git log f29b94b..HEAD`.
