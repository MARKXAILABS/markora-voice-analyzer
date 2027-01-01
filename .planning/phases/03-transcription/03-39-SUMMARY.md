---
phase: 03-transcription
plan: 39
subsystem: transcription
status: complete
tags: [outcome-table, money-ledger, retry-cap, credit-hold, deepgram]
requires:
  - phase: 03-transcription
    provides: "03-06: Ledger.decide, agree, the sweep, Retry.local; 03-28: DeepgramClient, TranscribeJob; 03-03: SttPrice; 03-41: provider_request.recordingId and the one way in"
provides:
  - "The outcome table of #c-06-http in TranscribeJob, total for 200 to 599"
  - "Ledger.MAX_COMPLETE_5XX, Ledger.unnamed(status), Ledger.agreeAfterCap; costMicroUsd written by markSent"
  - "TranscribeRequests.retry, keyChanged, tryNow, appOpened; JobDao.unblockTranscripts; the APP_OPEN step in AppGraph.wake"
  - "JobOutcome.Retry.madeProgress; DeepgramClient.keyProblem"
affects: [03-07, 03-11, 03-16, 03-32]
estimate:
  tokens: 85000
actuals:
  tokens: 17400
  tasks: 2
  commits: 4
plan_head_before: c79e032c0746cbb3279cbd47adf7c8be9d9a2f32
tech-stack:
  added: []
  patterns:
    - "One list of the statuses without a row of their own (Ledger.unnamed): the job's table and the cap both ask it"
key-files:
  created:
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TranscribeOutcomeTest.kt
  modified:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/JobDao.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/ProviderRequestDao.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/AppGraph.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/jobs/JobRunner.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/DeepgramClient.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/Ledger.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/TranscribeJob.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/TranscribeRequests.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TranscribeLaneTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TranscribeTracerTest.kt
key-decisions:
  - "A locked key store is seen before the gate is asked; a missing key is answered after it, because an older desktop test asks the gate without a key"
  - "The cap is one count for both default rows, over the rows since the user's last yes; the newest row gives the word"
  - "retry says yes only to more refusals: a run held as MAYBE_CHARGED needs tryAgainAnyway"
requirements-completed: [] # STT-01 is not finished by this plan
coverage:
  - id: D1
    description: "Every HTTP status and every break has exactly one outcome in the ledger and in the job"
    requirement: "STT-01"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TranscribeOutcomeTest.kt#everyRowOfTheTable"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TranscribeOutcomeTest.kt#everyStatusHasARow"
        status: pass
    human_judgment: false
  - id: D2
    description: "Every complete upload stores its estimate, by the rate of the run's language"
    requirement: "STT-01"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TranscribeOutcomeTest.kt#costByLanguage"
        status: pass
    human_judgment: false
  - id: D3
    description: "A part goes out at most three times into server errors and unnamed statuses; the user's Retry allows three more"
    requirement: "STT-01"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TranscribeOutcomeTest.kt#fiveHundredsStopAtThree"
        status: pass
    human_judgment: false
  - id: D4
    description: "A run held for missing credit is asked about once for each opening and each Try now, and never in between"
    requirement: "STT-01"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TranscribeLaneTest.kt#creditHoldIsCheckedOnOpen"
        status: pass
    human_judgment: false
duration: not measured (the start was not recorded)
completed: 2026-12-30
---

# Phase 3 Plan 39: The outcome table and its bounds Summary

**Every answer of Deepgram has one defined next step, no part goes out more than three times into errors by itself, and a hold ends only with its own cause.**

Both tasks are done and nothing is open.

## Commits

| Commit | What |
|---|---|
| `9e785d0` | test: the 15 rows, every status, the cost, and the changed tracer rows |
| `619875a` | feat: the outcome table, the cost, `madeProgress`, the look at the key |
| `6559f7f` | test: the cap, the four acts, the credit hold, the tracer's two capped rows |
| `90e19e2` | feat: the cap, `retry`, `keyChanged`, `tryNow`, `appOpened`, the APP_OPEN step |

## Gates

| Check | Exit |
|---|---|
| `<automated>` block of Task 1, verbatim | 0 |
| `<automated>` block of Task 2, verbatim | 0 |
| `:shared:jvmTest`, the suites of the plan's `<verification>`: `TranscriptRunTest` (5), `RequestCostTest` (2), `ProviderRequestTriggerTest` (25), `ProviderRequestOpenTest` (2), `TranscribeCrashTest` (11), `DownloadJobTest` (25), `AppGraphE2ETest` (29), `PrivacyLogTest` (5); with them `TranscribeTracerTest` (13), `JobRunnerTest` (5), `FolderOpsTest`, `NoDeleteTriggerTest`, `DeepgramUploadEngineTest`, `LaneKindsTest`: 0 failed | 0 |
| `:desktopApp:jvmTest` with `*SpendLedgerTest` and `*DesktopPlatformTest` | 0 |
| `:shared:compileAndroidMain :desktopApp:compileTestKotlinJvm` | 0 |
| no-delete, schema-freeze, licence-header, app-name scans | 0 |
| `tools/privacy-files.sh` | 0 |
| `git diff --exit-code -- shared/schemas` | 0 |

