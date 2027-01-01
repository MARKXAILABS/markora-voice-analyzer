---
phase: 03-transcription
plan: 19
subsystem: ui
status: complete
tags: [keyboard, focus, text-field, player-keys, ci, junit]
requires:
  - phase: 03-transcription
    provides: "03-31: the detail with its list, FollowState and the player bar that alone reads the position; 03-32: the card in that list"
provides:
  - "DetailPane: the ground of the detail with the player's keys; they are off while any text field inside it has the focus"
  - "TranscriptKeysUiTest: five keyboard cases with key events as the Mac sends them, lane CI"
  - "tools/proof/junit_cases.py and ci-cases.txt: a named case that is absent, skipped or failed makes the job build red"
affects: [03-21, 03-36, 03-37]
estimate:
  tokens: 45000
actuals:
  tokens: 5701
  tasks: 1
  commits: 5
plan_head_before: 3613859aa568d4ce05b817dbae27feba67602f55
tech-stack:
  added: []
  patterns:
    - "InterceptPlatformTextInput tells a container that a text field inside it has the keyboard; the field announces nothing"
    - "A case that only CI may run gets a line in tools/proof/ci-cases.txt"
key-files:
  created:
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptKeysUiTest.kt
    - tools/proof/junit_cases.py
    - tools/proof/test_junit_cases.py
    - tools/proof/ci-cases.txt
  modified:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/detail/RecordingDetail.kt
    - .github/workflows/ci.yml
key-decisions:
  - "The pane finds out by itself that a field has the keyboard, from the input session every field opens; a rule each field has to join would be forgotten once"
  - "While a field has the focus, only a press with the main button on empty ground gives the keys back to the player"
requirements-completed: [UI-01, STT-07]
coverage:
  - id: D1
    description: "Space and the arrows typed into a text field of the detail reach the field and never the player; a mouse press in the field leaves the focus there; a click on empty ground gives the keys back"
    requirement: "UI-01"
    verification:
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptKeysUiTest.kt (five cases, CI only)"
        status: unknown
    human_judgment: true
    rationale: "Compiled, never run: the class is lane CI. The CI run after the merge decides; it passes with the five `ran` lines named below"
  - id: D2
    description: "The player's keys still work as in Phase 2"
    requirement: "UI-01"
    verification:
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/RecordingDetailUiTest.kt#keysControlPlaybackOnceTheDetailHasFocus"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/RecordingDetailUiTest.kt#keysWorkAfterClickingPlay"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/RecordingDetailUiTest.kt#tabReachesTheDetailAndThenItsButtons"
        status: pass
    human_judgment: false
  - id: D3
    description: "A list of cases is refused when one of them is absent, skipped or failed, and when it names none"
    verification:
      - kind: unit
        ref: "tools/proof/test_junit_cases.py"
        status: pass
    human_judgment: false
duration: about 10 min
completed: 2026-12-31
---

# Phase 3 Plan 19: Typing belongs to the text field Summary

**While a text field in the detail has the focus, Space and the arrows are its own and a click in it leaves the focus there; and the CI job `build` is red when one of the named keyboard cases did not run and pass.**

Everything is done. The keyboard cases are lane CI; CI has shown them red on the old rule and green on the new one (next section). No money was spent.

## Commits

| Commit | What |
|---|---|
| `d71e17b` | refactor: the ground of the detail and its keys are one composable, `DetailPane`; no change of behaviour |
| `ec2b23e` | test: `TranscriptKeysUiTest`, alone; it compiles against the old rule |
| `c750e71` | feat: the rule |
| `c14d967` | test: the self-test of the CI check, alone |
| `7701d97` | feat: `junit_cases.py`, `ci-cases.txt` and the step in `ci.yml` |

## What proves it in CI

In the job `build`, the step **"the cases that only CI runs did run and pass (absent, skipped or failed is red; T-15)"**, right after the Gradle check, must be green and hold exactly these five lines:

```
ran com.markxailabs.markora.ui.TranscriptKeysUiTest spaceTypesInAField
ran com.markxailabs.markora.ui.TranscriptKeysUiTest arrowsMoveTheCaret
ran com.markxailabs.markora.ui.TranscriptKeysUiTest mousePressKeepsFieldFocus
ran com.markxailabs.markora.ui.TranscriptKeysUiTest keysWorkAgainAfterTheField
ran com.markxailabs.markora.ui.TranscriptKeysUiTest buttonsKeepSpace
```

If a case is red, the Gradle step before it is red already and this step does not run.

**The failing run** (the tests on the old rule, head `ec2b23e`, CI run 52999362018, job `build`, 1109 cases, exactly these five red):

