---
phase: 03-transcription
plan: 37
subsystem: transcript
status: complete
tags: [speaker-names, undo, snackbar, name-dialog, compose]
requires:
  - phase: 03-transcription
    provides: "03-17: renameSpeaker, undoLast, EditResult.Done.act; 03-35: TranscriptController.updates; 03-36: the menu of a line, its editor, the draft in the controller"
provides:
  - "A speaker's name is a target of its own and opens NameDialog; TranscriptActions.onRenameSpeaker is given"
  - "TranscriptActions.notices: the one stream of what the detail's snackbar says, with the act its Undo takes back"
  - "TranscriptActions.canUndo and onUndo: 'Undo last change' in the overflow"
  - "QuietSnackbarHost in AppTheme.kt: the one snackbar look (S-6)"
  - "NameDialog(hint) and FolderResult.NotSaved"
affects: [03-20, 03-21, 03-24, 03-38]
estimate:
  tokens: 80000
actuals:
  tokens: 21978
  tasks: 1
  commits: 7
plan_head_before: 83729a09ddfd0052f57cdd2a46a414b0149ade1c
tech-stack:
  added: []
  patterns:
    - "An offer to undo carries the stamp of its act, and a newer change ends it"
    - "A target that must be larger than its word is laid over the row, so it moves nothing"
key-files:
  created:
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/SpeakerRenameUiTest.kt
  modified:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/TranscriptDao.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/library/LibraryQuery.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/AppTheme.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/detail/RecordingDetail.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/FolderPane.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/LibraryScreen.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/transcript/LineEditor.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/transcript/TranscriptLineItem.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/transcript/TranscriptModels.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/TranscriptController.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/TranscriptEdits.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/RenderBackstopTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptEditUiTest.kt
    - tools/proof/ci-cases.txt
key-decisions:
  - "The snackbar takes its room from the end of the list and does not lie on it: 'Edit' on the next line brings it while that editor opens"
  - "A newer offer to undo replaces the older one; a message without Undo waits until the offer is over"
  - "A snackbar belongs to its recording: none is made for one that was left, and a standing one goes with it"
  - "Who is asked for a name is held by the controller, so the dialog survives a fold"
requirements-completed: [STT-04, STT-07, STT-06]
coverage:
  - id: D1
    description: "A tap on a speaker's name renames that person on every line without a scroll; an empty name goes back to the number; a refusal keeps the dialog and says so"
    requirement: "STT-04"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/SpeakerRenameUiTest.kt#renameKeepsScroll"
        status: pass
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/SpeakerRenameUiTest.kt#refusedRenameSaysSo"
        status: pass
    human_judgment: false
  - id: D2
    description: "Every change of the text offers Undo for that one act, also Use Deepgram's text, and brings the user's words back"
    requirement: "STT-07"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptEditUiTest.kt#undoAfterEverySave"
        status: pass
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptEditUiTest.kt#undoTakesBackOnlyItsOwnAct"
        status: pass
    human_judgment: false
  - id: D3
    description: "After a new run one message says how many edits and names were kept"
    requirement: "STT-06"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptEditUiTest.kt#rerunMessage"
        status: pass
    human_judgment: false
  - id: D4
    description: "Every message, 'Undo', and the dialog with a 40-letter name are whole from 280 to 720 dp at text sizes 1.0 and 1.3, in the system's letters and in wide ones"
    requirement: "STT-07"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/RenderBackstopTest.kt#snackbarsAt280"
        status: pass
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/SpeakerRenameUiTest.kt#longNameFits"
        status: pass
    human_judgment: false
duration: 25 min
completed: 2027-01-01
---

# Phase 3 Plan 37: Names and Undo Summary

**A tap on "Speaker 2" gives that person a name on every line at once, and every change of the text offers an Undo that takes back that one act and nothing newer.**

## Commits

