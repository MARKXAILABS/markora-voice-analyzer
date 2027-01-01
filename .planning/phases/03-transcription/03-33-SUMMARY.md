---
phase: 03-transcription
plan: 33
subsystem: ui
status: complete
tags: [skip-silence, player-bar, chip, preferences, compose]
requires:
  - phase: 03-transcription
    provides: "03-04: Player.setSkipSilence and the rule; 03-10: Android's engine keeps the last value it was sent; 03-30: QuietFilterChip with reserveCheck; 03-31: PlayerBar over the player's flow"
provides:
  - "The chip 'Skip silence' in the player bar, before the speed, as one trailing group"
  - "LocalPrefs.skipSilence; LibraryController.skipSilence and setSkipSilence; DetailActions.skipSilence and onSkipSilence"
  - "The shell tells each new player the saved value, off too, and then each change"
  - "The shared chip keeps 4 dp above and below its label; with reserveCheck its sides are narrower"
affects: [03-21, 03-23, 03-24]
estimate:
  tokens: 50000
actuals:
  tokens: 8840
  tasks: 1
  commits: 8
plan_head_before: cf9ab4a35695203f94d27e902116637921ffdcad
tech-stack:
  added: []
  patterns:
    - "A new control on the detail has a selected state and makes a call to the player: a finder in a test names its dialog, and a check on calls names the calls it means"
key-files:
  created: []
  modified:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/AppTheme.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/detail/RecordingDetail.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/player/PlayerBar.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/LibraryController.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/LocalPrefs.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/ui/shell/AdaptiveShell.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/app/AppGraphE2ETest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/app/LocalPrefsTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/AdaptiveShellUiTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/LibraryUiTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/PlayerBarUiTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptListUiTest.kt
key-decisions:
  - "A new player is told 'off' too, because Android's service keeps the last value it was sent"
  - "Where one row is short, the speed's sides give way first, then 8 dp of the bar's leading side; where that is not enough, the speed stands below the chip"
requirements-completed: [UI-01]
coverage:
  - id: D1
    description: "One tap on 'Skip silence' reaches the player once and is kept on this device; off on a fresh install"
    requirement: "UI-01"
    verification:
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/AdaptiveShellUiTest.kt#chipReachesPlayerAndSetting"
        status: pass
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/LocalPrefsTest.kt#skipSilenceIsRemembered"
        status: pass
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/LocalPrefsTest.kt#unknownValueIsOff"
        status: pass
    human_judgment: false
  - id: D2
    description: "Each new player is told the saved value"
    requirement: "UI-01"
    verification:
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/AdaptiveShellUiTest.kt#appliedToANewPlayer"
        status: pass
    human_judgment: false
  - id: D3
    description: "The chip moves nothing, stands on one row with the speed at 280 dp and changes no time that is shown"
    requirement: "UI-01"
    verification:
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/PlayerBarUiTest.kt#chipMovesNothing"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/PlayerBarUiTest.kt#groupFitsAt280"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/PlayerBarUiTest.kt#timesAreRecordingTime"
        status: pass
    human_judgment: false
  - id: D4
    description: "The older tests of the whole app are green with the chip in place"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/AppGraphE2ETest.kt#wakeToPlay"
        status: pass
    human_judgment: false
duration: "not measured: three executors, with a checkpoint before the second and before the third"
completed: 2026-12-30
---

# Phase 3 Plan 33: Skip silence in the player bar Summary

**One tap on "Skip silence" in the player bar shortens the pauses, on both devices, and the choice stays on the device; nothing else on the bar moves and both times stay the recording's own.**

**The plan is complete: the plan's gate is green, and the one older test that the chip had turned red (`AppGraphE2ETest.wakeToPlay`) is green with its one decided line.** The whole suite was not run after that line: the orchestrator runs it on the merged tree. Push, pull request and CI are the orchestrator's too. No money was spent.

## Commits

| Commit | What |
|---|---|
| `af5ebca` | test: eight new cases |
| `fe4857e` | feat: the chip, the setting, the way to the player |
| `4896003` | test: the set-up of two older tests, as the orchestrator decided |
| `56c0cc0` | test: at text size 2.0 the chip's label keeps clear of its border, seen red |
| `b49e2ad` | fix: 4 dp above and below the label of the shared chip |
| `860d9e2` | fix: the chip keeps its distance to "+15 s" at text size 2.0 |
| `3a097a6` | test: the whole-app test looks past the saved skip-silence setting |

