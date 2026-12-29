---
phase: 03-transcription
plan: 05
subsystem: transcription
status: partial
tags: [proof-runner, spend-ledger, deepgram, keychain, tooling, ci]
requires:
  - phase: 03-transcription
    provides: "03-28: PartGate, the lane in AppGraph, TranscribeRequests; 03-03: SttPrice; 03-02: tools/privacy-files.sh"
provides:
  - "tools/proof/run.sh <run> key|key-check|transcribe <file> [language]|real-short|status"
  - "SpendLedger: one line on the disk before each request, RUNAWAY_STOP_USD = 60"
  - "platformFor(run): the only builder of a platform in the runner"
  - "tools/proof/detach.py [--restart-once] <run> <mode> [args]; tools/proof/plaud_shape.py <audio> <new .ogg>"
  - "TranscribeRequests.facts(transcriptId): RunFacts"
  - "Gradle task :desktopApp:proofRunnerInstall -PproofRun=<name>"
affects: [03-06, 03-08, 03-15, 03-20, 03-22, 03-39]
estimate:
  tokens: 130000
actuals:
  tokens: 18883
  tasks: 1
  commits: 4
plan_head_before: bfb5471f2a89ebc4b490a38cc4ae113335630f4f
tech-stack:
  added: []
  patterns:
    - "Money is counted in whole micro-US$ and written down before it can be spent; what cannot be read or written means no"
    - "A file that serves as its own lock is opened by one handle only: closing another one drops the lock"
key-files:
  created:
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/ProofRunner.kt
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/SpendLedger.kt
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/SpendLedgerTest.kt
    - tools/proof/run.sh
    - tools/proof/detach.py
    - tools/proof/test_detach.py
    - tools/proof/plaud_shape.py
    - tools/proof/test_plaud_shape.py
  modified:
    - desktopApp/build.gradle.kts
    - .github/workflows/ci.yml
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/TranscribeRequests.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/DeepgramClient.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/AppGraph.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TranscribeTracerTest.kt
key-decisions:
  - "ledger_usd in a SPEND line is the total of all runs, because that is what the stop of US$60 is held against"
  - "Without a terminal, mode key asks nothing, stores nothing and prints NO_TERMINAL"
  - "The runner lets only stt.* log lines through, and names an error by its class alone"
requirements-completed: []
coverage:
  - id: D1
    description: "No request of a proof starts before its line is in the ledger, and none past US$60"
    requirement: "STT-01"
    verification:
      - kind: integration
        ref: "desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/SpendLedgerTest.kt"
        status: pass
    human_judgment: false
  - id: D2
    description: "The operator's key works for the runner"
    verification: []
    human_judgment: true
    rationale: "Task 2: only the operator types the key"
  - id: D3
    description: "S-5: Deepgram accepts the rebuilt file, and one real recording goes end to end"
    requirement: "STT-01"
    verification: []
    human_judgment: true
    rationale: "Task 3 needs the key and spends about US$0.06; not started"
duration: 20 min
completed: null
---

# Phase 3 Plan 05: Proof runner with a money stop Summary

**Task 1 is built; Tasks 2 and 3 wait for the operator's Deepgram key.** The plan is not complete. There is no verdict on S-5 and no `s5-format.md`. Nothing was sent to Deepgram, US$0 was spent, and no key was read.

## What the operator does (Task 2)

The main checkout must hold this plan's merged commits first.

1. Open Terminal in the repository folder and run `tools/proof/run.sh key key`. The first start builds the runner, which can take a minute.
2. Paste the Deepgram key at the hidden prompt and press Return. If macOS asks whether Java may use the Keychain item, choose "Always Allow".
3. Read the one word it prints:

| Word | Meaning |
|---|---|
| `WORKS` | Done |
| `REJECTED`, `LIMITED` | The key is wrong or restricted: run it again with another key |
| `UNREACHABLE` | No connection: run it again later |
| `EMPTY`, `MALFORMED` | Nothing, or something that is not a key, was pasted: run it again |
| `STORAGE_LOCKED` | macOS refused the Keychain: unlock the Mac, run it again and allow it |

4. Reply "key works", or with the one word. Never paste the key into the chat.

## Commits

| Commit | What |
|---|---|
| `cb2176d` | test: money stop, run facts, detached start, Plaud shape |
| `661cb4d` | test: a keyless run through the app, many turns at one ledger |
| `c89f5c0` | feat: `TranscribeRequests.facts` |
| `b4cc092` | feat: the runner, its ledger, its launcher, the CI step |

## Gates

