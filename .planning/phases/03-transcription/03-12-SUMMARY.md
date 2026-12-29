---
phase: 03-transcription
plan: 12
subsystem: ui
status: complete
tags: [transcript, compose, lazy-list, current-line, layout, seeded-data]
requires:
  - phase: 03-transcription
    provides: "03-03: the list, the tap on a word, TranscriptController with currentLine; 03-30: the last state of AppTheme.kt"
provides:
  - "TranscriptLineItem: the final measures of a line, with the place of the menu button kept free"
  - "Modifier.currentLineRail() in AppTheme.kt (S-2), one call site"
  - "LINE_MAX_WIDTH (720 dp), the column of the lines and the notes"
  - "SeededTranscript: 31,000 made-up lines over 30 hours, written through the real DAO"
  - "The detail's LazyColumn puts no sides and no gaps around its items"
affects: [03-21, 03-31, 03-32, 03-36, 03-37, 03-38]
estimate:
  tokens: 100000
actuals:
  tokens: 16631
  tasks: 2
  commits: 5
plan_head_before: d912be156148bd9711998ad0abeb0721ae58407b
tech-stack:
  added: []
  patterns:
    - "A mark that must move nothing is drawn over padding that is always there"
    - "A database driver around the bundled one counts statements and blob reads in a test"
key-files:
  created:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/transcript/TranscriptLineItem.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/fakes/SeededTranscript.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptListUiTest.kt
  modified:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/AppTheme.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/transcript/TranscriptList.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/detail/RecordingDetail.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/RenderBackstopTest.kt
key-decisions:
  - "The name gives way down to 48 dp; where even that is not enough, the edited mark goes on a second row instead of being cut"
  - "The text of a line keeps the full height of its first and last row, so the shortest line is the 84 dp of the UI-SPEC"
requirements-completed: [UI-01, STT-02]
coverage:
  - id: D1
    description: "A line shows speaker, time, edited mark and text in the measures of the UI-SPEC, whole at 280 to 720 dp and text sizes 1.0, 1.3 and 2.0"
    requirement: "UI-01"
    verification:
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptListUiTest.kt#anatomy"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/RenderBackstopTest.kt#renders280To720"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptListUiTest.kt#hindiMarksNotClipped"
        status: pass
    human_judgment: false
  - id: D2
    description: "The line being played has a 4 dp rail and the state 'Current line', and turning it on moves nothing"
    requirement: "UI-01"
    verification:
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptListUiTest.kt#railMovesNothing"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptListUiTest.kt#threeMarksInOneFrame"
        status: pass
    human_judgment: false
  - id: D3
    description: "30 hours open with one read of the lines and no word blob; a jump to hour 29 composes nothing on the way"
    requirement: "UI-01"
    verification:
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptListUiTest.kt#seededThirtyHours"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptListUiTest.kt#jumpToHour29"
        status: pass
    human_judgment: false
  - id: D4
    description: "Loading, a failed read, a removed text and audio that cannot play are each said in words"
    requirement: "STT-02"
    verification:
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptListUiTest.kt#loadingAfter300ms"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptListUiTest.kt#unreadableShowsCard"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptListUiTest.kt#unplayableIsPlainText"
        status: pass
    human_judgment: false
duration: about 30 min, the reading included
completed: 2026-12-30
---

# Phase 3 Plan 12: The reading surface of the transcript Summary

**A transcript line has its final measures at every width of the two devices, the line being played has a rail that moves nothing, and 31,000 lines open and jump without reading a word blob or composing what lies between.**

Both tasks are done. **Open, and the orchestrator's:** push, pull request, CI. No money was spent.

## Commits

| Commit | What |
|---|---|
| `9cc6bb3` | test: what a line says, its measures, its targets, its mark |
| `5c74e61` | test: what belongs to a line stands with it, on one baseline |
| `49f519b` | feat: `TranscriptLineItem`, `currentLineRail()`, the detail's list without sides and gaps |
| `de89517` | test: `SeededTranscript`, thirty hours, loading, a failed read, a removed text |
| `4b21c06` | feat: "Loading transcript…" after 300 ms, "Text removed" |

`5c74e61` was written after the first look at the pictures, together with the correction of the baseline, so it was not red on its own commit. An early form of it was red, for a rounding fault of the test, not of the source.

## Gates

| Check | Exit |
|---|---|
| `<automated>` block of Task 1, verbatim, on the last source commit | 0 |
| `<automated>` block of Task 2, verbatim, on the last source commit | 0 |
| Consumers: `AdaptiveShellUiTest` (17), `LibraryUiTest` (23), `SettingsUiTest` (17), `AppThemeTest` (9), `RecordingDetailUiTest` (14), `StateChannelCensusTest` (4), `LibraryScreenUiTest` (18), `PlayerBarUiTest` (8), `ToStringPrivacyTest` (3), `LibraryControllerTest` (11), `AppGraphE2ETest` (29), `TranscribeTracerTest` (13) | 0 |
| `:desktopApp:compileKotlinJvm :shared:compileAndroidMain` | 0 |
| no-delete, schema-freeze, licence-header and app-name scans; `tools/privacy-files.sh` | 0 |

