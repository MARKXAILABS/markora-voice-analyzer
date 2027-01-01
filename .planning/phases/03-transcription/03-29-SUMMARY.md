---
phase: 03-transcription
plan: 29
subsystem: ui
status: complete
tags: [transcript-state, badge, glyphs, accessibility, compose]
requires:
  - phase: 03-transcription
    provides: "03-09: TranscriptState, transcriptStateWord, transcriptPct, RecordingRowModel.transcriptState (null = no badge)"
provides:
  - "TranscriptStateBadge: seven shapes and seven words, in the library row and in the detail"
  - "StateBadge in AppTheme.kt: the one component both badges draw through (S-1), found in tests by STATE_BADGE_TAG"
  - "Ten glyphs in Glyphs.kt, also Edit, KeyboardArrowUp and KeyboardArrowDown for 03-36 and 03-21"
  - "RenderBackstopTest.renderAt takes widths, font scale and theme; textsWhole and badgeWhole check a frame for cut or touching text"
affects: [03-21, 03-30, 03-32, 03-36]
estimate:
  tokens: 80000
actuals:
  tokens: 12428
  tasks: 1
  commits: 2
plan_head_before: 395a321df0bd8ad3634f8e5f6800ad18abef6a17
tech-stack:
  added: []
  patterns:
    - "A line of facts that may wrap is a FlowRow of parts, each a glyph with its word, so a break falls between two facts"
key-files:
  created:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/TranscriptStateBadge.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/StateChannelCensusTest.kt
  modified:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/AppTheme.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/Glyphs.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/VaultStateBadge.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/RecordingRow.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/detail/RecordingDetail.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/AppThemeTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/LibraryUiTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/RenderBackstopTest.kt
    - THIRD_PARTY.md
key-decisions:
  - "Overlap is what both glyphs cover of all that either covers, taken by area and by pixels covered at least half; the worse of the two counts"
  - "Time, duration, source and 'Removed from Plaud' are separate parts of the row's meta line, so no fact is broken in two at a normal size"
requirements-completed: [UI-03]
coverage:
  - id: D1
    description: "17 states over both badges have 17 words and 17 shapes, and still read without colour"
    requirement: "UI-03"
    verification:
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/StateChannelCensusTest.kt#seventeenWordsSeventeenPaths"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/StateChannelCensusTest.kt#overlapUnderHalfAt16px"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/StateChannelCensusTest.kt#greyscaleStillReads"
        status: pass
    human_judgment: false
  - id: D2
    description: "The row and the detail show the transcript state under Safe through one component; Safe neither moves nor changes; no state, no badge"
    requirement: "UI-03"
    verification:
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/StateChannelCensusTest.kt#badgePlaces"
        status: pass
    human_judgment: false
  - id: D3
    description: "Nothing is cut in the row at 360 dp or in the detail at 280 and 312 dp, at font scale 1.0 and 1.3"
    requirement: "UI-03"
    verification:
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/RenderBackstopTest.kt#rowAt360"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/RenderBackstopTest.kt#detailAt280And312"
        status: pass
    human_judgment: false
  - id: D4
    description: "A progress bar only for a transcription of several parts"
    requirement: "UI-03"
    verification:
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/LibraryUiTest.kt#barOnlyForSeveralParts"
        status: pass
    human_judgment: false
duration: 9 min from the first edit to the last gate; the reading before it is not in this number
completed: 2026-12-30
---

# Phase 3 Plan 29: The transcript state beside Safe Summary

**Every library row and the detail now show what the transcript is doing under "Safe", by its own shape and its own word, drawn through one shared badge.**

The one task is done. **Open, and the orchestrator's:** push, pull request, CI. No money was spent.

## Commits

| Commit | What |
|---|---|
| `82dcc0f` | test: the census over both badges, the row at 360 dp, the detail at 280 and 312 dp, the bar |
| `4280727` | feat: `StateBadge`, `TranscriptStateBadge`, ten glyphs with their credit, row and detail |

The `test` commit compiles only together with the `feat` commit after it.

## Gates

| Check | Exit |
|---|---|
| `<automated>` block of Task 1, verbatim: `StateChannelCensusTest` (4), `RenderBackstopTest` (11), `LibraryUiTest` (18), `VaultStateBadgeUiTest` (5), `AppThemeTest` (7); 49 glyphs, 49 credited | 0 |
| The plan's consumers: `LibraryScreenUiTest` (18), `LibraryListRoomUiTest` (4), `RecordingDetailUiTest` (14), `AdaptiveShellUiTest` (17), `SettingsUiTest` (17), `FolderNamesUiTest` (4), `SyncBannerUiTest` (13) | 0 |
| Same run, not asked for: `TranscriptTapUiTest` (4), `PlayerBarUiTest` (8), `LibraryControllerTest` (11), `TranscriptStateTest` (3), `AppGraphE2ETest` (29), `ToStringPrivacyTest` (3) | 0 |
| `:desktopApp:compileKotlinJvm :shared:compileAndroidMain` | 0 |
| no-delete, schema-freeze, licence-header and app-name scans; `tools/privacy-files.sh` | 0 |

