---
phase: 03-transcription
plan: 07
subsystem: transcription
status: complete
tags: [two-lanes, retry-timer, background-deadline, hlc-seed, kept-result, observe-runs]
requires:
  - phase: 03-transcription
    provides: "03-03: AppGraph's first transcription lane, TranscribeRequests; 03-06: Ledger, the startup sweep; 03-39: the outcome table, retry, tryNow, appOpened"
provides:
  - "AppGraph: one private Lane class used twice (mutex, pending flag, timer, runner); every wake starts the transcription lane"
  - "AppGraph.wakeAndWait(reason, deadlineMs): waits for both lanes and hands the deadline to the gate; PartGate.MIN_LEFT_MS, PartGate.enoughTime"
  - "HlcStamps and TranscriptDao.greatestHlc: nextHlc suspends until the greatest stored stamp was read"
  - "TranscribeRequests.request complete (kept run becomes current, unfinished run is due now), isPaid"
  - "TranscriptDao.observeRuns with TranscriptRunRow, makeCurrent, isPaid; JobDao.hurryTranscript"
affects: [03-08, 03-10, 03-11, 03-14, 03-16, 03-29, 03-32, 03-35]
estimate:
  tokens: 110000
actuals:
  tokens: 18300
  tasks: 2
  commits: 5
plan_head_before: 806df8d5f917ee29cf678258fedd7f26c09dc413
tech-stack:
  added: []
  patterns:
    - "A lane is a Lane(runner, wakeForTimer); its pass is handed in, so the reason of a wake reaches the download pass only"
key-files:
  created:
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TwoLaneTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TranscribeRequestsTest.kt
  modified:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/JobDao.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/TranscriptDao.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/AppGraph.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/LibraryController.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/core/Hlc.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/Assembler.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/PartGate.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/TranscribeRequests.kt
key-decisions:
  - "The background deadline outlives wakeAndWait, because the lane's timer runs after it. It ends with the next wakeAndWait, with a wake that is not the timer's, or one minute after it has passed"
  - "The deadline is asked before the host's gate, which may write down money"
  - "isPaid means that stored answers exist. A run held as maybe charged or given up is not paid, although a request sends nothing for it either"
requirements-completed: [] # STT-01 and STT-06 are not finished by this plan
coverage:
  - id: D1
    description: "Neither lane waits for the other or fails with it, also with another Plaud account signed in (T-16)"
    requirement: "STT-01"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TwoLaneTest.kt#hangingTranscriptDoesNotBlockSync"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TwoLaneTest.kt#hangingDownloadDoesNotBlockTranscript"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TwoLaneTest.kt#otherPlaudAccountStillTranscribes"
        status: pass
    human_judgment: false
  - id: D2
    description: "The lane wakes itself for a retry without a Plaud sync, and runs two recordings at most"
    requirement: "STT-01"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TwoLaneTest.kt#retryTimerRunsTheLaneOnly"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TwoLaneTest.kt#atMostTwoAtOnce"
        status: pass
    human_judgment: false
  - id: D3
    description: "A stamp made after a restart sorts after everything stored, also with a clock that was set back"
    requirement: "STT-06"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TwoLaneTest.kt#hlcAfterClockSetBack"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TwoLaneTest.kt#firstStampWaitsForTheSeed"
        status: pass
    human_judgment: false
  - id: D4
    description: "Asking again with the same audio and language is free and shows the kept result; two taps are one run"
    requirement: "STT-01"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TranscribeRequestsTest.kt#sameSettingsKeptResult"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TranscribeRequestsTest.kt#twoTapsOneRun"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TranscribeRequestsTest.kt#isPaidMatchesRequest"
        status: pass
    human_judgment: false
  - id: D5
    description: "One query gives every fact that the transcript card shows about a run"
    requirement: "STT-01"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TranscribeRequestsTest.kt#observeRunsTellsWhy"
        status: pass
    human_judgment: false
duration: 17 min from the first test to the last source commit; the reading before it was not measured
completed: 2026-12-30
---

# Phase 3 Plan 07: Two lanes and free repeats Summary

**Transcripts have a lane with its own timer that no download can stall, and asking again for a paid setting shows the kept result and sends nothing.**

Both tasks are done.

## Commits

| Commit | What |
|---|---|
| `285c3d4` | test: ten cases for the two lanes, the deadline and the stamps |
| `dc9172f` | test: the retry case owns the pass that sets its timer |
| `1ee4434` | feat: the Lane class, `wakeAndWait` with its deadline, the HLC seed |
| `3b729d9` | test: nine cases for asking again and for the rows behind the card |
| `ac9d75f` | feat: `request`, `isPaid`, `observeRuns` |

The message of `dc9172f` says "1 of 12 runs failed". That number is wrong: it was 1 of the 5 runs up to then.

## Gates

