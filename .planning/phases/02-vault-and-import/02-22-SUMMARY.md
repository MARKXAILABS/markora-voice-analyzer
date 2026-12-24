---
phase: 02-vault-and-import
plan: 22
subsystem: plaud / vault
status: complete
gap_closure: true
tags: [plaud-mcp, reshape, get_file, presigned-url, duration-unit, windows-35, windows-41, d-07, d-13]
requires:
  - phase: 02-21
    provides: "PlaudSource API = account, listPage, resolveDownload; FakePlaud without folder or probe knobs"
provides:
  - "Every Plaud download resolves through get_file{file_id} -> presigned_url (S3, no Authorization; 403 re-resolves, not an attempt)"
  - "get_file hardening: id-echo, missing:/type: presigned_url, type:duration, not-ready waits with the shape logged once per client"
  - "VaultVerify.durationUnit + DurationUnit; Expectation.apiDurationRaw; PlaudDownload.durationRaw"
  - "FACT PLAUD audio container and FACT PLAUD duration_unit per verified Plaud download (DownloadJob)"
  - "FakePlaud get_file replay handler + knobs durationUnit, getFileDuration, presignedOverride, getFileDropField, getFileIdOverride; get_recording handler removed"
affects: [02-23, 02-24, 02-11, 02-12]
tech-stack:
  added: []
  patterns: ["a Plaud value with an unknown unit is verified against every candidate unit and the matching unit is recorded as a FACT, never guessed"]
key-files:
  created:
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/plaud/PlaudGetFileTest.kt
  modified:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/plaud/PlaudSource.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/plaud/PlaudConstants.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/plaud/PlaudMcpClient.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/vault/VaultStore.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/vault/VaultVerify.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/vault/DownloadJob.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/fakes/FakePlaud.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/vault/VaultVerifyTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/sync/SyncReconcileTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/sync/TracerE2ETest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/net/HttpGuardTest.kt
key-decisions:
  - "get_file resolves every Plaud download (D-07 amendment): id must echo, presigned_url null/empty = not ready, no expiry field"
  - "Plaud duration verified in either unit (D-13 amendment, WINDOWS #41): NEITHER quarantines; the matching unit is a FACT line; WINDOWS #41 stays open until the live fact pins one unit"
  - "durationUnit refuses a negative raw (NEITHER): without it, raw = Long.MIN_VALUE overflows into a false MS pass; the parser already rejects negatives"
requirements-completed: []
coverage:
  - id: D1
    description: "Plaud downloads resolve through get_file presigned_url and reach Safe on fakes"
    requirement: SYNC-01
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/plaud/PlaudGetFileTest.kt#getFileLiveShape, downloadThroughGetFileIsSafe"
        status: pass
    human_judgment: false
  - id: D2
    description: "Duration verified in either unit; a duration matching neither quarantines; zip body never committed; container and duration_unit facts"
    requirement: SYNC-02
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/vault/VaultVerifyTest.kt#durationUnitDecides"
        status: pass
      - kind: integration
        ref: "PlaudGetFileTest#durationInSecondsIsSafe, durationMatchingNeitherUnitIsDamaged, zipBodyIsNeverCommitted; SyncReconcileTest#factLines"
        status: pass
    human_judgment: false
  - id: D3
    description: "get_file hardening and presigned URL privacy"
    requirement: SYNC-02
    verification:
      - kind: integration
        ref: "PlaudGetFileTest#getFileMissingPresignedUrl, getFileNotReadyWaits, getFileWrongTypes, getFileIdEcho, presignedUrlNeverLeaks; HttpGuardTest#ipLiteralAndLoopbackS3HostsAreRefused"
        status: pass
    human_judgment: false
  - id: D4
    description: "Live Plaud duration unit and audio container (the gap unknowns) captured on the operator's devices"
    verification: []
    human_judgment: true
    rationale: "Only the 02-11/02-12 operator runs against the real Plaud account can produce FACT PLAUD duration_unit and FACT PLAUD audio container"