- The block ran in full on this source before the commits. After them it ran again; Gradle then took the results of the same inputs from its cache.
- **CI only:** `ConfirmDialogFocusTest` (a consumer named by the plan; it takes focus) and the whole suites.

## Measured

| Claim | Measured |
|---|---|
| Overlap at 16 px, 91 pairs, limit 0.50 | worst 0.455 (Transcribing / Transcript failed), then 0.449 (Safe / Transcript queued). No symbol had to be replaced |
| In greyscale, light and dark, on the row's ground | every glyph at least 3:1, every word at least 4.5:1, every pair with a transcript glyph still under 0.50 |
| Places drawn through `StateBadge` | 4 in one row and one detail; 2 when there is no transcript state |
| "Safe" with and without a transcript badge | same place, same pixels |
| Row at 360 dp | 48 frames: 2 scales, 2 themes, 3 titles, 4 states of the row. No text cut, none touches another |

- **How the overlap depends on the measure.** If a pixel counts as covered from 10% on, the soft edges count in full, and four pairs or more pass 0.50 (worst 0.60, Safe / Transcript queued). The UI-SPEC's own prior (0.46 for that pair) matches the measure by area, so that one is used, with the half-covered count beside it.
- At font scale 1.3 the row's meta line takes three lines beside "Transcript on hold" (four parts: five lines with "Removed from Plaud"). At 1.0 it takes two, or three with "Removed from Plaud".
- The pictures are in `shared/build/renders`, not in a commit. I looked at 12 of the row's and one of the detail's.

## Red runs

- Before the source: 8 cases red (the seven new ones and the glyph count) against a stub that compiles, each on its own assertion.
- After it, five faults planted together and taken out: a meta line that cannot wrap, a looping bar for one part, the badge on the line of the date, a faint tint, a shape used twice. All seven new cases went red, each on its own fault.
- `check tdd-red-evidence`: MEASUREMENT UNAVAILABLE: it reads TAP output, Gradle writes JUnit XML.

## Acceptance

| Criterion | Status |
|---|---|
| `VaultStateBadgeUiTest` passes unchanged | Met: the file is the same, 5 of 5 |
| `THIRD_PARTY.md` names as many glyphs as `Glyphs.kt` holds | Met: 49 and 49 |
| Neither `FontWeight` nor colour alone separates two transcript states | Met: no weight in the badge; words and shapes all differ |
| No library row offers an act that spends money | Met: the row's one button is still the download's; read in the source |

All ten glyphs were fetched at the commit named in `Glyphs.kt` and compared with the source by script: identical.

## Changed lines in older tests

- `AppThemeTest.everyGlyphHasItsOwnPathData`: at least 39 glyphs became at least 49, because the plan orders ten more. Stricter, not looser.
- `RenderBackstopTest.renderAt`: three new parameters. Their defaults are what it did before.

## Deviations from Plan

- **Time and duration are two parts of the meta line, not one text.** Seen in the first pictures: at 1.3 the line broke inside "1 h 05 min".
- **"Removed from Plaud" is no longer shortened with an ellipsis**; it goes on a line of its own. The old cut contradicted "no word is dropped or cut".
- **No STATE.md, ROADMAP.md or REQUIREMENTS.md update:** they belong to the orchestrator.

## What later plans must know

- **The detail can say a state twice:** the badge, and the headline of the card below it ("Not transcribed", "Transcribing", "No speech found"). A test that gives its row a `transcriptState` must search within `STATE_BADGE_TAG` or the card.
- **03-36, 03-21:** `Glyphs.Edit`, `Glyphs.KeyboardArrowUp` and `Glyphs.KeyboardArrowDown` are there. `Glyphs.kt` need not change again, and the gate counts exactly 49.
- **03-30:** the filter is not built here; UI-03 is finished only with it, though it stands in `requirements-completed` as the template asks.
- The gap that 03-09 reported (an older run at work behind a newer job that stopped) is not touched here: it is in the query, outside this plan's files.

## Not verified

- CI has not judged this code. Its Linux fonts are wider than this Mac's; by my estimate everything still fits.
- Nothing ran on the Fold or in the packaged Mac app. Font scale 2.0 was not rendered. No person has said yet that a glance is enough.
- The row with "Download audio again" and a transcript badge at font scale 1.3 was not rendered.

## Self-Check: PASSED

The two new files exist, both commits are on the branch, and the working tree is clean after the planted faults were taken out.
