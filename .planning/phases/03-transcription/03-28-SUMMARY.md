---
phase: 03-transcription
plan: 28
subsystem: transcription
status: complete
tags: [deepgram, ogg-opus, money-ledger, job-lane, room3, tracer]
requires:
  - phase: 03-transcription
    provides: "03-26: Ogg writer, spans, payload key, line rule, packed words; 03-27: DeepgramClient on the real engine; 03-41: ProviderRequestDao.open; 03-01: schema v2, job lanes"
provides:
  - "TranscribeJob, the TRANSCRIBE handler for one part: rebuild, one ledger row, one upload, raw answer stored, then lines"
  - "Assembler.assemble(transcriptId): COMPLETED or UNREADABLE, from stored answers only, one transaction"
  - "Ledger: states, answer, open (refuses a part that may be charged already), markSent, markDone, markFailed, markBroken"
  - "TranscribeRequests.request(recordingId, language): Queued, KeptResult, NotSafe, Unknown"
  - "PartGate with OPEN; gzip and gunzip; DeepgramAnswer.parse"
  - "AppGraph.transcripts, transcribeRunner, wakeTranscribe; AppGraph.create(platform, scope, clock, partGate)"
  - "DAO reads ProviderRequestDao.states and TranscriptDao.sameRun"
affects: [03-03, 03-05, 03-06, 03-07, 03-11, 03-13, 03-18, 03-39]
estimate:
  tokens: 100000
actuals:
  tokens: 15654
  tasks: 2
  commits: 6
plan_head_before: 4b4902a272732658de776204a813519b2a6d101a
tech-stack:
  added: []
  patterns:
    - "A lane test runs the whole graph on LocalDeepgram, which answers for every host: a request to Plaud or Drive would be counted there too"
key-files:
  created:
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/TranscribeJob.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/Assembler.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/DeepgramAnswer.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/Gzip.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/Ledger.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/PartGate.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/TranscribeRequests.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TranscribeTracerTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TranscribeLaneTest.kt
  modified:
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/AppGraph.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/TranscriptDao.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/ProviderRequestDao.kt
key-decisions:
  - "The span of the only part ends at the length rounded up, and uploadMs is the length rounded down: no packet is lost, and uploadMs stays the 2,002 that 03-39 expects for plaud-shape.ogg"
  - "Until the re-send rules exist, every answer that may have been charged ends the run: lost, 504, other 5xx"
  - "An answer with words that stand in no utterance is refused as API_CHANGED, or it would pass for a recording without speech"
patterns-established:
  - "The end of a request is written under NonCancellable: closing the app cannot throw away a paid answer that is already here"
requirements-completed: [STT-01, STT-02]
coverage:
  - id: D1
    description: "One short recording goes from the vault to speaker-labelled lines with word times, through one job, one request and one stored answer"
    requirement: "STT-02"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TranscribeTracerTest.kt#shortRecordingEndToEnd"
        status: pass
    human_judgment: false
  - id: D2
    description: "The answer is stored before it is read; an unreadable one stays stored and is not asked for again"
    requirement: "STT-01"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TranscribeTracerTest.kt#answerStoredBeforeParsing"
        status: pass
    human_judgment: false
  - id: D3
    description: "A send that may be charged is the only one for its part"
    requirement: "STT-01"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TranscribeTracerTest.kt#oneSendWhateverTheAnswer"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TranscribeTracerTest.kt#whatIsUnderWayOrPaidIsNotSent"
        status: pass
    human_judgment: false
  - id: D4
    description: "The app graph carries out a request once, in the background, with no Plaud and no Drive request, and leaves the download lane alone"
    requirement: "STT-01"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TranscribeLaneTest.kt"
        status: pass
    human_judgment: false
  - id: D5
    description: "The whole suite, with the Android unit suite, is green in CI on a head that contains this plan"
    verification:
      - kind: other
        ref: "CI on the pull request head (orchestrator)"
        status: unknown
    human_judgment: true
    rationale: "Push and the CI wait belong to the orchestrator and had not happened when this was written"
duration: 13 min (from the first Write; the reading before it was not measured)
completed: 2026-12-29
---

# Phase 3 Plan 28: From the vault to lines in the database Summary

**A recording in the vault becomes speaker-labelled lines with word times: rebuilt Ogg, one upload on the real HTTP engine, the raw answer stored first, then the lines, and the running app does it by itself when asked.**

Both tasks are done. **Open, and the orchestrator's:** push, and CI on the pull request head. No money was spent: every request went to a server on 127.0.0.1, and no real key was read.

| Commit | What |
|---|---|
| `a71e212` | test: nine cases from the vault to the lines |
| `b27f192` | test: the stored answer is a real gzip file |
| `65007f1` | feat: job, assembler, ledger, requests, gate, gzip, two DAO reads |
| `43d19f6` | test: five cases on the assembled graph |
| `a5bb4f8` | feat: the lane in `AppGraph` |
| `430ddaa` | test: the lane logs no text, no key and no id |

## Gates