| Check | Exit |
|---|---|
| `<automated>` block of Task 1, verbatim, again after Task 2 | 0 |
| `<automated>` block of Task 2, verbatim | 0 |
| `:shared:jvmTest`, the plan's `<verification>`: `SettingsControllerTest` (3), `LibraryControllerTest` (10), `JobRunnerTest` (5) | 0 |
| `:shared:jvmTest`: `TranscribeCrashTest` (11), `TranscribeOutcomeTest` (17), `TranscribeTracerTest` (13), `TranscribeResendTest` (14), `LaneKindsTest` (4), `TranscriptControllerTest` (5), `TranscriptRunTest` (5), `FolderOpsTest` (7), `PrivacyLogTest` (5), `ToStringPrivacyTest` (3), `NoDeleteTriggerTest` (10), `DownloadJobTest` (25) | 0 |
| `:desktopApp:compileTestKotlinJvm`, `:desktopApp:jvmTest --tests '*SpendLedgerTest'` (13) | 0 |
| `:shared:compileAndroidMain :androidApp:compileDebugKotlin` | 0 |
| `:androidApp:testDebugUnitTest`: `DownloadsAppearTest` (3), `HostGatesTest` (5) | 0 |
| no-delete, schema-freeze, licence-header, app-name scans; `tools/privacy-files.sh` | 0 |
| `git diff --exit-code -- shared/schemas` | 0 |

- `AppGraphE2ETest` (29) and `TranscribeLaneTest` (6, with `creditHoldIsCheckedOnOpen`) pass with their files unchanged.
- After its correction `TwoLaneTest` ran 8 times alone, and 6 times together with `TranscribeRequestsTest`: no failure.
- CI only: the whole shared suite with the other UI tests, and the window, focus, Keychain and audio suites.

## Red runs

- Task 1: 10 of 10 red, each for its own reason. To compile, the new signatures were in the source and did nothing.
- Task 2: 6 of 9 red. `twoTapsOneRun`, `duplicateSharesPayment` and `retryKeepsParts` were green from the start: they guard what 03-28, 03-06 and 03-39 built.
- Each first `test` commit therefore compiles only together with the `feat` commit after it.
- Planted fault, taken out again: the credit hold freed by every wake but SYNC_NOW. `creditHoldIsCheckedOnOpen` saw 3 requests instead of 1, now with the real wakes.
- `check tdd-red-evidence`: MEASUREMENT UNAVAILABLE: it reads TAP output, Gradle writes JUnit XML.

## The race that was found

`retryTimerRunsTheLaneOnly` failed once. Two causes, both removed:

- The test woke the lane while the request's own pass still ran. That wake returns at once by design, and the test then moved the clock before the timer was set. The case now has a pass of its own; what it asserts is unchanged.
- The timer read the clock inside its own coroutine, a moment after the pass had ended. It now reads it when it is set, in both lanes. With a real clock the difference is a few milliseconds.

## Money: a refusal that comes back every 30 s

- A gate that says no leaves the run in WAITING_REMOTE for 30 s, no attempt counted, no ledger row, no upload. The timer asks again about a second after that, for as long as the process lives.
- **The proof runner's ledger gets no line from it.** `SpendLedger.reserve` writes only when it says yes; a no reads the file and leaves it as it was. Its runner stops at the first refusal, usually before the timer fires.
- A yes still costs one line for each send, also for a retry that the timer now starts by itself. That is one line for one request, as before.
- With Android's deadline the host's gate is not asked at all, so a part that would not start is never written down.

## Deviations from Plan

- **Two source files outside the plan's list.** `Assembler.kt`: the type of its `nextHlc` had to suspend too (one word). `core/Hlc.kt`: the class `HlcStamps` stands beside `Hlc`, so that `transcribe` does not depend on `app`.
- **`TranscribeLaneTest.kt` was not touched**, though the plan lists it: nothing in it had to change.
- **`isPaid` is narrower than "exactly when `request` would send nothing".** For a run that was lost twice, or given up after refusals, a request sends nothing either. `isPaid` says false there, because the dialog would otherwise claim a kept result that does not exist. In all other tested situations the two agree, counted at Deepgram.
- **`retryKeepsParts` proves several parts by the ledger's rule**, not through the job: `TranscribeJob` handles one part until 03-11. Through the job it proves a run with its one part done.
- **Two cases more than the plan names:** `failedSweepIsTriedAgain`, `isPaidNeedsEveryPart`.
- **No STATE.md, ROADMAP.md or REQUIREMENTS.md update:** they belong to the orchestrator.
- No defect was found in a trigger or a contract.

## What later plans must know

- **03-10:** `deadlineMs` is a time of the app's clock (start + 9 minutes), not a length. `PartGate.enoughTime(deadlineMs, nowMs)` is the rule its test needs. Pass null when the app is in front: WorkManager also runs then, and a deadline would hold back new parts from minute 3 to minute 10, except after a wake from the app's screens.
- **03-11:** `isPaid` compares `job.progressTotal` with the answered chunk rows. The total must therefore be the number of all parts, planned or not, as #c-10-screen says.
- **03-16:** `request` does not lift the deadline, so an automatic run in the background keeps the 6-minute rule.
- **03-29, 03-32:** a run without a job has no row in `observeRuns`. The counts are `Long`.
- **03-35:** the kept run becomes current inside `request`'s transaction; its edits belong at `makeCurrent`.
- Everything that stamps calls `nextHlc`. It may be called inside a write transaction.
- `request` on a run that waits out a backoff makes it due now and keeps its attempts; on a failed or held one the attempts start at 0.
- A recording asked for during a long run starts when that pass ends (KDoc of `wakeTranscribe`).

## Not verified

- Nothing was sent to Deepgram, and nothing ran on the phone.
- That Android freezes a process soon after its worker has ended is taken from its documented behaviour, not measured. The extra minute after the deadline rests on it.
- A failed or held run still shows "Not transcribed" until 03-32.

## Self-Check: PASSED
