---
phase: 03-transcription
plan: 09
subsystem: transcription
status: complete
tags: [transcript-state, library-query, room, screen-reader]
requires:
  - phase: 03-transcription
    provides: "03-01: the transcript tables and enqueueTranscript; 03-07: makeCurrent, runs with one job each; 03-39: the error words of a held or failed run"
provides:
  - "TranscriptState, deriveTranscriptState, transcriptPct, transcriptStateWord (the seven fixed words) in transcript/TranscriptState.kt"
  - "LibraryRow and LIBRARY_ROWS: the newest TRANSCRIBE job, the current run, and whether that run has a line, one row per recording"
  - "RecordingRowModel.transcriptState and transcriptPct; rowSummary says the transcript's word after the vault's"
  - "CURRENT_RUN: the one SQL definition of a recording's current run"
affects: [03-29, 03-30, 03-32]
estimate:
  tokens: 80000
actuals:
  tokens: 9765
  tasks: 1
  commits: 2
plan_head_before: f4b1462be0aeee2af6f7042262e9dc222e686fa2
tech-stack:
  added: []
  patterns:
    - "A query whose text a test must read is an internal const that the @Query names, so the test explains the same text that Room runs"
key-files:
  created:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/transcript/TranscriptState.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/transcript/TranscriptStateTest.kt
  modified:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/RecordingDao.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/TranscriptDao.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/RecordingRow.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/LibraryController.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/library/LibraryQueryTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/app/LibraryControllerTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/privacy/ToStringPrivacyTest.kt
key-decisions:
  - "The words stand beside the enum in transcript/, because the row's spoken summary needs them before 03-29 draws the badge"
  - "A run at work with all parts finished says 99%, never 100: its lines are not there yet"
requirements-completed: [UI-03]
coverage:
  - id: D1
    description: "Every recording has one transcript state by the fixed precedence, and the audio's state is not touched by it"
    requirement: "UI-03"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcript/TranscriptStateTest.kt#precedence"
        status: pass
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcript/TranscriptStateTest.kt#percentOnlyWithSeveralParts"
        status: pass
    human_judgment: false
  - id: D2
    description: "Any number of runs is one library row with a stable state, also at 10,000 recordings"
    requirement: "UI-03"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/library/LibraryQueryTest.kt#twoRunsOneRow"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/library/LibraryQueryTest.kt#sameMillisecondIsStable"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/library/LibraryQueryTest.kt#tenThousandRows"
        status: pass
    human_judgment: false
  - id: D3
    description: "The spoken summary of a row names the transcript's word after the vault's"
    requirement: "UI-03"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/LibraryControllerTest.kt#rowSaysTheTranscriptWord"
        status: pass
    human_judgment: false
duration: 5 min from the first edit to the source commit; the reading before it took about 2 min
completed: 2026-12-30
---

# Phase 3 Plan 09: One transcript state per recording Summary

**Every library row now carries one transcript state, worked out from the stored runs and jobs in the same query as the audio's state, and a screen reader hears it after "Safe".**

The one task is done. **Open, and the orchestrator's:** push, pull request, CI. No money was spent.

## Commits

| Commit | What |
|---|---|
| `6c2c782` | test: the precedence, one row for many runs, the query plan, the spoken word |
| `eeb704f` | feat: `TranscriptState`, the library query, the row model and its summary |

## Gates

| Check | Exit |
|---|---|
| `<automated>` block of Task 1, verbatim, on the final source tree: `TranscriptStateTest` (3), `LibraryQueryTest` (21), `LibraryControllerTest` (11), `ToStringPrivacyTest` (3), `CountsDaoTest` (1) | 0 |
| `:shared:jvmTest`, the plan's `<verification>`: `LibraryScreenUiTest` (18), `LibraryListRoomUiTest` (4), `LibraryUiTest` (17), `RecordingDetailUiTest` (14), `AdaptiveShellUiTest` (17), `RenderBackstopTest` (9), `FolderNamesUiTest` (4), `FolderOpsTest` (7), `VaultStateTest` (15) | 0 |
| `:shared:jvmTest`, same run, not asked for by the plan: `VaultStateBadgeUiTest` (5), `TranscriptRunTest` (5), `TranscribeRequestsTest` (9), `TranscriptControllerTest` (5), `TranscribeLaneTest` (6), `TwoLaneTest` (10), `AppGraphE2ETest` (29), `DownloadJobTest` (25), `ProviderRequestOpenTest` (2), `NoDeleteTriggerTest` (10), `MigrationTest` (3), `PrivacyLogTest` (5) | 0 |
| `:desktopApp:compileKotlinJvm :desktopApp:compileTestKotlinJvm :shared:compileAndroidMain :androidApp:compileDebugUnitTestKotlin` | 0 |
| `:androidApp:testDebugUnitTest --tests '*DownloadsAppearTest'` (3) | 0 |
| no-delete, schema-freeze, licence-header, app-name scans; `tools/privacy-files.sh` | 0 |
| `git diff --exit-code -- shared/schemas` | 0 |

