---
phase: 03-transcription
plan: 01
subsystem: database
status: complete
tags: [room3, schema-v2, automigration, job-lane, money-ledger, deepgram]
requires:
  - phase: 02-vault-and-import
    provides: "schema v1, the job table with JobRunner and its leases, DownloadJob, AppGraph's wake and timer"
provides:
  - "Schema v2: transcript, transcript_chunk, provider_request, speaker, transcript_segment, transcript_edit; exported 2.json; AutoMigration(1, 2) that only creates"
  - "ProviderRequestDao: one guarded UPDATE per state change; the raw answer and DONE in one statement; enum ProviderRequestState"
  - "TranscriptDao: runs, parts, speakers, lines without word blobs, one line's words, edits, the current run"
  - "JobKind.TRANSCRIBE and JobDao.enqueueTranscript (one job per run)"
  - "due, nextWakeAt, runNow, unblockIfSpace take kinds; JobRunner.kinds is the one source of them"
affects: [03-02, 03-06, 03-07, 03-11, 03-13, 03-26, 03-27, 03-28]
estimate:
  tokens: 90000
actuals:
  tokens: 21900
  tasks: 2
  commits: 4
plan_head_before: b832ecc4fd112cd888425ac0aff7fcf209eb68c4
tech-stack:
  added: []
  patterns:
    - "A ledger statement names the states it may leave and returns the row count; 0 means a late writer changed nothing"
    - "A lane passes JobRunner.kinds to every statement that is not keyed by a job id"
key-files:
  created:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/TranscriptEntities.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/TranscriptDao.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/ProviderRequestDao.kt
    - shared/schemas/com.markxailabs.markora.db.VaultDatabase/2.json
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/db/TranscriptRunTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/jobs/LaneKindsTest.kt
  modified:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/JobDao.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/VaultDatabase.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/jobs/JobRunner.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/AppGraph.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/app/AppGraphE2ETest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/vault/DownloadJobTest.kt
key-decisions:
  - "AutoMigration(1, 2) is used as planned; no hand-written migration was needed"
  - "markFailed leaves only UPLOADING and SENT: a late error on a LOST row does not change it, a late answer does (LOST to DONE)"
  - "JobRunner exposes kinds, and AppGraph passes jobRunner.kinds instead of naming the download kind a second time"
patterns-established:
  - "Red runs use statements that are wrong on purpose, so a case fails on its assertion and not on a missing class"
requirements-completed: [STT-01, STT-02]
coverage:
  - id: D1
    description: "A run goes in as a job, is carried out by a runner, is stored with its raw answer and reads back as ordered lines"
    requirement: "STT-02"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/db/TranscriptRunTest.kt#runThroughTheLane"
        status: pass
    human_judgment: false
  - id: D2
    description: "The raw answer and DONE are written by one UPDATE; ledger rows only move forward"
    requirement: "STT-01"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/db/TranscriptRunTest.kt#answerAndDoneTogether"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/db/TranscriptRunTest.kt#aRequestMovesForwardOnly"
        status: pass
    human_judgment: false
  - id: D3
    description: "The newest completed run is current; asking twice for one run gives one job"
    requirement: "STT-01"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/db/TranscriptRunTest.kt#newerRunWins"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/db/TranscriptRunTest.kt#askedTwiceOneJob"
        status: pass
    human_judgment: false
  - id: D4
    description: "Job kinds do not mix, so downloads behave as before, a download held by a full disk included"
    requirement: "STT-01"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/jobs/LaneKindsTest.kt#fullDiskHoldBelongsToItsLane"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/AppGraphE2ETest.kt"
        status: pass
    human_judgment: false
  - id: D5
    description: "Schema v2 only adds; 1.json is byte-identical to main"
    verification:
      - kind: other
        ref: "bash scripts/schema-freeze-check.sh"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/db/MigrationTest.kt#v1FromExportedSchemaOpensWithTablesIndicesAndRows"
        status: pass
    human_judgment: false
  - id: D6
    description: "Draft pull request open and CI green on a head that contains this plan"
    verification:
      - kind: other
        ref: "gh run watch on the pushed head (orchestrator)"
        status: unknown
    human_judgment: true
    rationale: "Push, pull request and CI wait belong to the orchestrator and had not happened when this was written"
duration: 1h 32m (including a network cut)
completed: 2026-12-29
---

# Phase 3 Plan 01: Data layer and job lane Summary

**Schema v2 with six transcript tables behind a create-only auto migration, a money ledger whose answer and DONE are one UPDATE, and a job table two lanes can share without touching each other's rows.**

Both tasks are done, except three steps of Task 2 that belong to the orchestrator: push, draft pull request, CI verdict. Those are **still open**.

| Commit | What |
|---|---|
| `f97a6a0` | test: one run through the job lane and the new tables |
| `e94cc39` | feat: schema v2, DAOs, `TRANSCRIBE`, `enqueueTranscript`, `2.json` |
| `62b8982` | test: `LaneKindsTest`, and the five call sites in two existing suites |
| `c01598d` | feat: `kinds` on `due`, `nextWakeAt`, `runNow`, `unblockIfSpace` |

## Gates

