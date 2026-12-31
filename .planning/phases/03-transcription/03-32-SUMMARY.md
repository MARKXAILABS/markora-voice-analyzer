---
phase: 03-transcription
plan: 32
subsystem: ui
status: complete
tags: [transcript-card, re-run-notice, price, money-safety, compose]
requires:
  - phase: 03-transcription
    provides: "03-07: observeRuns and its row; 03-08: TranscribeRequests (request, retry, tryNow, tryAgainAnyway); 03-14: the detail's transcript list, dialog and 'Transcribe again…'; 03-15: the plan of the parts without voice samples; 03-33: LocalPrefs and the shell's DetailActions"
provides:
  - "TranscriptCard: one card in place of the lines, or a notice above an older transcript, for every state of a run"
  - "TranscriptController.card and its three acts; cardFrom derives the card from the newest run's row"
  - "CardSetup: key saved, 'transcribe new recordings', which kind of device"
  - "LocalPrefs.transcribeNew (null: never chosen) and transcribesNew(isMac)"
  - "DetailActions.onOpenSettings, TranscriptActions.onCardAct, FollowState.itemsBefore"
affects: [03-16, 03-18, 03-19, 03-20, 03-21, 03-24]
estimate:
  tokens: 110000
actuals:
  tokens: 32900
  tasks: 1
  commits: 9
plan_head_before: 4adb16ad791aa4f509f0b1053752b0a12b130d4f
tech-stack:
  added: []
  patterns:
    - "A card of its own flow beside the lines' flow: the lines are read once per run, the card follows every change of the rows"
    - "While an act of a card runs, its rows are not observed; afterwards they are observed afresh, and what was read before is not drawn"
    - "An item above the lines is counted in FollowState.itemsBefore, or the list goes to the wrong line"
key-files:
  created:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/transcript/TranscriptCard.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptCardUiTest.kt
  modified:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/TranscriptStateBadge.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/detail/RecordingDetail.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/transcript/FollowState.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/transcript/TranscriptList.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/transcript/TranscriptModels.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/AppGraph.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/LocalPrefs.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/TranscriptController.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/ui/shell/AdaptiveShell.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/app/LocalPrefsTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TranscriptControllerTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/AdaptiveShellUiTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/RenderBackstopTest.kt
key-decisions:
  - "A tap puts 'queued' on the card before anything is asked for; the button returns only when the request failed or found no audio"
  - "The card is held while its act runs; the ledger and the order of its writes stay (council, 2026-12-31)"
  - "A card's button starts under the text, and under the glyph only where its label would take one more row"
  - "The cause comes from this device's own word first, then from the last answer's status; the job's NETWORK alone names a missing connection only when nobody answered and the device had no fault of its own"
  - "Where every part is answered and the run still failed, the card says 'Your paid result is kept.' and names no price"
requirements-completed: [UI-03, STT-01, STT-07]
coverage:
  - id: D1
    description: "Every state has its headline, sentences and at most one button; no price without 'about'; nothing says that a request was free"
    requirement: "UI-03"
    verification:
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptCardUiTest.kt#everyStateSaysItsCopy"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptCardUiTest.kt#exactFixedWording"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/RenderBackstopTest.kt#cardAt280"
        status: pass
    human_judgment: false
  - id: D2
    description: "Causes, counts and prices come from the stored rows"
    requirement: "STT-07"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TranscriptControllerTest.kt#factsComeFromRows"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TranscriptControllerTest.kt#countsAndPricesComeFromThePlan"
        status: pass
    human_judgment: false
  - id: D3
    description: "Two taps are one run and one request; each button acts in the real shell"
    requirement: "STT-01"
    verification:
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptCardUiTest.kt#doubleTapOneRun"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptCardUiTest.kt#buttonGoneNextFrame"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TranscriptControllerTest.kt#theOldRowIsNotDrawnWhileTheActRuns"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TranscriptControllerTest.kt#whatWasReadBeforeTheActIsNotDrawnAfterIt"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TranscriptControllerTest.kt#anotherRecordingHasItsOwnCardDuringAnAct"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/AdaptiveShellUiTest.kt#everyCardButtonActs"
        status: pass
    human_judgment: false
  - id: D4
    description: "A new run leaves the old transcript readable, tappable and followed"
    requirement: "UI-03"
    verification:
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptCardUiTest.kt#rerunNoticeKeepsTheText"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptCardUiTest.kt#followFindsItsLineUnderTheNotice"
        status: pass
    human_judgment: false
duration: "not measured: the session was interrupted"
completed: 2026-12-31
---

# Phase 3 Plan 32: The card and the notice Summary

**Where there is no transcript, one card says why, what can be done and what that costs, from the stored rows of the newest run; above an older transcript the same card is a notice, and the old lines stay usable.**

The plan's gate is green. No money was spent and no key was read. Push, pull request and CI are the orchestrator's.

## Commits

