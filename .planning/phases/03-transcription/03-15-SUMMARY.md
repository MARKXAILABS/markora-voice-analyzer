---
phase: 03-transcription
plan: 15
subsystem: transcription
status: complete
completed: 2026-12-31
tags: [voice-samples, speaker-matching, spike-s3, proof-runner, proof-material]
requires:
  - phase: 03-transcription
    provides: "03-11: planNext with samples; 03-13: joinParts, matchSpeakers, sampleWords; 03-05 and 03-08: ProofRunner, SpendLedger, detach.py, plaud_shape.py"
provides:
  - "The verdict of S-3: voice samples are dropped, and criterion 3's speaker clause is not guaranteed (evidence/raw/s3-speakers.md)"
  - "tools/proof/material.py: fetch, build3h, build30h, and the LAYOUT table beside a recording"
  - "agreement(lines, repeat), repeatIn(layout), for 03-20"
  - "noSamplesAreSent: a run of five parts has no SAMPLE span"
affects: [03-20, 03-22, 03-24, 03-25]
estimate:
  tokens: 120000
actuals:
  tokens: 32100 # Task 1: 19,700; Tasks 2 and 3, mostly removed lines: 12,400
  tasks: 3
  commits: 8 # Task 1, first visit; the third visit is counted below
plan_head_before: e9a3eddc1b7cf1bc109f298ae2fdb5d05a1382a2
continuation_head_before: 7cc3ad8363506ba2071f841bc14bf5a252ae8839
continuation_commits: 3 # before this file's own commit
tech-stack:
  added: []
  patterns:
    - "A recording for a proof has a table beside it; two rows with one name are the same sound again"
    - "A spike's switch leaves with the spike: the app's code is again byte for byte what it was before it"
key-files:
  created:
    - .planning/phases/03-transcription/evidence/raw/s3-speakers.md
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/SpeakerAgreement.kt
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/SpeakerAgreementTest.kt
    - tools/proof/material.py
    - tools/proof/test_material.py
  modified:
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/MultiPartTest.kt
key-decisions:
  - "S-3, by the numbers alone: drop. With samples 46.70%, with the overlap alone 0.00%, needed 95.0%"
  - "The SAMPLE role stays in the span format, and joining still understands it"
  - "Only time in which both hours have a line is compared, and the compared seconds are printed beside the percentage"
requirements-completed: [] # the plan declares STT-12 and STT-02. STT-12 is measured as NOT met on real speech; STT-02 is 03-22's
coverage:
  - id: D1
    description: "S-3 is decided by its rule: samples miss 95%, so they are dropped"
    requirement: "STT-12"
    verification:
      - kind: e2e
        ref: "evidence/raw/s3-speakers.md, block 'S-3 same voice after two hours'; Task 2 <automated>, verbatim"
        status: pass
    human_judgment: true
    rationale: "The gate proves that the verdict follows from the numbers. The verdict is NO-GO for criterion 3's speaker clause, and only the operator can accept that (03-25)"
  - id: D2
    description: "The app sends no voice sample, and nothing of the switch is left"
    requirement: "STT-12"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/MultiPartTest.kt#noSamplesAreSent"
        status: pass
      - kind: other
        ref: "Task 3 <automated>, verbatim"
        status: pass
    human_judgment: false
  - id: D3
    description: "A three-hour recording whose third hour is its first, built from fetched files that are checked"
    verification:
      - kind: other
        ref: "tools/proof/test_material.py, eight cases"
        status: pass
    human_judgment: false
  - id: D4
    description: "One percentage says how much of a repeated hour has the speaker it had the first time"
    requirement: "STT-12"
    verification:
      - kind: unit
        ref: "desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/SpeakerAgreementTest.kt#agreement"
        status: pass
    human_judgment: false
duration: about 30 min of work for Task 1, about 10 min for Tasks 2 and 3, without the wait for the run
---

