---
phase: 03-transcription
plan: 14
subsystem: ui
status: complete
tags: [transcript, dialog, price, languages, money, compose]
requires:
  - phase: 03-transcription
    provides: "03-03: the first price and the first confirm; 03-07: TranscribeRequests.request and isPaid; 03-31: RecordingDetail over the player's flow"
provides:
  - "TranscribeDialog: one dialog, two titles, three languages and a list of 100, with the cost of the choice or the kept result"
  - "SttPrice.uploadMsOf, aboutUsd and aboutUsdOf: the only place that rounds and words a price"
  - "SttLanguages: the 100 Nova-3 languages with their English names"
  - "ChunkPlan.kt, begun: CORE_MS, OVERLAP_MS, MIN_LAST_CORE_MS, partsTotal"
  - "The overflow item 'Transcribe again…'"
  - "ConfirmDialog with a place for a choice; RoomFor, which keeps room for words that change"
affects: [03-11, 03-15, 03-17, 03-18, 03-32, 03-34, 03-35]
estimate:
  tokens: 100000
actuals:
  tokens: 19201
  tasks: 2
  commits: 5
plan_head_before: 25a085a2feaf27bc9c51b9373435be96801d8823
tech-stack:
  added: []
  patterns:
    - "RoomFor(texts): the invisible longest text holds the room, so nothing moves when the words change"
    - "A money test counts what the screen passed on, not only the rows, because the vault absorbs a second tap and would hide it"
key-files:
  created:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/transcript/SttLanguages.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/transcript/ChunkPlan.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/transcript/TranscribeDialog.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/transcript/SttPriceTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/transcript/SttLanguagesTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscribeDialogUiTest.kt
  modified:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/transcript/SttPrice.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/AppTheme.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/detail/RecordingDetail.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/transcript/TranscriptModels.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/TranscriptController.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TranscriptControllerTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/ConfirmDialogFocusTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/RecordingDetailUiTest.kt
key-decisions:
  - "Until the vault has said that a language is paid for, and when it cannot say, the price stands"
  - "'Choose language' works only while the chosen language is among those shown: a filter that leaves one name has not taken it"
  - "In a low window the price comes first and everything scrolls, so the price is read before the confirm"
requirements-completed: [STT-06, STT-07, STT-01]
coverage:
  - id: D1
    description: "Every price is about, never under a cent, to ten cents from a dollar, with the overlaps of a long recording; an unknown length has none"
    requirement: "STT-07"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcript/SttPriceTest.kt#formats"
        status: pass
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcript/SttPriceTest.kt#sixtyThreeMinutesOfParts"
        status: pass
    human_judgment: false
  - id: D2
    description: "The language is chosen per run from three rows or a filtered list of 100"
    requirement: "STT-01"
    verification:
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscribeDialogUiTest.kt#languageDialogFilters"
        status: pass
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcript/SttLanguagesTest.kt#hintOnlyWithMulti"
        status: pass
    human_judgment: false
  - id: D3
    description: "A setting that is paid for says so, sends nothing and queues nothing"
    requirement: "STT-06"
    verification:
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscribeDialogUiTest.kt#keptResultSendsNothing"
        status: pass
    human_judgment: false
  - id: D4
    description: "Transcribe again… starts a second run beside the first; two taps in one frame are one request"
    requirement: "STT-06"
    verification:
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TranscriptControllerTest.kt#secondRunStarts"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TranscriptControllerTest.kt#doubleTapOneRun"
        status: pass
    human_judgment: false
duration: about 25 min of building, the reading before it not measured
completed: 2026-12-30
---

# Phase 3 Plan 14: Language and price Summary

**"Transcribe…" and "Transcribe again…" now open one dialog: choose the language, read what it costs or that a kept result is used, then confirm once.**

Both tasks are done. **Open, and the orchestrator's:** push, pull request, CI. No money was spent and no request was sent.

## Commits

| Commit | What |
|---|---|
| `d083cf4` | test: prices and languages |
| `31d9cda` | feat: `uploadMsOf`, `aboutUsd`, `SttLanguages`, the start of `ChunkPlan.kt` |
| `e3d3193` | test: the dialog, the overflow item, the second run, the double tap |
| `b01eb13` | feat: `TranscribeDialog` and its wiring; the price leaves `RecordingDetail` |
| `ebdfaf5` | test: an unknown length does not stop the confirm |

`d083cf4` and `e3d3193` do not compile without the commit after them.

## Gates

