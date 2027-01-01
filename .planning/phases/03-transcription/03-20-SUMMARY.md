---
phase: 03-transcription
plan: 20
subsystem: proof-tools
status: partial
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
affects: [03-22]
estimate:
  tokens: 110000
actuals:
  tokens: 17778
  tasks: 1
  commits: 3
plan_head_before: 83729a09ddfd0052f57cdd2a46a414b0149ade1c
tech-stack:
  added: []
  patterns:
    - "A count that nobody could make is named among the limits, never among the passes or the failures"
key-files:
  created:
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
requirements-completed: []
---

# Phase 3 Plan 20: The pass list of the 30-hour proof Summary

**What counts as proof of 30 hours is code and is committed before any of the money is spent. Task 1 of 3 is done; nothing was sent, downloaded or started in this visit (US$0).**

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

## What was built

- **`ProofReport`** takes parts, lines, the builder's table and counters. It prints one line per check in the order of D-10, then `cannot_prove` (the five limits, always), `checks_failed` and `passed`. The names and formats are those that 03-22's gate reads.
- **The request count** comes from Deepgram's log. `UsageLookup.tagged` reads the list pages only and matches tags; no entry's own page is opened when the list has the tags. The check wants exactly one entry for every ledger row that the log holds, and only a row without an answer may be absent. A 403 gives `unknown`, a reason word and one more `cannot_prove` line. Every other failure is an exception and no number.
- **Mode `golden <copy>`** sends the clips one after another and stores each answer byte for byte as `cache/<sha>/C2-aead370e403f.json`. It refuses the frozen folder by name, by link, from inside, from above and through a linked `cache`. It refuses to start when the copy still holds C2 answers.
- **Mode `long <file> <layout>`** first says length, parts and price, and refuses a table that does not belong to the file. Beside the lane it looks every 5 s whether a third of the parts (of the plan at that moment) is done while a request is under way. Then it writes `killed.txt` and sends itself SIGKILL. With that file there it never does so again.
- **The builder** writes `SPEECH <start> <end>` rows after the `LAYOUT` rows of the 30-hour table. The quiet stretch is left out of them, because it has a check of its own.

## Commits

| Commit | What |
|---|---|
| `258b0a4` | `test(03-20)`: the cases, red against empty stubs |
| `2200c3f` | `test(03-20)`: set-up of one new case (see below) |
| `b0b4ea8` | `feat(03-20)`: the source |

The first commit does not compile alone: the stubs were not committed, as in 03-05 and 03-08.

## Gates

| Check | Result |
|---|---|
| Task 1 `<automated>`, cut out of the plan and run as it is | exit 0 |
| `ProofReportTest` / `HarnessFilesTest` | 23 / 6 cases, 0 failed, 0 skipped |
| `test_material.py` (12 cases), `test_detach.py` (in the block above) | exit 0 |
| `SpendLedgerTest` 13, `SpeakerAgreementTest` 2, `BillingProbeTest` 25 | exit 0, 0 failed, 0 skipped |
| `test_eval.py`, `test_plaud_shape.py` | exit 0 |
| `:desktopApp:compileKotlinJvm`, `:shared:compileAndroidMain` | exit 0 |
| `no-delete-scan.sh`, `schema-freeze-check.sh`, `licence-header-scan.sh`, `app-name-scan.sh`, `tools/privacy-files.sh`, `bash -n tools/proof/run.sh` | exit 0 |
| CI on the head | not run: push, pull request and every CI wait are the orchestrator's |

**Red first.** All 29 Kotlin cases and `speech_stretches_match_the_tones` were red. `conversation_near_both_ends`, `repeat_trimmed_to_the_total` and `six_quiet_lines_in_the_table` passed at once, because 03-15 had built that behaviour. Each of them was then seen red twice on a builder that was broken on purpose (in memory, not in the tree), and `speech_stretches_match_the_tones` four times.

`check tdd-red-evidence`: MEASUREMENT UNAVAILABLE: it reads TAP, and Gradle writes JUnit XML.

## Deviations from Plan

