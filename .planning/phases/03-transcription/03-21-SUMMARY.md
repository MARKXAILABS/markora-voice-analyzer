---
phase: 03-transcription
plan: 21
subsystem: transcript
status: complete
tags: [find-and-replace, undo, shortcuts, hindi, compose]
requires:
  - phase: 03-transcription
    provides: "03-17: findAll, replace, undoLast; 03-36: the editor and its draft in the controller; 03-37: notices, canUndo, onUndo, the overflow"
provides:
  - "FindBar: find, count, step, replace one or all, in the place of the detail's top bar"
  - "TranscriptActions.find and its acts (onFind, onFindText, onReplaceText, onWholeWords, onFindStep, onReplace, onCloseFind), held by the controller"
  - "TranscriptActions.undoLast(): takes back the last change and ends the offer that stands"
  - "Modifier.transcriptKeys in AdaptiveShell: Cmd+F and Cmd+Z, and the focus where nothing has it"
affects: [03-20, 03-22, 03-24, 03-38]
estimate:
  tokens: 130000
actuals:
  tokens: 26950
  tasks: 2
  commits: 7
plan_head_before: bd7f04842f263672859af877f5aa3894e9f83668
tech-stack:
  added: []
  patterns:
    - "A mark is painted behind the letters from their layout, so it cannot move them"
    - "What cannot be done yet keeps its place and is not placed: not seen, pressed, read out or reached with Tab"
    - "An act on a count carries the lines it was counted in, and does nothing when they are not the ones shown"
key-files:
  created:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/transcript/FindBar.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/FindReplaceUiTest.kt
  modified:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/detail/RecordingDetail.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/transcript/FollowState.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/transcript/TranscriptLineItem.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/transcript/TranscriptList.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/transcript/TranscriptModels.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/TranscriptController.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/ui/shell/AdaptiveShell.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TranscriptControllerTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/RenderBackstopTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptEditUiTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptKeysUiTest.kt
    - tools/proof/ci-cases.txt
key-decisions:
  - "The line under a match lies on the lower edge of its row, half of it below: inside the row it touches the deepest Hindi signs"
  - "A jump to a match ends the following as a scroll does, so closing the bar does not pull the list away"
  - "While a count is on its way, Replace and Replace all do nothing"
  - "Where nothing has the focus the shell takes it, or Cmd+F would reach nobody"
requirements-completed: [STT-07]
coverage:
  - id: D1
    description: "A word is found, counted, replaced in 41 places with two taps, and one Undo brings every line back"
    requirement: "STT-07"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/FindReplaceUiTest.kt#replaceAllFortyOne"
        status: pass
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/FindReplaceUiTest.kt#undoRestoresAll"
        status: pass
    human_judgment: false
  - id: D2
    description: "What changes is what was counted: not a line that changed meanwhile, and not the word that was typed before"
    requirement: "STT-07"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/FindReplaceUiTest.kt#countIsWhatChanges"
        status: pass
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TranscriptControllerTest.kt#replaceWaitsForTheCount"
        status: pass
    human_judgment: false
  - id: D3
    description: "The marks are two shapes, move nothing and touch no Hindi sign; the bar is whole from 280 to 720 dp at text sizes 1.0 and 1.3, in both letters"
    requirement: "STT-07"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/FindReplaceUiTest.kt#hindiMarksUntouched"
        status: pass
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/RenderBackstopTest.kt#findBarAt280"
        status: pass
    human_judgment: false
  - id: D4
    description: "Cmd+F, Cmd+Z, Escape and Return do what the UI-SPEC says, and no chord spends"
    requirement: "STT-07"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptKeysUiTest.kt#noShortcutSpends"
        status: unknown
    human_judgment: false
duration: 36 min
completed: 2027-01-01
---

# Phase 3 Plan 21: Find and replace Summary

**A misheard word is found, counted and replaced in every place with two taps, and one Undo brings every line back.**

## These commits were made a second time

