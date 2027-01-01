---
phase: 03-transcription
plan: 18
subsystem: transcription
status: complete
tags: [deepgram, mp3, limits, cost, job-outcome, transcript-card]
requires:
  - phase: 03-transcription
    provides: "03-15: TranscribeJob and the part plan; 03-32: CardState and the card; 03-34: the TRANSCRIPTS_FAILED banner and its condition"
provides:
  - "JobErrorKind.TOO_LONG, appended: refused before the first plan row"
  - "WHOLE_FILE_MAX_MS and WHOLE_FILE_MAX_BYTES in ChunkPlan.kt; UNKNOWN_LENGTH_MS follows the first"
  - "mp3LengthMs(path): the length of an MP3 from its frame headers"
  - "CardState.TooLong, without an act"
  - "Evidence: count and longest length of Plaud's MP3s"
affects: [03-24, 03-36]
estimate:
  tokens: 90000
actuals:
  tokens: 9315
  tasks: 3
  commits: 8
plan_head_before: 5a29c8b3d71579f2fac6a5ab85c0f25263bfe2f8
tech-stack:
  added: []
  patterns:
    - "A rule that forbids spending stands before the first plan row, so a refusal leaves no part and no ledger row"
key-files:
  created:
    - .planning/phases/03-transcription/evidence/raw/p4-mp3-count.md
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/audio/Mp3Length.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/audio/Mp3LengthTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TooLongTest.kt
  modified:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/transcript/ChunkPlan.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/transcript/TranscriptCard.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/transcript/TranscriptModels.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/LibraryController.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/TranscriptController.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/jobs/JobRunner.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/TranscribeJob.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/app/LibraryControllerTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TranscriptControllerTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/MultiPartTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptCardUiTest.kt
key-decisions:
  - "MP3 is not cut: the longest of Plaud's 4 MP3s is 81.097 minutes (rule of D-03)"
  - "The limit of 90 minutes is a working assumption until the operator answers P-4"
  - "2 GB is read as 2,000,000,000 bytes, the smaller of the two meanings"
requirements-completed: [STT-11, STT-01]
coverage:
  - id: D1
    description: "A file that is not Ogg/Opus and is over 90 minutes or 2 GB is refused with 0 requests, 0 ledger rows and no plan; exactly the limit is sent; Opus has no limit"
    requirement: "STT-11"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TooLongTest.kt#oneMsMoreIsRefused"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TooLongTest.kt#ninetyMinutesExactlyGoes"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TooLongTest.kt#overTwoGigabytesIsRefused"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TooLongTest.kt#opusOfAnyLengthGoes"
        status: pass
    human_judgment: false
  - id: D2
    description: "An MP3 without a length is measured before the rule is applied; the result is its span and its price"
    requirement: "STT-11"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/audio/Mp3LengthTest.kt#lengthFromFrameHeaders"
        status: pass
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/audio/Mp3LengthTest.kt#brokenBytesInTheMiddle"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TooLongTest.kt#unknownLengthMp3IsMeasured"
        status: pass
    human_judgment: false
  - id: D3
    description: "A refused recording is not sent or asked about again by the app"
    requirement: "STT-01"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TooLongTest.kt#refusalLeavesNoRequest"
        status: pass
    human_judgment: false
  - id: D4
    description: "The card gives the reason and no button, from the stored row to the screen; too-long files alone raise no banner"
    requirement: "STT-11"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TranscriptControllerTest.kt#tooLongOffersNoTry"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptCardUiTest.kt#tooLongCard"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptCardUiTest.kt#tooLongCardAt280"
        status: pass
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/LibraryControllerTest.kt#tooLongAloneNoBanner"
        status: pass
    human_judgment: false
duration: "not measured: one executor, with a checkpoint after the source"
completed: 2027-01-01
---

# Phase 3 Plan 18: Too long is refused before any charge Summary

**A file that cannot be cut and is over 90 minutes or 2 GB now ends as `TOO_LONG` before it has a plan, a request or a cost, and its card says why. MP3 is not cut, because none of Plaud's 4 MP3s is longer than 81.097 minutes.**

## For the operator

P-4 is open. The 90 minutes are a working assumption.

> P-4: today no Plaud MP3 is over 90 minutes, so cutting MP3 was not built. If a longer one ever arrives, the app refuses it before any charge and says why. Is that enough, or should MP3 be cut too?

## Commits

| Commit | What |
|---|---|
| `13329b7` | docs: the count of Plaud's MP3s |
| `96a6764` | test: a recording too long for its format goes nowhere |
| `6d9c34c` | feat: the refusal, the measuring, the words of the card, the banner |
| `07b2e54` | docs: cutting MP3 was not built |
| `f6eb0c5` | refactor: `CardState.TooLong` stands with the other states |
| `49cadd0` | test: the card of a refused recording offers no try |
| `7e04972` | feat: `cardFrom` gives `TooLong` for `TOO_LONG` |
| `771f3cd` | test: the card is whole at 280 dp |

## What was built

- **The refusal** is one line in `TranscribeJob.advance`, before the first plan row. It holds for everything that is not Ogg/Opus.
- **The measuring.** `mp3LengthMs` reads 4 bytes per frame and decodes nothing. It runs only for an MP3 without a length in the vault. The vault's row is not changed.
- **The card.** "This file is too long to transcribe in this format", then the limit and "Nothing was sent to Deepgram." No button. Over an older transcript the same reason stands in the notice.
- **The banner.** Too-long files alone raise none. Beside another failed one they are in the count.