| Commit | What |
|---|---|
| `86fe5a0` | test: the new cases, alone and first |
| `5a686a0` | test: three corrections of my own new cases (below) |
| `1f0401d` | feat: the card, the notice, the acts, the setting |
| `a942215` | docs: this summary, first version |
| `efe2b2e` | visit 2, test: the button is one row in wide letters too |
| `44ee48c` | visit 2, fix: a button that has no room under the text starts under the glyph |
| `183547a` | visit 3, test: the old row is not drawn while an act runs (three cases, red) |
| `1882e3f` | visit 3, test: the end of the controller's test world, and one expected value of my new case |
| `cbc4afc` | visit 3, fix: the card is held while its act runs, then the rows are read afresh |

`86fe5a0` and `5a686a0` do not compile without `1f0401d`. The red run was made against uncommitted stand-ins.

## Visit 2: the button in wide letters

At 280 dp and text size 1.3 the button had 192 px of room, and "Retry transcription" took two rows in wide letters. Where a label would wrap, the button now starts under the glyph instead of under the text: 232 px. Everywhere else the card is unchanged. The check "the button is one row" was relaxed for wide letters in visit 1; it holds in both letters again.

Label widths at 1.3, in px:

| Label | Mac | Verdana Bold | wide letters |
|---|---|---|---|
| Retry transcription | 169 | 194 | 201 |
| Try again anyway | 155 | 181 | 182 |
| Open Settings | 128 | 144 | 150 |
| Transcribe… | 112 | 128 | 131 |
| Try now | 71 | 83 | 83 |

## Visit 3: the button that came back

**The red run.** In visit 2 `TranscriptCardUiTest.buttonGoneNextFrame` was red once: "TRY_ANYWAY: nor does the stored row bring it back", 1 button instead of 0. Its report is kept outside the repository (`03-32-buttonGoneNextFrame-20261231T174625.xml`). The case is right and was not changed.

**The cause, proven.** "Try again anyway" stores the yes first and queues the run second. The first write wakes the observer of the rows, whose row still says "answer lost", so the old card was drawn, with its button, over "Transcript queued" until the second write. A second tap there could not have paid twice, because the ledger finds nothing left to agree to: it was a fault of display.

**The proof.** `theOldRowIsNotDrawnWhileTheActRuns` stops the act between its two writes, on one thread and without waiting, and lets everything else go on. A control in it shows that whoever watches the rows has heard of the yes by then. On the old source three cases were red, each for its own reason:

| Case | On the old source |
|---|---|
| `theOldRowIsNotDrawnWhileTheActRuns` | the button is back halfway, and again when Settings change halfway |
| `whatWasReadBeforeTheActIsNotDrawnAfterIt` | the card was being read at the tap: the old card is drawn after the act has ended |
| `anotherRecordingHasItsOwnCardDuringAnAct` | the other recording shows its own card, but whoever comes back finds the button |

**The fix**, in `TranscriptController` alone: nothing is drawn for a recording while an act of its card runs (try now, retry, try anyway, transcribe). When the act has ended, however it ended, the rows are observed afresh, and a value read before that moment is dropped. An act that fails still brings its button back. `TranscribeRequests`, the ledger and the order of its writes are unchanged.

**A fault of the test world, found on the way.** After the fix `anActThatFailsIsStillThere` passed its assertions and then never ended: `World.close` gave the scheduler one turn and joined, but a query that has just begun needs several turns to stop. It now runs the scheduler until the controller has ended and fails after 5 s if it does not, as `TranscriptCardUiTest` already did. No assertion was touched. The hung worker was my own and I stopped it.

**One expected value** of my new first case was wrong (the fixture stores one part, I had expected none). The old source failed before that line, so it showed only with the fix.

**Repeats of `TranscriptCardUiTest`**, each its own Gradle call with `--rerun`: 10 green, 0 red.

## Gates

All hidden (`UIElement`), on this Mac.

After visit 3, on the committed source:

| Check | Exit |
|---|---|
| `<automated>` block, cut out of the plan file by a script and run verbatim: 92 cases in 7 classes, none red, none skipped | 0 |
| `TranscriptControllerTest` 18, `RenderBackstopTest` 15, `AdaptiveShellUiTest` 20, `RecordingDetailUiTest` 16, `AppThemeTest` 10, `TranscriptFollowUiTest` 9 | 0 |
| The other users of the controller: `TranscriptListUiTest`, `TranscriptTapUiTest`, `LibraryControllerTest`, `PrivacyLogTest`, `AppGraphE2ETest`: 65 cases | 0 |
| `:shared:compileAndroidMain`, `:desktopApp:compileKotlinJvm` | 0 |
| no-delete and schema-freeze scans, `tools/privacy-files.sh` | 0 |

After visit 1:

| Check | Exit |
|---|---|
| `<automated>` block, cut out of the plan file by a script and run verbatim, again on the committed source: 89 cases in 7 classes, none red, none skipped | 0 |
| Classes that use what changed: `AppThemeTest`, `LibraryUiTest`, `LibraryScreenUiTest`, `SyncBannerUiTest`, `SettingsUiTest`, `TranscriptListUiTest`, `TranscriptFollowUiTest`, `TranscriptTapUiTest`, `StateChannelCensusTest`, `TranscribeLaneTest`, `TwoLaneTest`, `AppGraphE2ETest`, `ToStringPrivacyTest`, `TranscribeRequestsTest`, `LibraryControllerTest`, `PrivacyLogTest`: 188 cases | 0 |
| `:shared:compileAndroidMain :desktopApp:compileKotlinJvm :desktopApp:compileTestKotlinJvm :androidApp:compileDebugKotlin` | 0 |
| no-delete, schema-freeze, licence-header and app-name scans; `tools/privacy-files.sh` | 0 |