- CI only: the whole shared suite with the other UI tests that wake the app with APP_OPEN (`LibraryUiTest`, `SyncBannerUiTest`, `AdaptiveShellUiTest`, `TranscriptTapUiTest`), and the window, focus, Keychain and audio suites.
- `TranscribeResendTest` passes unchanged with the cap in place. `everyAllowedSendIsAccepted` now walks 1,808 and 1,867 sequences of six steps (2,184 before), because the cap ends some of them; none was refused.
- No case of `JobRunnerTest` or `DownloadJobTest` changed. `madeProgress` is tested in `TranscribeOutcomeTest`, where the gate looks for it, so `JobRunnerTest.kt` was not touched.

## Changed rows of an older test

All in `TranscribeTracerTest`, each by a line of #c-06-http. No row was deleted.

| Case | Row | Before | Now | Contract line |
|---|---|---|---|---|
| `oneSendWhateverTheAnswer` | 503 | 1 request, FAILED, HTTP_5XX | 3 requests, FAILED, HTTP_5XX | "500 to 599 except 504": at most 3 complete uploads, then `Failed(HTTP_5XX)` |
| | 404 | 1 request, FAILED, HTTP_4XX | 3 requests, FAILED, HTTP_4XX | "every status not named here": the same cap, then `Failed(HTTP_4XX)` |
| | 400 | FAILED, HTTP_4XX | FAILED, REJECTED_AUDIO | "400, 413, 415" |
| | 402 | FAILED, HTTP_4XX | BLOCKED, NO_CREDIT | "402" |
| | 202, 401 | | word for word as they were | |
| `runFactsHoldNoText` | the 400 run | error HTTP_4XX | error REJECTED_AUDIO | "400, 413, 415" |
| `nothingLeavesWithoutKeyAudioOrLeave` | no key | one FAILED row | no row | "401, 403, no key": ledger `FAILED` / none |

- 503 and 404 changed in two steps: after Task 1 they read 2 requests in 2 passes and QUEUED, and with the cap of Task 2 they read as above. The case now makes six passes instead of two, for all six rows.
- The case keeps its name, though two rows now go out three times. Its KDoc says so.

## The key and the gate

- **Locked key store: seen before the gate.** No ledger row, no question to the gate, so the proof runner's money file gains no line for a try that sends nothing. `lockedKeychainIsNotNoKey` counts 0 questions over three tries.
- **No key at all: answered after the gate, and before the row.** Two cases of the desktop `SpendLedgerTest` (`aRunAsksTheLedgerFirst`, `aRefusedRunWaitsForItsState`) run without a key and expect the gate to be asked; they are not in this plan's list and stand as they were. What remains is one line for such a run, once: it is BLOCKED then and not tried again by itself.
- A key that goes away between the look and the request ends the open row as FAILED (`keyGoneAfterTheLook`).

## Red runs

- Task 1: 9 of 24 cases red for their own reason. To compile, the two new parameters were in the source and did nothing.
- Task 2: 6 of 36 cases red, with the four new acts there and doing nothing. `brokenUploadsDoNotUseTheCap` and `retryIsNoYesToASecondCharge` were green from the start: they guard against a cap or a Retry that does too much.
- Each `test` commit therefore compiles only together with the `feat` commit after it.
- `costByLanguage` was seen red three times with planted faults, all taken out again: 0 stored gave 0 and 0; the `multi` rate for both gave 174 and 174; the rest cut off gave 173 and 143.
- One more planted fault: the credit hold freed by every wake but SYNC_NOW. `creditHoldIsCheckedOnOpen` saw 3 requests instead of 1.
- `check tdd-red-evidence`: MEASUREMENT UNAVAILABLE: it reads TAP output, Gradle writes JUnit XML.

## Deviations from Plan

- **`DeepgramClient.kt` changed, not in the plan's list** (`keyProblem`). C-06 asks for no row without a key, so the key must be looked at before the row is opened.
- **The table's last two branches stand in `Ledger.unnamed`**, not in `TranscribeJob`. The job's `else` asks that function, and so does the cap: the plan wants one function for both, and the two rows would otherwise be written twice.
- **Three cases more than the plan names:** `keyGoneAfterTheLook`, `retryAfterTheCapKeepsTheLink`, `retryIsNoYesToASecondCharge`.
- No defect was found in a trigger or a contract.

## What later plans must know

- 03-07: `creditHoldIsCheckedOnOpen` already calls `wakeTranscribe` after the four other wakes, and waits on the job's state. It needs no change when every wake starts the lane.
- 03-07: APP_OPEN starts the lane on every opening now, also when no run is held. The other reasons do not yet.
- 03-11: return `Retry(madeProgress = true)` when a part was finished; nothing returns it yet. A 504 still goes back to `decide` as a lost answer.
- 03-16 calls `keyChanged`; 03-32 calls `retry` and `tryNow`. All three start the lane themselves.
- The third refusal ends as a retry; the next pass, two minutes later at that attempt, turns it into FAILED, as 03-06 does for MAYBE_CHARGED.

## Not verified

- Nothing was sent to Deepgram, and nothing ran on the phone; the Android sources were compiled.
- That a timer, the worker, a sync or an import never asks about a credit hold is proven here only for a lane that is started by hand after them. 03-07 proves it with the real wakes.

## Self-Check: PASSED

The created file and the ten changed ones exist, and the four commits are on the branch.