| Check | Exit | Result |
|---|---|---|
| Task 1 `<automated>`, verbatim | 0 | before the source commit and again on `b4cc092` |
| `SpendLedgerTest` | 0 | 10 cases, none skipped |
| `TranscribeTracerTest`, `DeepgramUploadEngineTest`, `TranscribeLaneTest`, `AppGraphE2ETest`, `TranscriptControllerTest`, `HttpGuardTest` | 0 | 78 cases, none skipped |
| `test_detach.py`, `test_plaud_shape.py` | 0 | 10 and 2 cases; `test_detach.py` also with the Mac's own Python 3.9.6 |
| `tools/test_evidence_tools.py`, `scripts/test_privacy_scan.py` | 0 | |
| `:shared:compileAndroidMain` | 0 | |
| `no-delete-scan`, `schema-freeze-check`, `licence-header-scan`, `app-name-scan`, `privacy-files` | 0 | clean; no scan was changed |
| Tasks 2 and 3 `<automated>` | not run | `MEASUREMENT UNAVAILABLE: the operator's key` |

**Only CI runs:** `DesktopPlatformTest`, `KeychainSecretStoreTest`, `HostApiTest`, `AudioCheckCliTest`. This plan changes the hub file `desktopApp/build.gradle.kts`, so Task 1 also waits for green CI on the pull request head. CI has not judged this code yet.

## Acceptance of Task 1

| Criterion | Status |
|---|---|
| `RUNAWAY_STOP_USD` is 60 and is one constant | Met |
| No mode prints a home path, a title, a hash or an id | Met for `status` and for `transcribe` without a key, by test; read in the source for `real-short` and `key` |
| CI green on the pull request head | Open, the orchestrator's |

## Fix after CI run 52606903128

`aRunAsksTheLedgerFirst` was red in the jobs `build` and `desktop-macos`: a run that the ledger refuses was not reported as `WAITING_REMOTE`.

**Cause: a race in the runner, not in the test and not in `shared/`.** The ledger's no is known inside the pass, before the lane has written the job's state, and `finish` ended on it at once. It looked at the no after it had read the facts, so the facts could even be older than the refusal. Seen on this Mac on the old runner, with nothing planted: `state: RUNNING`, `sent_ms: 0`, `stopped_by: spend_ledger`. The CI log names only the failed line, so that CI saw the same words is a conclusion.

| Commit | What |
|---|---|
| `9416eec` | refactor: the wait takes its reads as functions, no change in behaviour |
| `2866b48` | test: three cases, red on the old runner |
| `6970d88` | fix: the runner |
| `2373911` | test: a wait that never ends fails its case instead of hanging |

| Place | Race | Case, and what the old runner said |
|---|---|---|
| `finish` | ended on the no, before the state was written | `aRefusedRunWaitsForItsState` holds the real lane at that point: `RUNNING` |
| `finish` | the no fell after the read | `factsAreReadAfterTheEnd`: `QUEUED` |
| `finish` | `RunFacts` is several reads, so a run that ended between them had `DONE` and no `wall_s` | the same case, with a planted fault: no time |
| `status` | read the rows before the log | `statusReadsTheStateAfterTheLog`: `RUNNING` beside `finished: yes` |

A refused run now ends when a read that began after the no finds it not `RUNNING`, or after 90 s in `RUNNING`; then it is printed as `RUNNING` with `stopped_by`. No assertion was changed.

| Check | Exit | Result |
|---|---|---|
| Task 1 `<automated>`, verbatim, on `2373911` | 0 | `SpendLedgerTest` 13 cases, none skipped |
| `aRunAsksTheLedgerFirst` alone, 12 times with `--rerun` | 0 each | 12 of 12 |
| `SpendLedgerTest`, 4 copies side by side, 3 rounds, one processor each, lowest priority | 0 each | 12 of 12; the Mac's load average was 32 to 48 on 15 cores |
| Planted: no end for a state that never settles; no second read | 1 | `aRefusedRunWaitsForItsState`, `factsAreReadAfterTheEnd` failed; taken out again |

**Not verified:** CI has not judged the fix. **For later plans:**

- Once a plan sends parts side by side, the 90 s after a refusal may be too short for a paid part that is still under way.
- Read in the source, not changed and not run: with a Keychain that stays locked, the lane tries again every 30 s without an end, and each try adds a line to the ledger although nothing is sent. Only the stop of US$60 ends it.

## The start up to the hidden prompt