| Case | What it said |
|---|---|
| `spaceTypesInAField` | `expected:<[]> but was:<[playPause]>` |
| `buttonsKeepSpace` | `expected:<( , 0, [])> but was:<( , 0, [playPause])>` |
| `arrowsMoveTheCaret`, `mousePressKeepsFieldFocus`, `keysWorkAgainAfterTheField` | `Failed to assert the following: (Focused = 'true')`: the pane had taken the focus from the pressed field |

The executor had expected `arrowsMoveTheCaret` to be green there, because a field takes the arrows itself. It was red for the focus, not for the arrows.

**The passing run** (head `55a6d4f`, CI run 53079454609, all three jobs green): the step printed the five `ran` lines above, word for word.

## What happens today with a text field in the pane

Read in the compiled Compose 1.13.0, not seen running:

| | Before | Now |
|---|---|---|
| Space | The field types on the "typed" event only and leaves "pressed" and "let go" to the pane, which then played or paused | The pane leaves them alone |
| Arrows | The field takes them, even at the end of the text | The same, and the pane would not act either |
| Mouse press in the field | The pane asked for the focus one frame later and took it from the field | The focus stays |

## Gates

All hidden, on this Mac, on the committed source.

| Check | Exit |
|---|---|
| `<automated>` block of the plan, cut out by a script and run verbatim (self-test with its six cases, the five names in class and list, the CI line in the job `build`, no `continue-on-error`, `:shared:compileTestKotlinJvm`) | 0 |
| Consumers: `RecordingDetailUiTest` 16, `AdaptiveShellUiTest` 20, `LibraryUiTest` 23, `LibraryScreenUiTest` 18, `RenderBackstopTest` 15, `TranscriptCardUiTest` 8, `TranscriptFollowUiTest` 9, `TranscriptTapUiTest` 4, `TranscriptListUiTest` 16, `StateChannelCensusTest` 4: 133 cases, none red, none skipped | 0 |
| `:shared:compileAndroidMain :desktopApp:compileKotlinJvm` | 0 |
| no-delete, schema-freeze, licence-header and app-name scans; `tools/privacy-files.sh` | 0 |
| The command of the new CI step on this Mac's results, where the class did not run: five lines "absent" | 1, as it must |
| The same tool, asked for a case that did run here | 0 |

**CI only:** `TranscriptKeysUiTest`, `ConfirmDialogFocusTest`, `MacChromeTest`, and the whole suites.

## Red runs

- The six cases of `test_junit_cases.py` were each red against a stand-in that accepts everything.
- The five cases of `TranscriptKeysUiTest`: red in CI run 52999362018, green in CI run 53079454609 (above).
- `check tdd-red-evidence`: MEASUREMENT UNAVAILABLE: it reads TAP output, Gradle writes JUnit XML.

## Acceptance

| Criterion | Status |
|---|---|
| CI green on a head with this task, with the new step | Met: CI run 53079454609 |
| That step fails when a case is absent, skipped or red | Met, by the self-test and by the run above |
| `playerKeys` still works for the cases Phase 2 tests | Met |

## Deviations from Plan

1. **[Rule 3] One extra commit before the test (`d71e17b`).** `RecordingDetail` has no place for a test's field, and `playerKeys` was private. The test now puts its field on `DetailPane`, the same ground that `RecordingDetail` uses. So the stand-in cases prove the rule on that ground; 03-36 proves it with the real editor in the real detail.
2. **The plan's two sentences on the mouse pull apart:** the focus request is off while a field has the focus, and a click on empty ground gives the keys back. I read them as: a press that something took, or with another button, leaves the focus; a plain click on empty ground moves it.
3. No older test was changed. No STATE.md, ROADMAP.md, REQUIREMENTS.md or WINDOWS.md update: they belong to the orchestrator.

## What later plans must know

- **03-36 and 03-21: a text field in the detail needs nothing for this rule.** It must stand inside `RecordingDetail`'s content. `FollowState.editing` is still theirs to set; this rule does not read it.
- **A click on a button takes the focus out of the field** (Compose does that with the mouse), and then the pane takes it: after a click on "Next" in the find bar, Space plays. If typing should go on there, the button must not take the focus (`focusProperties { canFocus = false }` also takes it away from Tab) or give it back.
- **An empty field gets the focus when the button is let go, a filled one at the press.** A test that holds the button down needs text in the field.
- **`pressKey` never types a letter.** `stroke` in `TranscriptKeysUiTest` sends the three events of a real key.
- Tab leaves a field of one line; a field of several lines types a tab.
- **A new case for CI alone:** one line in `tools/proof/ci-cases.txt`. The step reads the shared module's results only.
- A read-only field opens no input session, so there Space would play. None exists.

## Not verified

- The rule in a running app: not on a Mac window, not on the Fold with a keyboard.
- `InterceptPlatformTextInput` is marked experimental in Compose; an update may change it. The five cases would then turn red.

## Known Stubs

None.

## Self-Check: PASSED

The four created files are there and the five commits are on the branch.