The first two are the first executor's, the next four the second's, the last one the third's. `af5ebca` does not compile without `fe4857e`. `commits: 8` in the head of this file also counts the earlier summary commit (`4fb5a8a`).

## Gates

All hidden (`UIElement`).

The third executor, on the source of `3a097a6`:

| Check | Exit |
|---|---|
| `AppGraphE2ETest` (29), `AdaptiveShellUiTest` (19), `PlayerBarUiTest` (12), `LocalPrefsTest` (7): no failure, no error, none skipped | 0 |
| `<automated>` block of the plan, verbatim (cut out of the plan file by a script and run): `PlayerBarUiTest`, `LocalPrefsTest`, `AdaptiveShellUiTest`, the named cases, no-delete scan | 0 |
| `tools/privacy-files.sh`, schema-freeze scan | 0 |

The second executor, on the source of `860d9e2`, before the one test line (not repeated, but for the block above):

| Check | Exit |
|---|---|
| `LibraryUiTest` (23), `TranscriptListUiTest` (16), `PlayerBarUiTest` (12), `AdaptiveShellUiTest` (19), `TranscriptFollowUiTest` (9), `RecordingDetailUiTest` (16), `RenderBackstopTest` (14), `StateChannelCensusTest` (4), `AppThemeTest` (10), `LibraryScreenUiTest` (18), `TranscribeDialogUiTest` (7), `LocalPrefsTest` (7), `LibraryControllerTest` (11), `LibraryQueryTest` (22) | 0 |
| The whole shared suite but `ConfirmDialogFocusTest`: 746 cases in 77 classes, 2 min | **1**: 745 green, `AppGraphE2ETest.wakeToPlay` red |
| `:desktopApp:compileKotlinJvm :shared:compileAndroidMain :shared:compileTestKotlinJvm :desktopApp:compileTestKotlinJvm` | 0 |
| no-delete, schema-freeze, licence-header and app-name scans; `tools/privacy-files.sh` | 0 |

**CI only:** `ConfirmDialogFocusTest`, desktop `MacChromeTest`, and the desktop and Android suites.

## Closed: `AppGraphE2ETest.wakeToPlay`

It was red from `fe4857e` to `860d9e2`: it expected `[load(5000), play]` as the first two calls to the player and got `[setSkipSilence(false), load(5000)]`.

- The source is right: the plan orders that the shell sends the saved value when it gets a player (`appliedToANewPlayer`), and "off" too, because Android's service keeps the last value.
- The check is about something else (D-10: the length that is handed to `load`). It counted from the first call of any kind.
- Decided by the orchestrator and done in `3a097a6`: the calls it takes are `player.calls.filterNot { it.startsWith("setSkipSilence") }.take(2)`, with a comment that says why. The expected list and the check of the length stay word for word.

## Acceptance

| Criterion | Status |
|---|---|
| The setting is off on a fresh install | Met (`skipSilenceIsRemembered`) |
| E30-loading: a choice before the player connects is applied on connect | The shell's half met (`appliedToANewPlayer`); Android's own half is 03-10's |
| E30-error: no chip while the status card is there | Met (`chipReachesPlayerAndSetting`) |
| E30-overflow and E30-long-text at 280 dp, 1.0 and 1.3 | Met, in both letters and at all six speeds |
| T-03-33-1: an unknown stored value reads as off | Met (`unknownValueIsOff`) |
| No older test turned red | Met for what ran: the one red case is green (its class, 29 of 29). The last whole-suite run was before that line; the next is the orchestrator's, on the merged tree |

## Measured at 280 dp: the row has 248 dp

Chip + 8 dp + the speed with its least sides of 8 dp, at 0.75×, the widest speed:

| Letters | Text size | Chip | Needed | Free | The chip's left edge, from the pane |
|---|---|---|---|---|---|
| This Mac's | 1.0 | 120.5 | 184 | 64 | 48 dp |
| This Mac's | 1.3 | 145.5 | 220.5 | 27.5 | 16 dp |
| Verdana, the real font | 1.3 | 159.5 | 245 | 3 | 16 dp |
| Wide letters of the test | 1.0 | 136.5 | 206.5 | 41.5 | 25.5 dp |
| Wide letters of the test | 1.3 | 166 | **250** | **-2** | **8 dp** |