# Phase 3 Plan 15: Voice samples, spike S-3 Summary

**Verdict of S-3, to quote: with voice samples only 46.70% of the speaking time of the repeated hour had the same speaker as two hours earlier, and with the overlap alone 0.00%, where at least 95.0% was needed, so voice samples are dropped and criterion 3's speaker clause is not guaranteed.**

All three tasks are done. The app keeps speakers apart by the overlap alone. Its own code is again byte for byte what it was before this plan.

## What S-3 measured

Three hours, the third is the first again. Both runs with the default setting.

| | Overlap alone | With samples |
|---|---|---|
| Same speaker in the repeated hour | **0.00%** | **46.70%** |
| Time compared | 3,202.505 s | 3,191.455 s |
| Sample spans in the stored plans | 0 | 33 (10, 11 and 12 in parts 2, 3 and 4) |
| Speakers found | 33 | 20 |
| Parts done | 4 of 4 | 4 of 4 |
| Slowest part | 96.958 s | 111.329 s |
| Longest gap | 14.790 s | 14.820 s |
| Times go back | no | no |

- **The 0.00% is a real result, not a broken match.** Read in the run's database: over each of the three seams one person keeps their number. But nobody of part 1 (13 people) is in part 3, and part 3 holds most of the repeated hour.
- With samples nine people of part 1 are found again in part 3. That is better, and far from enough.
- No repeat was made: neither run ended in an error. No other constant was tried (the plan forbids it).

## What it cost

| Ledger | US$ |
|---|---|
| `s3-overlap`, 4 requests | 0.967200 |
| `s3-samples`, 5 requests | 1.287157 |
| **This plan** | **2.254357** |
| All runs so far | 3.549725 |

The `SPEND` line of `s3-samples` says `expected_usd=1.001156`, the ledger holds 0.286000 more. In that run the first request of part 1 was lost: the connection broke after 51 s, without an HTTP status. The app sent the part again by its own rule, once, and that worked. The ledger counts both. Whether Deepgram charged for the lost one is not known (S-2: `unknown`). These are expected prices, not Deepgram's bill.

This is also the first real answer lost after a whole upload (research Pitfall 7), and the first real automatic re-send.

## Commits

| Commit | What |
|---|---|
| `a5793c7` | test: the cases of all three pieces |
| `8581063` | test: sharper inputs for three faults that had passed unseen |
| `f88c2fa` | feat: `chooseSamples` and the switch |
| `242c60f` | feat: `material.py` |
| `7bcc9bf` | feat: `agreement` and the proof mode `speakers` |
| `1f4f127` | test: the builder is given relative names |
| `ac28d53` | fix: the list for ffmpeg holds whole paths (my own fault from `242c60f`) |
| `1c65e3b` | fix: the builder leaves no compiled Python files in the repository (my own fault from `242c60f`) |
| `ec84eac` | Task 2: the evidence of S-3 |
| `2612b2c` | Task 3, test: a run of five parts sends no voice sample |
| `d16c0e3` | Task 3, feat: samples, the switch and the proof mode are gone |

**Three visits.** The first built Task 1 (eight commits). The second, on `7cc3ad8`, fetched, built and started the run `s3`, without a commit. The third did the capture and Task 3.

## Gates

Hidden (`JAVA_TOOL_OPTIONS=-Dapple.awt.UIElement=true scripts/gw …`). CI run 52952659999 is green on `7cc3ad8`, all three jobs, so Task 2's precondition held; the log of `s3` ends with `PROOF finished: yes`.

| Check, third visit, on `d16c0e3` | Exit |
|---|---|
| `<automated>` block of Task 2, verbatim (also before its commit) | 0 |
| `<automated>` block of Task 3, verbatim (also before its commit) | 0 |
| `<automated>` block of Task 1, verbatim | **1**, `MISSING: …/SampleChooserTest.kt`: Task 3 removes that file by the plan's own order. Last green: exit 0 on `1c65e3b` |

