---
phase: 03-transcription
plan: 43
subsystem: transcription
status: complete
tags: [limits, flood-guard, backlog, copy, transcript-card, settings, watched-folder]
requires:
  - phase: 03-transcription
    provides: "03-18: the two limits and TOO_LONG; 03-23: AutoTranscribe and its guard; 03-32: CardState and the card; 03-34: the question, the NO_KEY banner and its notes"
provides:
  - "wholeFileLimit(sizeBytes, lengthMs) and WholeFileLimit in ChunkPlan.kt: the one rule for what can never be sent"
  - "CardState.TooLarge beside TooLong, without an act"
  - "JobDao.autoQueued (rows) in place of autoQueuedMs (a sum); UntranscribedRow with ext, sizeBytes and the vault's durationMs"
  - "NoKeyNote.IMPORTS_AND_FOLDER_GO, at the end of the enum"
affects: [03-44, 03-24, 03-36]
estimate:
  tokens: 80000
actuals:
  tokens: 15904
  tasks: 3
  commits: 11
plan_head_before: ca309431a101ee63098a7f346c506d1d518d2df9
tech-stack:
  added: []
  patterns:
    - "A refusal is foreseen with the function that the job refuses by, never with a second copy of its limits"
key-files:
  created:
    - .planning/phases/03-transcription/03-43-SUMMARY.md
  modified:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/transcript/ChunkPlan.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/JobDao.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/RecordingDao.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/app/Alerts.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/alerts/AlertBanners.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/settings/SettingsScreen.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/transcript/TranscribeDialog.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/transcript/TranscriptCard.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/transcript/TranscriptModels.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/LibraryController.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/TranscriptController.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/AutoTranscribe.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/TranscribeJob.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/app/LibraryControllerTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TranscriptControllerTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/AutoTranscribeTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/transcript/ChunkPlanTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/CopyRulesTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/LibraryUiTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/RecordingDetailUiTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/SettingsUiTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/SyncBannerUiTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptCardUiTest.kt
key-decisions:
  - "The card judges a refusal by the vault's own length, not by the listed one that it may show: the job never asks the listed one"
  - "A file that an older build held and that can never go is queued and stays in the held list; once it has a run nothing reads that entry"
requirements-completed: [STT-01, STT-06, UI-03]
coverage:
  - id: D1
    description: "A file over 2 GB says that it is too large and names 2 GB; one over both limits says that it is too long"
    requirement: "STT-01"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcript/ChunkPlanTest.kt#wholeFileLimits"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TranscriptControllerTest.kt#tooLargeSaysSo"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptCardUiTest.kt#tooLargeCard"
        status: pass
    human_judgment: false
  - id: D2
    description: "The question names, counts and prices only what a yes would send"
    requirement: "STT-06"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/AutoTranscribeTest.kt#whatCanNeverGoIsNotAsked"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/LibraryControllerTest.kt#backlogLeavesOutWhatCannotGo"
        status: pass
    human_judgment: false
  - id: D3
    description: "The 36-hour guard counts everything that can be sent exactly as before, and nothing that is never sent"
    requirement: "STT-06"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/AutoTranscribeTest.kt#guardCountsEveryKindAsBefore"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/AutoTranscribeTest.kt#refusedFileTakesNothingOfTheGuard"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/AutoTranscribeTest.kt#hoursOfAFileThatWasTooLongAreGivenBack"
        status: pass
    human_judgment: false
  - id: D4
    description: "The switch's text and the banner without a key name the watched folder on a device that has one, and only there"
    requirement: "UI-03"
    verification:
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/SettingsUiTest.kt#helperNamesTheWatchedFolder"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/LibraryControllerTest.kt#noKeyNamesTheWatchedFolder"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/SyncBannerUiTest.kt#noKeyBodies"
        status: pass
    human_judgment: false
  - id: D5
    description: "The dialog of a second transcript promises the names of the voices that are found again, no others"
    requirement: "UI-03"
    verification:
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/RecordingDetailUiTest.kt#transcribeAgainIsInTheOverflow"
        status: pass
    human_judgment: true
    rationale: "In a low window the longer sentence pushes the language rows out of the first view; see the finding below"
  - id: D6
    description: "The transcript chips of the filter end above the title of the Duration group"
    verification:
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/LibraryUiTest.kt#transcriptGroupWholeAt360"
        status: pass
    human_judgment: false
duration: "at least 15 min (the start of the reading was not recorded)"
completed: 2027-01-01
---

# Phase 3 Plan 43: Five True Sentences and One Strict Test Summary