| Shown, all with `JAVA_HOME` unset | Result |
|---|---|
| `run.sh startcheck status` | `PROOF state: none`, exit 0, and no `phase3` folder appeared |
| The same with `MARKORA_PROOF_INSTALLED=1` | the same, 0.15 s, no Gradle |
| No name, no mode, `a/b`, `..`, `material`, too many or bad arguments | usage line, exit 2, nothing made |
| `MARKORA_PROOF_INSTALLED=1` for a run that was never installed | `MISSING: …`, exit 1 |
| The whole of `SpendLedgerTest` on the installed build, started like the runner (no window, no Dock icon) | 10 of 10; it opens a database, imports a file and asks the ledger |
| Mode `key` as a function: no terminal, nothing typed, not a key, locked store, a good key (an invented one, in memory) | the word expected in each case; nothing stored or tested unless it could be a key |
| A dummy Java program with the same start options on a pseudo terminal | it gets a terminal and does not show what is typed; with a pipe it gets none |
| `detach.py --restart-once startcheck status` with a throwaway home folder | first line, state and last line are in `run.log` |

**Not shown:** mode `key` itself, the Keychain entry `com.markxailabs.markora.proof` and the question macOS may ask about it, `key-check`, `real-short` on the real library, and any request to Deepgram. The SIGKILL restart was tested with shell children, not with a running proof.

## Red runs and scratch mutations

The four test files were seen red before the source existed: two did not load, two did not compile. `check tdd-red-evidence`: `MEASUREMENT UNAVAILABLE: it reads TAP output only`. So no case was red on its own assertion, and `aRunAsksTheLedgerFirst` was written after its source. These faults were therefore planted in the ledger and the runner, one at a time, and taken out again:

| Planted fault | Cases that failed |
|---|---|
| The price is cut to whole US$, so a request costs 0 | `stopCountsFromUploadLength`, `lineBeforeRequest`, `aRunAsksTheLedgerFirst`. `refusesPastStop` stayed green: it states its prices in US$ |
| `<` instead of `<=` at the stop | `refusesPastStop`, `stopCountsFromUploadLength`, `twoWritersOneLedger` |
| An unreadable line counts as 0 | `corruptLineStops`, `aRunAsksTheLedgerFirst` |
| No file lock; no lock between threads; a second handle on the file | `twoWritersOneLedger`, each time |
| The runner's platform with its default folder | `ownDataFolderOnly`, `missingRunNameRefused` |

`stopCountsFromUploadLength` is the case the order asked for: from an upload length in ms, through `SttPrice.microUsd`, to the ledger's decision (192 hours allowed, the next one refused).

## Deviations from Plan

1. **[Rule 3] `DeepgramClient.kt` and `AppGraph.kt` were changed; they are not in the plan's list.** The HTTP version was kept nowhere, and `facts` has to give it. The client now remembers the protocol of its last answer in memory. It is in no log and no row.
2. **[Rule 3] `RunFacts` has two numbers more than the plan's list: the HTTP status and the length Deepgram reports.** Task 3's gate reads `PROOF status` and `PROOF length_difference_ms`, and the runner cannot read the rows itself. Neither is text.
3. **[Rule 1] Reading the vault with `mode=ro` alone fails when the app was closed cleanly** (`unable to open database file`): SQLite would have to make its log file. Without a `-wal` file beside it, the database is read as unchanging (`mode=ro&immutable=1`). Nothing is written in either case.
4. **[Rule 3] The installed libraries carry a piece of their folder's hash in the file name.** Two libraries are called `runtime-saveable-desktop-1.13.0.jar`, and one would have replaced the other.
5. **More cases than named:** `stopCountsFromUploadLength`, `keyModeSaysOneWord`, `realShortReadsTheVaultOnly`, `aRunAsksTheLedgerFirst`, `bad_run_name_refused`.

## What later plans must know

- **A run name must not contain "key"** when its output goes into evidence: gitleaks takes `SPEND <…key>: expected_usd=…` for a secret and refuses the commit.
- **`run.log` in the run's folder** is the log of `detach.py`. A name that runs is refused; logs of earlier runs are kept as `run-1.log` and so on. `detach.py` refuses mode `key`.
- **`status` prints `PROOF finished: yes|no|not_yet`,** the last word of that log.
- **The HTTP version is known only to the process that got the answer.** A run that finds its result already there prints `kept_result: yes` and `http_version: none`, and sends nothing.
- **A run killed after its upload stays `WAITING_REMOTE`** until 03-06 brings the startup sweep. The runner gives up on it after 90 s and exits 1.
- **The ledger counts at the `multi` rate, `expected_usd` at the run's language,** so the two differ for a run in one language.
- `wall_s` runs from the request to the finished lines.

## Threat Flags

None: the runner's surface is the one in the plan's threat model.

## Known Stubs

None in Task 1. Tasks 2 and 3 are open.

## Self-Check: PASSED

For Task 1: the eight new files exist, the four commits are in `git log`, and the gate ran on `b4cc092`.
