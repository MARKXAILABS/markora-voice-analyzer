---
phase: 03-transcription
plan: 36
subsystem: transcript
status: complete
tags: [line-menu, line-editor, drafts, keyboard, back, compose]
requires:
  - phase: 03-transcription
    provides: "03-17: saveLine, useMachineText, EditResult; 03-19: the player's keys and the Typing rule; 03-31: FollowState; 03-35: a new run keeps the edits; 03-12: the 48 dp kept for the menu button"
provides:
  - "LineMenu: the button 'Line options' on every line, and its menu"
  - "LineEditor: a line is edited where it stands"
  - "LineDraft and TranscriptActions.drafts: the draft lives in the controller, by recording"
  - "TranscriptController.flushDraft(): comes back when every draft is stored or refused"
  - "Modifier.clearOfKeyboard(): the list ends where the phone's keyboard begins"
affects: [03-21, 03-24, 03-37, 03-40]
estimate:
  tokens: 80000
actuals:
  tokens: 27647
  tasks: 1
  commits: 5
plan_head_before: 5a29c8b3d71579f2fac6a5ab85c0f25263bfe2f8
tech-stack:
  added: []
  patterns:
    - "What the user types goes to the controller letter by letter; the field on screen is only a view of it"
    - "Every way out of a line that keeps the text goes through one save"
    - "A line watches the pointer in the Initial pass and takes a press only when it is sure, so the first tap is never late"
key-files:
  created:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/transcript/LineMenu.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/transcript/LineEditor.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptEditUiTest.kt
  modified:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/transcript/TranscriptLineItem.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/transcript/TranscriptList.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/transcript/TranscriptModels.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/detail/RecordingDetail.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/TranscriptController.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/AppGraph.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TranscriptControllerTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/RenderBackstopTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptFollowUiTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptKeysUiTest.kt
    - tools/proof/ci-cases.txt
key-decisions:
  - "A new run that arrives while a line is edited waits: the list stays on the draft's run until the draft is stored or dropped"
  - "A draft whose save was refused stays with its recording and is shown again when that is opened"
  - "A tap or 'Play from here' on another line leaves the line; the player bar and a lost focus do not"
  - "After the editor the detail pane takes the focus back, so Space plays without a click"
requirements-completed: [STT-07, UI-01]
coverage:
  - id: D1
    description: "A line is edited in place; another line, another recording, Return and Back on the phone save it; Escape on the Mac and 'Keep as it was' drop it"
    requirement: "STT-07"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptEditUiTest.kt#leavingLineSaves"
        status: pass
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptEditUiTest.kt#backClosesTheEditorFirst"
        status: pass
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptEditUiTest.kt#escapeDrops"
        status: pass
    human_judgment: false
  - id: D2
    description: "What is typed is never lost: a refused save, a fold, a new run, letters typed during the save"
    requirement: "STT-07"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptEditUiTest.kt#refusedSaveKeepsEditorOpen"
        status: pass
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TranscriptControllerTest.kt#aDraftKeepsItsLineThroughANewRun"
        status: pass
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TranscriptControllerTest.kt#flushSavesTheDraft"
        status: pass
    human_judgment: false
  - id: D3
    description: "The menu offers only what applies, and menu and editor are whole from 280 to 720 dp at font scale 1.0 and 1.3"
    requirement: "UI-01"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptEditUiTest.kt#menuItemsPerLine"
        status: pass
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/RenderBackstopTest.kt#menuAndEditorAt280"
        status: pass
    human_judgment: false
  - id: D4
    description: "A space and an arrow key typed into the real editor never reach the player"
    requirement: "UI-01"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptKeysUiTest.kt#realEditorKeepsItsKeys"
        status: unknown
    human_judgment: false
  - id: D5
    description: "The edited line stays clear of the phone's real keyboard on the Fold"
    requirement: "UI-01"
    verification: []
    human_judgment: true
    rationale: "Tests give the list a keyboard height of their own; the real keyboard is seen only on the device (03-24)"
duration: 37 min
completed: 2027-01-01
---

# Phase 3 Plan 36: The menu of a line and its editor Summary

**A wrong word is corrected in its own line, and what the user types is held by the controller from the first letter, so a fold, a scroll, a new run or a refused save cannot lose it.**

## Commits

- `c18955e` test(03-36): the menu of a line, its editor, and every way out of it
- `0644aeb` feat(03-36): a line has its menu and is corrected where it stands
- `774e0e4` test(03-36): the Tab key of the follow case passes the menu buttons too
- `4e18ef3` test(03-36): the editor's cases on their real ground
- `7aec433` test(03-36): the error below the field is asked for before the field's box

Push, pull request and every CI wait are the orchestrator's.

## What it does