The next checks ran on the same content, just before `d16c0e3` was committed:

| What is left of Task 1's block, the plan's consumers and neighbours | Exit |
|---|---|
| `:shared:jvmTest`: `MultiPartTest` 14, `TranscribeLaneTest` 6, `ChunkPlanTest` 6, `AssemblyTest` 11, `MatchSpeakersTest` 9, `SeamTest` 13, `TranscribeResendTest` 14, `TranscribeOutcomeTest` 17, `TranscribeTracerTest` 13, `OggRebuildTest` 18, `PayloadKeyTest` 3, `TimeMapPropertyTest` 1, `AppGraphE2ETest` 29 | 0 |
| `:desktopApp:jvmTest`: `SpeakerAgreementTest` 2, `SpendLedgerTest` 13, `BillingProbeTest` 25 | 0 |
| `test_material.py` 8 cases, `test_plaud_shape.py` 2, `test_detach.py` 10 | 0 |
| `:shared:compileAndroidMain :desktopApp:compileKotlinJvm` | 0 |
| no-delete, schema-freeze, licence-header, app-name scans; `tools/privacy-files.sh` with 0 hits; `bash -n tools/proof/run.sh` | 0 |
| `git diff --exit-code 7cc3ad8 -- shared/schemas fixtures` | 0 |
| The app's sources, `RunWorld`, `ProofRunner.kt` and `run.sh` compared with `e9a3edd`, the tree before Task 1 | no difference |

CI on this visit's head, the window, focus, Keychain and real-audio suites and the Android suite are CI's; push and pull request are the orchestrator's.

**Gates of the first visit:** Task 1's block 0 on `1c65e3b`; consumers and neighbours 0 on `7bcc9bf`; `build3h` once at full size on generated tones, 10,800,002 ms, 46 MB, 25 s, 30 MB of memory.

## What Task 3 removed, and what stays

| Gone | Tests that left with it |
|---|---|
| `SampleChooser.kt` | the whole `SampleChooserTest`: `onlyWhoNeedsOne`, `aloneOnly`, `fifteenSeconds`, `atMostTwelve`, `sameChoiceEveryTime`, `nobodyAloneGivesNone` |
| `voiceSamples` in `TranscribeJob`, `AppGraph`, `AppGraph.create`, `RunWorld.launch`, `ProofRunner` | `MultiPartTest`: `samplesNeverShown`, `switchReachesTheJob` |
| The proof mode `speakers` with `hear`, `readVoices`, `VoiceRun` and its part of the usage lines | `SpeakerAgreementTest`: `keepOrDropFollowsTheNumbers`, `readFromTheRowsOfTheRun`, `withoutAKeyTheSecondRunIsNotStarted`, `theModeTakesTwoFiles` |

`WHOLE_PACKETS_MS`, `Assembler.read` and the folder of `RunWorld` are private again.

- **Stays:** `SpanRole.SAMPLE` and the span format; `joinParts` and `planNext` understand samples as before, with their older tests (`sampleWordsDropped`, `samplesAreEvidence` and others, unchanged). So the words of a sample in a stored plan still never show.
- **Stays for 03-20:** `agreement` and `repeatIn` with `agreement` and `theLayoutNamesTheRepeat`. Until then only tests call them.
- **Left on purpose:** the app now always gives `planNext` an empty list of samples, and only older tests use `SAMPLE_MS` and `MAX_SAMPLES`. The contract #c-04-spans names all three, so they were not touched.

**No difference between code and contract is known.** #c-07-lane says that this plan adds `voiceSamples` and removes it; that is done.

## Red runs

