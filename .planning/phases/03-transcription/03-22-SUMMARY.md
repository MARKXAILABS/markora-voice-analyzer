---
phase: 03-transcription
plan: 22
subsystem: proof-tools
status: partial # Task 1 was measured and failed, and waits for the operator's choice; Tasks 2 and 3 are complete
completed: 2027-01-01
tags: [proof, deepgram, 30-hours, speakers, golden-set, scorer]
requires:
  - phase: 03-transcription
    provides: "03-20: the pass list, the run long30 and the golden answers; 03-15: the speaker agreement; 03-08: UsageLookup"
provides:
  - "The verdict on the 30 hours: NO-GO, three checks failed (evidence/raw/proof-30h.md)"
  - "The golden clips' score through the app: GO, 31.22% (evidence/raw/d21-harness.md)"
  - "tools/proof/score_windows.py: scores two corrected windows, for 03-24"
  - "Runner modes `report <judged run> <layout> [rebuilt run]` and `rebuild <other run>`"
affects: [03-24, 03-25]
estimate:
  tokens: 70000
actuals:
  tokens: 15150 # chars/4 over the added lines, before this file
  tasks: 2
  commits: 5 # before this file's own commit
plan_head_before: 3b4ab8ba1313d49d7281b9feb636430dda5d2562
tech-stack:
  added: []
  patterns:
    - "A finished run is judged and rebuilt under a name of its own, so its library and its log stay as they are"
key-files:
  created:
    - tools/proof/score_windows.py
    - tools/proof/test_score_windows.py
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/RunReportTest.kt
  modified:
    - .planning/phases/03-transcription/evidence/raw/proof-30h.md
    - .planning/phases/03-transcription/evidence/raw/d21-harness.md
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/ProofRunner.kt
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/UsageLookup.kt
    - tools/proof/run.sh
key-decisions:
  - "The pass list and gate 1 stay as they were before the run; the verdict uses the run as it is (ruling of the coordinating session)"
  - "`speaker_clause: not_guaranteed` is printed only when a rebuild from the stored answers has the same lines and voices"
requirements-completed: [] # STT-11, STT-12 and STT-02 wait: Task 1 failed
coverage:
  - id: D1
    description: "The 30-hour run is judged by the pass list written before it: NO-GO, three checks failed"
    requirement: STT-11
    verification:
      - kind: other
        ref: "gate 1 of 03-22-PLAN.md on evidence/raw/proof-30h.md, exit 1"
        status: fail
    human_judgment: true
    rationale: "The gate failed. The next step is a decision of the coordinating session and the operator"
  - id: D2
    description: "The golden clips through the app score 31.22%, 0.10 points from the harness"
    requirement: STT-02
    verification:
      - kind: other
        ref: "gate 2 of 03-22-PLAN.md, exit 0"
        status: pass
    human_judgment: false
  - id: D3
    description: "The scorer for two corrected windows, with the harness's own rule"
    verification:
      - kind: unit
        ref: "tools/proof/test_score_windows.py (8 cases)"
        status: pass
    human_judgment: false
  - id: D4
    description: "Runner modes report and rebuild"
    verification:
      - kind: unit
        ref: "desktopApp RunReportTest (8 cases)"
        status: pass
    human_judgment: false
duration: about 45 min, without the waiting
---

# Phase 3 Plan 22: The verdict on 30 hours, the golden score and the scorer Summary

**The 30-hour run is a NO-GO: three checks of the pass list failed (gaps over speech up to 16.67 s, 0.00% same voice after 22 hours, 5 of 6 quiet lines). The golden clips through the app are a GO at 31.22%, and the scorer for two real windows works on made-up data.**

| Task | State | Gate |
|---|---|---|
| 1. The verdict on 30 hours | **Measured and failed.** The plan stops here | exit 1: `no line ^PROOF checks_failed: (none\|same_voice_pct)$` |
| 2. The golden clips' score | Complete, GO | exit 0 |
| 3. The scorer for two windows | Complete | exit 0 |

The gate was not widened, nothing was sent again, and no app code was changed because of the result.

## The 30 hours: what held

| Check | Number | Limit |
|---|---|---|
| Parts done | 33/33 | all |
| Slowest part | 400.218 s (part 12, the one sent again after the kill; the next slowest took 121 s) | under 600 s |
| Last word against the last speech | -484 ms | 5,000 ms either way |
| Times that go back | 0 | 0 |
| Forced kill | 1, with one restart | 1 |
| Requests in Deepgram's own log | 34, equal to 34 submissions; 1 without an answer, 0 absent | equal |
| Wall time | 2,394.9 s for 108,000 s of sound | none |

