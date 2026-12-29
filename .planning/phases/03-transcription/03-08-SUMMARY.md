---
phase: 03-transcription
plan: 08
subsystem: transcription
status: partial
completed: null
tags: [billing-probe, usage-log, speed-runs, spend-ledger, proof-runner]
requires:
  - phase: 03-transcription
    provides: "03-05: the proof runner, SpendLedger, detach.py, plaud_shape.py; 03-07: kept results and runs that are due now"
provides:
  - "BillingProbe: one request to Deepgram that is cut at half, dropped after the whole body, or stalled before the last 64 KB"
  - "UsageLookup: the amount of a request from Deepgram's log, found by tag"
  - "Runner modes billing <file> [cut|dropped|stalled], usage, speed <file>"
affects: [03-11, 03-20, 03-32]
estimate:
  tokens: 90000
actuals:
  tokens: 14219 # Task 1 only
  tasks: 1
  commits: 2
plan_head_before: f4b1462be0aeee2af6f7042262e9dc222e686fa2
tech-stack:
  added: []
  patterns:
    - "A run of the proof runner ends its own coroutine scope, so several runs can follow each other in one process"
key-files:
  created:
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/BillingProbe.kt
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/BillingProbeTest.kt
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/UsageLookup.kt
  modified:
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/ProofRunner.kt
    - tools/proof/run.sh
key-decisions:
  - "Mode speed was added, so that s4a, s4b and s4c are one detached command and the core length is worked out by code"
  - "An amount of 0 on a request that Deepgram turned away (401, 402, 403, 429) counts as absent: it says nothing about a broken upload"
  - "Only status 403 makes the log unreadable and both words unknown; any other failure ends mode usage with exit 1 and no words"
requirements-completed: []
coverage:
  - id: D1
    description: "The three kinds of broken request can be made on demand, with the price reserved first"
    requirement: "STT-11"
    verification:
      - kind: integration
        ref: "desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/BillingProbeTest.kt#cutAtHalfNeverSendsTheRest"
        status: pass
      - kind: integration
        ref: "desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/BillingProbeTest.kt#dropAfterBodySendsAllOnce"
        status: pass
      - kind: integration
        ref: "desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/BillingProbeTest.kt#stallHoldsTheLastBlock"
        status: pass
      - kind: integration
        ref: "desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/BillingProbeTest.kt#spendIsReservedFirst"
        status: pass
    human_judgment: false
  - id: D2
    description: "The cost of a case is read from the log by tag, a missing entry is absent, and no key or id is printed"
    requirement: "STT-11"
    verification:
      - kind: integration
        ref: "desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/BillingProbeTest.kt#usdByTag"
        status: pass
      - kind: integration
        ref: "desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/BillingProbeTest.kt#keyNeverPrinted"
        status: pass
    human_judgment: false
  - id: D3
    description: "S-2: what Deepgram's log shows for the six real requests"
    requirement: "STT-11"
    verification: []
    human_judgment: true
    rationale: "Task 2 waits for the operator's key"
  - id: D4
    description: "S-4: three real one-hour runs and the core length"
    requirement: "STT-01"
    verification: []
    human_judgment: true
    rationale: "Task 3 waits for the operator's key"
---

# Phase 3 Plan 08: What a broken request costs, and how long an hour takes Summary

**Task 1 is built; Tasks 2 and 3 wait for the operator's Deepgram key. The probe can break a request in three ways and the reader can find its cost by tag, but no real request was made and US$0 was spent.**

## Commits

| Commit | What |
|---|---|
| `a4428e6` | test: twelve cases, all against servers on 127.0.0.1 |
| `e110751` | feat: `BillingProbe`, `UsageLookup`, the modes `billing`, `usage` and `speed` |

## Gates

| Check | Exit |
|---|---|
| `<automated>` block of Task 1, verbatim, on the committed source (`BillingProbeTest`, 12 cases) | 0 |
| `:desktopApp:jvmTest --tests '*SpendLedgerTest'` (13 cases), hidden | 0 |
| `python3 -I tools/proof/test_detach.py`, `bash -n tools/proof/run.sh` | 0 |
| no-delete, schema-freeze, licence-header, app-name scans; `tools/privacy-files.sh` | 0 |
| `git diff --exit-code -- shared` | 0 |
| `<automated>` block of Task 2 | MEASUREMENT UNAVAILABLE: the operator's key |
| `<automated>` block of Task 3 | MEASUREMENT UNAVAILABLE: the operator's key |
| `check tdd-red-evidence` | MEASUREMENT UNAVAILABLE: it reads TAP output, Gradle writes JUnit XML |

- CI only: the rest of the desktop suite, with the window, focus, Keychain and audio tests.
- The plan's `<verification>` also names CI on the pull request head and a ledger total under US$2. Both are open.

## Command lines for Task 2 and Task 3

Material, once. Both files are made from Phase 1's public one-hour conversation. I ran these conversions in a scratch folder: 600.0 s and 3600.5 s of audio, 2.6 MB and 15.4 MB, about 11 s for the hour.

