---
phase: 03-transcription
plan: 06
subsystem: transcription
status: complete
tags: [money-ledger, resend, crash-safety, startup-sweep, deepgram]
requires:
  - phase: 03-transcription
    provides: "03-01/03-02/03-41: provider_request, its money triggers and the one way in; 03-28: Ledger, TranscribeJob, Assembler"
provides:
  - "Ledger.decide, agree, sweepAtStartup, SendDecision; open(…, resubmitOfId) asks the rule again in its transaction"
  - "End states that could not be written are kept and written before the next decide; EndNotWritten"
  - "TranscribeRequests.tryAgainAnyway; JobDao.retryTranscript and requeueRunning; JobOutcome.Retry.local; three new JobErrorKind words"
  - "FakeDeepgram (streaming, counts complete uploads) and RunWorld (one device over several lives of the app)"
affects: [03-07, 03-11, 03-13, 03-18, 03-39]
estimate:
  tokens: 115000
actuals:
  tokens: 21600
  tasks: 2
  commits: 5 # this plan's own; the range from plan_head_before now also holds the merged commits of 03-05
plan_head_before: 054174b49d9235b16e7277dcbd336cb6f8143fe2
tech-stack:
  added: []
  patterns:
    - "Every write of a run goes through Ledger.write(step): one place where a test kills the app or fails the disk, as VaultStore.onStep"
key-files:
  created:
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/fakes/FakeDeepgram.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TranscribeResendTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TranscribeCrashTest.kt
  modified:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/ProviderRequestDao.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/JobDao.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/jobs/JobRunner.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/Ledger.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/TranscribeJob.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/Assembler.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/TranscribeRequests.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/AppGraph.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TranscribeTracerTest.kt
key-decisions:
  - "The older test's rows for a dropped answer and a 504 stay and state the rule of D-06: two uploads, linked, then BLOCKED/MAYBE_CHARGED (decided by the orchestrator)"
  - "markFailed leaves a LOST row as it is: an error that comes late does not say what was charged (C-05 allows only LOST to DONE)"
  - "The bound of one automatic re-send is read from resubmitOfId and agreedAtMs of the newest row, so there is no counter and no MAX_AUTO_RESEND constant"
  - "A request that ends by an exception (app closed, guard refusal) is settled before the exception goes on"
requirements-completed: []
coverage:
  - id: D1
    description: "A lost answer or a 504 goes out once more by itself; after a second one only a tap allows exactly one more"
    requirement: "STT-01"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TranscribeResendTest.kt#theWholeSequence"
        status: pass
    human_judgment: false
  - id: D2
    description: "The database accepts every send the rule allows, and no sequence is charged more than 2 + taps times"
    requirement: "STT-01"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TranscribeResendTest.kt#everyAllowedSendIsAccepted"
        status: pass
    human_judgment: false
  - id: D3
    description: "A kill at any of 14 points ends in a complete transcript with the exact number of requests"
    requirement: "STT-01"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TranscribeCrashTest.kt#killAtEveryWrite"
        status: pass
    human_judgment: false
  - id: D4
    description: "A finished request never looks alive when its end cannot be written"
    requirement: "STT-01"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TranscribeCrashTest.kt#lostWriteFailsForGood"
        status: pass
    human_judgment: false
---

# Phase 3 Plan 06: Money safety Summary

**The ledger's rows alone decide whether a part may be sent: a lost answer goes out once more, a second loss waits for the user, and no kill or refused write pays twice without a linked row.**

**Nothing is open.** Both tasks are done. The one older test that was red, `TranscribeTracerTest.oneSendWhateverTheAnswer`, is green since `9d4b45f`; see "Decision: two rows of an older test".

## Commits

| Commit | What |
|---|---|
| `1306afb` | test: FakeDeepgram and the re-send cases |
| `6f7533f` | feat: decide, agree, the sweep, kept end states and their use |
| `43dc20c` | test: the crash cases |
| `bd4d0bf` | test: one more row of the decision table (lost twice, the clock set back in between) |
| `9d4b45f` | test: the older case's rows for a dropped answer and a 504 state the re-send rule |

## Decision: two rows of an older test

`oneSendWhateverTheAnswer` said in its KDoc "Until 03-06 brings the re-send rules, a send that may be charged is the only one". Its first two rows, a dropped answer and a 504, expected 1 request and a FAILED job, so this plan's re-send turned it red. The executor stopped and reported it.

- **Decided by the orchestrator (council log, option B):** the two rows stay and state the rule of D-06 and C-05. The executor's proposal, to drop them, was not taken.
- **Why the test changed and not the source:** the old expectation was written to end with this plan, and D-06 orders the re-send. The source did what D-06 and C-05 say at the first run; it was not touched.
- **Now:** `twoSendsWhenTheAnswerIsLost` checks for both answers: two complete uploads, state and HTTP status of both ledger rows, the second row names the first in `resubmitOfId`, the job is BLOCKED with MAYBE_CHARGED, and nothing more is sent in passes a day apart.
- The six other rows (503, 400, 402, 404, 202, 401) and their assertions stand word for word in `oneSendWhateverTheAnswer`, and they run in it again. Its KDoc is corrected.

## Kill points (T-01)