| Check | Exit |
|---|---|
| Task 1 `<automated>`, verbatim: `SttPriceTest` (3), `SttLanguagesTest` (2) | 0 |
| Task 2 `<automated>`, without `--tests '*ConfirmDialogFocusTest'` and its `ck` call, as ordered: `TranscribeDialogUiTest` (6), `RecordingDetailUiTest` (16), `TranscriptControllerTest` (8), and the search for a price or a rate outside `SttPrice.kt` | 0 |
| Consumers: `AppThemeTest`, `LibraryUiTest`, `SettingsUiTest`, `FolderNamesUiTest`, `TranscriptListUiTest`, `TranscriptFollowUiTest`, `TranscriptTapUiTest`, `ToStringPrivacyTest`, `StateChannelCensusTest`, `AdaptiveShellUiTest`, `LibraryControllerTest`, `PayloadKeyTest`, `TranscribeRequestsTest`; 164 cases with the five above | 0 |
| `RenderBackstopTest` (14) | 0 |
| `:shared:compileAndroidMain :desktopApp:compileKotlinJvm :desktopApp:compileTestKotlinJvm :androidApp:compileDebugKotlin` | 0 |
| no-delete, schema-freeze, licence-header and app-name scans; `tools/privacy-files.sh` | 0 |

**CI only:** `ConfirmDialogFocusTest` (opens a window), `MacChromeTest`, `HostApiTest`, and the whole suites. `ConfirmDialogFocusTest` compiles. I counted its census by hand with its own `git grep`: 4 calls of `ConfirmDialog`, as many as its list has, and the `AlertDialog` numbers of its map. Its focus case was not run.

## Acceptance

| Criterion | Status |
|---|---|
| `SttPrice` needs no Compose and no platform type | Met |
| No dollar sign in a literal and no rate outside `SttPrice.kt` | Met, by the gate |
| The overflow order of the UI-SPEC | Met for the items that exist; "Find and replace" and "Undo last change" come with 03-21 and later |

## Red runs

Both test commits were red because they did not compile. So the cases were also run against planted faults, all taken out again:

| Planted fault | Red |
|---|---|
| The guard against a second tap removed | `doubleTapOneRun`: the request was asked for twice |
| The overlaps left out of the price | `unknownLengthHasNoPrice` (its control) and `theCostSentenceAtEveryLength` |
| "Paid" ignored | `keptResultSendsNothing`, `buttonsDoNotMove`, `dialogsAt360` |
| Always asks for `multi` | `languageDialogFilters`, `secondRunStarts`, `transcribeAgainIsInTheOverflow`, `aLowWindowShowsThePriceFirst` |
| No reserved room | `buttonsDoNotMove` |

`check tdd-red-evidence`: MEASUREMENT UNAVAILABLE: it reads TAP output, Gradle writes JUnit XML.

## Changed lines in older tests

| File | Line | Change |
|---|---|---|
| `RecordingDetailUiTest` | 235 | 30 hours read "about US$9.70", before "about US$9.40". **A new expectation**, ordered by C-08: 32 overlaps of 2 minutes are sent, and paid for, once more |
| `RecordingDetailUiTest` | `withTranscript` | one more parameter with a default |
| `ConfirmDialogFocusTest` | 123 | the one new census entry |

No other older assertion changed.

## Deviations from Plan

1. **[Rule 3] `ChunkPlan.kt` is new here, though it belongs to 03-11.** `uploadMsOf` needs `partsTotal` and `CORE_MS` (C-08), and 03-11 waits for the key. The file holds only what the price needs, with the names and the first value of C-04 (55 minutes). It is not a result of S-4. All part counts that C-04 states are in a test, for both core lengths.
2. **"Transcribe again…" is hidden while the audio is not on this device.** The plan says "whenever a transcript exists". But a request is refused then, also for a kept result, so the item would do nothing and say nothing. "Transcribe…" already follows the same rule.
3. **The controller gives the dialog only the answer "paid or not".** Length and price come from the row through `SttPrice`, which is common code. Otherwise a detail without a controller would show no price.
4. **[Rule 2] A low window.** A rendered picture of a phone on its side showed the four languages squeezed into 8 dp. Below 240 dp of room the price now stands first and all of it scrolls (`aLowWindowShowsThePriceFirst`, an extra case).
5. **"Choose language" is off until a language in the list is chosen.** The UI-SPEC does not say what it does without a choice. Closing silently would leave "Mixed" chosen after somebody filtered to Tamil.
6. `ConfirmDialog` takes `body = null` and the words its confirm can have; `QuietTextButton` takes `enabled` and `labels`. Older callers are unchanged.
7. Extra helper `aboutUsdOf(durationMs?, language)`; `uploadMsOf` has a second parameter with `CORE_MS` as default, so that both core lengths can be tested. Extra cases: `aLowWindowShowsThePriceFirst`, `nothingToSendMeansNoSecondTranscript`, `paidIsNotGuessed`.
8. **No STATE.md, ROADMAP.md or REQUIREMENTS.md update:** they belong to the orchestrator.

## What later plans must know

- **03-11 extends `ChunkPlan.kt`, it does not create it.** Its gate finds `CORE_MS` as written. When S-4 changes the value, every price follows by itself. Until 03-11 a recording over an hour is still sent as one upload, so its estimate is up to about 4% too high.
- **03-17:** `joinsWithSpace` goes to `SttLanguages`. The code of mixed speech, `multi`, is not in the list.
- **03-32 and 03-34:** prices through `aboutUsd` with a sum of `uploadMsOf`, or `aboutUsdOf` for one recording. Never add "about": it is in the text.
- **03-32:** a second button that starts a run goes through `ask` in `RecordingDetail`, so that it opens this dialog.
- **03-35 must keep the promise** "Your edits and speaker names are kept.", in the same pull request. Today nothing carries them over.