**Is anything cut there? No.** Seen in rendered pictures in both themes and read from the pixels:

- The chip's border is whole and stands 8 dp from the pane's edge. It does not touch it. It is 8 dp left of where the slider and the time begin.
- "Skip silence" and "0.75×" are whole, on one row each, with 8 dp and 11 dp to their borders. The speed keeps the trailing edge.
- A tap on the chip's outermost left column works, though it lies outside the row's own bounds.
- Only the wide letters of the test need this. In Verdana, the widest real font here, the chip keeps the full 16 dp, with 3 dp to spare. So the 16 dp that the test asks for in ordinary letters should hold on the Linux runner; its own font was not measured.

## Second reading of the source: one defect

At text size 2.0 the chip was 33 dp high and so was its label, so the p of "Skip silence" stood on the lower border. Material's chip has no room above and below, so the filter chips had the same fault since 03-30. Fixed in the shared chip: 41 dp high at 2.0, inside the same 48 dp target. At 1.0 and 1.3 every measured position is the same as before. Text size 2.0 is beyond what the UI-SPEC asks for this surface.

Nothing else was found against C-11, Surface 8, E30, M-03 and M-05. (The brief and the decision log call it Surface 7; in the UI-SPEC it is Surface 8.)

## Red runs

- First executor: 8 of 8 new cases were red against a stand-in source. Five planted faults were all caught and taken out again. I did not repeat them.
- Second executor: both older tests were seen red before their set-up changed; the new check of the border was seen red before the fix.
- `check tdd-red-evidence`: MEASUREMENT UNAVAILABLE: it reads TAP output, Gradle writes JUnit XML.

## Changed lines in older tests

No expected value changed.

| Test | Change |
|---|---|
| `AppGraphE2ETest.wakeToPlay` | the calls that are compared leave out `setSkipSilence` (**not in the plan**; orchestrator's decision) |
| `LibraryUiTest.detailRenameMoveAndVerified` | the finder of the folders looks inside the dialog (**not in the plan**; orchestrator's decision) |
| `TranscriptListUiTest.targetsAre48` | the window is 1,000 dp high, before 900 (**not in the plan**; orchestrator's decision) |
| `PlayerBarUiTest`, the speed menu | the finder looks only inside the popup: the chip has a selected state too |
| `PlayerBarUiTest`, two calls of `PlayerBar` | the two new parameters |
| `AdaptiveShellUiTest.shellTest` | one more parameter with a default |

## Deviations from Plan

1. **[Rule 3] `AppTheme.kt` is changed, outside the file list.** With Material's sides the group does not fit at 280 dp and 1.3. A chip with `reserveCheck` now has 4 dp before the check, 4 dp after it and 8 dp behind the label. "Skip silence" is the only such chip today; "Whole words" (03-21) will be the next.
2. **The first executor relaxed one bound of its own new test:** in wide letters the chip may stand 8 dp from the pane's edge, not 16. The reason is the 250 of 248 dp above.
3. **[Rule 1] The label on the border at 2.0** (`b49e2ad`, `860d9e2`), found in the second reading.
4. One case more than named: `atTheLargestTextTheGroupTakesTwoRows`.
5. **No STATE.md, ROADMAP.md or REQUIREMENTS.md update:** they belong to the orchestrator.
6. **`AppGraphE2ETest.kt` is changed, outside the file list** (`3a097a6`): see "Closed".

## What later plans must know

- **The first call to every new player is `setSkipSilence(<saved value>)`** (after `setSpeed`, when a speed other than 1.0× is saved). A test that counts calls must name the calls it means.
- **03-21:** "Whole words" with `reserveCheck = true` gets the narrower sides by itself.
- At 280 dp the group takes a row of its own, so the list above is that much shorter at large text.

## Known Stubs

None.

## Not verified

- CI has not judged this code. Nothing ran on the Fold or in the packaged Mac app, and nobody has listened to a pause being skipped through the chip: that is the operator session (03-24).
- At 2.0 and 280 to 360 dp the speed stands beside or below the chip, depending on the speed chosen. So choosing another speed can change the height of the bar there. Switching the chip never does.

## Self-Check: PASSED

The twelve files and the seven source and test commits are on the branch. The temporary measuring test is out, and the tree was clean before this file.