In `FindReplaceUiTest.kt` a qualified `this` was followed by a property named `app`, which `scripts/privacy-scan.sh` takes for an e-mail address in every commit that holds it: 26 hits, nothing personal in them. On the orchestrator's order, and before any push, the same commits were made again without that line, so its late fix has no commit of its own any more. The scan now ends with `hits=0` over all 888 revisions.

## Commits

- `4cc0c87` test(03-21): a misheard word is found, counted, replaced everywhere and brought back
- `f7381f3` test(03-21): the find bar's own cases look where the bar and the marks are
- `27e5df3` feat(03-21): a misheard word is found, counted and replaced everywhere, and one Undo takes it back
- `2b3a6c8` test(03-21): "Replace all" does nothing until what is typed now has been counted
- `5a64f9d` test(03-21): eight cases for the window's shortcuts, asked for by name in CI
- `ccd597b` feat(03-21): Cmd+F finds and Cmd+Z takes back, from anywhere in the window
- `0d413e3` test(03-21): the keys are also tried where nothing has the focus

Push, pull request and every CI wait are the orchestrator's.

## Gates

What ran beside these runs on this Mac was not looked at. All but the two privacy checks ran before the commits were made again. The code of the last commit is, byte for byte, the code both plan gates ran on, so they were not run a second time.

| Gate | Exit code | Result |
|---|---|---|
| Task 1's `<automated>` block, word for word, on the last code commit of the first series | 0 | 78 cases, none red or skipped; `no-delete: ok` |
| Task 2's `<automated>` block, word for word, same commit | 0 | compiles; all 13 cases are in the class and in `ci-cases.txt` |
| `:shared:jvmTest` with FindReplaceUi, RecordingDetailUi, AdaptiveShellUi, TranscriptEditUi, TranscriptFollowUi, SpeakerRenameUi, LibraryUi, TranscriptTapUi, TranscriptCardUi, ToStringPrivacy, StateChannelCensus, TranscriptEdits, LibraryScreenUi, LibraryController, TranscribeDialogUi, TranscriptController, Settings | 0 | 262 cases, none red or skipped; run with today's source, before the last changes in `TranscriptKeysUiTest` were committed and before the address fix in `FindReplaceUiTest` |
| `:shared:compileAndroidMain`, `:desktopApp:compileKotlinJvm` | 0 each | |
| `no-delete-scan.sh`, `schema-freeze-check.sh`, `licence-header-scan.sh`, `app-name-scan.sh` | 0 each | |
| `tools/privacy-files.sh`, before each of the new commits | 0 each | `hits=0` |
| `scripts/privacy-scan.sh`, after the new commits | 0 | `PRIVACY-SCAN hits=0 revs=888` |
| `check tdd-red-evidence` | | MEASUREMENT UNAVAILABLE: it reads TAP, Gradle writes JUnit XML |

**CI only:** the eight new cases of `TranscriptKeysUiTest`. They first ran in CI run 53098657469: five green, three red. The next section says why.

## After the first CI run

Run 53098657469, job `build`, Linux, on `0507f42`: 1041 cases, 3 red, all in `TranscriptKeysUiTest`. One was a fault of the app, one of the set-up, and one case expected what no plan orders. **CI has yet to confirm all of this.**

I copied the cases into a scratch class that was never committed (headless, hidden). All three were red on this Mac too, with CI's messages, so Linux is not different. At the end the scratch class was a copy of all 14 cases, and all 14 were green; `TranscriptKeysUiTest` itself was not run here.

| Case | Cause, as measured | Whose fault | What changed |
|---|---|---|---|
| `returnOnAFocusedLineGoesThere` | Tab gives "Recording options" the focus, and that opens its tooltip. For a test the tooltip is a second root, and `stroke` asked for the only one. | the case's set-up | `f0361c7` |
| `escapeClosesInnermost` | The second press was taken by the open editor, as it should be. But the app asked on another thread whether this is a Mac, and dropped the draft only after that: when the case looked, the draft was still there, and it was gone before the third press. Three presses, three things. Never two at once. | the app | `66b26f0` (red first), `c4a4c49` |
| `cmdZUndoesTranscript` | It does not fail at the first Cmd+Z but at the second (line 337). CI's log has both undos as done. The second one brought back what the first had taken back. | the case expected something no plan orders | its expectation, `3d402c9` |

