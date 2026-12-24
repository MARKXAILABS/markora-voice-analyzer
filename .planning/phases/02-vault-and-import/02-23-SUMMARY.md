---
phase: 02-vault-and-import
plan: 23
subsystem: plaud / sync
status: complete
gap_closure: true
tags: [plaud-mcp, reshape, list_files, paging, page-guards, time-format, windows-35, windows-41, d-03, d-10]
requires:
  - phase: 02-22
    provides: "get_file presigned-URL downloads; FakePlaud durationUnit knob; unit-agnostic duration verify"
provides:
  - "Sync lists through list_files{page, page_size: 50}; the list ends only on a page shorter than the ECHOED page_size"
  - "Paging guards page-overflow, page-echo, page-repeat, page-cap (SyncEngine maxPages = MAX_LIST_PAGES = 500) -> INCOMPLETE with their own reason"
  - "Ids dedupe across pages; O-2 list_total and lastRemoteCount = distinct ids; sync event duplicates=<n>"
  - "Typed list fields with missing:/type:/format: codes; times ISO-8601 with Z/offset or 13/10-digit epoch strings; zone-less refused"
  - "recordedAtMs = min(start_at, created_at); list duration not stored (WINDOWS #41)"
  - "FACT PLAUD list_files time_format (value signatures) and FACT PLAUD list_files page1 (counts) on page 1; PlaudMcpClient.signature"
  - "PlaudListMeta.schemaVersion nullable + pageSize; FACT PAGE limit_accepted = echoed page_size"
  - "FakePlaud models only the live server: list_files replay + knobs; old list handler, its schemas, schemaVersion, failListAtCursor, PHASE1_TOOLS removed"
affects: [02-24, 02-11, 02-12, 02-16, 02-18]
tech-stack:
  added: []
  patterns: ["end of a paged list is judged against the size the server echoes, never the size requested"]
key-files:
  created:
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/plaud/PlaudListFilesTest.kt
  modified:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/plaud/PlaudConstants.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/plaud/PlaudSource.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/plaud/PlaudMcpClient.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/sync/SyncEngine.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/fakes/FakePlaud.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/plaud/PlaudMcpClientTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/sync/SyncReconcileTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/sync/SyncGuardTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/SyncBannerUiTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/sync/TracerE2ETest.kt
key-decisions:
  - "End of list = data.size < ECHOED page_size (clamp 20,20,5 proven by a red test and a recorded mutation check)"
  - "page-overflow, page-echo, page-repeat, page-cap are interrupted lists: INCOMPLETE, no guard runs, no row marked"
  - "Zone-less list times are format:<field>, never guessed; recordedAt = earlier of start_at/created_at; list duration not stored"
  - "Paging guards throw before the page is counted, so SyncFailure.page names the page that tripped them (cursor-repeat included)"
requirements-completed: []
coverage:
  - id: D1
    description: "Sync imports every recording through list_files, including a server that clamps page_size"
    requirement: SYNC-01
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/plaud/PlaudListFilesTest.kt#listFilesLiveShapeSyncs, pagesUntilShortPage, clampedPageSizeStillPagesToTheEnd"
        status: pass
    human_judgment: false
  - id: D2
    description: "Every list failure mode ends INCOMPLETE with its own reason; duplicates count once; no MISMATCH without a total"
    requirement: SYNC-05
    verification:
      - kind: integration
        ref: "PlaudListFilesTest#pageOverflowIsApiChanged, pageEchoMismatch, pageRepeatIsApiChanged, pageCapIsIncomplete, duplicatesAcrossPagesCountOnce, requiredFieldsFailLoudly, timeFormatsParsedOrRefused"
        status: pass
    human_judgment: false
  - id: D3
    description: "recordedAt is the earlier time; page-1 facts carry signatures and counts only; no presigned_url stored"
    requirement: SYNC-02
    verification:
      - kind: integration
        ref: "PlaudListFilesTest#recordedAtIsTheEarlierTime, page1FactsCarryNoValue; SyncReconcileTest#factLines; TracerE2ETest#noUrlPersisted"
        status: pass
    human_judgment: false
  - id: D4
    description: "Live list_files time format, recording-time ordering and default page size captured on the operator's devices"
    verification: []
    human_judgment: true
    rationale: "Only the 02-11/02-12 operator runs against the real Plaud account can produce FACT PLAUD list_files time_format / page1 and FACT PAGE limit_accepted"
duration: "~16min (2026-12-06T11:14:44Z to 11:31Z)"
completed: 2026-12-06
actuals:
  tokens: 19500
  tasks: 2
  commits: 6
plan_head_before: d6600ca2b37e46390a12254c8a88354078412216
---

# Phase 2 Plan 23: list_files paging with echoed-size end, paging guards and value-free page-1 facts Summary

