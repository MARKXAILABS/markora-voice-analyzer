---
phase: 03-transcription
plan: 17
subsystem: transcript
status: complete
tags: [edits, find-and-replace, undo, speaker-names, hlc, room]
requires:
  - phase: 03-transcription
    provides: "03-13: the lines and packed words of a run, speaker rows; 03-32: TranscriptController with its card and the hold on it; 03-01/03-03: transcript_edit and the triggers edit_immutable and segment_machine_text_kept"
provides:
  - "applyEdits, diffToEdits, EditSpan, EditDraft, EditedLine: what an edit means, for every script"
  - "findAll, replaceIn, Match: find in NFC with places in the stored text"
  - "SttLanguages.joinsWithSpace and the joinsWithSpace parameter of linesOf and applyEdits"
  - "TranscriptEdits: save, replace, restore, undo, rename; EditResult and LineChange"
  - "TranscriptController.saveLine, replace, useMachineText, undoLast, renameSpeaker, stampWith"
affects: [03-21, 03-24, 03-35, 03-36, 03-37, 03-38]
estimate:
  tokens: 110000
actuals:
  tokens: 26700
  tasks: 2
  commits: 5
plan_head_before: 3613859aa568d4ce05b817dbae27feba67602f55
tech-stack:
  added: []
  patterns:
    - "Lines are never edited in place: they are written from the machine's words and the edits in force"
    - "One act, one write transaction, one stamp on all that it writes and revokes; the last act is read from the rows"
    - "An act on the text runs in the app's scope and under one lock with the reading of the list"
key-files:
  created:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/transcript/Edits.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/transcript/FindReplace.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/TranscriptEdits.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/transcript/EditsTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/transcript/FindReplaceTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TranscriptEditsTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/app/SpeakerNameTest.kt
  modified:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/transcript/LineRule.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/transcript/SttLanguages.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/TranscriptDao.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/transcript/TranscriptModels.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/TranscriptController.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/LibraryController.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/transcript/LineRuleTest.kt
key-decisions:
  - "'Edited' means that the shown text differs from the machine's, not that a machine text is kept (ruling (a))"
  - "Edits that find their own words are placed before those that only know their time, so no text is pushed out"
  - "Of two acts on the same words the later stamp shows; otherwise no user text is ever dropped"
  - "A save checks that the line reads what the user wrote; if not, the act is refused and nothing is stored"
  - "The library hands the one source of stamps to the transcript, so AppGraph.kt did not change"
requirements-completed: [STT-04, STT-07]
coverage:
  - id: D1
    description: "An edit is found by its words, by its time, or put in; saved text is shown text, for lines with and without spaces"
    requirement: "STT-07"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcript/EditsTest.kt#threeSteps"
        status: pass
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcript/EditsTest.kt#whatIsSavedIsShown"
        status: pass
    human_judgment: false
  - id: D2
    description: "Find in English, Hindi and both, in both forms of a letter, with places in the stored text"
    requirement: "STT-07"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcript/FindReplaceTest.kt#findCases"
        status: pass
    human_judgment: false
  - id: D3
    description: "Every act is whole or absent, can be taken back after a restart, and leaves the machine's columns as they were"
    requirement: "STT-07"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TranscriptEditsTest.kt#replaceAllIsOneBatch"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TranscriptEditsTest.kt#undoSurvivesRestart"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TranscriptEditsTest.kt#machineTextUntouched"
        status: pass
    human_judgment: false
  - id: D4
    description: "A name is one row, and every line follows through its id"
    requirement: "STT-04"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/SpeakerNameTest.kt#rename"
        status: pass
    human_judgment: false
duration: "about 15 h by the clock, most of it a network cut"
completed: 2027-01-01
---

# Phase 3 Plan 17: The Edit Engine Summary

**Corrections and names that last: edits belong to audio time, lines are always written from the machine's words and the edits in force, and every act is one transaction with one stamp, so it can be taken back from the rows alone.**

There is no screen yet. 03-36, 03-37 and 03-21 build them.

## Commits

| Commit | What |
|---|---|
| a64f96b | test: Task 1, 15 of 24 cases red against stand-ins |
| 27352fc | feat: Task 1, `applyEdits`, `diffToEdits`, `findAll`, languages without spaces |
| 91e98ba | test: Task 2, 16 of 18 cases red against stand-ins |
| 6bda5ac | test: two more cases and one corrected count (see "Tests") |
| bd5d249 | feat: Task 2, `TranscriptEdits` and the acts of the controller |

## Gates