The request that the kill cut is in Deepgram's log too. Whether Deepgram charged for it is not known, because the log shows no amounts (03-08).

## The 30 hours: what failed

### 1. `longest_gap_over_speech_ms`: 16,670, at most 2,000 allowed

There are 75 stretches over 2 s that are as loud as speech and have no line. Together they last 367.6 s, 0.35% of the 104,847 s that are as loud as speech.

| Source | Gaps over 2 s | Together | Longest |
|---|---|---|---|
| Book | 46 | 224.1 s | 14.84 s, at 3,705 s of the book |
| Talk | 29 | 143.4 s | 16.67 s, at 416 s of the talk |
| All | 75 | 367.6 s | 9 are over 10 s, 21 over 5 s |

- **The longest place is a new one.** It is silent in both passes of the talk (16.67 s and 16.43 s). Nobody has listened there. The builder measures loudness, so it could also be music or laughter.
- **The two places measured before** hold 3 of the 75, 42.65 s together: the book at 3,705 s in both passes (14.79 s and 14.84 s), and the talk at 1,298 s in the second pass only (13.02 s). In the first pass the talk has a gap of 13.64 s at 1,384 s instead.
- **74 of the 75 are empty in Deepgram's raw answer too.** The app lost nothing there.
- **One is the app's seam.** At 102,186.7 s (talk, 1,387 s; 5.28 s long) part 31 heard nothing, but part 32 heard 12 words there in its overlap. The seam lies later, at 102,215.6 s, so the lines come from part 31. By the ruling the verdict uses the run as it is, and the repair gets a plan of its own.

### 2. `same_voice_pct`: 0.00, at least 95 needed

- **No fault in the matching was found.** The rebuild from the stored answers (free, no network) has the same lines and the same voices. At all 32 seams, every voice with at least 5 s of evidence kept its number.
- **Why it is 0:** a part knows only who talks in the two minutes before it. Whoever is silent there gets a new number. Nobody from hour 1 kept their number up to the repeat 22 hours later.
- **Within one part the voices are mostly steady.** With the best possible naming, the three pieces of the repeated hour would agree to 73.9%, 96.1% and 96.0%. So naming alone would not reach 95% in the first piece.
- S-3 had not reached 95% over three hours either (46.70% with samples, 0.00% with the overlap alone).

**177 voices were shown**, per source:

| Source | Voices | Voices that make up 90% of its talk | Under 10 s each |
|---|---|---|---|
| Book, which has one reader at a time | 166 | 45 | 31 |
| Talk | 21 | 11 | 3 |
| Quiet lines | 2 | 2 | 0 |

10 voices are counted in both the book and the talk, and quiet voices are shared as well, so the rows add up to more than 177.

`PROOF speaker_clause: not_guaranteed`.

### 3. `quiet_lines`: 5 of 6

| | |
|---|---|
| Which one | The first of the six, at 100,249.5 s. It is **EN-1, from second 121** of the clip; the sound in the recording correlates with that clip (0.77) and not with the two others tested (0.05) |
| Level in the recording | -64.3 to -56.0 dB per second; the room noise alone has -64.7 dB. So 0 to 8 dB over the noise |
| Deepgram's raw answer (part 31) | No word there, and none within 30 s on either side |
| The same 8 s at full level, golden run through the app | 27 words |
| Overlap of a neighbour | None. Only part 31 covers it, so no second answer exists |
| The other five | 22, 15, 32, 16 and 25 raw words. Outside the six lines the 10 quiet minutes hold no word |

EN-1's second was moved from 60 to 121 before anything was sent (03-20). It is still the quietest of the six. EN-2 was heard at -63 to -55 dB, about 1 dB louder. **This is an explanation and no excuse: the check stays failed.**

### What each failure would need (nothing of it was done)

| Failure | Would need |
|---|---|
| Gaps that are empty in the raw answer | A second look at those places: send them again cut differently, or a second recognizer. 03-20 got 38 words back that way at one place. It costs money and is a plan of its own |
| The gap at the seam | A seam that takes the side that has words |
| Same voice | A way to know a voice again without an overlap, or a person who joins the voices by hand. Voice samples were tried in S-3 and dropped |
| Quiet line | A measurement whether raising the level before sending brings the words back. Nobody has measured that |