**Sync now lists through Plaud's live `list_files{page, page_size: 50}`. The list ends only on a page shorter than the page_size Plaud echoes, so a server that clamps the size to 20 still pages 20, 20, 5 to the end. An overflowing page, a wrong page echo, a page with no new id and more than 500 pages each end the sync INCOMPLETE with their own reason. Ids dedupe across pages. Every missing or mistyped field fails loudly, and a zone-less time is refused. Page 1 records the time format and the start/created ordering as signatures and counts only.**

## Performance

- **Started:** 2026-12-06T11:14:44Z
- **Completed:** 2026-12-06T11:31Z
- **Tasks:** 2 of 2 (Task 1 tracer, Task 2 tdd)
- **Files modified:** 11 (1 created), +681 / −178

## Commits (in order)

| # | Hash | Subject |
|---|------|---------|
| 1 | 7df87a3 | test(02-23): RED — list_files paging incl. a clamped page size (WINDOWS #35) |
| 2 | e041bd5 | test(02-23): contract — FakePlaud models only the live server; list suites follow list_files (WINDOWS #35) |
| 3 | a05a180 | feat(02-23): list through list_files — page/page_size, end on a short page judged by the echoed page_size (D-03 amendment) |
| 4 | 60ab0ea | test(02-23): RED — list paging guards, field and time-format checks, value-free page-1 facts |
| 5 | e61bac3 | test(02-23): contract — factLines gains the page-1 time_format and page1 facts (C-01 amendment 2026-12-06) |
| 6 | 8636435 | feat(02-23): list paging guards, typed list fields, value-free page-1 facts (C-06, C-07) |

## RED evidence (from build/test-results XML)

**Task 1** (7df87a3). The tree compiles, so these are real assertion failures. PlaudListFilesTest, 3 tests, 3 failures. All three failed with `sync outcome=INCOMPLETE error=TOOL_MISSING page=1 reason=tool-missing:list_recordings`: the client still listed through the removed tool, which `RESHAPED_TOOLS` gates out. At the contract commit (e041bd5) the list suites were red as expected: PlaudMcpClientTest 12/14, SyncReconcileTest 6/6, SyncGuardTest 9/9, TracerE2ETest 3/3, SyncFoldersTest 3/3 and SyncBannerUiTest 3/13 failed. All were green at a05a180.

**Task 2** (60ab0ea). As planned, the committed tree fails to compile: `No parameter with name 'maxPages' found` (PlaudListFilesTest.kt:184), because the plan puts the `maxPages` parameter in the feat commit. To show the failures are behavioural, a scratch run stubbed only that parameter (unused, never committed; SyncEngine was restored and `git diff` was checked). It gave 12 tests and 9 failures:
- `pageOverflowIsApiChanged`, `pageEchoMismatch`, `requiredFieldsFailLoudly`: `expected:<INCOMPLETE> but was:<OK>`
- `pageCapIsIncomplete`: `expected:<INCOMPLETE> but was:<DROP_ALERT>` (the uncapped list reached the end and the guards ran)
- `pageRepeatIsApiChanged`: `java.lang.OutOfMemoryError: Java heap space`. With no guard, the never-advancing list looped forever. The committed test now bounds this with `withTimeout(30_000)`, so a missing guard fails and never hangs (see Deviations).
- `duplicatesAcrossPagesCountOnce`: the event `sync outcome=OK seen=54 missing=0 pages=2` had no `duplicates=1`
- `timeFormatsParsedOrRefused`: `EPOCH_MS … reason=format:created_at expected:<OK> but was:<INCOMPLETE>`. ISO_Z and ISO_OFFSET already parsed in Task 1.
- `recordedAtIsTheEarlierTime`, `page1FactsCarryNoValue`: the `FACT PLAUD list_files page1` / `time_format` lines were absent (`expected:<[FACT PLAUD list_files time_format: …]> but was:<[]>`)
- Already passing at RED: `listFilesLiveShapeSyncs`, `pagesUntilShortPage`, `clampedPageSizeStillPagesToTheEnd` (Task 1). Inside the failing cases, some sub-assertions already held from Task 1: the `data-item` code (a port of the old item check), `format:created_at` for NO_ZONE, `missing:data`, and the item `missing:id/created_at/start_at/duration` codes.
- At e61bac3, `factLines` was red until 8636435.

**Note on the RED method:** the GSD `check tdd-red-evidence` verb parses Node TAP output, so it cannot read JUnit XML. RED was read from the JUnit XML, as in 02-21 and 02-22.

## Mutation check (Task 2 step 4, no commit)

For the mutation, `nextCursor = if (data.size < pageSize) …` was changed to compare against `PlaudConstants.LIST_PAGE_SIZE`. Then `scripts/gw :shared:jvmTest --tests '*PlaudListFilesTest*'` ran: 12 tests, 3 failures. The failing line:

- `clampedPageSizeStillPagesToTheEnd`: `java.lang.AssertionError: expected:<[1, 2, 3]> but was:<[1]>`

The same mutation also failed `page1FactsCarryNoValue` (`expected:<[1, 2]> but was:<[1]>`) and `pageCapIsIncomplete` (`expected:<INCOMPLETE> but was:<DROP_ALERT>`). The mutation was reverted with `git checkout --`, and `git status` was clean afterwards.

## Gates (each `<automated>` block run verbatim, exit code captured)

| Gate | Result | XML counts (tests/failures/errors) |
|------|--------|-----------------------------|
| Task 1 (after a05a180) | rc=0, BUILD SUCCESSFUL; the removed-list-path grep printed nothing (rc=1) | PlaudListFilesTest 3/0/0, PlaudMcpClientTest 14/0/0, SyncReconcileTest 6/0/0, SyncGuardTest 9/0/0, SyncBannerUiTest 13/0/0, TracerE2ETest 3/0/0, SyncFoldersTest 3/0/0 |
| Task 1 tracer feedback gate (auto mode) | verify re-run end to end and green before expansion; full `:shared:jvmTest` 347/0, `:desktopApp:jvmTest` 65/0 | — |
| Task 2 (after 8636435) | rc=0; `MAX_LIST_PAGES = 500` present | PlaudListFilesTest 12/0/0, SyncReconcileTest 6/0/0, SyncGuardTest 9/0/0, PlaudMcpClientTest 14/0/0 |
| `scripts/gw :shared:jvmTest :desktopApp:jvmTest` | rc=0 | — |
| `scripts/gw check --rerun-tasks` | rc=0, BUILD SUCCESSFUL in 20s, 85 actionable tasks, 85 executed; noDeleteScan `ok (4 allowed hits, 0 pending)`; noDeleteScanSelfTest ran | **458 tests, 0 failures, 0 errors, 0 skipped** (shared:jvmTest 356, desktopApp:jvmTest 65, androidApp:testDebugUnitTest 37); 0 result XML files older than the run |
| `bash scripts/privacy-scan.sh` | `PRIVACY-SCAN hits=0 revs=317` | — |

No packaging task ran: `check.out` contains no packageDmg, createDistributable, packageDistribution, assembleRelease or installDist. The phase CI gate is still owed (`done_requires_ci_gate: true`). This plan is done only when the phase PR's CI is green on a head that contains these commits. CI was not triggered here, because the orchestrator pushes.

## Legacy PLAUD rows (W3, stated so nobody expects a migration)

A recording row is keyed `Ids.fromNaturalKey("plaud:<externalUserId>/<fileId>")` in SyncEngine savePage, and `recordedAt` is not part of the key. A row stored by the old list tool reconciles to the same row only if its old file_id equals the new `list_files` `id`. If the two differ, the remap inserts new rows and leaves the old ones alone, with no delete and no merge. The no-delete triggers still apply, and the two-miss rule only sets `remoteGoneAtMs`. Known counts: the Mac vault.db holds 0 PLAUD rows. The Android count is unverified, and 02-12 records it as a FACT line before its first sync.

## Decisions Made

- **Guards fail on the page that tripped them.** The paging guards run after `savePage` and before `pages` counts the page. So `SyncFailure.page` and the log's `page=` name the page that tripped the guard: `page=2` for a repeat on page 2, and `page=maxPages` for the cap. This also moves the existing `cursor-repeat` from "next page" to "this page". No test pinned the old number.
- **Span counts use doubles.** `page1` span matching uses `Math.abs(span − expected) <= max(2000, expected / 100)` in doubles. A hostile `duration` near `Long.MAX_VALUE` therefore cannot overflow a count, and these are counts only, so double precision is enough.
- **The list cursor is our own page number.** `listPage` takes `null` as page 1. Anything else must be an integer ≥ 1 (`requireNotNull`). The cursor never comes from Plaud.

## Deviations from Plan

### Auto-fixed Issues

**1. [Rule 2 - Missing critical] `pageRepeatIsApiChanged` bounded with `withTimeout(30_000)`**
- **Found during:** Task 2 RED scratch run.
- **Issue:** without the page-repeat guard, `ignorePage` makes an endless list. The unbounded test hung the test worker until it hit an OutOfMemoryError (about 3.5 min). A gate run on a regressed tree would hang instead of failing.
- **Fix:** the sync call in that test is wrapped in `withTimeout(30_000)`. The assertion is unchanged (INCOMPLETE, `page=2`, `reason=page-repeat`, API_CHANGED, pages `[1, 2]`), and a regression now fails fast. This makes the test stronger, not weaker. It went in before the RED commit.
- **Commit:** 60ab0ea

**2. [Rule 2 - Missing critical] Two parse codes C-06 does not name: `type:data` and `type:id`**
- C-06 says `data` is a required array and `id` a non-blank string, but names no code for a non-array `data` or a non-string/blank `id`. Both now fail as `type:data` / `type:id` (ApiChanged with a logged shape), never as a default. Every code C-06 does name is exactly as written.
- **Commit:** 8636435

**3. [Rule 1 - Bug] An epoch-ms overflow on an ISO time is caught**
- `OffsetDateTime.parse` accepts years up to ±999,999,999, and `toEpochMilli()` then throws `ArithmeticException`. That exception is not a PlaudError, so a hostile time would have escaped the INCOMPLETE path. It now maps to `format:<field>`.
- **Commit:** 8636435

**4. [Privacy rule] The e-mail literal in `codelessToolErrorReplay` uses the split form**
- The replayed refusal text now uses `ops${"@"}example.test`, per the hard rule. The old version had a plain `example.com` literal. The no-leak scan now refuses `example.test`, `@` and the rest, as strictly as before.
- **Commit:** e041bd5

**5. [Comment-only] Comments that described the removed list path**
- PlaudConstants `SCHEMA_MAJOR` KDoc now describes the constant by concept: "unused since list_files … removed with the final enum (02-24)". The reshaped-tools KDoc says `list_files` lists. The SyncEngine and PlaudMcpClient class KDocs no longer mention a cursor or schema major. FakePlaud names no removed tool anywhere.
- **Commits:** a05a180, e041bd5

**Total deviations:** 5 (2 Rule-2 additions, 1 Rule-1 bug fix, 1 privacy-literal fix, 1 comment-only). No assertion was weakened, and no test was changed to let buggy source pass. Each expected-contract update is in its own `test(02-23): contract — …` commit that says why.

## Known Stubs

None.

## Notes for 02-24

- **Enum entries to remove.** These remain on purpose, and 02-24 removes them: `PlaudTool.LIST_RECORDINGS`, `GET_RECORDING` and `LIST_FOLDER`, `PlaudConstants.SCHEMA_MAJOR` (now unused; its KDoc says so), HttpGuardTest `plaudToolEnumIsReadOnly`'s 8-name list, and the `PlaudTool` reshaped-entries KDoc.
- **Removed-name grep.** `git grep` for `list_recordings` in main source now hits only the enum entry at PlaudConstants.kt:39.
- **Old names in test KDocs.** Two test KDocs still name the old list tool, both as negative assertions or history: PlaudMcpClientTest `toolsListLoggedAndMissingToolGated` (the live "Tool … not found" history) and PlaudListFilesTest (a negative body assertion). FakePlaud has none.
- **New `PlaudSource` shape.** `PlaudListMeta(schemaVersion: String?, coverageJson, sourcesJson, totalCount, pageSize)`. `list_files` gives `(null, null, null, total?, echoedPageSize)`.
- **`SyncEngine(db, plaud, clock, maxPages = MAX_LIST_PAGES)`**: any new caller keeps the default.
- **Duration source.** `DownloadJob` still passes `rec.durationMs`, which is now always null for Plaud rows listed after this plan, so verify relies only on get_file's `durationRaw`, as intended by 02-22. Rows stored before the remap keep their old `durationMs`.
- **STATE plan total.** Reconciled with `gsd-tools state update Plan "17 of 24"`. `state.advance-plan` had written "17 of 20". The verb only replaces the line, and the plan counter is the tool's own.
- **Live unknowns.** WINDOWS #41 (duration unit) stays open. The list-time `span_is_s`/`span_is_ms` counts now add list-side evidence, and the 02-11/02-12 runs settle it. WINDOWS #35 and #39 are left for 02-24 to close.
- **Requirements.** `requirements.mark-complete` (SYNC-01, SYNC-02, SYNC-05) is **not** run. These are phase-level requirements and `done_requires_ci_gate: true` applies, as in 02-21 and 02-22.

## Threat Flags

None. The plan's register covers every new surface: the list reply, paging, time parsing, page-1 facts and the list's `presigned_url` strip probe. T-02-23-1, -2, -3, -5, -6, -7 and -8 are mitigated and tested. T-02-23-4 is accepted: duplicates are deduped, and the two-miss rule holds.

## Self-Check: PASSED

- FOUND: shared/src/jvmTest/kotlin/com/markxailabs/markora/plaud/PlaudListFilesTest.kt
- FOUND: 7df87a3, e041bd5, a05a180, 60ab0ea, e61bac3, 8636435
- `git rev-list --count d6600ca..HEAD` = 6 before this docs commit