| Gate | Exit |
|---|---|
| Task 1 `<automated>`, word for word, on bd5d249 | 0 |
| Task 2 `<automated>`, word for word, on bd5d249 | 0 |
| Consumers of the plan (`TranscriptListUiTest` 16, `TranscriptCardUiTest` 8, `ProviderRequestTriggerTest` 25, `NoDeleteTriggerTest` 10, `AssemblyTest` 11, `ThirtyHourTest` 4, `TranscribeTracerTest` 13) with `LibraryControllerTest` 11, `TwoLaneTest` 10, `TranscriptRunTest` 5 | 0 |
| `:shared:compileAndroidMain :desktopApp:compileKotlinJvm` | 0 |
| no-delete-scan, schema-freeze-check, licence-header-scan, app-name-scan, privacy-files | 0 each |
| `git diff --exit-code BASE -- shared/schemas fixtures` | 0 |
| `check tdd-red-evidence` | MEASUREMENT UNAVAILABLE: it reads TAP, Gradle writes JUnit XML |
| CI on the pull request head | not run here: the push is the orchestrator's |

No new test is for CI only.

Measured on the Mac with the 31,000 lines of `SeededTranscript`: one save 88 ms, one find 54 ms.

## Deviations from Plan

**1. Ruling (a): what "edited" means in `TranscriptDao.lines`.** It read `machineText IS NOT NULL AS edited`. The plan checker's warning is the reason for the change: a machine text stays for good once a line was changed, so after an undo or "Use Deepgram's text" the line would say "Edited" for ever. It reads `machineText IS NOT NULL AND text IS NOT machineText` now. Seen: with the old expression `saveOneLine`, `undoBatch`, `undoDeepgramsText` and `machineTextUntouched` fail.

**2. [Rule 3] `LibraryController.kt`, four lines, is not in the plan's list.** The acts need the app's one source of stamps (`AppGraph.nextHlc`, C-07), and `AppGraph.kt` belongs to 03-16, which runs at the same time. The library has that source and already hands the player to the transcript, so it hands on the stamps too: `transcript?.stampWith(hlc)`. No second source exists. Without one every edit is refused. `theAppStampsFromItsOneSource` proves it through a real `AppGraph`. 03-16 and 03-19 do not own this file.

**3. Additions to the signatures of C-09, all with today's meaning as default or as an extra.** `applyEdits` has a third parameter `joinsWithSpace = true`; `EditSpan` carries its `hlc`; `EditedLine` says which edits have to do with the line, which is how an act knows what to revoke. `findAll` takes the texts of the lines. `java.text.Normalizer` is used in `commonMain`: both targets are JVMs and both compile.

**4. Order of the three steps of D-12.** The edits that find their own words are placed first, in the order of their stamps, then the others. In pure stamp order an edit that only knows its time could take the words of one that would find them, and its text would have to go elsewhere.

## Tests

- Two cases could not be red against acts that do nothing: `saveUnchangedWritesNothing` and `machineTextUntouched`. Both were seen red by breaking the source: without the comparison, and with the machine columns overwritten.
- 6bda5ac was written beside the source. `anActWhileTheListIsRead` is red without the lock, and the longer `aNeighbourKeepsWhatItShows` is red when only one neighbour is followed. Also red when broken: no transaction (`replaceAllIsOneBatch`, `refusedWriteKeepsTheDraft`), an act in the caller's scope (`theOpenTranscriptFollows`), 1,500 ms exclusive (`threeSteps`).
- One expectation of mine was wrong and was corrected in 6bda5ac: `replaceAllIsOneBatch` said 42 edits. In the line that was edited before, the match stands beside the older change, and D-12 makes one edit of one run of changed words. It is 41, and the test names both edits of that line.
- In 27352fc the pasted book of `whatIsSavedIsShown` grew from 50,000 to 400,000 words, so that it passes the limit for comparing.
- No older case was changed. `LineRuleTest` has one more.

## For later plans

- **03-35:** call `applyEdits(machine, edits in force, SttLanguages.joinsWithSpace(language))` with the lines of the new run. With no lines at all it gives each edit a line of its own, with no speaker. Until the assembler does this, a new run shows its edits only after the next act on that recording.
- **03-36:** keep the draft until `saveLine` says `Done` or `Unchanged`. It runs in the app's scope, so it ends even when the screen is gone. An id of a line of the old run may be saved: the text goes into the current run.
- **03-37:** `Done.act` is what Undo is offered for; pass it to `undoLast(act)`, which answers `Stale` when something newer was done. An undo is an act too, so a second "Undo last change" brings the change back. Whether there is anything to undo is whether the recording has a row in `transcript_edit`.
- **03-21:** `replace(lines, matches, by)` takes the counted list. `Stale` means a text has changed since: count again.
- **03-24, 03-38:** each act reads the whole run. That is 88 ms on the Mac; the Fold is not measured.

## Limits, as designed

- An edit whose word is missing in a new run can take the same word up to 1.5 s away (D-12's window).
- Two lines with the same words at the same millisecond cannot be told apart. A save that would land in the other one is refused, and nothing is stored.

## Not verified

- CI, and the speed on the Fold.
- Android's own normalizer: it compiles, and no test of this plan ran on a device.

## Known Stubs

None.

## Self-Check: PASSED

The seven created files exist, the five commits are in the branch, and both gates were run again on bd5d249.