**CI only:** `ConfirmDialogFocusTest` (takes focus), desktop `MacChromeTest` (opens a window), and the whole suites.

## Measured on this Mac

| What | Value | Limit |
|---|---|---|
| Shortest line | 84 px | 84 (48 + 4 + 24 + 8) |
| Rail, open row, focused current line | 4 px; 2 px; ring of 2 px and rail of 4 px | M-04 |
| Movement when the rail comes, on each of 4 lines, at 4 width and text-size pairs | 0 px, same breaks | 0 (M-03) |
| Gap between two lines at 280 dp and text size 2.0, edited mark on its own row | 8 px, against 4 px inside a line | **exactly the 2 x of M-06** |
| Long name beside "10:00:00" and "Edited" at 280 dp and 1.3 | 48 px | **exactly its floor of 48** |

- **The two values at their limit do not depend on the width of the font.** The gap is made of paddings. If the letters are wider on Linux, the mark goes to its second row earlier, and the name then has more room.
- A Hindi row is about 27 px high here, not 24: the system's Devanagari font is taller. Nothing is clipped, so no test pins a Hindi row to 24.
- I looked at parts of the pictures at 280, 312, 360 and 720 dp, light and dark, at 1.0, 1.3 and 2.0. They are in the build folder, not in a commit.

## Red runs

- Red before the source: `anatomy`, `railIsStated`, `threeMarksInOneFrame`, `unplayableIsPlainText`, `renders280To720`, `hindiMarksNotClipped` (there because the text stood elsewhere), then `loadingAfter300ms` and `removedTextLine`.
- Green from the start, so each was seen red on a planted fault that was then taken out:

| Case | Planted fault |
|---|---|
| `railMovesNothing` | 2 dp of padding with the rail |
| `hindiMarksNotClipped` | the top 5 px of the text clipped |
| `targetsAre48` | the time as a target of its own |
| `seededThirtyHours` | one read of a line's words while opening |
| `jumpToHour29` | a walk over all lines: 27,968 lines on the way were asked for |

- **Never seen red:** `speakerOnlyWhenItChanges`, `missingSpeakerHasNoLabel`, `timeOnEveryLine`, `oneLineTranscript`, `unreadableShowsCard`. 03-03 already built what they check.
- `check tdd-red-evidence`: MEASUREMENT UNAVAILABLE: it reads TAP output, Gradle writes JUnit XML.

## Acceptance

| Criterion | Status |
|---|---|
| `currentLineRail` has one call site | Met: `TranscriptLineItem.kt` |
| `railMovesNothing` was seen red with a deliberate 2 dp padding | Met |
| The seeded text holds no real name and no text from any recording | Met: everyday words in a random order with a fixed seed; the speakers have no names |

## Changed lines in older tests

`renderAt` in `RenderBackstopTest` has a new parameter `height`; its default is the old height, and two lines read it now. No older assertion changed. `TranscriptTapUiTest` and `TranscriptControllerTest` are not changed.

## Deviations from Plan

1. **[Rule 3] `RecordingDetail.kt` is changed, though the plan does not list it.** Its list put 24 dp at both sides and 16 dp between items, so a line could not have the measures of the UI-SPEC. The list now has only its 24 dp above and below; every item brings its own sides and gaps.
2. **The title starts at 16 dp, where the lines' text starts, and keeps 24 dp at its end, at every width.** The UI-SPEC says 16 dp on both sides below 600 dp and 24 dp from there on. The older `detailAt280And312` asks for 24 dp at the end, and 24 dp at the start would not stand in line with the text.
3. **The edited mark can take a second row.** The UI-SPEC has one row in which nothing but the name gives way. At 280 dp and text size 2.0 the time and the mark leave no room for a name.
4. **"Couldn't open this transcript" is a headline and a body, not yet the `StatusCard`.** S-5 makes that component shared, and it belongs to 03-32.
5. `TranscriptModels.kt`, `TranscriptController.kt` and `TranscriptTapUiTest.kt` are listed but needed no change.
6. **No STATE.md, ROADMAP.md or REQUIREMENTS.md update:** they belong to the orchestrator.

## What later plans must know

- **03-31:** the title is item 0, so line `i` is item `i + 1` while no card stands above. The list has 24 dp of its own above the first item, so a line scrolled to the top stands at 24 dp. The index of the current line is drawn only where `onGoTo` is not null.
- **03-32:** replace the private `note(...)` in `TranscriptList.kt`. An item of this list brings its own 16 dp sides and `LINE_MAX_WIDTH`, and its own gap below; the list adds none.
- **03-36:** 48 dp at the end of the header are kept free for "Line options" (`MENU_WIDTH`). The whole line is one merged, clickable node; the button must be its own node inside it. `targetsAre48` allows a target inside another, not one that overlaps it in part.
- **03-37:** the name is drawn in the private `Header`. It has no target yet.
- **03-21, 03-38:** `SeededTranscript.writeTo(db)` fills an empty test database; `lines()` gives the same rows without one. It has no JVM-only type. Never call it on the app's vault.