```bash
M="$HOME/Markora-private/phase3/material"; mkdir -p "$M"
ffmpeg -v error -t 600 -i "$HOME/MarkoraGolden/audio/LONG.wav" "$M/s2-ten.wav"
python3 -I tools/proof/plaud_shape.py "$M/s2-ten.wav" "$M/s2-ten.ogg"
python3 -I tools/proof/plaud_shape.py "$HOME/MarkoraGolden/audio/LONG.wav" "$M/s4-hour.ogg"
```

Task 2, step 1. Each is one detached command, and the two run side by side:

```bash
python3 -I tools/proof/detach.py s2 billing "$M/s2-ten.ogg"
python3 -I tools/proof/detach.py s4 speed "$M/s4-hour.ogg"
```

Task 2, step 2, when the log of `s2` ends with `PROOF finished: yes`. Write the `VERDICT:` line as line 1 of the file first:

```bash
R=.planning/phases/03-transcription/evidence/raw
tools/evidence.sh "$R/s2-billing.md" "S-2 usage by case" -- tools/proof/run.sh s2 usage
```

Task 3, when the log of `s4` ends with `PROOF finished: yes`. The single quotes matter: the evidence file records the command, and it must hold `$HOME`, not the path of the home directory:

```bash
tools/evidence.sh "$R/s4-speed.md" "S-4 one hour three times" -- bash -c 'grep -E "^(PROOF|SPEND) " "$HOME/Markora-private/phase3/s4/run.log"'
```

- If two cases of one kind disagree: `python3 -I tools/proof/detach.py s2 billing "$M/s2-ten.ogg" cut` (or `dropped`, `stalled`) sends two more of that kind only, US$0.104. The numbers go on with 3 and 4. Then run `usage` again.
- If a run stops half-way, start it again with the same command only for `s4`: a finished hour is read from its folder and is not sent or paid again. `s2 billing` without a kind always sends six new cases, US$0.312.
- `s4` itself has only a log. The three runs are in the folders `s4a`, `s4b` and `s4c`.

## How the modes decide

| Mode | Exit 0 | Exit 1 |
|---|---|---|
| `billing` | All cases were carried out as planned | No key, the ledger's stop, or a connection that failed. That case gets no number, but its ledger line stays |
| `usage` | The log was read, or it is unreadable (403) and both words are `unknown` | No cases, no key, or any other failure. No words are printed |
| `speed` | Three runs were measured. A 504 or a lost answer is a measurement | A run measured nothing: no key, no credit, the ledger's stop. The rest is not sent and there is no `core_ms` |

- `billing` takes only a file of 9.5 to 10.5 minutes, so a wrong file cannot cost more than planned.
- `status` of a speed run is 504 when any of its requests timed out, also when the app's one automatic re-send then succeeded. `lost=yes` works the same way.
- The probe checks the server's certificate and its name before the key leaves. A raw TLS socket does not check the name by itself.

## Red run and planted faults

- All 12 cases were red first, each on its own assertion, against stubs with the right signatures. The `test` commit therefore compiles only together with the `feat` commit.
- Seven faults were planted in two runs and taken out again:

| Planted fault | Seen by |
|---|---|
| A stalled upload sends its last block | `stallHoldsTheLastBlock` |
| The server's name is not checked | `tlsSendsAllAndChecksTheName` |
| A missing entry counts as free | `wordFollowsFromTheEntries`, `usdByTag` |
| A missing amount is printed as 0 | `usdByTag` |
| An error's message is printed | `keyNeverPrinted` |
| The ledger line is written after sending | `spendIsReservedFirst` |
| A lost answer does not shorten the cores | `coreLengthFollowsTheKillRule` |

## Deviations from Plan

1. **[Rule 3] Mode `speed`.** The plan names only `billing` and `usage`, but also wants `s4a`, `s4b` and `s4c` as one detached command, which `transcribe` cannot do. `transcribe` was split for it; what it prints is unchanged (`SpendLedgerTest`).
2. **[Rule 3] `tools/proof/run.sh`** is not in the plan's file list. Only its usage line changed.
3. **[Rule 3] A small JSON reader (about 80 lines) in `UsageLookup.kt`.** The JSON library is not on this module's compile classpath, and adding it changes the build file's dependencies. It is marked `ponytail:` with the way out.
4. Six cases more than the plan names: TLS, the word rule, the core length, the speed runs, the arguments, and the shape of the upload.

## What could not be verified

- **Deepgram's real log.** The test page follows Deepgram's documentation, not a recorded answer. The documentation shows the tags once as a list and once as a string; both are read. If the real shape differs, `usage` ends with `usage_log: failed` or `absent`, never with 0.
- **Whether the stored key may read the log.** If not, both words are `unknown`.
- **What Deepgram does with the broken requests.** That is the question of S-2.
- **The clip.** `LONG.wav` has the right length, but its checksum is not the one that Phase 1 recorded for the downloaded source. I did not find out why; a decoded copy would explain it.

## Self-Check: PASSED

Both commits and all five source files exist. `~/Markora-private/phase3` does not exist, so no test touched the real spend ledger.