**Escape in the app.** The draft is now gone when the key returns, as it is after an Escape in the field. Before, the editor still took every Escape that came too soon: of two presses with one frame between them the second did nothing, 15 of 15 times; now it closes the bar, 15 of 15 times. If both come before the next frame, the second one still does nothing. Nothing is lost by that.

**Who gets a key.** In the window Compose's scene decides (`CanvasLayersComposeSceneImpl.processKeyEvent` in ui-desktop 1.13.0): the focused layer, else the window's content. Only a layer that can take the focus becomes the focused one. A menu or a dialog can, a tooltip cannot. Measured: with a tooltip open, Cmd+Z and Escape sent to the scene reached the window's content every time. So `stroke` and `chord` now give their keys to the scene and choose no root themselves.

**Cmd+Z for a user.** After a save with the mouse, with Return, or with Tab and Return, and then with nothing more, with the mouse moved to a button, or with the focus on Play or "Line options" and its tooltip open: 12 of 12 times one Cmd+Z took the change back.

**Escape for a user.** 12 orders of menu, editor, bar and tooltip, each in two runs: every press closed exactly one thing, and the recording stayed open. A tooltip opened by the focus goes first; the committed case shows that now. One opened by the mouse does not take the key.

**An expectation that was changed before the case was ever green.** `cmdZUndoesTranscript` asked a second Cmd+Z to take back the change before the last one. But an undo is an act too, so the next Cmd+Z brings the change back: 03-17-PLAN.md, line 131, orders "after an undo and a restart, another undo brings the change back", and `undoSurvivesRestart` and `undoIsOnlyTheNewest`, older and green, hold it. They are untouched. 03-21-PLAN.md says only "the last transcript change". The coordinating session decided this, as an exception for this one case.

What the case asks for now, with Cmd on the Mac and with Ctrl elsewhere:
- Without any change Cmd+Z is taken by nobody, writes no edit, changes no line and says nothing.
- After two edits the first Cmd+Z takes back the last one, and the offer on the screen ends with the key itself.
- With Shift, and with the other system's keys, nobody takes it, and no line and no edit changes.
- The second Cmd+Z brings the last change back. The first edit stays as it is throughout.

Five planted faults made it red, each at its own line: a shell that also takes Shift; one that takes the other system's keys; one that takes Cmd+Z with nothing to undo; an offer that stays; an undo that steps back further.

**For the user:** after two corrections Cmd+Z reaches only the newer one. Undo step by step would be another plan, and is the operator's choice.

Task 2's block was run again after this change: exit code 0. The other gates are from the commit before; only this test file differs.

| Gate, on `f0361c7` | Exit code | Result |
|---|---|---|
| Task 1's `<automated>` block, word for word | 0 | 79 cases, none red or skipped; `no-delete: ok` |
| Task 2's `<automated>` block, word for word | 0 | compiles |
| `:shared:jvmTest` with TranscriptEditUi, FindReplaceUi, AdaptiveShellUi, TranscriptFollowUi, RecordingDetailUi, SpeakerRenameUi | 0 | 106 cases, none red or skipped |
| `:shared:compileAndroidMain`, `:desktopApp:compileKotlinJvm` | 0 each | |
| the four scans of the table above, and `tools/privacy-files.sh` before each commit | 0 each | `hits=0` |

## What it does

- **The bar** takes the place of the top bar: four rows in a narrow pane, two from 600 dp. The controller holds it, so a fold keeps the text, the match and the count.
- **The count** comes 200 ms after the last letter, off the main thread, and a new search ends the old one. It counts anew whenever the lines change.
- **Replace** stores an open draft first. A refused draft stops everything. A line that reads another way by then makes the whole act do nothing, and the new number appears.
- **The hold on the list** is one for bar and editor together, so closing one does not free the list under the other.
- **The keys** work with Cmd on the Mac and Ctrl elsewhere. A text field takes its own undo first.

## What was seen red