One function, `wholeFileLimit`, now says what can never be sent. The job, the card, the 36-hour guard and the question about old recordings all ask it, and the switch, the "No key" banner and the "Transcribe again" dialog say what really happens.

## What was built

- **Too large says too large.** The card of a file over 2 GB reads "This file is too large to transcribe in this format", with the limit of 2 GB. Before, it named 90 minutes, which was not its problem.
- **The question counts what a yes sends.** A file that the job would refuse is not in the count, the hours or the price. A length that only the list knows is a price for Ogg/Opus alone; for another kind it is "unknown".
- **The guard gives no hours to what is never sent.** A new file that can never go is queued past the guard, so that its card can say why. One that an older build held is queued too.
- **Three sentences.** The switch's text and the banner without a key name the watched folder on the Mac. Android's words did not move. The dialog promises the names of voices that are found again.
- **One bound.** `transcriptGroupWholeAt360` measures against the title of the Duration group, not against the first chip under it.

## The guard's sum is the same as before

`guardCountsEveryKindAsBefore` puts a row of every kind side by side: Opus measured by the vault, Opus over both limits, Opus with the listed length only, Opus with its size only, a WAV exactly at both limits, an MP3 with the listed length and an MP3 with its size only. Together 20.5 hours, so 15.5 are left. 15.5 hours and 1 ms are held, 15.5 hours go, and then 1 ms is held.

The case runs twice: without files that can never go, and with three of them. On the **old** source the first run was green and the second red, so the sum of what can be sent is the old build's own sum. On the new source both are green. `guardAt36Hours` and `unknownLengthIsBounded` are unchanged and green.

## Commits

| Commit | What |
|---|---|
| 266ce18 | test: a file that is too large says so, and names its limit |
| 515ae7d | feat: a file that is too large says that it is too large |
| b34f772 | test: the question and the guard leave out what can never be sent |
| 074f83b | fix: the question counts only what a yes would send |
| a3403e5 | test: where there is a watched folder, the switch's text names it |
| 24c9c70 | fix: the switch says that files of the watched folder are sent too |
| c2bd27a | test: without a key, the Mac's banner names the watched folder |
| 00e2a44 | fix: without a key, the Mac says that files of the watched folder go by themselves too |
| 67a5db8 | test: a second transcript keeps the names of the voices it finds again |
| a429842 | fix: a second transcript promises only the names of voices that are found again |
| 61cd030 | test: the transcript chips end above the title of the Duration group itself |

`commits: 11` is measured before the commit of this file.

## Red runs