## Known Stubs

None. The menu button is absent on purpose until 03-36.

## Not verified

- CI has not judged this code. Its Linux fonts are wider than this Mac's.
- **M-07 asks for both platforms: Hindi marks were compared on this Mac only, not on Android.**
- Nothing ran on the Fold or in the packaged Mac app. No timing was taken: that is 03-38.
- `jumpToHour29` counts which lines the list asked for, an upper bound of what was composed, not the compositions themselves.

## Self-Check: PASSED

The seven changed files and the five commits are on the branch, and the working tree was clean after the planted faults were taken out.

## Fix after CI run 52631968383

On the Linux runner `RenderBackstopTest.renders280To720` failed: `280 x2.0-light: 'Recording r' breaks inside a word at line 0`. **Linux itself is not verified by this fix; CI has to judge it.**

### Cause, measured on this Mac at 280 dp and text size 2.0

| What | Width |
|---|---|
| Room of the title before the fix (16 dp at the start, 24 dp at the end) | 240 px |
| Room the UI-SPEC gives (16 dp at both sides under 600 dp) | 248 px |
| "Recording" as drawn in the Mac's font | 220 px: 20 px to spare, a font could be 9.1 % wider |
| "Recording" as the test was told | 201 px: 39 px to spare, 19.4 % |
| "Recording" in Verdana Bold | 250 px: breaks |

- With the whole test drawn in Verdana (throwaway, not committed), the old source fails here with the very message of the CI run. The font of the runner is not known: MEASUREMENT UNAVAILABLE: the runner's font files. That its font is wider than 5.45 em for this word follows from the failure.
- **A second finding: for a plain `Text` with no font family by name, Compose 1.13.0 draws one font and reports the layout of another to a test.** On the Mac the reported one is narrower. So the text checks of this file are weaker than they look, for every text but the title. Naming `FontFamily.Default` in the four styles of `AppTheme.kt` would correct all of them; it touches what many older tests measure and is not done here.

### Fix (`bda1c39`)

- The title keeps 16 dp at its end, as the lines do, not 24. A word too wide for that, but not for the pane, takes the side it needs, up to the edge of the pane: at most 264 px at 280 dp. It starts where the lines' text starts, and its size is untouched.
- A word wider than the pane still breaks, as the UI-SPEC says: "A word wider than the line breaks inside the word, and never inside a Devanagari cluster." That line speaks of text in general, not of a recording's title.
- **Deviation:** the UI-SPEC's 16 dp at the end is given up for such a word only. 16 dp at both sides alone (248 px) would not have been enough.
- The metadata keeps its 24 dp, which `detailAt280And312` asserts for the badges and the date. It never asserted anything about the title. This replaces the title's part of deviation 2 above.
- The title names the default font family, so its checks measure what is drawn.

### Margin

`wideFontAt280` (`f93eff8`) draws the whole detail with letter spacing that makes "Recording" 5.85 em (257 px) wide: 17 % wider than the Mac's font, 3 % wider than Verdana. It was red on the old source with the message of the CI run and is green now. `titleKeepsItsSides` holds the 16 dp for all other titles; it was red too. `ab8fa37` changes comments only. No older assertion changed.

Other words at 280 dp and 2.0, as drawn on this Mac:

| Text | To spare | In Verdana |
|---|---|---|
| Transcript lines, speaker, metadata, badges, player | 34 % or more | whole |
| Status card, "Downloading." | 1.4 % (205 of 208 px) | **breaks** |
| Status card, "verification." and "downloaded" sentences | 13 % | whole, 7.7 % |
| Buttons "Download audio again", "Retry download", "Transcribe…" | 16 to 19 % | whole, 2 to 4 % |

- **The status card and the buttons are not changed.** Their cause is another one: the card's glyph and paddings, and the padding inside a button, are the UI-SPEC's own measures, and it asks for cards at 1.0 and 1.3 only.
- **Library row at 360 dp:** its title is one line with an ellipsis, so it has not this fault. At 2.0 its times and "Removed from Plaud" break inside words today, on the Mac too, because the badges take the room. The UI-SPEC asks for the row at 1.0 and 1.3, where all is whole. Open for a decision.

### What was run

| Check | Exit |
|---|---|
| `RenderBackstopTest` (14), `RecordingDetailUiTest` (14), `TranscriptListUiTest` (16), `TranscriptFollowUiTest` (9), `StateChannelCensusTest` (4), `LibraryUiTest` (23), `LibraryScreenUiTest` (18), `AppThemeTest` (9), `AdaptiveShellUiTest` (17) | 0 |
| `RenderBackstopTest` with every text in Verdana: fixed source / old source | 0 / 1 |
| `<automated>` block of Task 1, verbatim | 0 |
| `<automated>` block of Task 2, verbatim | 0 |
| `:desktopApp:compileKotlinJvm :shared:compileAndroidMain` | 0 |
| no-delete and schema-freeze scans; `tools/privacy-files.sh` | 0 |

Not verified: Linux, the Fold, the packaged Mac app. Push, pull request and CI are the orchestrator's.
