---
phase: 03-transcription
plan: 20
subsystem: proof-tools
status: complete
completed: 2027-01-01
tags: [proof, deepgram, usage-log, sigkill, golden-set, 30-hours]
requires:
  - phase: 03-transcription
    provides: "03-05: the runner, the ledger and detach.py; 03-08: UsageLookup; 03-15: SpeakerAgreement and build30h"
provides:
  - "ProofReport: the pass list of D-10 over plain values, with the limits and the failed checks by name"
  - "countRequests and UsageLookup.tagged: a run's requests, counted in Deepgram's own log"
  - "HarnessFiles and mode `golden <copy>`: the app's raw answers under the Phase 1 harness's names"
  - "Mode `long <file> <layout>` with one SIGKILL from a third of the parts on"
  - "SPEECH rows in the table of the 30-hour recording"
  - "Seven golden answers from the app in the private copy of the golden folder (evidence/raw/d21-harness.md)"
  - "The 30-hour recording, and the run `long30` under way (evidence/raw/proof-30h.md)"
affects: [03-22]
estimate:
  tokens: 110000
actuals:
  tokens: 19243 # first visit 17,778; second visit 1,465 before this file's last commit
  tasks: 3
  commits: 3 # first visit; the second visit is counted below
plan_head_before: 83729a09ddfd0052f57cdd2a46a414b0149ade1c
continuation_head_before: 8277c8b1d5d56d2e914e93654a50e243930e74b3
continuation_commits: 3 # before this file's last commit
tech-stack:
  added: []
  patterns:
    - "A count that nobody could make is named among the limits, never among the passes or the failures"
key-files:
  created:
    - .planning/phases/03-transcription/evidence/raw/d21-harness.md
    - .planning/phases/03-transcription/evidence/raw/proof-30h.md
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/HarnessFiles.kt
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/HarnessFilesTest.kt
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/ProofReport.kt
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/ProofReportTest.kt
  modified:
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/ProofRunner.kt
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/UsageLookup.kt
    - tools/proof/material.py
    - tools/proof/run.sh
    - tools/proof/test_material.py
key-decisions:
  - "A second counts as speech from -45 dB on, between speech (about -30) and pauses (-60 or less) as measured on two recordings of this phase"
  - "An entry of the log without any tag is opened, or a second request of a part could go unseen"
  - "The quiet line from EN-1 is cut at second 121, not 60: at 60 none of its seconds reaches the builder's own speech level"
requirements-completed: [] # STT-02, STT-11 and STT-12 wait for the verdict in 03-22
---

# Phase 3 Plan 20: The pass list, the golden clips and the start of the 30 hours Summary

**The seven golden clips went through the app and came back (7 requests, 7 answers), and the 30-hour recording is built and its run `long30` is under way. Nothing about the 30 hours is proven yet: 03-22 reads the result, against a pass list that was committed before the run.**

| | |
|---|---|
| Tasks | 3 of 3. Task 3 ends with the start of the run, as the plan orders |
| Spent in this plan so far | US$0.180005 for the golden clips, by the ledger. Before `long30` the ledger stood at US$3.762815 for all runs |
| Expected for `long30` | US$9.692800, and one part more for the forced kill (about US$0.30). The stop stays US$60 |
| Open | The result of `long30`, the score of the golden clips, and CI on this plan's head (push and CI are the orchestrator's) |

The ledger holds expected prices, not Deepgram's bill.

## Settled: the gap check is right, and it is expected to fail truthfully

The check `longest_gap_over_speech_ms` (at most 2,000) will most likely fail on the 30-hour run. The first visit left open whether the gaps are speech that Deepgram left out. **At the two longest places they are.** The run goes on unchanged and the pass list stays as it is. 03-22's gate accepts only `same_voice_pct` as a failed check; what follows from a second one is not this plan's question.

Measured in the first visit, sound level per second against the stored lines:

| Recording | Longest stretch as loud as speech without a line | Stretches over 2 s |
|---|---|---|
| Talk, one hour (`s4-hour.ogg`, run `s4a`) | 12.97 s, at 1,298 s | 13 |
| Book, three hours (`s3-three-hours.ogg`, run `s3-overlap`; hour 3 repeats hour 1) | 14.79 s, at 3,706 s | 10 |

Measured since. The orchestrator gave me these numbers; I did not repeat them:

| Place | Result |
|---|---|
| Book, the 14.8 s at 3,706 s | Deepgram's raw answer holds no word there, in two separate runs. A second speech model, run offline on this Mac, hears 23 to 26 words. So it is missed speech |
| Book, all 10 loud places over 2 s | In 7 of them the second model hears no words either |
| Talk, the 13 s at 1,298 s | 38 words came back when only that place was sent again in the same setting. So it holds speech too |

- The choice of -45 dB does not cause it. The longest gap is the same at every level from -60 to -40 dB in both recordings. At -30 dB there are still 9 in the talk and 1 in the book.
- The check measures loudness, so some of the shorter places it finds are no speech, as the 7 of 10 show. The longest one in each recording is.
- The check was not softened and the level was not fitted to this result. `ProofReport` prints `longest_gap_at_ms` beside the number.

## Task 2: the golden clips

| | |
|---|---|
| Clips done | 7 of 7, each `DONE` with status 200 |
| Requests | 7 |
| Answers in the copy, under the harness's C2 name | 7; 0 before the run |
| Frozen golden folder | The checksum over all its files is the same before the copy, after it and after the run |
| Price | US$0.180005 |

The score is not read. 03-22 does that.

## Task 3: the 30 hours

| Material | |
|---|---|
| Book | 42 files, 615,070,487 bytes, each with the size that the archive lists |
| Recording | 108,000,003 ms, 460,800,609 bytes, in Plaud's shape |
| Repeat | The first 23,417,964 ms of the book come again at the end, in two pieces |
| Conversation | One hour, from 1 h on and again from 28 h on, both whole |
| Speech in the table | 104,847 s in 2,251 stretches |
| Free disk before the start | 421 GB (the plan asks for 10) |

**The six quiet lines.** Each is 8 s of a golden clip. Words come from the harness's stored answers, levels are per second. "In the recording" was measured in the finished file, where the room noise alone has -64 to -65 dB.

| Clip | Start second | Words | Level in the clip, dB | In the recording, dB |
|---|---|---|---|---|
| **EN-1** | **121** | 27 | -44 to -27 | -64 to -56 |
| EN-2 | 60 | 21 | -37 to -25 | -63 to -55 |
| HE-5 | 60 | 20 | -32 to -20 | -60 to -49 |
| HI-1 | 60 | 32 | -25 to -19 | -54 to -49 |
| HI-2 | 60 | 17 | -30 to -18, last second -82 | -59 to -48, last second -65 |
| HI-3 | 60 | 25 | -29 to -25 | -58 to -54 |

**EN-1 was moved from second 60 to second 121.** At 60 it was no pause: it held 27 words. But its eight seconds had -61 to -47 dB, and none reached the -45 dB from which the builder itself counts a second as speech. Lowered by 30 dB it would have lain 13 to 27 dB under the room noise. 121 is the first start after 60 at which all eight seconds reach that level. This was done before anything was sent, and the orchestrator accepted it. EN-1 is still the quietest of the six.

**What the run was built from.** Main checkout at `0507f42`, started once at 2027-01-01T06:22:36Z.

| CI run | Head | Result |
|---|---|---|
| 53092830766 | `8277c8b`, this plan's base | green, all three jobs |
| 53094093691 | `bd7f048`, from which `golden` was built | green, all three jobs |
| 53098657469 | `0507f42`, from which `long30` was built | **red**: job `build`, 3 of 1,041 tests failed; `desktop-macos` and `secrets` green |