**CI only:** `ConfirmDialogFocusTest`, `MacChromeTest`, `HostApiTest`, the rest of the desktop suite, the Android suite. The whole shared suite was not run here.

## S-2

The measured words are `cut_upload_billed: unknown` and `dropped_after_body_billed: unknown`. So the queued card says "Each try may cost about US$X." after a broken upload, with the price of the stored upload, and nothing says that a request was free.

## Red runs

- 14 new cases were red against the stand-ins because the card was not there; `transcribeNewDefaults` because of its value.
- `followFindsItsLineUnderTheNotice` was red at first through a fault of the test, then green, since without a card nothing shifts. With the card built and `itemsBefore` fixed at 1 it is red: the line stands at 273 dp, not at 189.
- With the guard against a second tap taken out, `anActThatFailsIsStillThere` is red (two acts). `doubleTapOneRun` stays green then: the vault itself makes one run of two requests, so that case proves the outcome and not the guard.
- That a stored row does not bring the button back (second half of `buttonGoneNextFrame`) was seen red for its own reason in visit 2, and is proven without luck in visit 3.
- **Never seen red for its own reason:** the walk of `everyCardButtonActs` beyond the missing card. `transcribeInTheShellQueuesOneRun` was green before and after.
- `check tdd-red-evidence`: MEASUREMENT UNAVAILABLE: it reads TAP output, Gradle writes JUnit XML.

## Seen in rendered pictures

168 pictures of the longest texts, at 280, 312, 360 and 720 dp, text size 1.0 and 1.3, both themes, and in wide letters. Measured: every text whole, no word broken, no text on another, the button under the price and inside the card, the glyph 24 dp and on the title's edge. I looked at four of them. These pictures are of visit 1; since visit 2 every button is one row in both letters (above).

## Deviations from Plan

1. **[Rule 3] `FollowState.kt`** (not in the plan's list): the constant `ITEMS_BEFORE` is now the property `itemsBefore`, which the detail sets to 2 while a card is there. Without it the list goes to the wrong line.
2. **[Rule 3] `TranscriptStateBadge.kt`** (not in the list): the glyph's colour moved into one shared `tint`, so the badge and the card cannot differ. No colour changed.
3. **Corrections of my own cases (`5a686a0`):** the setup of the twice-lost answer needs a third pass, because the app asks only on the pass after the second loss; the last line of the metadata is the vault badge, not the folder; the check "the button is one line" was limited to ordinary letters. Visit 2 took that limit back and fixed the source.
4. **One older test's setup:** `AdaptiveShellUiTest.transcribeInTheShellQueuesOneRun` now starts with a saved key and the Deepgram double. Without a key the card offers "Open Settings", as the plan orders. Its assertions are unchanged. `TranscriptControllerTest`'s world got the two new constructor parameters and two defaults.

## Where the text goes beyond the table, or the table leaves a gap

- **Every part answered, and the run failed on this device:** "Your paid result is kept." instead of a price. The table has no such row; a price would be wrong.
- **For up to one backoff (about a minute) after the second loss** the card still says that the part is being sent again and names a time. On the next pass nothing is sent and the card asks. The job writes `MAYBE_CHARGED` only then; to close the gap `TranscribeJob` would have to end the pass as blocked at once.
- **After "Try again anyway"** the line "Deepgram's first answer didn't arrive, so this recording is being sent again." stands there too, because the rows are the same.
- **`WAITING_REMOTE` can also arise on a Mac**, when another job with the same audio was faster; it reads "It continues when the app is open.", as ordered.
- `VERIFY_FAILED` is read as this device's fault, before a status that may be old.

## What later plans must know

- **03-16:** saving a key does not yet wake runs that are held for it (`keyChanged` is not called). Until then such a run keeps "Add your Deepgram key in Settings." after the key was saved. The switch "transcribe new recordings" writes `LocalPrefs.transcribeNew`; the card reads it when Settings' state next changes, so the switch must be part of that state.
- **03-18:** the too-long card (P-4) is one more `CardState` with its sentence in `transcriptCardCopy`.
- **A new act of the card** goes through `hold`, `leave` and `ask` in `TranscriptController`. An act that never returns keeps its card on "Transcript queued", so an act must only write and wake, never wait for the run.
- An item placed above the lines must be counted in `FollowState.itemsBefore`.
- The card follows the run that was inserted last. Asking again for an older incomplete run in another language does not change which run it shows.
- `RecordingDetail` without `transcriptCard` derives a card from the lines' state alone; only tests do that.

## Not verified

- On a device: nothing. No real answer of Deepgram was used.
- The font of the Linux runner; the wide letters stand in for it.

## Known Stubs

None.

## Self-Check: PASSED

The two created files are there; all nine commits of the table are in the branch.