## What the app does later with a job that is FAILED with TOO_LONG

Nothing. `RecordingDao.untranscribed` leaves out every recording that has a run on this device (`NOT EXISTS (SELECT 1 FROM transcript …)`), and a refused run stays. Both the automatic rule (`AutoTranscribe.pass`) and the question about old recordings (`AutoTranscribe.backlog`) read only that list. `TooLongTest.refusalLeavesNoRequest` shows it: the rule queues the recording itself, it is refused, and after three more passes of rule and runner there are still 0 requests, 0 ledger rows and one run, and the backlog is empty.

## Gates

All on the source of `771f3cd`.

| Check | Exit |
|---|---|
| The plan's `<automated>` block of Task 1, of Task 2, of Task 3, each cut out of the plan by a script | 0, 0, 0 |
| `TranscriptControllerTest` 19, `TranscriptCardUiTest` 10, `TooLongTest` 6, `LibraryControllerTest` 22, `TranscribeDialogUiTest` 7, `RenderBackstopTest` 15, `MultiPartTest` 14: 93 cases, 0 red, 0 skipped | 0 |
| `:shared:compileAndroidMain`, `:desktopApp:compileKotlinJvm` | 0, 0 |
| no-delete, schema-freeze, licence-header and app-name scans | 0 |
| `tools/privacy-files.sh`, before this file was written | 0, 0 hits |

Run on the source of `6d9c34c`, before the last four commits:

| Check | Exit |
|---|---|
| 12 consumer classes, among them `TranscribeResendTest`, `ImporterTest`, `AudioSnifferTest`, `SyncBannerUiTest`, `DownloadJobTest`, `AutoTranscribeTest`, `AssemblyTest`: 185 cases, 0 red, 0 skipped | 0 |

Spent at Deepgram: US$0. No real request.

## Tests seen red

| Run | Result |
|---|---|
| The new cases of Task 2 against stand-ins that compiled | 10 cases, 8 red, each on its own assertion |
| `tooLongOffersNoTry` before `7e04972` | `expected:<TooLong> but was:<Failed(fault=DEVICE, price=about US$0.48)>` |

**Never seen red:** `ninetyMinutesExactlyGoes` and `opusOfAnyLengthGoes` hold what worked before. `tooLongCardAt280` was written after the card, and was never seen red for text that is cut off.

## Deviations from Plan

### 1. [Rule 2 - Missing critical] The measuring passes over broken bytes
The plan lets the walk stop at the first header that does not fit. Then a long recording with a few broken bytes early on would count as short and be sent. It now looks for the next frame, and takes it only when another frame or the end of the file follows. At a last frame that is cut off it stops, as the plan says. Accepted by the orchestrator. Case: `brokenBytesInTheMiddle`.

### 2. Files outside the plan's list, allowed by the orchestrator's decision
`TranscriptModels.kt`, `TranscriptController.kt` and `TranscriptControllerTest.kt` belong to 03-36, which ran at the same time. Without the line in `cardFrom` the app would have offered "Retry transcription" and a price for a file that is always refused. I returned a checkpoint; the decision was to add it here, at places that 03-36 does not change. `MultiPartTest.kt` is outside the list too, see below.

### 3. Task 1 read more than the plan names
Besides `ffprobe`, I ran `ffmpeg` (decoding to nothing) and `xxd` (the first 4 bytes) once over Plaud's MP3s as a cross-check. Both only read. Nothing was copied or written, and the lengths agreed.

### 4. A commit stood in a command that went to the background
The full privacy scan took longer than my command may, and the commit behind it waited with it. I made the commit by hand; the one in the background then found nothing to commit. That scan ended with 0 hits over 842 commits. It had started before `6d9c34c`, so it says nothing about that commit or the later ones.

## Older tests: set-up only

| File | Line |
|---|---|
| `MultiPartTest.otherFormatsGoWhole` | the file of unknown length is `aac.m4a`, no longer `cbr.mp3`: an MP3 is measured now. Accepted by the orchestrator. The expectation is the same |
| `TranscriptCardUiTest` | its helper `detail` takes a width and a text size; the defaults are the old values |

## For later plans

- **The limit** is `WHOLE_FILE_MAX_MS`. The sentence on the card follows it.
- **A file over 2 GB but under 90 minutes** gets the same words, which speak of minutes only. The UI-SPEC has no others.
- **Before the refusal** a too-long file still counts as any other: in the number, hours and cost of the question about old recordings, and in the 36 hours of the automatic guard. The dialog of a single recording names a price for it too. Nothing is charged for it.
- **Other formats without a length** (m4a, wav) are not measured. They keep the rule of 03-11 and go out as up to 90 minutes.
- **CI list.** The new cases are not in `tools/proof/ci-cases.txt`, which belongs to 03-36.

## Not verified

- The merge with 03-36.
- `scripts/privacy-scan.sh` over the commits from `6d9c34c` on: CI runs it.
- The Android suite and the window, focus and audio suites: CI runs them.
- A real MP3 without a length: none of Plaud's 4 is one. The measuring is proved on fixtures and on generated frames.

## Self-Check: PASSED

Every file above exists, all 8 commits are in this branch, and every case named under `coverage` is in its test file.