- **Menu.** Every line has one button "Line options". A long press of a finger, the right mouse button, Shift+F10 and the Menu key open the same menu at the same place. "Play from here" is also an act of the line for a screen reader.
- **Editor.** From the menu, and on the Mac by a double-click, with the caret where the click was. Return and "Save" store the text. Line breaks become spaces.
- **Ways out.** Another line, another recording and Back on the phone save. "Keep as it was" and Escape drop. During a save both are ignored, because the text may be stored already.
- **Refused.** The editor stays open with its text and says so.
- **Keyboard.** The list ends where the phone's keyboard begins; the player stays where it is, under the keyboard.

## Decisions

- **A new run while a line is edited (order from 03-35).** The rows of a new run are other lines with other ids. The list therefore stays on the draft's run until the draft is stored or dropped. Then the new run is shown, and only then "Transcript updated" is sent. The saved text reaches the new run at the line's place in the audio (03-17). `aDraftKeepsItsLineThroughANewRun` holds this.
- **A refused draft when the user leaves.** It stays with its recording. Other recordings can be edited meanwhile, and `flushDraft` stores them all.
- **The focus.** When an editor closes that had the keyboard, the detail pane takes the focus. Otherwise Space did nothing until the next click.

**For the user's view:** with the focus on a button that shows a tooltip, such as Play, the first Escape closes the tooltip and only the second one drops the draft.

## Gates

Before each test run marked "alone" I looked for other Gradle test workers and wrappers on this Mac; there were none.

| Gate | Exit code | Result | Beside it |
|---|---|---|---|
| The plan's `<automated>` block, taken word for word from 03-36-PLAN.md, on the committed source | 0 | every named case there | alone |
| The same again after the planted faults were out | 0 | 75 cases, none red or skipped | alone |
| `:shared:jvmTest` with TranscriptEditUi, TranscriptController, RenderBackstop, TranscriptListUi, TranscriptFollowUi, TranscriptTapUi, TranscriptCardUi, ToStringPrivacy, StateChannelCensus, TranscriptEdits, RerunEdits | 0 | 134 cases, none red or skipped | alone |
| `:shared:jvmTest` with RecordingDetailUi, AdaptiveShellUi, LibraryUi, LibraryScreenUi, LibraryController | 0 | 104 cases, none red or skipped | alone |
| `:shared:compileTestKotlinJvm`, `:desktopApp:compileKotlinJvm`, `:shared:compileAndroidMain` | 0, 0, 0 | | not recorded |
| `scripts/no-delete-scan.sh` | 0 | 11 allowed hits, 0 pending | |
| `scripts/schema-freeze-check.sh` | 0 | 1 frozen file | |
| `scripts/licence-header-scan.sh`, `scripts/app-name-scan.sh` | 0, 0 | clean | |
| `tools/privacy-files.sh` | 0 | 0 hits in 269 files | |
| `git diff --exit-code` of `shared/schemas` and `fixtures` against the base | 0 | unchanged | |
| `check tdd-red-evidence` | | MEASUREMENT UNAVAILABLE: it reads TAP, Gradle writes JUnit XML | |

`railMovesNothing` is green and was not changed.

**CI only, not run here:** the full suite, `TranscriptKeysUiTest` with `realEditorKeepsItsKeys` (compiled only; it is in `tools/proof/ci-cases.txt`), `MacChromeTest`, `ConfirmDialogFocusTest`. The acceptance criterion for `realEditorKeepsItsKeys` is open until the orchestrator names the CI run.

## What was seen red

All 26 new cases failed before the source was there, most of them only because there was no menu. So faults were planted after the source was committed, and taken out again; the source is equal to its commit.

| Planted fault | Case that went red for it |
|---|---|
| The error is drawn 24 dp higher | `menuAndEditorAt280`: "the text ends at 485.0, the error starts at 483.0" |
| A refused save drops the draft | `refusedSaveKeepsEditorOpen`, `aRefusedDraftWaitsInItsRecording`, `flushSavesTheDraft` |
| The list still follows while a line is edited | `followIsOffWhileEditing` |
| The keyboard takes nothing of the list | `keyboardNeverCoversTheEditor` |
| The pane does not take the focus back | `spacePlaysAfterTheEditor` |
| Opening another recording does not save | `leavingRecordingSaves` |
| "Play from here" does not play | `playFromHereStarts` |
| The caret starts at 0 | `doubleClickOpensTheEditor` |
| "Copy text" on a line without text | `menuItemsPerLine` |
| "Keep as it was" saves | `keepAsItWasDrops` |
| Back saves on the Mac and drops on the phone | `escapeDrops`, `backClosesTheEditorFirst` |
| What is typed during a save is not saved | `typingDuringTheSaveIsSavedToo` |
| A blank text is not saved | `removedTextLine` |
| A new run is shown at once | `aDraftKeepsItsLineThroughANewRun` |
| "Use Deepgram's text" does not save the draft first | `machineTextAfterTheDraft` |
| A tap on another line does not save, and plays | `leavingLineSaves`, `tapStillNeverStarts` |
| The editor does not scroll itself into view | `editorOnACutLineComesIn` |
| Return does nothing | `returnSaves` |
| The copied text has something before it | `copyTextCopiesTheLine` |
| An open draft counts as edited | `editedMarkAppearsWithTheText` |
| The guard against a second save is gone | `doubleSaveIsOne`: "expected 2 but was 3" |
| Letters typed after the fold do not reach the controller | `draftSurvivesFold` |

