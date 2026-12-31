---
phase: 03-transcription
plan: 15
subsystem: transcription
status: partial
tags: [voice-samples, speaker-matching, spike-s3, proof-runner, proof-material]
requires:
  - phase: 03-transcription
    provides: "03-11: planNext with samples; 03-13: joinParts, matchSpeakers, sampleWords; 03-05 and 03-08: ProofRunner, SpendLedger, detach.py, plaud_shape.py"
provides:
  - "chooseSamples(parts, overlap), ENOUGH_TALK_MS, WARM_UP_MS"
  - "voiceSamples, off by default, in TranscribeJob, AppGraph and AppGraph.create, until Task 3"
  - "tools/proof/material.py: fetch, build3h, build30h, and the LAYOUT table beside a recording"
  - "agreement(lines, repeat), repeatIn(layout), proof mode `speakers <file> <layout>`"
affects: [03-20, 03-22, 03-24]
estimate:
  tokens: 120000
actuals:
  tokens: 19700
  tasks: 1
  commits: 8
plan_head_before: e9a3eddc1b7cf1bc109f298ae2fdb5d05a1382a2
tech-stack:
  added: []
  patterns:
    - "A choice that must not change is found again in the stored plans, not kept in a state of its own"
    - "A recording for a proof has a table beside it; two rows with one name are the same sound again"
key-files:
  created:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/transcript/SampleChooser.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/transcript/SampleChooserTest.kt
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/SpeakerAgreement.kt
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/SpeakerAgreementTest.kt
    - tools/proof/material.py
    - tools/proof/test_material.py
  modified:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/transcript/ChunkPlan.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/AppGraph.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/Assembler.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/TranscribeJob.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/MultiPartTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TranscribeResendTest.kt
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/ProofRunner.kt
    - tools/proof/run.sh
key-decisions:
  - "A clip needs 5 s of talk, the evidence that matchSpeakers asks for; a shorter one could not tell who it is"
  - "With more than twelve voices to choose from, those who talk most in the recording get a clip"
  - "Only time in which both hours have a line is compared, and the compared seconds are printed beside the percentage"
requirements-completed: [] # STT-12 waits for Task 2 and 3 of this plan; STT-02 for 03-22
coverage:
  - id: D1
    description: "With the switch on, a later part carries clips of the voices its overlap lacks; not one word of them is shown, and an upload stays within 60 minutes, or 65 for a joined last part"
    requirement: "STT-12"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/MultiPartTest.kt#samplesNeverShown"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/MultiPartTest.kt#switchReachesTheJob"
        status: pass
    human_judgment: false
  - id: D2
    description: "Who gets a clip and from where is the same in every part and after a restart"
    requirement: "STT-12"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcript/SampleChooserTest.kt#sameChoiceEveryTime"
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
    description: "One percentage for each run, and keep or drop from the printed numbers alone"
    requirement: "STT-12"
    verification:
      - kind: unit
        ref: "desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/SpeakerAgreementTest.kt#agreement"
        status: pass
      - kind: unit
        ref: "desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/SpeakerAgreementTest.kt#keepOrDropFollowsTheNumbers"
        status: pass
    human_judgment: false
  - id: D5
    description: "Whether voice samples keep a speaker the same person better than the overlap alone (S-3)"
    requirement: "STT-12"
    verification: []
    human_judgment: true
    rationale: "Not run. Task 2 waits for CI on the head that holds Task 1."
duration: 30 min of work for Task 1
completed: null
---

# Phase 3 Plan 15: Voice samples, spike S-3 Summary

**Task 1 of 3 is done: a part can take along short clips of the voices its overlap lacks, behind a switch that is off; the three-hour recording can be built, and one command compares both ways and says keep or drop.**

S-3 is not decided. Nothing was downloaded, nothing was sent to Deepgram, no key was read. **Spent: US$0.**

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

## How a clip is chosen

| Question | Rule |
|---|---|
| Who | People with under 10 s of talk in the overlap; of more than twelve, those who talk most in the recording |
| From where | A stretch before the overlap in which nobody else says a word; a word without a label counts as somebody else's |
| How long | At most 15 s, whole packets (a multiple of 120 ms), the 100 ms of warm-up inside |
| Which one | The clip that an earlier part was sent with; else the stretch with the most talk in the earliest answer that has one |
| How much talk | At least 5 s after the warm-up, or the person gets none |

## Gates

Hidden (`JAVA_TOOL_OPTIONS=-Dapple.awt.UIElement=true scripts/gw …`).

| Check | Exit |
|---|---|
| `<automated>` block of Task 1, verbatim, on `1c65e3b` | 0 |
| `<automated>` block of Task 2 | MEASUREMENT UNAVAILABLE: waits for CI on Task 1's head (the orchestrator's step) |
| `<automated>` block of Task 3 | MEASUREMENT UNAVAILABLE: waits for CI on Task 1's head (the orchestrator's step) |
| Consumers, on `7bcc9bf` (only `tools/proof/` changed after it): `ChunkPlanTest` 6, `AssemblyTest` 11, `MatchSpeakersTest` 9, `SeamTest` 13, `ThirtyHourTest` 4, `AppGraphE2ETest` 29, `TranscribeResendTest` 14 | 0 |
| `SpendLedgerTest` 13, `BillingProbeTest` 25 | 0 |
| `test_plaud_shape.py` 2 cases, `test_detach.py` 10 cases | 0 |
| `:shared:compileAndroidMain :desktopApp:compileKotlinJvm` | 0 |
| no-delete, schema-freeze, licence-header, app-name scans; `tools/privacy-files.sh` with 0 hits | 0 |
| `git diff --exit-code e9a3edd -- shared/schemas fixtures` | 0 |
| `build3h` once at full size, on generated tones: 10,800,002 ms, 46 MB, 25 s, 30 MB of memory | 0 |