- **CI only:** `MacChromeTest`, the whole shared suite, and the window, focus, Keychain and audio suites.
- No older test outside the plan's list was changed or turned red.

## Acceptance

| Criterion | Status |
|---|---|
| `precedence` holds one case per numbered rule and per row of the D-19 table | Met: rules 1 to 5, and all seven words, each with its own message |
| `VaultStateTest` and its words unchanged | Met: neither `VaultState.kt`, `VaultStateBadge.kt` nor their tests were touched |

## Red runs

- 9 of 38 cases red against stubs that compile and do nothing, each on its own assertion. The `test` commit therefore compiles only together with the `feat` commit after it.
- Two faults planted together and taken out again: the job subquery kept from its index, and its order without the id. `tenThousandRows` and `sameMillisecondIsStable` went red, `twoRunsOneRow` did not.
- `check tdd-red-evidence`: MEASUREMENT UNAVAILABLE: it reads TAP output, Gradle writes JUnit XML.

## The query at 10,000 recordings

- No table is read whole. The job is found through `index_job_recordingId`, the run through `index_transcript_recordingId`, its lines through `index_transcript_segment_transcriptId_idx`. No index is missing, no schema change.
- The whole case, with filling the database, took 0.08 s on this Mac. Not measured on the Fold.

## Deviations from Plan

- **`TranscriptDao.kt` changed, not in the plan's list.** What "current run" means stood there twice as SQL; the library would have been a third copy. It is now one constant, `CURRENT_RUN`, used by all three. The two older statements mean what they meant.
- **`transcriptPct` and `transcriptStateWord` are new functions** in `TranscriptState.kt`. The plan names the rules, not where they live.
- **One case more than the plan names:** `everyWordNamesTheTranscript`. `ToStringPrivacyTest` also checks `RecordingRowModel` now.
- **No STATE.md, ROADMAP.md or REQUIREMENTS.md update:** they belong to the orchestrator.

## A gap in the plan's rule, for the orchestrator

The plan and D-19 say that the **newest** job of a recording decides. An older run can be the one at work:

1. Hindi is asked for and fails. Mixed is asked for and fails.
2. Hindi is asked for again. `request` puts the old Hindi run back in the queue; its job keeps its old creation time.
3. The row says "Transcript failed" (the Mixed job) while Hindi is being transcribed. If Mixed had finished, it would say "Transcribed" and not show the re-run.

- It ends when the run ends: a finished run is found by itself, whichever job is newest. No money and no audio is affected.
- Built as the plan says, because the rule is a locked decision. Read in the source, not shown by a test.
- **My recommendation:** let a job that is at work or waits come before a newer one that has stopped. That is one more term at the front of the subquery's `ORDER BY`, and a line in 03-CONTEXT.md D-19. 03-29 or 03-30 could carry it.

## What later plans must know

- **03-29:** take the words from `transcriptStateWord`; null in `RecordingRowModel.transcriptState` means no badge. `transcriptPct` is null unless a run of several parts is at work, so the 4 dp bar can ask it alone.
- **03-30:** filter on `transcriptState`. The four chips cover all seven states; null fits none of them.
- **03-11:** the percentage reads `job.progressDone` and `progressTotal`, so the total must be the number of all parts. Until then every run has one part and shows no number.
- `NO_SPEECH` means a completed run without any row in `transcript_segment`.
- Rows of the app's own screens already say ", Not transcribed" to a screen reader, though no badge is drawn before 03-29.

## Not verified

- CI has not judged this code. Nothing ran on the Fold or in the packaged Mac app, and no real screen reader was used: the tests read the text that the row hands to it.
- UI-03 is copied into `requirements-completed` as the template asks. It is not finished: the badge (03-29) and the filter (03-30) are still to come.

## Self-Check: PASSED

The two new files exist, both commits are on the branch, and the gates above ran on the final source tree.