## The golden clips (Task 2)

31.22% pooled script-neutral error against 31.12% from the harness: 0.10 points, 1.0 allowed. The reference lock matches the frozen folder. No new request was sent.

## The scorer (Task 3)

`score_windows.py <vault.db> <minute 1> <minute 2>` scores the C2 and the C3 run against the corrected text of two windows, with the harness's own functions. It refuses with a word when it cannot be fair (`WINDOW_NOT_CORRECTED`, `REFERENCE_MOVED`, `REFERENCE_OTHER_SETTING`, `SINGLE_RUN`, `MORE_THAN_TWO`, `WINDOW_WITHOUT_WORDS`). Speakers are counted, not scored, because there is no human reference for them.

## Commits

| Commit | What |
|---|---|
| `76a9d66` | docs: the golden score |
| `19cc82b` | test: eight cases for the scorer |
| `bfb0f7b` | feat: the scorer |
| `8d18019` | feat: runner modes `report` and `rebuild` |
| `6790eb1` | docs: the verdict on the 30 hours |

## Checks

| Check | Result |
|---|---|
| Gates 1, 2, 3 | exit **1**, 0, 0 |
| `RunReportTest` 8, `ProofReportTest` 23, `HarnessFilesTest` 6, `SpeakerAgreementTest` 2, `SpendLedgerTest` 13 | 0 failed |
| `:shared:jvmTest` `ThirtyHourTest` 4 | 0 failed |
| `test_eval.py`, `test_score_windows.py` | exit 0 |
| `:shared:compileAndroidMain`, `:desktopApp:compileKotlinJvm` | exit 0 |
| Scans for app name, licence, no-delete, schema freeze; `privacy-files.sh` | exit 0 |
| `check tdd-red-evidence` | MEASUREMENT UNAVAILABLE: it reads TAP output, which these tests do not write |

**Seen red:** the 8 scorer cases against an empty stub, and 17 planted faults. In `RunReportTest`, 7 cases by 12 planted faults; they were written together with the code, not before it. **Never seen red as a case:** `readsALongLog`. Its fault was seen for real: the first `report` on `s3-overlap` stopped after about 50 pages.

## Deviations from Plan

1. **[Rule 3] `UsageLookup.kt`** got one parameter. The reader gave up after 50 pages, and Deepgram's log had grown past that. `report` reads up to 500 pages. The old default and its test are unchanged, and a log that is cut short is still an error.
2. **[Rule 3] `run.sh`**: only the usage line, as in 03-08 and 03-20.
3. **`report` runs under a name of its own** and takes the judged run as an argument, because `detach.py` would otherwise move the judged run's log.
4. **The planted faults** were written by scratch scripts: for the scorer in a copy of the tree, for `ProofRunner.kt` in place, restored byte for byte afterwards. The working rules want project files changed with the edit tools only.
5. **The second evidence block** comes from five read-only scratch scripts that are not in the repository. Copies lie in the notes folder under `tools/03-22/`.

## Spend

This plan sent nothing to Deepgram's speech API: US$0. The run `long30` (started in 03-20) cost US$9.9892 by the ledger, with the killed part counted twice. The ledger stands at US$13.752015 of US$60. These are expected prices, not Deepgram's bill.

## Not verified

- Whether the 72 gaps outside the two known places are speech. Nobody listened, and no second model heard them. *(Later the same day a second, offline model heard all 75 places: `evidence/raw/missing-speech.md`. Still nobody has listened.)*
- The scorer on real corrections (03-24).
- CI on this head; push and CI are the orchestrator's.
- What the run cannot prove by its design: accuracy on Plaud's microphone, far or overlapping voices over a day, Hinglish at length, Plaud's own 30-hour file layout, and the Fold transcribing 30 hours alone.

## For later plans

- **03-25** must put three failures before the operator, not one. The plan allowed a NO-GO for the speaker clause only.
- **Nobody may say that a 30-hour transcript has every spoken word.** 367.6 s that are as loud as speech have no line.
- **A repair of the gaps or the seam** can be tried for free first: `rebuild` a copy of `long30` with the new code, then `report` on the copy.
- **The seam case** is at 102,186.7 to 102,192.0 s, parts 31 and 32.
- **03-24** calls the scorer as described above, through the Python command of #c-12-gates.
- `report` takes about 4 to 8 minutes because of Deepgram's log. Start it with `detach.py`.

## Self-Check: PASSED

All files and commits named above exist. Gate 1 is red, and that is the result.