duration: "~25min (reading from ~10:45Z; commits 11:03Z-11:10Z)"
completed: 2026-12-06
actuals:
  tokens: 7700
  tasks: 3
  commits: 8
plan_head_before: a5129a265f566ebe48d2d486d49c46464f881faa
---

# Phase 2 Plan 22: get_file presigned-URL downloads, unit-agnostic duration verify Summary

**Plaud downloads now resolve through the live `get_file{file_id}` → `presigned_url`. The reply must echo the requested id, and every missing or mistyped field fails loudly. A null or empty URL waits. A duration that matches the measured Opus length in ms or in s verifies. Each verified download records `FACT PLAUD audio container` and `FACT PLAUD duration_unit`, and a zip body is never stored.**

## Performance

- **Started:** 2026-12-06T11:01:25Z (timer; plan reading began earlier)
- **Completed:** 2026-12-06T11:11:11Z
- **Tasks:** 3 of 3
- **Files modified:** 12 (1 created), +468 / −70

## Commits (in order)

| # | Hash | Subject |
|---|------|---------|
| 1 | b1256ec | test(02-22): RED — downloads resolve through get_file presigned_url (WINDOWS #35) |
| 2 | 47f46d8 | feat(02-22): resolve downloads through get_file presigned_url (D-07 amendment) |
| 3 | 372e183 | test(02-22): RED — duration verified in either unit; container and duration_unit facts (WINDOWS #41) |
| 4 | 4e53541 | test(02-22): contract — factLines gains the per-download container and duration_unit facts (C-01 amendment 2026-12-06) |
| 5 | bd53db3 | feat(02-22): unit-agnostic Plaud duration verify; container and duration_unit facts (D-13 amendment, WINDOWS #41) |
| 6 | 0b1c07d | test(02-22): RED — get_file id echo, not-ready, wrong types and URL privacy |
| 7 | d0361f7 | test(02-22): contract — factLines gains the once-per-client not-ready get_file shape line (C-01 amendment 2026-12-06) |
| 8 | f8efd30 | feat(02-22): harden get_file parsing — id echo, not-ready, typed fields (C-06) |

## RED evidence (from build/test-results XML)

**Task 1** (b1256ec). As the plan predicted, the committed tree fails to compile: `Unresolved reference 'durationRaw' on receiver of type 'PlaudDownload'` (PlaudGetFileTest.kt:100). To show the failure is behavioural, a scratch run stubbed only the field and was never committed. It gave 2 tests, 2 failures:
- `getFileLiveShape`: `the download must resolve through get_file only expected:<[get_file]> but was:<[get_recording]>`
- `downloadThroughGetFileIsSafe`: `a request still named the removed tool`

**Task 2** (372e183). The committed tree fails to compile: `Unresolved reference 'DurationUnit'` / `'durationUnit'` (VaultVerifyTest.kt:143–146). A scratch run with signature stubs only (`Expectation.apiDurationRaw`, the enum, `durationUnit()` returning NEITHER; never committed) gave these failures:
- VaultVerifyTest, 22 tests, 1 failure: `durationUnitDecides` `expected:<MS> but was:<NEITHER>`.
- PlaudGetFileTest, 5 tests, 4 failures:
  - `downloadThroughGetFileIsSafe`, `durationInSecondsIsSafe` and `zipBodyIsNeverCommitted` each failed because the expected `FACT PLAUD audio container` / `duration_unit` line was absent.
  - `durationMatchingNeitherUnitIsDamaged` failed with `expected:<[FAILED]> but was:<[DONE]>`.
  - `getFileLiveShape` already passed.
- At 4e53541, `factLines` was red until bd53db3.

**Task 3** (0b1c07d). The tree compiles, so these are real assertion failures. PlaudGetFileTest, 10 tests, 5 failures:
- `getFileMissingPresignedUrl`, `getFileWrongTypes`, `getFileIdEcho` and `presignedUrlNeverLeaks` each failed with `Expected an exception of class PlaudError$ApiChanged to be thrown, but was completed successfully with the result: <PlaudDownload(variant=AUDIO, available=…)>`. `presignedUrlNeverLeaks` failed at its id-echo set-up step, before the leak scans ran.
- `getFileNotReadyWaits`: `the not-ready shape is logged once per client instance: [] expected:<1> but was:<0>`.

**Already passing at RED, recorded as the plan asks:** HttpGuardTest (7 tests, 0 failures), including the new `s3-accelerate` allowed line. The host rule `endsWith(".amazonaws.com")` already admits that host. `getFileWrongTypes`'s `missing:id` arm also already held, because the existing `req("id")` covered it.

**Note on the RED method:** the GSD `check tdd-red-evidence` verb parses Node TAP output, so it cannot read Gradle/JUnit results. RED was read from the JUnit XML, following the 02-21 precedent. For Tasks 1 and 2, the plan puts the new API in the feat commit, so their committed RED is a compile failure. The scratch runs show each target test failing on its own assertion.

## Gates (each `<automated>` block run verbatim, exit code captured)

| Gate | Result | XML counts (tests/failures) |
|------|--------|-----------------------------|
| Task 1 (after 47f46d8; re-run on HEAD) | rc=0, BUILD SUCCESSFUL; get_recording call-site grep empty | PlaudGetFileTest 2/0 (later 10/0), TracerE2ETest 3/0, SyncReconcileTest 6/0, DownloadJobTest 12/0 |
| Task 1 tracer feedback gate (auto mode) | verify re-run end to end and green before any expansion; full `:shared:jvmTest` 336/0 | — |
| Task 2 (after bd53db3; re-run on HEAD) | rc=0 | VaultVerifyTest 22/0, PlaudGetFileTest 5/0 (later 10/0), SyncReconcileTest 6/0, DownloadJobTest 12/0, ImporterTest 9/0 |
| Task 3 (after f8efd30; re-run on HEAD) | rc=0 | PlaudGetFileTest 10/0, HttpGuardTest 7/0, PrivacyLogTest 4/0, DownloadJobTest 12/0 |
| `scripts/gw :shared:jvmTest :desktopApp:jvmTest` | rc=0 (desktopApp VaultPlaybackTest compiles unchanged) | — |
| `scripts/gw check --rerun-tasks` | rc=0, BUILD SUCCESSFUL in 20s, 85 tasks executed; noDeleteScan `ok (4 allowed hits, 0 pending)` | **447 tests, 0 failures, 0 errors, 0 skipped** (shared:jvmTest 345, desktopApp:jvmTest 65, androidApp:testDebugUnitTest 37); 0 result XML files older than the run |
| `bash scripts/privacy-scan.sh` | `PRIVACY-SCAN hits=0 revs=309` | — |

No packaging task was run. `:androidApp:packageDebugResources` is a unit-test resource step inside `check`, not a distribution. The phase CI gate is still owed (`done_requires_ci_gate: true`): this plan is done only when the phase PR's CI is green on a head that contains these commits.

## Decisions Made

- `durationUnit` returns NEITHER for a negative raw. C-04 does not state this guard, but without it `raw = Long.MIN_VALUE` makes `measuredMs − raw` overflow into a false MS pass. A negative can never reach it, because `type:duration` refuses negatives at parse time. For every non-negative input the behaviour is exactly C-04.
- The DUR token is added once (`if ("DUR" !in tokens)`), so the list `apiDurationMs` check and the raw check never double it.

## Deviations from Plan

### Auto-fixed Issues

**1. [Rule 1 - Expected contract] factLines needed a second contract update for the not-ready shape line**
- **Found during:** Task 3 (full `:shared:jvmTest` after the hardening source)
- **Issue:** C-01 (amended 2026-12-06) logs `FACT PLAUD get_file shape` once on the first not-ready `get_file`. `factLines` starts two of its three recordings not ready, so with the hardening its exact fact list gained that line. The plan named only the Task 2 factLines update. The line comes from a job that runs in parallel with the first download (`runDue(maxParallel = 2)`), so its position in the list is not deterministic.
- **Fix:** its own `test(02-22): contract — …` commit (d0361f7), placed before the feat. The test now asserts exactly one such line with its exact value-free shape (`…presigned_url:null…`), and keeps that line out of the ordered list. Every other fact keeps its exact order, and the all-lines sentinel/id/X-Amz scan still covers the shape line. No assertion was removed.
- **Files modified:** shared/src/jvmTest/kotlin/com/markxailabs/markora/sync/SyncReconcileTest.kt
- **Commit:** d0361f7

**2. [Rule 1 - Stale KDoc] Comments that described the removed download path**
- **Issue:** the `PlaudTool` reshaped-entries KDoc said the new tools were "not called by the client yet". DownloadJob's KDoc and the FakePlaud class KDoc named the removed tool as the URL source. `PlaudDownload`'s KDoc listed a transcoded variant.
- **Fix:** comments now describe get_file. Comments only. `PlaudConstants.kt` is outside `files_modified`.
- **Commits:** 47f46d8

**3. [Rule 3 - Shared rule] `optCount` rebuilt on `optNonNegative`**
- The plan asks for "the `optCount` rule widened to Long" for `duration`. One `optNonNegative` (Long) now holds the rule, and `optCount` adds only the Int bound. Its behaviour is unchanged.
- **Commit:** f8efd30

**Total deviations:** 3 (1 expected-contract test update in its own commit, 1 comment-only, 1 helper sharing). No assertion was weakened, and no test was changed to let buggy source pass.

## Known Stubs

None.

## Notes for 02-23 / 02-24

- `DownloadJob` still passes `rec.durationMs` (the list duration) as `apiDurationMs`. Once 02-23 sets list-time `durationMs = null` (C-06, WINDOWS #41), verify relies only on `apiDurationRaw` from get_file. That is intended. Until then, a list-duration DURATION_MISMATCH also writes `FACT PLAUD duration_unit: none`.
- In FakePlaud, `durationUnit` affects only `get_file`. 02-23's `list_files` handler should reuse the same knob, and the C-15 `start_at`/`created_at` rule as the get_file handler (`created_at = Instant(createdAtMs + durationMs)`, `start_at = Instant(createdAtMs)`).
- `SyncReconcileTest.factLines` filters `FACT PLAUD get_file shape: ` out of the ordered list and asserts it once. 02-23 will change which list tool runs, and the `FACT PLAUD tools` line will change with the default `toolNames`.
- These remaining `get_recording` references are pins 02-23/02-24 change: the `GET_RECORDING` enum entry, `FakePlaud.PHASE1_TOOLS`, HttpGuardTest `plaudToolEnumIsReadOnly`, and the `toolNames` in PlaudMcpClientTest `toolsListLoggedAndMissingToolGated`. PlaudGetFileTest keeps one deliberate `"get_recording"` negative assertion.
- `PlaudMcpClient` now has `notReadyShapeLogged` (once per instance; `initialize()` does not reset it).
- WINDOWS #41 stays **open** until the 02-11/02-12 live runs capture `FACT PLAUD duration_unit` (and `audio container`). WINDOWS #35/#39 are unchanged here.
- `requirements.mark-complete` (SYNC-01, SYNC-02) is **not** run. Both are phase-level requirements and `done_requires_ci_gate: true` applies, as in 02-21.

## Threat Flags

None. The plan's threat register covers the only new surface (the get_file reply and the presigned URL). T-02-22-1..5 are mitigated and tested. T-02-22-6 is accepted, and the guard line proves the accelerate host passes.

## Self-Check: PASSED

- FOUND: shared/src/jvmTest/kotlin/com/markxailabs/markora/plaud/PlaudGetFileTest.kt
- FOUND: b1256ec, 47f46d8, 372e183, 4e53541, bd53db3, 0b1c07d, d0361f7, f8efd30
- `git rev-list --count a5129a2..HEAD` = 8 before this docs commit