`draftSurvivesFold` stayed green with the fault "the caret starts at 0". In the test the field itself lives through the change of width, so that case says nothing about a field that is built anew.

### An older test went red on the way

`TranscriptFollowUiTest`, two cases, before the source was committed. I stopped and asked; the XML is in the private folder for red runs.

- **`pausedWhileTouching` was right, and my source was wrong.** A finger that stops the gliding list and rests counted as a long press and opened the menu. Now a press that the list has taken is no long press. The case is word for word as it was, and this change alone made it green.
- **`userScrollStopsFollow`: its set-up did not fit any more** (next section).

## Changes in tests after they were first committed

**Older test, outside the plan's list, set-up only, as ordered by the orchestrator:** `TranscriptFollowUiTest.userScrollStopsFollow`.
- The keys go to the first root, because the tooltip of a focused menu button is a second one.
- 24 Tabs in the place of 12. Measured: the pane is one stop and each line two; lines 0 to 5 are whole on screen; the 12th Tab stands on line 5, so nothing had to scroll. With 12 the case failed at "the Tab key scrolls".
- No assertion changed.

**My own cases:**
- *Set-up.* The stamps of `TranscriptEditUiTest` come from the app, and those of `TranscriptControllerTest` from the clock alone. Two taps go to the speaker's name, as "0:00" is also in the player. The list of `editorOnACutLineComesIn` is 940 dp high, so that a line is cut. In `menuItemsPerLine` the finger that opened the menu also chooses in it: in the test a mouse that comes after a finger sends the line below a press of its own. In `escapeDrops` Escape goes to the slider, because the first one on Play is the tooltip's. In `menuAndEditorAt280` the edited line is the last, because one below it goes on, unseen, under the player.
- *`refusedSaveKeepsEditorOpen`* now also waits for the second refusal before it looks at the editor.
- *`menuAndEditorAt280`.* The general check said that the typed text lies on the error. The numbers show that it does not. The box of a field spans its error by construction: at 280 dp it goes from 330 to 537, which is 16 + 139 (the rows) + 16 + 4 + 32 (the error). The last row ends at 485 and the error starts at 505. So only this pair is left out, by name, and only while the box really ends with the error. Every other text is checked against every other, and the last row must end above the error.
- *`draftSurvivesFold`* asks for the exact text at each step.

## Deviations from Plan

1. **[Rule 3] `RecordingDetail.kt`, outside the plan's list.** The screen has to give the list its editing and the keyboard's edge, and the pane its focus. `IconAction` is shared now.
2. **[Rule 3] `AppGraph.kt`, outside the plan's list.** It gives the controller `playFrom`, which is `library.goTo(…, play = true)`.
3. **[Rule 2] Focus after the editor.** The plan does not ask for it. Without it Space did nothing after a correction.
4. **`TranscriptFollowUiTest.kt`, outside the plan's list,** as above.

The orchestrator allowed all three files. None of 03-18's files was touched, and there was no rebase: `TranscriptModels.kt` and `TranscriptControllerTest.kt` were also changed by 03-18 on the other side. No contract, plan, trigger or schema text changed.

## For later plans

- **03-37.** `onRenameSpeaker` is null, so "Rename speaker" is not drawn; give it in `TranscriptController.actions`. For the snackbars, `saveDraft` and `backToMachine` in the controller are the two places that get `EditResult.Done.act`. When "Use Deepgram's text" is refused, nothing is shown yet; there is only a log line.
- **03-40.** Call `flushDraft()` at the pause of the activity and at the end of the Mac app. A successful flush closes the editor. After a refusal the draft is still only in memory.
- **03-21.** `TranscriptController.drafts` holds more than one recording when a save was refused.
- **Any test that presses Tab in the transcript:** a line has two stops, and a focused menu button opens a tooltip, which is a second root.

## Not verified

For 03-24, on the devices:

- **The phone's real keyboard over the editor** (`clearOfKeyboard`), also with a line of 60 words on the cover screen. `windowSoftInputMode` was left as it is.
- **A Hindi input method that uses Return to take a word.** The editor takes Return as "Save".
- **Escape in the real Mac window.**

Also open: `realEditorKeepsItsKeys`, until CI has run.

## Known Stubs

None. "Rename speaker" is absent until 03-37, as the plan says.

## Self-Check: PASSED

The three created files and the five commits exist. The gate was run again after the planted faults were taken out.