1. **[Rule 3] `tools/proof/run.sh`** is outside the file list. Only its usage line changed, to name the two modes (as 03-08 did).
2. **[Rule 2] One more check, `forced_kills`.** D-10 and 03-22's gate have it; the plan's behaviour list had no case for it. Case: `aKillMissingOrTooMany`.
3. **[Rule 2] Mode `long` stops before the first request** when the table is not one of the builder's or belongs to another recording. Such a run could not be judged and would cost the same.
4. **One new case was red once after the source was there.** `theKillIsASigkill` read the killed process's error stream too, in which Java repeats `JAVA_TOOL_OPTIONS`. Only the set-up changed; the assertion is the same. No older test was touched.
5. **The price is US$9.69, not US$10.19.** The plan's number still held voice samples, which 03-15 dropped. `expected_usd` counts no re-send; the kill adds one part, about US$0.30.

## What was not verified

- Neither mode has run against Deepgram, and the self-kill was tried on a small process only, not on a real run.
- Whether the log's list pages carry the tags. If they do not, every entry is opened, which took 3 to 7 minutes in 03-08, so the count should run detached.
- Whether Deepgram hears speech that is 30 dB lower. If not, `quiet_lines` fails as well.

## Task 2: open

Precondition: CI green on the head that holds Task 1, and `tools/proof/run.sh key key-check` prints `PROOF key: WORKS`. About 35 minutes of audio, US$0.18.

```bash
P="$HOME/Markora-private/phase3"
rsync -a --exclude 'C2-aead370e403f.*' "$HOME/MarkoraGolden/" "$P/golden-copy/"
python3 -I tools/proof/detach.py golden golden "$P/golden-copy"
# when the last line of $P/golden/run.log is "PROOF finished: yes":
tools/evidence.sh .planning/phases/03-transcription/evidence/raw/d21-harness.md "D-21 golden clips through the app" -- \
  bash -c 'grep -E "^(PROOF|SPEND) " "$HOME/Markora-private/phase3/golden/run.log"; grep -q -x "PROOF finished: yes" "$HOME/Markora-private/phase3/golden/run.log"'
```

- Line 1 of the evidence file: `VERDICT: PENDING: the score is not read yet`.
- The copy must not be named like the run: the run's own folder is `phase3/golden`.
- Before and after, compare the frozen folder, for example by `find "$HOME/MarkoraGolden" -type f -exec shasum {} + | sort | shasum`.

## Task 3: open

Precondition: the decision above, 10 GB free, `ThirtyHourTest` green in CI.

```bash
M="$HOME/Markora-private/phase3/material"
python3 -I tools/proof/material.py fetch all                  # 615 MB, detached
mkdir -p "$M/quiet"
for c in EN-1 EN-2 HE-5 HI-1 HI-2 HI-3; do ffmpeg -nostdin -v error -ss 60 -t 8 -i "$HOME/MarkoraGolden/audio/$c.wav" "$M/quiet/$c.wav"; done
python3 -I tools/proof/material.py build30h "$M/s4-hour.ogg" "$M"/quiet/{EN-1,EN-2,HE-5,HI-1,HI-2,HI-3}.wav   # detached
python3 -I tools/proof/detach.py --restart-once long30 long "$M/thirty-hours.ogg" "$M/thirty-hours.layout"
```

- Check that each of the six cuts really holds speech before building: a cut that falls into a pause would fail `quiet_lines`.
- Evidence file `proof-30h.md`, claim `D-10 30 hours started`, line 1 `VERDICT: PENDING: the run has not been read yet`. The block takes `restart_option`, `material_ms`, `parts_planned` and `expected_usd` from the head of `long30/run.log`. File size and shape come from `build30h` (`shape_ms`, `shape_bytes`), and the capture command itself prints `PROOF long30_started: yes` once the log has its first lines.
- Commands in the evidence hold `$HOME` in single quotes, never the path.

## For 03-22

- Build `ProofReport(partsTotal, parts, lines, layout, kills, requests)` from the finished run: `proofLayout(table)`, `forcedKills(folder)`, and `countRequests(rows, since, key, UsageLookup())`, where a `LedgerRow` is a `provider_request` id and whether it has an HTTP status. `readOnly` reads the library.
- `lines` have to be in the order of the transcript (`idx`), or `times_go_back` says nothing.
- `print()` returns whether the run passed. The evidence gate wants exit 0 for a `no` too, so the mode should not turn `no` into an exit code.
- `same_voice_pct` is expected under 95 (S-3 NO-GO, 03-15). It was not softened.

## Threat surface

Nothing new beyond the plan's register. T-03-20-1: both modes go through the ledger's gate, and the US$60 stop is unchanged. T-03-20-2: `refusesTheFrozenFolder`. T-03-20-3: this commit is older than the run.

## Self-Check: PASSED

The nine files and the three commits above exist. Spend in this visit: US$0.