**Before the source:** the 19 cases of `FindReplaceUiTest` that were there, `findBarAt280` and `undoInOverflow`, except `marksMoveNothing`, which is a guard.

**Faults planted in the finished source, then taken out:**

| Fault | Red |
|---|---|
| The current match gets 2 dp of padding | `marksMoveNothing` |
| The line lies inside the row | `hindiMarksUntouched`, `marksAreTwoShapes` |
| The draft is not stored first | `draftComesFirst` |
| Replace does not ask whether the count is for what is typed now | nothing at first, then `replaceWaitsForTheCount` |

The last one was a real gap in my cases: within 200 ms of typing another word, "Replace all" would have replaced the word of before. The source was right, the case was missing.

**The shell's focus** was tried with a scratch test that is not committed: with the focused library row folded away, Cmd+F opened nothing without the fallback, and opened the bar with it. The same scratch test showed that a text field keeps its own undo, also while it is empty.

## Changes in tests after they were first committed

All but the first are in my own new cases.

- **An older case, `undoInOverflow`:** two expectations now have "Find and replace" first, as the plan and UI-SPEC Surface 6 order.
- **`marksAreTwoShapes`:** the line and the box end 1 px lower than I first wrote. The first position contradicts M-07, which I measured: the deepest Hindi signs leave 1 px free at the bottom of a row at density 1, and 4 or more at the top of the next.
- **`findBarAt280`:** the cross ends 4 px further left. Its target is that much wider than its visible state.
- **`searchOver31000Lines`:** my limit of 60 lines for one jump was wrong, because the list looks at 270 lines for its keys. It now asks that no line on the way is looked at, that fewer than 1,000 are in all, and that fewer than 20 are on the screen.
- **`hindiMarksUntouched`** and **`emptyQuery`** became stricter: deeper signs, parts of a syllable, a Hindi word in the field, and no hidden button reached with Tab.
- **Set-up only:** the edited line is scrolled into view first, because the bar leaves less of the list.

## Deviations from Plan

**1. [Rule 3 - Blocking] Two files outside the list.** `FollowState.kt` has one function more (`left()`), and `TranscriptEditUiTest.kt` the two lines above.

**2. [Rule 2 - Missing] The shell takes the focus where nothing has it.** The plan asks for keys "at the shell's window level". Compose gives a key to nobody in the shell while nothing has the focus.

**3. "At the bottom of the text row"** is read as "on its lower edge", for the reason above.

**4. A jump to a match ends the following.** The UI-SPEC only says that following pauses while the bar is open. Without this, closing the bar would pull the list back to the voice at once. "Back to current line" is there instead.

**5. "Replace" on a word that reads like that already** goes on to the next match and says nothing.

## For later plans

- `actions.undoLast()` is the act for "the last change", an undo included: twice in a row brings the change back. `onUndo(act)` is for one offer.
- A test that sends keys gives them to the scene, as `press` in `TranscriptKeysUiTest` does. The focus alone opens tooltips, and each is a root.
- `follow.editing` has one owner, `rememberLineEditing`. Whoever needs the list to hold still joins its condition.
- Never write a qualified `this` followed by a property named `app`: the privacy scan reads it as an address, in every commit.
- For a part of a Hindi syllable Compose's `getPathForRange` is empty. `rowsOf` in `TranscriptLineItem.kt` has a way that works.

## Not verified

- The three mended shortcut cases, and the other eleven with their keys sent in the new way, until CI has run them.
- Nothing was seen on the Fold or in the running Mac app. The pictures are from headless renders on this Mac.
- M-07 asks for both platforms. The pixel test ran on the desktop only; Android's letters were not measured.
- Ctrl+F and Ctrl+Z with a real keyboard on the Fold, and how the shell's own focus behaves there.
- How TalkBack reads the count was not heard. It is a polite live region.

## Known Stubs

None.

## Self-Check: PASSED

After the first CI run: the four commits named there are on the branch, and the scratch class is gone. What follows is about the first seven commits. Both created files exist, the seven commits are on the branch, both plan gates were run on the same code as that of the last one, and the privacy scan of the whole history is clean.