| Check | Exit | Result |
|---|---|---|
| Task 1 `<automated>`, verbatim from the plan | 0 | run before the source commit and again after it (the tracer gate) |
| Task 2 `<automated>`, verbatim from the plan | 0 | `LaneKindsTest`, `JobRunnerTest`, `DownloadJobTest`, `AppGraphE2ETest`; `schema-freeze: ok` |
| Plan `<verification>`, part 1 | 0 | `MigrationTest` 1, `NoDeleteTriggerTest` 3, `VaultCrashTest` 11, `CountsDaoTest` 1, `TranscriptRunTest` 5, `LaneKindsTest` 4, `JobRunnerTest` 5 |
| Plan `<verification>`, part 2 | 0 | `TracerE2ETest` 3, `PrivacyLogTest` 5, `LibraryListRoomUiTest` 4, `DownloadJobTest` 25, `AppGraphE2ETest` 29 |
| `:shared:compileAndroidMain` (extra) | 0 | the Android target compiles with schema v2 |
| `no-delete-scan`, `licence-header-scan`, `app-name-scan` | 0 | clean |

No case was skipped or failed in any of them. All suites ran hidden with `--tests` filters. The plan names no suite that only CI may run.

## Acceptance

| Criterion | Status |
|---|---|
| The four named cases pass and were seen red first | Met; how is described below |
| `1.json` equals main; `2.json` lists the six tables; `agreedAtMs` exists | Met |
| No new dependency in `libs.versions.toml` | Met: identical to `origin/main` |
| No assertion of the three existing suites changed | Met: only the new argument was added at five calls; `JobRunnerTest` is untouched |
| One open draft pull request, CI green on the head | **NOT YET MET (orchestrator step)** |

## The red runs, exactly

- The test file was written before any source file. It was not run alone at that moment, where it could only have failed to compile.
- **First run (cut off by the network drop):** not a valid red. The test itself had a compile error (`execSQL` on the wrong receiver), so no case ran.
- **Second run, Task 1:** the tables and DAOs existed uncommitted, with four statements wrong on purpose: `markDone` did not set the state and also accepted `FAILED`, `currentRun` ignored completion and `activeHlc`, `enqueueTranscript` used a new key each time. All four named cases and one extra case failed on assertions (5 of 5). The test was then committed alone, and the correct statements put back.
- So the cases were seen red before the **working** source existed, not before any source file existed.
- **Task 2, first run:** the `kinds` parameter existed but was ignored: 4 of 4 failed. Two of them failed only because `due` leaked. **Second run**, with `due` right and the other three still wrong: `wakeTimeOfItsOwnKinds`, `runNowLeavesOtherLanesAlone` and `fullDiskHoldBelongsToItsLane` each failed on their own statement.
- Each `test(…)` commit does not compile by itself, because the source follows in the next commit.

## What the real tree does

- Room 3.0.3 accepts the six entities as #c-02-schema has them. Tables, columns, null rules, keys and indices were compared with the contract by reading `2.json`: no difference.
- The generated migration holds 6 `CREATE TABLE` and 9 index statements, and no `DROP`, `ALTER` or `INSERT`. This was read by eye; the automatic check comes with 03-02.
- `MigrationTest` and `NoDeleteTriggerTest` stay green unchanged: a v1 file opens as v2.
- The library query already names `DOWNLOAD_AUDIO` in its job join, so a transcript job does not double a row today.
- `JobKind` lives in `jvmCommonMain`, so `JobDao` in `commonMain` writes `"TRANSCRIBE"` as a word, as it already does for states.
- `useWriterConnection` gives no `execSQL`; tests use `usePrepared(sql) { it.step() }`.

## Decisions Made

- `markFailed` does not touch a `LOST` row. #c-05-ledger does not say it either way. A late error after a loss proves nothing about the charge, so the row keeps counting as possibly charged.
- The two startup statements (`failUploading`, `loseSent`) and `agree` are in the DAO because #c-05-ledger names them. Nothing calls them yet; `Ledger` does from 03-28 and 03-06.
- `ProviderRequestEntity.toString()` leaves out `payloadKey` and the provider's request id, which #c-15-privacy bans from logs.

## Deviations from Plan

- **One test case more than planned:** `aRequestMovesForwardOnly` checks the states each ledger statement may leave.
- **`AppGraph` passes `jobRunner.kinds`** instead of naming the download kind. The value is the same, and it cannot drift from the runner.
- **Private helper `newJob`** in `JobDao.kt`, so `enqueue` and `enqueueTranscript` do not repeat 18 fields.

**Total deviations:** 3 small ones, none in schema, contract or dependencies.

## Issues Encountered

- The session was cut once by a network drop. The first Gradle run took 33 minutes of wall time in that window; later runs took 18 seconds to 2 minutes. No file was lost.
- The extra Android compile was started without the `UIElement` option of the local-run rule. It compiles only and opens no window.

## Not verified, and what later plans must know

- **CI has not judged this code.** The whole `./gradlew check` and `desktop-macos` were not run here.
- **The six new tables have no triggers yet.** Until 03-02 the database itself refuses neither a delete there nor a double send.
- STT-01 and STT-02 are copied into `requirements-completed` as the template asks. They are **not** finished: the plans after this one also declare them, and REQUIREMENTS.md stays pending until the last of those is done.
- No money was spent and no request was made.

## Known Stubs

None.

## Next Phase Readiness

The data layer is ready for 03-26 and 03-27. Signatures: `due(kinds, nowMs, limit)`, `nextWakeAt(kinds)`, `runNow(kinds, nowMs)`, `unblockIfSpace(kinds, freeBytes, marginBytes, nowMs)`.

## Self-Check: PASSED

The six created files exist, the four commits are in `git log`, and both gates were run again after the last source change or on the same tree.