| Check | Exit | Result |
|---|---|---|
| Task 1 `<automated>`, verbatim | 0 | before the source commit, again as the tracer gate before Task 2, again on the final tree |
| Task 2 `<automated>`, verbatim | 0 | before the source commit and on the final tree: `TranscribeLaneTest` 5, `AppGraphE2ETest` 29, none skipped |
| Plan `<verification>`, local part | 0 | `JobRunnerTest` 5, `DownloadJobTest` 25, `TranscriptRunTest` 5, `RequestCostTest` 2, `ProviderRequestOpenTest` 2, `DeepgramUploadEngineTest` 12, `PrivacyLogTest` 5, `TracerE2ETest` 3, `SettingsControllerTest` 3; none skipped |
| Also run | 0 | `ToStringPrivacyTest` 2, `LaneKindsTest` 4, `NoDeleteTriggerTest` 3 |
| `:shared:compileAndroidMain`, `:desktopApp:jvmTest --tests '*HostApiTest'` | 0 | both hosts still compile against `AppGraph.create` |
| `no-delete-scan`, `schema-freeze-check`, `licence-header-scan`, `app-name-scan` | 0 | clean |

**Only CI runs:** the Android unit suite (`DownloadsAppearTest` compiles against `AppGraph.create`) and `ConfirmDialogFocusTest`.

## Acceptance

| Criterion | Status |
|---|---|
| The four named cases of Task 1 pass and were seen red first | Met |
| No new dependency in `gradle/libs.versions.toml` | Met, the file did not change |
| `AppGraphE2ETest` passes with no changed assertion | Met, the file did not change |
| No code path but `request` reaches `wakeTranscribe` | Met, by search: its one caller is the `wake` given to `TranscribeRequests` |

## The red runs

| Run | Red |
|---|---|
| Task 1 against stubs that answer wrongly (never committed) | 9 of 9, each at its first check, for example `expected:<NotSafe> but was:<Queued(…)>` |
| Span end rounded down | only `lastPacketIsNeverLost` |
| Lane that never runs, and that also handles downloads | 5 of 5 |
| No second round after a wake during a pass; no look for an existing run | `wakeDuringAPassGoesRoundAgain` and `runsOnce` |
| Parser message written to the log | only `logsNoTextKeyOrId`: the message quoted the answer |

- `TranscribeLaneTest` was written before the wiring but first run after it; its red runs are the two broken versions above. `storedAnswerIsGzip` came after `Gzip.kt` and was never red.
- `check tdd-red-evidence` was not used: it reads TAP output only, and Gradle writes JUnit files.

## Together with the triggers of 03-02

The two money triggers, copied from 03-RESEARCH.md, were put on the database of `TranscribeTracerTest` for one run and the ten cases of that time stayed green. The edit was then taken back. This is the text of the research file, not 03-02's merged code: the gate of 03-05 runs the test on the merged tree.

## Deviations from Plan

1. **[Rule 2] `ProviderRequestDao.states` was added; that file is not in this plan's list.** It is a read. Without it a run whose app was killed after `SENT` would be sent and paid a second time. 03-02 does not touch the file.
2. **`TranscriptDao` gained one read, `sameRun`, not three.** The three reads Task 2 asks for (current run, lines without word blobs, one line's words) are there since 03-01.
3. **More cases than named:** six more in `TranscribeTracerTest`, two more in `TranscribeLaneTest`.
4. **Two test commits do not compile alone** (`a71e212`, `43d19f6`): the types come in the commit after each.

## What later plans must know

- **Not re-sent yet, on purpose.** Lost → `Failed(NETWORK)`. 504 and other 5xx → `Failed(HTTP_5XX)`. 402, 400, 413, 415 and unnamed statuses → `Failed(HTTP_4XX)`. 03-06, 03-11 and 03-39 replace these rows. 429, 408, 422 and an upload that broke before `SENT` are tried again as the contract says.
- **No timer yet.** A run that waits (429, 408, no network, the gate) goes on only when the next request wakes the lane (03-07).
- **A failed run stays failed when it is asked for again:** `request` returns it and does not queue it (03-07). A kept result is returned but not made current (03-07).
- **A run killed after `SENT` waits without sending** until the sweep of 03-06.
- **"No key" leaves a `FAILED` ledger row**, while #c-06-http says "none". The key is read inside `DeepgramClient.listen`, after the row is open. 03-39 must check the key first or change that row of the table.
- **`providerRequestId` stays empty.** The id is only inside the answer, and nothing may be read from it before it is stored; a `DONE` row must not change afterwards. It can be read from the stored answer at any time.
- **Files that are not Ogg Opus** end as `Failed(VERIFY_FAILED)` before a ledger row exists; 03-18 brings the other formats.
- A second run of a recording gets new speakers with the next numbers; 03-13 pairs them.

## Not verified

- CI has not judged this code.
- Deepgram itself was not asked. The test answers follow the shape in 03-RESEARCH.md; the first real one comes with 03-05.
- One part of any length is built in memory. Only short files were tried; 03-11 cuts long ones.
- STT-01 and STT-02 are copied into `requirements-completed` as the template asks. They are not finished: other plans of this phase declare them too.

## Known Stubs

None. The plan's later steps are listed above; each has a KDoc line at its place.

## Self-Check: PASSED

The nine new files exist, the six commits are in `git log`, and both gates ran on the final source tree.
