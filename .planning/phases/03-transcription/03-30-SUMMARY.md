---
phase: 03-transcription
plan: 30
subsystem: ui
status: complete
tags: [filter, transcript-state, chip, contrast, preferences, compose]
requires:
  - phase: 03-transcription
    provides: "03-09: RecordingRowModel.transcriptState (null = no badge); 03-29: the transcript badge in the row"
provides:
  - "TranscriptFilter and LibraryQuery.transcripts: four chips over the seven transcript states, saved per device"
  - "QuietFilterChip(selected, onClick, label, reserveCheck, modifier) in AppTheme.kt (S-3)"
  - "QuietButton(borderColor): the border for a button that lies on a coloured ground (S-4)"
  - "Saved filters read by name: an unknown name is dropped alone"
affects: [03-21, 03-33, 03-34]
estimate:
  tokens: 70000
actuals:
  tokens: 11369
  tasks: 1
  commits: 4
plan_head_before: d08292b4fbd76d5ce26a597c06c6ca9e4f6b6eae
tech-stack:
  added: []
  patterns:
    - "A control that must not change size holds its widest form as an undrawn, unread text under the drawn one"
key-files:
  created: []
  modified:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/library/LibraryQuery.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/AppTheme.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/alerts/AlertBanners.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/FilterSheet.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/LocalPrefs.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/library/LibraryEngine.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/library/LibraryQueryTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/app/LocalPrefsTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/AppThemeTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/LibraryUiTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/SyncBannerUiTest.kt
key-decisions:
  - "A recording whose transcript state is not known yet matches none of the four chips (UI-SPEC E28-partial says the same)"
  - "QuietFilterChip has no elevation: Material lifts a chosen chip on hover, and its shadow would show through a chip without a fill"
requirements-completed: [UI-03]
coverage:
  - id: D1
    description: "The library can be filtered by transcript: four chips, none, one or several, together with the other groups"
    requirement: "UI-03"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/library/LibraryQueryTest.kt#fourTranscriptChips"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/LibraryUiTest.kt#transcriptChipsFilterTheList"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/LibraryUiTest.kt#transcriptFilterEmptyClear"
        status: pass
    human_judgment: false
  - id: D2
    description: "The choice survives a restart; an older file loads whole; an unknown name is dropped alone"
    requirement: "UI-03"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/LocalPrefsTest.kt#oldFiltersStillLoad"
        status: pass
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/LocalPrefsTest.kt#unknownNameKeepsTheRest"
        status: pass
    human_judgment: false
  - id: D3
    description: "At 360 dp the chips wrap and every label is whole, in the group and in the active-filter row"
    requirement: "UI-03"
    verification:
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/LibraryUiTest.kt#transcriptGroupWholeAt360"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/LibraryUiTest.kt#activeTranscriptChipsWholeAt360"
        status: pass
    human_judgment: false
  - id: D4
    description: "One chip: check, weight 600, outline in both states, no fill; it can keep its size; no bare Material chip"
    requirement: "UI-03"
    verification:
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/AppThemeTest.kt#quietFilterChipHasNoFill"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/AppThemeTest.kt#reserveCheckKeepsTheWidth"
        status: pass
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/LibraryUiTest.kt#noBareFilterChip"
        status: pass
    human_judgment: false
  - id: D5
    description: "Every button of an action-needed banner has a border of at least 3:1 in both themes"
    requirement: "UI-03"
    verification:
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/SyncBannerUiTest.kt#actionNeededBorder"
        status: pass
    human_judgment: false
duration: 9 min from the first edit to the last gate; the reading before it is not in this number
completed: 2026-12-30
---

# Phase 3 Plan 30: Filter by transcript, and two shared fixes Summary

**The library can be filtered by what the transcript is doing, every filter chip is one shared component without a fill, and the buttons on red banners have a border that can be seen in the dark theme.**

The one task is done. **Open, and the orchestrator's:** push, pull request, CI. No money was spent.

## Commits

| Commit | What |
|---|---|
| `44e085f` | test: the border of every action-needed banner button against its ground, both themes |
| `2c1f3d8` | fix: that border uses the banner's own ink |
| `9970274` | test: the four chips, the saved filters, the shared chip |
| `5ae0ec8` | feat: the group "Transcript", `QuietFilterChip`, filters read by name |

`9970274` compiles only together with `5ae0ec8` after it. `44e085f` compiles alone.

## Gates