- `49dddfb` test(03-37): names for the people who speak, and Undo for every change
- `916827d` test(03-37): the offer to undo never lies on the editor of the next line
- `c0c4cfa` feat(03-37): people have names, and every change can be taken back
- `3b51e6b` fix(03-37): the target of a name makes no line higher
- `f1021b1` test(03-37): the target of a name, and a header no higher for it
- `e65811d` test(03-37): an offer that came too late is gone at once, and none is made for a recording that was left
- `13a8ff4` test(03-37): CI must be seen to check the safe button of every confirm dialog

Push, pull request and every CI wait are the orchestrator's.

## What it does

- **Names.** The name above a line is a target of at least 48 x 48 dp, for the finger, the mouse and the keyboard. It opens the same dialog as "Rename speaker" in the menu. The field starts empty for somebody without a name. A rename offers no Undo.
- **Undo.** "Line saved." and "Deepgram's text is back." come after the change is stored, each with "Undo".
- **"Undo last change"** is the first item of the overflow today; "Find and replace" comes before it in 03-21. It is there as soon as the recording has one change, and stays there, because an undo is an act too: choosing it again brings the change back.
- **New run.** "Transcript updated. …" is shown by the detail, which is the only reader of `updates`.
- **Refused.** An undo, "Use Deepgram's text" and a rename that could not be stored say so. The text and the typed name stay.

## Questions that were asked of this plan

- **What the user sees when an offer is too late (`Stale`).** The snackbar closes, the text stays as it is, and nothing is said. It is rare: a newer save, "Use Deepgram's text" and "Undo last change" each end the older offer at once. It takes a change that came without a message of its own.
- **"Undo last change" while an editor is open.** It takes back the last stored change. The editor stays open with what was typed, also when it is the same line. `undoLeavesTheEditor` holds this.
- **A rename while a line is edited.** The editor and its text stay, and nothing is stored by it (`renameLeavesTheEditor`).
- **A save caused by leaving the recording.** It makes no snackbar. "Undo last change" takes it back when the recording is opened again.

## Copy that the UI-SPEC does not have

The UI-SPEC has one sentence for a refused write: "Couldn't save. Your text is still here; try again." It is written for the editor. I used it unchanged for a refused undo, a refused "Use Deepgram's text" and a refused rename, and invented nothing. For a refused undo or a refused return to Deepgram's text, "Couldn't save" is not quite what happened. Words of their own are for the review round.

## Gates

What ran beside these runs on this Mac was not looked at.

| Gate | Exit code | Result |
|---|---|---|
| The plan's `<automated>` block without `--tests '*ConfirmDialogFocusTest'` and without its `ck` line, on the committed tree | 0 | 81 cases, none red or skipped; every other named case is there; `no-delete: ok` |
| `:shared:jvmTest` with the seven consumers of the plan, and TranscriptListUi, TranscriptTapUi, TranscriptFollowUi, TranscriptController, TranscriptEdits, SpeakerName, RerunEdits, LibraryController, StateChannelCensus | 0 | 214 cases, none red or skipped |
| `:shared:compileAndroidMain`, `:desktopApp:compileKotlinJvm`, `:shared:compileTestKotlinJvm` | 0 each | |
| `no-delete-scan.sh`, `schema-freeze-check.sh`, `licence-header-scan.sh`, `app-name-scan.sh`, `privacy-files.sh` | 0 each | |
| `check tdd-red-evidence` | | MEASUREMENT UNAVAILABLE: it reads TAP, Gradle writes JUnit XML |

**CI only, compiled here and not run:** `ConfirmDialogFocusTest`, `MacChromeTest`, `TranscriptKeysUiTest`. So `censusOfConfirmDialogs`, a case that this plan's gate names, has no result yet. A count by hand gives the numbers it asks for: `AlertDialog(` once in `FolderPane.kt`, twice in `RecordingDetail.kt`, and no new confirm dialog.

`FolderNamesUiTest` was not touched and is green.