- `noSamplesAreSent` came first. It is green without a change, because the switch was off. Seen red with the switch planted on: each of the four later parts then began with twelve `SAMPLE` spans. The planted line was taken out again and never committed.
- First visit: against an empty chooser and against stubs, 5 of 6 cases of `SampleChooserTest`, `samplesNeverShown`, `switchReachesTheJob` and the 5 first cases of `SpeakerAgreementTest`, each on its own assertion. 21 planted faults in `material.py`, 35 in the Kotlin tree; four passed unseen at first, three of them led to `8581063`, the fourth changes nothing.
- `material.py` was written before its self-check first ran, so that one was red only without the file and with the planted faults.
- `check tdd-red-evidence`: MEASUREMENT UNAVAILABLE: it reads TAP output, Gradle writes JUnit XML.

**Never seen red:** no new case. `noSamplesAreSent`, `nobodyAloneGivesNone` and `withoutAKeyTheSecondRunIsNotStarted` were red only with a planted fault.

One expectation of `sameChoiceEveryTime` was corrected after its first commit: the made-up talk held a clip that the rule rightly took. The assertion on the result was the same.

## Deviations from Plan

**First visit**

- **A mistake in one command.** One Gradle call named both modules but its test filter reached only the desktop one, so the whole `:shared:jvmTest` ran once, hidden, `ConfirmDialogFocusTest` included. That class is for CI only. 832 tests, 0 failed, 2 min 18 s.
- **Files outside the plan's list:** `Assembler.kt`, `TranscribeResendTest.kt` (`RunWorld`) and `tools/proof/run.sh`. All three are back to what they were.
- **Cases more than the plan names:** in `test_material.py` `stays_on_https_at_the_archive`, `a_list_is_not_a_recording`, `thirty_hours_add_up`; in `SpeakerAgreementTest` all but `agreement`.
- While samples were in the app: the warm-up of a clip was left out where a clip was chosen, not where voices are matched (at most 0.1 s of the 5 s of evidence), and an earlier answer that could not be read gave no clips instead of an error.

**Second visit** (as the orchestrator reported it; I checked the two sizes)

- It fetched 69,450,412 bytes and built 10,800,002 ms, then started `s3`.
- One command held a pause of 45 seconds, although the rules forbid it.
- Its first download was started as a background task, stopped by its own PID and started again detached.

**Third visit:** nothing was sent to Deepgram, no run was started, no key was read. No deviation.

## What later plans must know

- **03-22, 03-24:** quote the sentence in bold at the top.
- **03-20, 03-22: expect the agreement line of the 30-hour run to fail.** With the overlap alone nobody was carried from the first hour to the third. 03-22 already says what then holds: `PROOF speaker_clause: not_guaranteed`, `PROOF passed: no`, and 03-25 puts it before the operator.
- **03-20:** reading the lines of a finished run out of its folder is easy to have back: `readVoices` in `ProofRunner.kt` as of `7cc3ad8`, with its test `readFromTheRowsOfTheRun`.
- **03-20:** `build30h <conversation> <six quiet lines>` is there and has one case at a small scale. The order is: first hour, conversation, rest of the book, the beginning again, ten minutes of room noise with the lines, conversation, the end of the repeat. The stretches with speech are not in the table yet. Its rows are `book`, `talk`, `quiet` and `quiet_line`; the fourth number says where a piece begins in its source. `repeatIn` finds the first pair that begins at the same place, so the first hour against its repeat.
- **STT-12 is not met on real speech.** 03-13 lists it as completed, on the strength of a fake that tells voices apart without a mistake. REQUIREMENTS.md still says Pending, which is right.
- The material and both run folders stay in the private folder, so the stored answers can be read again for free.

## Not verified

- Why so few people are carried over a seam. S-3 decides, it does not explain; the numbers do not say whether Deepgram's labels or the rule of `matchSpeakers` is the limit.
- Other material. This is one book read by a cast. A meeting with few people, who all talk in every overlap, may do better.
- The Android sources were compiled, not run.

## Self-Check: PASSED

The five created files exist, the two removed ones are gone, and the eleven commits are in `git log`.