| Case | What it said on the old source |
|---|---|
| wholeFileLimits | `one byte more expected:<SIZE> but was:<null>` (against a stand-in) |
| tooLargeSaysSo | `an hour, too large expected:<TooLarge> but was:<TooLong>` |
| tooLargeCard | expected the 2 GB sentence, was `Transcript failed, Files in this format can be up to 90 minutes` (against a stand-in) |
| whatCanNeverGoIsNotAsked | expected `[opus, 90 minutes, not measured]`, was `[opus, 90 minutes, too long, too large, not measured]`: five for three |
| refusedFileTakesNothingOfTheGuard | `after wav1 expected:<[]> but was:<[wav1]>` |
| guardCountsEveryKindAsBefore | `with files that can never go: true expected:<10> but was:<4>` |
| hoursOfAFileThatWasTooLongAreGivenBack | requests `expected:<(1, 1)> but was:<(0, 0)>` |
| backlogLeavesOutWhatCannotGo | expected 3 recordings, 75 min, 1 unknown; was 4 recordings, `audioMs=14700000` (the listed 50 min and the WAV's 2 h in it), `unknown=0` |
| helperNamesTheWatchedFolder | no node with the sentence that names the folder |
| noKeyNamesTheWatchedFolder | `on the Mac: true expected:<IMPORTS_AND_FOLDER_GO> but was:<IMPORTS_GO>` |
| noKeyBodies | `IMPORTS_AND_FOLDER_GO`: no node with its body (against a stand-in) |
| transcribeAgainIsInTheOverflow | no node with the new sentence |

- **Stand-ins.** `wholeFileLimits`, `tooLargeSaysSo`, `tooLargeCard` and the new line of `noKeyBodies` name things that did not exist, so they did not compile. They were run against names that only compile: a function that gives null, a card state and a note with the old words. The commits 266ce18 and c2bd27a therefore do not compile alone.
- **Not quite as the plan foresaw.** The plan expected the 36 hours to be held behind the waiting WAV. A WAV of 40 hours never fitted into the guard, so the old source held the WAV itself. Hours taken by a file that fits (30 h) are what `guardCountsEveryKindAsBefore` shows.
- **The planted offset.** The title of the Duration group was moved up by 60 dp in `FilterSheet.kt`. Old bound: `tests="1" failures="0"`, exit 0. New bound: exit 1, `above the Duration group, whose title is at 1050.0.dp: [1042.0.dp, 1042.0.dp, 1094.0.dp, 1094.0.dp]`. Offset out: exit 0. `FilterSheet.kt` has no diff.
- **One more defect, planted.** With the listed length in the card's decision, `tooLargeSaysSo` fails with `too large, and only listed with a length expected:<TooLarge> but was:<TooLong>`.
- `check tdd-red-evidence`: MEASUREMENT UNAVAILABLE, it reads TAP only.

## Gates

| Gate | Exit |
|---|---|
| `<automated>` of Task 1, 2 and 3, verbatim, on the final source | 0, 0, 0 |
| RerunEditsTest, EmphasisCensusTest, TargetCensusTest, SpendOnceUiTest, StateChannelCensusTest, SettingsControllerTest, RenderedContrastTest | 0 (35 cases) |
| RenderBackstopTest, LibraryScreenUiTest, TwoLaneTest, AppGraphE2ETest | 0 (81 cases) |
| `:shared:compileAndroidMain`, `:desktopApp:compileKotlinJvm` | 0, 0 |
| no-delete-scan, schema-freeze-check, licence-header-scan, app-name-scan, privacy-files | 0 each |
| `git diff --exit-code` of `shared/schemas` against the base | 0 |

CI only, not run here: `ConfirmDialogFocusTest`, `SettingsKeysUiTest`, `MacChromeTest`, `TranscriptKeysUiTest` and the whole suite.

## Older expectations changed

One. `RecordingDetailUiTest`, line 290: the sentence of the dialog "Transcribe again". The plan orders it ("Line 290 of `RecordingDetailUiTest` pins the old one: change that expectation in a `test(03-43): …` commit of its own … It is the only older expectation this plan changes"), and the reason is line 505 of 03-UI-SPEC.md. Commit 67a5db8.

The bound of `transcriptGroupWholeAt360` became tighter, also as the plan orders. `TooLongTest` and `helperText` have no diff. `tooLongCardAt280` kept its checks; they moved into a function that the new card uses too.

## Deviations from Plan

None in the source. Two cases more than the plan names: `guardCountsEveryKindAsBefore`, and `hoursOfAFileThatWasTooLongAreGivenBack`, because no case of the plan needed the half of the sum that leaves out what ended `TOO_LONG`.

## Finding: the dialog in a low window

On the cover screen the new sentence is whole, in wide letters and at 1.3 times the size too. In a low window (a phone on its side) it is not in the first view at its full length, and nothing shows that the dialog scrolls:

- 360 dp high, normal letters: the sentence takes four lines and the language choice is below the view. With the old sentence the title "Language" and the first row were in view.
- 400 dp high, wide letters at 1.3: only "Your edits are kept." is in view. The part that says which names may change is below. The old sentence was cut off there as well.

Everything can be reached by scrolling, the price is always in view first, and `TranscribeDialogUiTest` is green with its expectations unchanged. A test window gives the dialog 320 dp, a real phone on its side about 540, so there it is milder. The text is the UI-SPEC's, so it was not shortened. Whether the order or the layout for low windows should change is a decision for the operator.

## What later plans must know

- **03-44** (`TranscriptController`, `TranscriptModels` and their tests):
  - `cardFrom` has two more parameters at its end, `sizeBytes` and `vaultMs`. Both are the vault's own; `durationMs` may still be the listed length and is for the price only. `vaultMs` defaults to `durationMs`.
  - `watch` reads the blob once into `blob`.
  - A `when` over `CardState` needs a branch for `TooLarge`; it goes wherever `TooLong` goes.
  - In `TranscriptControllerTest`, `World.recording` and `asked` take `ext`, `sizeBytes` and `listedMs`, with the old values as defaults.
- Ask `wholeFileLimit` only for a file that is not `ogg`, and never with the listed length.
- `JobErrorKind.TOO_LONG` still stands for both limits. Which one it was is told from the vault's row.

## Not verified

- Nothing was looked at on the phone or in the running Mac app; the pictures are from the tests' renders.
- What only opening the file can tell stays in the question and in the guard until then: a length that the vault does not know, and an `ogg` file without Opus in it. The contract accepts this.

## Known Stubs

None.

## Self-Check: PASSED

All 23 changed files exist, the 11 commits are on the branch, and `FilterSheet.kt`, `TooLongTest.kt` and `shared/schemas` have no diff against the base.