## Known Stubs

None.

## Not verified

- CI has not judged this code. The dialogs were laid out at 280 and 360 dp, at 1.0 and 1.3, in both themes, also with letters as wide as in the widest system font.
- **The language list was not read again at Deepgram.** 03-RESEARCH.md asks for that when pinning, because it read the page through a summariser; this run was told to send no request. A code that Deepgram refuses would end as a failed transcript. The names were held against the JDK's own; "Bengali" stands where the JDK says "Bangla".
- Nothing ran on the Fold or in the packaged Mac app. A test window gives a dialog 320 dp, a real phone on its side more.
- At text size 2.0 on a phone on its side, and with the keyboard up there, the list of languages may have almost no room. Not tested.

## Self-Check: PASSED

The files and the five commits are on the branch; the planted faults are out of the source and the tree was clean before this file.

## Wide-letter pass

This plan was built before the shared `WideLetters.kt` came into the phase branch. It was merged there (`25f66ab`, no conflict, both sides' lines compared file by file) and its screen tests now run in both letters (`63b01e1`).

**Result: nothing went red, so no source line changed.** There is no `fix` commit.

**What runs through `inBothLetters`:** all cases of `TranscribeDialogUiTest`, and `transcribeAgainIsInTheOverflow` and `nothingToSendMeansNoSecondTranscript` of `RecordingDetailUiTest`.

| Text or layout | Widths | Text sizes |
|---|---|---|
| Both titles, three price sentences (42 min, 30 h, unknown length), both buttons, all in view on opening: the new case `titlesPricesAndButtonsAreWhole` | 280, 360, 800 dp | 0.85, 1.0, 1.3 |
| The kept sentence, the longest language name, the list, "No language matches" (`dialogsAt360`) | 280, 360 dp | 1.0, 1.3 |
| Buttons stay when the sentence changes (`buttonsDoNotMove`; 280 dp and 1.3 are new) | 280, 360, 800 dp | 1.0, 1.3 |
| The low window (`aLowWindowShowsThePriceFirst`) | 840 dp, 360 and 400 dp high | 1.0, 1.3 |

- **The price takes one row only at a text size of 0.85**, on this Mac. A dialog is never wider than 560 dp, and at 1.0 the sentence needs two rows there. In wide letters it was not asked for on one row, because the font decides that.
- The test's own copy of the wide letters is gone. It used the space of weight 600 for weight 400 too, which is stricter. `dialogsAt360`, the low window and the new case keep that as a second wide run, because a chosen row makes its text bold by itself. The wide runs of `dialogsAt360` now use the light theme only.
- No older assertion changed.

**Proof that it can go red:** with the label of `QuietTextButton` held on one row, `dialogsAt360` and `titlesPricesAndButtonsAreWhole` are red in wide letters only, at 280 dp and 1.3 ("'Transcribe recording' overflows its height"). The fault is out again.

**`ConfirmDialog` at 280 and 360 dp, 1.0 and 1.3, in wide letters:** both buttons whole and reachable, in both Transcribe dialogs and in the three of Phase 2 (remove a key, disconnect Plaud, disconnect Drive). At 280 dp and 1.3 "Keep this transcript" takes two rows. The Phase 2 dialogs were looked at with a temporary test that is not in a commit.

**Older dialogs, red in wide letters, not changed:**

| Surface | Size | Text |
|---|---|---|
| "File details" (an `AlertDialog` of its own) | 280 dp, 1.3 | the short hash "0123456789ab" breaks onto a second row |

The key entry, New folder, Rename folder, Rename recording and Move to folder dialogs, and the overflow menu, showed no wide-letter fault at the same sizes. "Refused files" was not opened.

**Run here, hidden**

| Check | Exit |
|---|---|
| Task 1 `<automated>`, verbatim | 0 |
| Task 2 `<automated>`, without `--tests '*ConfirmDialogFocusTest'` and its `ck` call: `TranscribeDialogUiTest` (7), `RecordingDetailUiTest` (16), `TranscriptControllerTest` (8) | 0 |
| `RenderBackstopTest` (14), `TranscriptFollowUiTest` (9), `TranscriptListUiTest` (16), `StateChannelCensusTest` (4), `LibraryUiTest` (23), `LibraryScreenUiTest` (18), `AppThemeTest` (10), `AdaptiveShellUiTest` (17), `WideLettersTest` (3) | 0 |
| `:desktopApp:compileKotlinJvm :shared:compileAndroidMain :shared:compileTestKotlinJvm` (so `ConfirmDialogFocusTest` compiles) | 0 |
| no-delete, schema-freeze, licence-header and app-name scans; `tools/privacy-files.sh` | 0 |

**Not verified:** Linux itself, and `ConfirmDialogFocusTest`, which only CI runs. I looked at three of the wide pictures: the dialog and the list at 280 dp and 1.3, and the low window at 1.3.