| Check | Exit |
|---|---|
| `<automated>` block of Task 1, verbatim: `LibraryQueryTest` (22), `LocalPrefsTest` (5), `LibraryUiTest` (23), `SyncBannerUiTest` (14), `LibraryScreenUiTest` (18), `AppThemeTest` (9); no-delete scan | 0 |
| Consumers: `LibraryListRoomUiTest` (4), `LibraryControllerTest` (11), `RecordingDetailUiTest` (14), `AdaptiveShellUiTest` (17), `SettingsUiTest` (17), `StateChannelCensusTest` (4), `VaultStateBadgeUiTest` (5), `FolderOpsTest` (7), `RenderBackstopTest` (11), `ToStringPrivacyTest` (3) | 0 |
| `:desktopApp:compileKotlinJvm :shared:compileAndroidMain` | 0 |
| no-delete, schema-freeze, licence-header and app-name scans; `tools/privacy-files.sh` | 0 |

- The block ran in full before the last commit. It ran again after the planted faults were taken out; Gradle then took the results of the same inputs from its cache.
- **CI only:** `ConfirmDialogFocusTest` (it takes focus; `AppTheme.kt` changed, its dialog did not) and the whole suites.

## Measured

| Claim | Before | Now |
|---|---|---|
| Border of an action-needed button, dark | 2.86:1, on all 9 buttons (read from the drawn pixels) | 7.17:1 |
| The same, light | 3.57:1 | 12.77:1 |
| Outline of a chip that is off, on `surface`, light / dark | 1.46:1 / 1.99:1 | 3.93:1 / 5.82:1 |

- The test asserts at least 3:1 on the drawn pixels. The other ratios in this table are computed from the theme's colours.
- The chip's outline is stronger too, because Material drew it in `outlineVariant`; S-3 asks for `outline`.
- I looked at one picture of the banners, the active chips and the panel in both themes at 360 dp. It is not in a commit.

## Red runs

- `actionNeededBorder` was seen failing on today's colour before the fix.
- The ten other new cases were red against a stub that compiles, each on its own assertion.
- Four faults planted together and taken out: "Clear filters" that forgets the group, a count that leaves it out, a chip that does not hold the width of weight 600, a null state that matches. Six cases went red; each fault was caught.
- `check tdd-red-evidence`: MEASUREMENT UNAVAILABLE: it reads TAP output, Gradle writes JUnit XML.

## Acceptance

| Criterion | Status |
|---|---|
| The contrast case was seen failing on today's border colour before the fix | Met: 2.86:1, commit `44e085f` before `2c1f3d8` |
| A filter never hides a recording without showing that a filter is on | Met: the group counts in "Filters · n", each choice has its own active chip, and "Clear filters" clears it; all three are tested |

**The null state:** a recording without a badge matches none of the four chips, so with any transcript chip on it is not shown. The UI-SPEC says the same (E28-partial).

## Changed lines in older tests

None. The five test files only gained lines. Two finders in the new `transcriptGroupWholeAt360` were corrected in `5ae0ec8`, after its own test commit: "Duration" names two nodes, and the half-open sheet puts chips below the window, so they are pressed by their click action. Its assertions are the same.

## Deviations from Plan

- **`LibraryScreen.kt` is not changed**, though the plan lists it: it hands the whole query to the sheet and to the active chips, and takes the count from it.
- **One more case than named:** `quietFilterChipHasNoFill`, for S-3's "no fill, outline in both states".
- **No STATE.md, ROADMAP.md or REQUIREMENTS.md update:** they belong to the orchestrator.

## What later plans must know

- **03-33, 03-21:** `QuietFilterChip(selected, onClick, label, reserveCheck = true)` for "Skip silence" and "Whole words". `noBareFilterChip` fails on a direct call of Material's `FilterChip(` outside `AppTheme.kt`.
- **03-34:** set the filter with `query.cleared().copy(transcripts = setOf(TranscriptFilter.FAILED), folder = FolderFilter.All)`. `showAffected()` keeps opening "Needs attention", and it clears a transcript choice because it goes through `cleared()`.
- **03-34:** a new action-needed banner gets the right border by itself. `SyncBannerUiTest.contract` needs a line for each new kind, and `actionNeededBorder` then measures it.
- A button on any other `errorContainer` ground must pass `borderColor = onErrorContainer`. Today only the banners use that ground.
- `LibraryEngine.transcriptOf` has no `else`: a new `TranscriptState` does not compile until it has a chip.

## Not verified

- CI has not judged this code. Its Linux fonts are wider than this Mac's.
- Nothing ran on the Fold or in the packaged Mac app. Font scales above 1.0 were not rendered for the new group.
- The active-filter chips ("Transcript failed ×") keep Material's faint outline (`outlineVariant`, 1.46:1 light, 1.99:1 dark). Their words and × carry the meaning; S-3 does not name them, so they are not touched.

## Self-Check: PASSED

The eleven changed files and the four commits are on the branch, and the working tree was clean after the planted faults were taken out.