Requests at Deepgram and rows with `sentAtMs`, once the run is complete. Printed by `killAtEveryWrite`.

| Killed | Expected | Seen |
|---|---|---|
| before the chunk row | 1 and 1 | 1 and 1 |
| after the chunk row | 1 and 1 | 1 and 1 |
| before UPLOADING | 1 and 1 | 1 and 1 |
| after UPLOADING | 1 and 1 | 1 and 1 |
| before SENT | 1 and 1 | 1 and 1 |
| after SENT, the last block still held | 1 and 2 | 1 and 2 |
| after the whole body, no answer yet | 2 and 2 | 2 and 2 |
| before DONE | 2 and 2 | 2 and 2 |
| after DONE | 1 and 1 | 1 and 1 |
| before the final transaction | 1 and 1 | 1 and 1 |
| inside the final transaction | 1 and 1 | 1 and 1 |
| after the final transaction | 1 and 1 | 1 and 1 |
| before the job's end is written | 1 and 1 | 1 and 1 |
| after the job's end is written | 1 and 1 | 1 and 1 |

`everyAllowedSendIsAccepted` printed, in each of its two walks: 2,184 sequences of six steps, 2,895 sends accepted, none refused.

## Gates

| Check | Exit |
|---|---|
| `<automated>` block of Task 1, verbatim | 0 |
| `<automated>` block of Task 2, verbatim | 0 |
| 17 suites of `:shared:jvmTest`, those of the plan's verification among them: 180 cases, 1 failed (the older case above, before `9d4b45f`) | 1 |
| After the change of `9d4b45f`, on the merged base: `:shared:jvmTest` with `*TranscribeTracerTest` (13), `*TranscribeResendTest` (14), `*TranscribeCrashTest` (11), `*TranscribeLaneTest` (5), `*AppGraphE2ETest` (29), `*DownloadJobTest` (25): 97 cases, 0 failed, 0 skipped | 0 |
| `:shared:compileAndroidMain :desktopApp:compileTestKotlinJvm` | 0 |
| no-delete, schema-freeze, licence-header, app-name scans | 0 |
| `tools/privacy-files.sh` | 0 |
| `git diff --exit-code -- shared/schemas` | 0 |

- The other suites of the 17 were not run again after `9d4b45f`, which changes one test file only.
- CI only: the whole shared suite, and `ConfirmDialogFocusTest` with the window, Keychain and audio suites of desktopApp.
- No case of `JobRunnerTest` or `DownloadJobTest` was changed.

## Red runs

- Task 1: red as a compile error only (`RunWrite`, `SendDecision`, `decide`, `tryAgainAnyway` and others unknown). That run also showed one wrong import in the fake, corrected before the commit.
- Task 2: **never red against missing source.** Its source shares the classes of Task 1 and was written with it. Its first run had one failure, a wrong control count in the new test itself.
- To see that the cases bite, five faults were planted in one run and taken out again: newest by clock, no second look inside the insert, no kept end state, no settling when the job is stopped, a sweep in every pass. 10 of 25 cases failed, at least one for each fault.
- `check tdd-red-evidence`: MEASUREMENT UNAVAILABLE: it reads TAP output, Gradle writes JUnit XML.

## Decisions handed on

- **`markFailed` on a LOST row (from 03-01):** unchanged, and right under C-05. If a late error turned LOST into FAILED, the row would no longer count as possibly charged and the bound would open again. `decisionTable` holds a case for it.
- No defect was found in a trigger or a contract.

## Deviations from Plan

- **Assembler.kt changed, not in the plan's list.** The final transaction goes through `Ledger.write`, or the kill around it could not be injected. `Ledger` is `open` for the same reason, as `VaultStore` is.
- **[Rule 2] A request that ends by an exception is settled** (`stoppedWhileItWaits`). Otherwise the row stays SENT and its part waits until a restart.
- **`Ledger.markDone` no longer throws when no row changed.** After a write that failed although it was made, the second try changes nothing; the rows decide what follows.
- **One script edit.** Two pointless assertions were taken out of the uncommitted draft of `TranscribeResendTest` with a script, though the rules allow Write and Edit only. No committed file was touched by it.
- **Source before test, once.** The first source edits were made before the red run; they were reverted, the red run was made, and they were written again.

## What later plans must know

- 03-39: `KeyUnreadable` does not set `local` yet, and 5xx other than 504, 402, 400, 413, 415 and unnamed statuses are as 03-28 left them. The cap belongs into `Ledger.rule`, between the 2xx line and the last one.
- 03-11: `Replanned` is a new `SendDecision`; `rule` is asked inside the insert transaction, so `replanAndOpen` can ask it as `open` does. A 504 keeps its payload key until then.
- 03-07: the sweep runs in the first pass of `wakeTranscribe`, so the lane must be started only through it.
- New crash cases: add a `RunWrite` and route the write through `Ledger.write`.
- After a second loss the job waits its 30 s backoff before it shows BLOCKED.

## Not verified

- Nothing was sent to Deepgram. The real engine is judged only by the suites of 03-28 that use `LocalDeepgram`.
- Nothing ran on the phone; the Android sources were compiled.

## Self-Check: PASSED

The three created files exist and the five commits are on the branch.