**A mistake in one command.** One Gradle call named both modules but its test filter reached only the desktop one, so the whole `:shared:jvmTest` ran once, hidden, `ConfirmDialogFocusTest` included. That class is for CI only. 832 tests, 0 failed, 2 min 18 s. Later calls name one module each.

## Red runs

- Against an empty chooser: 5 of 6 cases of `SampleChooserTest`, `samplesNeverShown` and `switchReachesTheJob`, each on its own assertion. The wiring of the switch was in the tree by then.
- Against stubs: the 5 first cases of `SpeakerAgreementTest`.
- `material.py` was written before its self-check first ran, so that one was red only without the file. Its cases were shown red with 21 planted faults in a copy.
- 35 planted faults in a copy of the Kotlin tree. Four passed unseen at first: three led to `8581063`; the fourth (the first part's sample words) changes nothing, because a first part never has samples.
- `check tdd-red-evidence`: MEASUREMENT UNAVAILABLE: it reads TAP output, Gradle writes JUnit XML.

**Never seen red:** no new case. `nobodyAloneGivesNone` and `withoutAKeyTheSecondRunIsNotStarted` were red only with a planted fault.

One expectation of `sameChoiceEveryTime` was corrected after its first commit: by the rule a clip from the first overlap would have been right for person 3, so the made-up talk no longer holds one. The assertion on the result is the same.

## Deviations from Plan

- **`Assembler.kt`, not in the plan's list:** `read` is `internal` instead of private, so the job reads stored answers with the same checks. No behaviour changed.
- **`TranscribeResendTest.kt`, not in the plan's list:** `RunWorld` shows its folder and takes `voiceSamples`, off by default. No assertion changed.
- **`tools/proof/run.sh`, not in the plan's list:** its usage line names the new mode.
- **`ChunkPlan.kt`:** only `WHOLE_PACKETS_MS` became `internal`; `planNext` took samples already.
- **The warm-up is left out where a clip is chosen, not where voices are matched.** `Join.kt` still counts a word in the first 100 ms of a clip as evidence, at most 0.1 s of the 5 s it needs. It is not in the plan's list, and the default way of every transcript runs through it.
- **An earlier answer that cannot be read gives no clips** instead of an error. The run ends as unreadable at the end, as it does without samples.
- **Cases more than the plan names:** in `test_material.py` `stays_on_https_at_the_archive`, `a_list_is_not_a_recording`, `thirty_hours_add_up`; in `SpeakerAgreementTest` all but `agreement`.

## For Task 2 (after CI is green on the head that holds Task 1)

The key of the proof runner has to be in the Keychain; S-4 used it. Expected: 10 to 25 minutes for both runs, US$1.93 without a single clip and at most US$1.98 with twelve in each later part.

| Step | Takes | Command, from the repository's root |
|---|---|---|
| Fetch | about 75 MB [estimated from 615 MB for 21.3 h] | `python3 -I tools/proof/material.py fetch 1 2 3 4 5` |
| Build | about half a minute | `python3 -I tools/proof/material.py build3h` |
| Start both runs, returns at once | 10 to 25 min | `bash -c 'python3 -I tools/proof/detach.py s3 speakers "$HOME/Markora-private/phase3/material/s3-three-hours.ogg" "$HOME/Markora-private/phase3/material/s3-three-hours.layout"'` |
| Capture, when the log ends with `PROOF finished: yes` | | `bash tools/evidence.sh .planning/phases/03-transcription/evidence/raw/s3-speakers.md "S-3 same voice after two hours" -- bash -c 'grep -E "^(PROOF\|SPEND) " "$HOME/Markora-private/phase3/s3/run.log"'` |

In the last command the table shows `\|`; type a plain `|`.

- Source: archive.org, item `crimeandpunishment_1911_librivox`, only its "64Kbps MP3" files, over HTTPS, into `~/Markora-private/phase3/material/crimeandpunishment_1911_librivox/`. The operator was told source and size (D-10).
- If five files are shorter than two hours, `build3h` says "fetch more of the book"; `fetch 6` adds one.
- Line 1 of the evidence is the verdict, from `PROOF samples: keep|drop`. The mode ends non-zero with `PROOF samples: not_compared` when the runs were sent the same way.
- Started again under the name `s3`, a run that is done is read from its folder and not paid for again.

## For Task 3

- `keep`: `voiceSamples` goes from `TranscribeJob`, `AppGraph`, `AppGraph.create`, `RunWorld.launch` and `ProofRunner`, with `switchReachesTheJob`. The job then reads every earlier answer again for each part, 528 reads in 30 hours; the comment at `samplesFor` says what to do.
- `drop`: `SampleChooser.kt` and its test go too, and `WHOLE_PACKETS_MS` and `Assembler.read` become private again.
- The proof mode `speakers` runs both ways, so without the switch it goes in either case. `agreement` and `repeatIn` stay for 03-20.

## What 03-20 must know

- `build30h <conversation> <six quiet lines>` is there and has one case at a small scale. The order is: first hour, conversation, rest of the book, the beginning again, ten minutes of room noise with the lines, conversation, the end of the repeat. The stretches with speech are not in the table yet.
- Its rows are `book`, `talk`, `quiet` and `quiet_line`; the fourth number says where a piece begins in its source. `repeatIn` finds the first pair that begins at the same place, so the first hour against its repeat.

## Not verified

- Whether samples help Deepgram at all: that is S-3. The fake tells voices apart without a mistake.
- The real list of the archive's item. Names and sizes come from 03-RESEARCH.md; a name of another form is refused.
- The Android sources were compiled, not run.

## Self-Check: PASSED

The six created files and the eight changed ones exist, and the eight commits are on the branch.