- The three are `returnOnAFocusedLineGoesThere`, `escapeClosesInnermost` and `cmdZUndoesTranscript`, all of `TranscriptKeysUiTest`.
- The plan's precondition holds: `ThirtyHourTest` ran there with 4 cases, none red and none skipped (read in that run's own result files).
- Against `bd7f048` the head changes, outside `.planning` and the tests, only screen files (`RecordingDetail`, `FindBar`, `FollowState`, `TranscriptLineItem`, `TranscriptList`, `TranscriptModels`, `AdaptiveShell`), `TranscriptController.kt` and `ci-cases.txt`. Nothing that cuts, sends, joins or stores.

**It really runs.** Part 1 (55 minutes) was `DONE` with status 200 after 77.351 s, and part 2 was being uploaded when this was written.

**How the forced kill and the restart work.** The runner watches its own library every 5 s. When at least 11 of 33 parts are done and a request is under way, it writes `killed.txt` and sends itself SIGKILL. The supervisor of `detach.py`, which runs in its own session, then starts the same command once more by itself, on the installed build, and writes `PROOF restarted: 1`. Nobody has to do anything. The lost part is sent again once, by the app's own rule.

**If it ends with `PROOF finished: no`:** the runner gives up when the job waits for a retry for over 90 s, for example after a longer loss of the network. Finished parts are kept and not paid again. The marker stays too, so a new start of the same name kills nothing. Whether to start again is the orchestrator's decision.

## What was built in Task 1

- **`ProofReport`** takes parts, lines, the builder's table and counters. It prints one line per check in the order of D-10, then `cannot_prove` (the five limits, always), `checks_failed` and `passed`. The names and formats are those that 03-22's gate reads.
- **The request count** comes from Deepgram's log. `UsageLookup.tagged` reads the list pages only and matches tags; no entry's own page is opened when the list has the tags. The check wants exactly one entry for every ledger row that the log holds, and only a row without an answer may be absent. A 403 gives `unknown`, a reason word and one more `cannot_prove` line. Every other failure is an exception and no number.
- **Mode `golden <copy>`** sends the clips one after another and stores each answer byte for byte as `cache/<sha>/C2-aead370e403f.json`. It refuses the frozen folder by name, by link, from inside, from above and through a linked `cache`. It refuses to start when the copy still holds C2 answers.
- **Mode `long <file> <layout>`** first says length, parts and price, and refuses a table that does not belong to the file. It makes the one kill described above.
- **The builder** writes `SPEECH <start> <end>` rows after the `LAYOUT` rows of the 30-hour table. The quiet stretch is left out of them, because it has a check of its own.

## Commits

| Commit | What |
|---|---|
| `258b0a4` | `test(03-20)`: the cases, red against empty stubs |
| `2200c3f` | `test(03-20)`: set-up of one new case (see below) |
| `b0b4ea8` | `feat(03-20)`: the source |
| `5a69cb5` | `docs(03-20)`: the gaps at the two longest places are missed speech |
| `2a1bb17` | `docs(03-20)`: evidence of the golden clips (Task 2) |
| `d7cd8d0` | `docs(03-20)`: evidence that the long run is under way (Task 3) |

The first commit does not compile alone: the stubs were not committed, as in 03-05 and 03-08.

## Gates

Second visit, each `<automated>` block cut out of the plan and run as it is, from this plan's worktree:

| Check | Exit |
|---|---|
| Task 1 `<automated>` | 0 |
| Task 2 `<automated>` | 0 |
| Task 3 `<automated>` | 0 |
| `tools/proof/run.sh key key-check` | 0, `PROOF key: WORKS` |
| `SpendLedgerTest` 13, `SpeakerAgreementTest` 2, `BillingProbeTest` 25, none failed or skipped | 0 |
| `test_eval.py` (`test_detach.py` and `test_material.py` are in Task 1's block) | 0 |
| `no-delete-scan.sh`, `schema-freeze-check.sh`, `licence-header-scan.sh`, `app-name-scan.sh` | 0 |
| CI on this plan's head | not run: push, pull request and every CI wait are the orchestrator's |

First visit: also `:desktopApp:compileKotlinJvm` and `:shared:compileAndroidMain`, exit 0. No source changed since.

**Red first.** All 29 Kotlin cases and `speech_stretches_match_the_tones` were red. `conversation_near_both_ends`, `repeat_trimmed_to_the_total` and `six_quiet_lines_in_the_table` passed at once, because 03-15 had built that behaviour. Each of them was then seen red twice on a builder that was broken on purpose (in memory, not in the tree), and `speech_stretches_match_the_tones` four times.

`check tdd-red-evidence`: MEASUREMENT UNAVAILABLE: it reads TAP, and Gradle writes JUnit XML.

## Deviations from Plan

First visit:

1. **[Rule 3] `tools/proof/run.sh`** is outside the file list. Only its usage line changed, to name the two modes (as 03-08 did).
2. **[Rule 2] One more check, `forced_kills`.** D-10 and 03-22's gate have it; the plan's behaviour list had no case for it. Case: `aKillMissingOrTooMany`.
3. **[Rule 2] Mode `long` stops before the first request** when the table is not one of the builder's or belongs to another recording. Such a run could not be judged and would cost the same.
4. **One new case was red once after the source was there.** `theKillIsASigkill` read the killed process's error stream too, in which Java repeats `JAVA_TOOL_OPTIONS`. Only the set-up changed; the assertion is the same. No older test was touched.
5. **The price is US$9.69, not US$10.19.** The plan's number still held voice samples, which 03-15 dropped. `expected_usd` counts no re-send; the kill adds one part, about US$0.30.

Second visit:

6. **EN-1's start second**, see above.
7. **Git in the main checkout was refused to me by the tool.** I did not go around it. Its HEAD came from `git worktree list` in my own worktree. Before `golden` I compared the files that had changed since the base with its commit, before `long30` every tracked file under `shared`, `desktopApp`, `tools`, `scripts` and `gradle` and the build files at the top: no difference. That the checkout had no untracked files is the orchestrator's check.

## What was not verified

- The result of `long30`. In particular the self-kill had not happened when this was written; until now it was tried on a small process only.
- Whether Deepgram hears the quiet lines. If not, `quiet_lines` fails as well.
- Whether the log's list pages carry the tags. If they do not, every entry is opened, which took 3 to 7 minutes in 03-08, so the count should run detached.
- That the check of the speech is complete: it is loudness only.

## For 03-22

- **Precondition:** the last line of `phase3/long30/run.log` in the private folder is `PROOF finished: yes`. The log must also hold `PROOF restarted: 1`.
- Build `ProofReport(partsTotal, parts, lines, layout, kills, requests)` from the finished run: `proofLayout(table)`, `forcedKills(folder)`, and `countRequests(rows, since, key, UsageLookup())`, where a `LedgerRow` is a `provider_request` id and whether it has an HTTP status. `readOnly` reads the library.
- `lines` have to be in the order of the transcript (`idx`), or `times_go_back` says nothing.
- `print()` returns whether the run passed. The evidence gate wants exit 0 for a `no` too, so the mode should not turn `no` into an exit code.
- `same_voice_pct` is expected under 95 (S-3 NO-GO, 03-15), and `longest_gap_over_speech_ms` over 2,000. Neither was softened.
- The golden answers lie in `phase3/golden-copy`, the table of the 30 hours beside the recording as `thirty-hours.layout`.
- The installed runner of `long30` lies in `desktopApp/build/proof-runner/long30` of the main checkout. No `clean` there before the run has ended: the restart needs it.

## Threat surface

Nothing new beyond the plan's register. T-03-20-1: both modes go through the ledger's gate, the US$60 stop is unchanged, and each run name was started once. T-03-20-2: `refusesTheFrozenFolder`, and the unchanged checksum above. T-03-20-3: the pass list (`b0b4ea8`) is older than the run.

## Self-Check: PASSED

The files and the six commits above exist, and both evidence files pass their gates.