## What was seen red

**Before the source** (types only): all 9 cases of `SpeakerRenameUiTest` that were there then, the 8 new cases of `TranscriptEditUiTest`, and `snackbarsAt280`. Each missed the dialog, the message, the menu item or the shared host. Every older case of `TranscriptEditUiTest` was green in that run.

**On the way, both with a cause in my source:**

- My first version laid the snackbar over the list. The picture showed the problem. `snackbarNeverCoversTheEditor` then measured "Save" from 466 to 506 px under a message that starts at 466.
- `menuAndEditorAt280`, an older case of a file of this plan, went red: at 280 dp, text size 1.3 and wide letters the header was one row too high. The case is unchanged, the source was fixed (`3b51e6b`), and `targetMakesNoLineHigher` asks for it directly.

**Faults planted in the finished source, then taken out:**

| Fault | Red |
|---|---|
| Undo ignores which act it was offered for | `undoTakesBackOnlyItsOwnAct` |
| A refused rename closes the dialog | `refusedRenameSaysSo`, `longNameFits` |
| The target makes the header higher | `targetMakesNoLineHigher` |
| A newer change does not end the older offer | `undoInOverflow`, `undoLeavesTheEditor` |
| A save of a recording that was left is announced | `snackbarStaysWithItsRecording` |

The fourth was not found at first, because the case waited until the offer ran out by itself. The fifth was not covered. Both cases were made sharper (`e65811d`).

## Changes in tests after they were first committed

- **Older cases, set-up only:** `leavingLineSaves` and `tapStillNeverStarts` tapped the words "Speaker 1" as "a tap on the line". That is a target of its own now, so they tap beside it (`tapBeside`). Their expectations are unchanged. The harness `shell` takes lines and speakers now.
- **My own new cases:** `rerunMessage` looked after the 4 s in which the news stands. `longNameFits` used a stricter meaning of "whole" than `RenderBackstopTest`. `snackbarsAt280` asks for the place between list and player. The label is found by its description "Rename Speaker 2".

## Deviations from Plan

**1. [Rule 3 - Blocking] Four source files outside the list.** `TranscriptModels.kt` (the new members of `TranscriptActions`, `TranscriptNotice`), `TranscriptDao.kt` (one query, `observeChanged`; no schema change), `TranscriptEdits.kt` (one line: "Speaker 2" is written in one place) and `LineEditor.kt` (the sentence for a refused write is one constant).

**2. `AdaptiveShell.kt` is unchanged.** It hands over `TranscriptActions` as a whole, and everything new is in there.

**3. An empty name needs no parameter of its own in `NameDialog`.** The dialog never refused one by itself: its caller answers `EmptyName`. So the speaker's caller just does not, and the hint says what an empty name does.

**4. `tools/proof/ci-cases.txt`** has one line more, by the orchestrator's order.

## For later plans

- **03-21:** send "Replaced 41 matches." with `say(of, TranscriptNotice(text, result.act))` in `TranscriptController`. Undo for "Replace all" works already (`undoInOverflow`). Cmd+Z is `actions.onUndo(null)`, but call it so that a standing offer ends too, as the overflow does in `RecordingDetail`. "Find and replace" goes before "Undo last change".
- **Everyone:** do not collect `TranscriptController.updates`. Read `actions.notices`, in one place.
- **Tests:** a line whose speaker is named above it has three Tab stops now, where `onRenameSpeaker` is given.

## Not verified

- The three classes of CI named above.
- Nothing was seen on the Fold or in the running Mac app. The pictures are from headless renders.
- Whether a snackbar that is standing survives a fold was not checked. The dialog does, and "Undo last change" is there in any case.
- How TalkBack reads the name was not heard. It is a button with the description "Rename Speaker 2"; the line still says the name too.

## Known Stubs

None.

## Self-Check: PASSED

The created file exists, the seven commits are on the branch, and the gate was run on the last of them.
