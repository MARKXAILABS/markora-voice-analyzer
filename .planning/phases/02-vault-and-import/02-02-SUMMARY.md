---
phase: 02-vault-and-import
plan: 02
subsystem: ui
tags: [compose-multiplatform, material3, theme, material-symbols, vault-state, accessibility]

requires:
  - phase: 02-vault-and-import (02-01)
    provides: "C-05 job state/phase/errorKind names and the audio_blob.decodeStatus values the derivation reads"
provides:
  - "vault/VaultState (10 values) + deriveVaultState(...) with the UI-SPEC precedence (C-04)"
  - "ui/AppTheme: LightColors, DarkColors, AppTypography (4 sizes / 2 weights), TabularNumbers, Space, 48 dp collar"
  - "ui/QuietButton, ui/QuietTextButton (onSurface ink, error when destructive, 1 dp outline border)"
  - "ui/Modifier.activeLanguage(interactionSource, shape), ui/Modifier.selectedRail()"
  - "ui/Glyphs object: 39 Material Symbols Rounded ImageVectors (e.g. Glyphs.VerifiedUser, Glyphs.LibraryMusicFilled)"
  - "ui/VaultStateBadge(state, progressPct), vaultStateWord(state, progressPct), VaultState.glyph"
  - "THIRD_PARTY.md: Material Symbols row + Phase-2 dependency licence list"
affects: [02-05 player bar, 02-07 settings, 02-08 shell/library, 02-10 sync strip, 02-13 calendar/filters, 02-20 App/AppTheme wiring]

actuals:
  tokens: 14800
  tasks: 2
  commits: 2
plan_head_before: 05b15ef29ef19e37bc829d5261722526e33db841

tech-stack:
  added: []
  patterns:
    - "Glyphs are verbatim Symbols path strings built with addPathNodes inside a translationY=960 group (viewBox 0 -960 960 960)"
    - "Badges and states: glyph + word, word mirrored into merged semantics contentDescription; tests assert text, never colour"
    - "Rendered ink checked through SemanticsActions.GetTextLayoutResult (layoutInput.style.color), boundaries through captureToImage pixels"

key-files:
  created:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/vault/VaultState.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/AppTheme.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/Glyphs.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/VaultStateBadge.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/vault/VaultStateTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/VaultStateBadgeUiTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/AppThemeTest.kt
  modified:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ConsentScreen.kt
    - THIRD_PARTY.md

key-decisions:
  - "deriveVaultState: RUNNING with phase RESOLVING/DOWNLOADING/unset = Downloading; VERIFYING or COMMITTING = Verifying; DONE or unknown job state = no job"
  - "activeLanguage draws only the boundary (1 dp outline hover, 2 dp primary focus); the wash is the M3 indication on the same interactionSource, so no double wash"
  - "QuietButton border set explicitly to 1 dp outline (M3 1.13 default outlined border is not guaranteed to be the outline role)"
  - "Material Symbols pinned to google/material-design-icons commit 10ecc14790612ca8fd164e3f4ffe9c16fc50d5b7; every UI-SPEC Symbols name existed, so the Glyph Table is unchanged"

patterns-established:
  - "One theme file (ui/AppTheme.kt) owns colours, type, spacing, quiet buttons and state modifiers; screens never use bare TextButton/OutlinedButton"
  - "Theme paths follow the plan (ui/AppTheme.kt, ui/Glyphs.kt), not UI-SPEC's ui/theme/ (later plans cite ui/AppTheme.kt 11 times)"

requirements-completed: [UI-02]

coverage:
  - id: D1
    description: "deriveVaultState applies the UI-SPEC precedence across all 10 states"
    requirement: UI-02
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/vault/VaultStateTest.kt (14 cases)"
        status: pass
    human_judgment: false
  - id: D2
    description: "Every vault state renders glyph + its UI-SPEC word (semantics text) in light and dark; 10 distinct silhouettes"
    requirement: UI-02
    verification:
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/VaultStateBadgeUiTest.kt (5 tests)"
        status: pass
    human_judgment: false
  - id: D3
    description: "Contrast floors (4.5:1 read text, 3:1 glyph tints/boundaries) from tokens in both themes; 4 sizes / 2 weights over 15 slots; 39 pairwise-distinct glyphs; quiet-button ink; focus ring and selected rail rendered"
    requirement: UI-02
    verification:
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/AppThemeTest.kt (7 tests)"
        status: pass
    human_judgment: false
  - id: D4
    description: "Consent span weight Bold -> SemiBold with wording unchanged"
    verification:
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ConsentScreenTest.kt (2 tests, unchanged)"
        status: pass
    human_judgment: false
  - id: D5
    description: "Looks right on the real screens (composited-pixel contrast at 400x880 / 880x900 / 1280x800, light recession)"
    verification: []
    human_judgment: true
    rationale: "No screen consumes the theme yet (App.kt moves to AppTheme in 02-20; screens arrive in 02-05..02-13). Those plans own the rendered-screen captures; operator 'looks worse' outranks a passing number."

duration: ~20min
completed: 2026-12-05
status: complete
---

# Phase 2 Plan 02: Shared Visual Language Summary

**One AppTheme (neutral light/dark tokens, 16/14/12/22 sp at 400/600), 39 verbatim Material Symbols Rounded vectors, onSurface-ink quiet buttons, ACTIVE/SELECTED modifiers, and a vault-state badge that always shows glyph + word from the derived state.**

## Performance

- **Duration:** about 20 min (first verify run 2026-12-05T15:08:32Z, end 2026-12-05T15:12:37Z plus reading time before)
- **Tasks:** 2/2
- **Files:** 7 created, 2 modified

## Accomplishments

- `deriveVaultState` follows Damaged → Missing → Needs attention → Paused → Downloading → Verifying → Waiting for Plaud → Waiting → Can't play here → Safe; 14 precedence tests.
- `VaultStateBadge`: 16 dp glyph, 4 dp gap, 14 sp word; Safe uses the quietest ink and every other state full ink; hue only tints the glyph. The word is also the merged node's content description.
- `AppTheme` with the UI-SPEC colour table, all 15 M3 type slots mapped to four sizes and two weights, `Space`, `TabularNumbers`, and an explicit 48 dp minimum interactive size.
- `QuietButton`/`QuietTextButton`, `Modifier.activeLanguage`, `Modifier.selectedRail`.
- `Glyphs.kt`: 39 vectors, each with a comment naming its source SVG at the pinned commit.
- `THIRD_PARTY.md`: Material Symbols row (commit, Apache-2.0); a Phase-2 dependency list with every licence read from the POMs on 2026-12-05, including slf4j-api 2.0.20 (MIT, from the parent `slf4j-bom` POM) as 02-01 asked.

## Task Commits

1. **Task 1 (tracer): derived vault state to glyph + word badge** - `2099877` (feat)
2. **Task 2: full glyph table, quiet buttons, state languages, contrast proof** - `b620a8b` (feat)

## Verification (re-run this session)

| Gate | Command | Result |
|---|---|---|
| Task 1 verify (verbatim) | `scripts/gw :shared:jvmTest --tests '*VaultStateTest*' --tests '*VaultStateBadgeUiTest*'` + XML checks | PASS: VaultStateTest 14/14, VaultStateBadgeUiTest 5/5, ≥ 9 cases |
| Tracer feedback gate | Task 1 verify re-run (auto mode, automated-only verify) | PASS, then expanded |
| Task 2 verify (verbatim) | `scripts/gw :shared:jvmTest --tests '*AppThemeTest*' --tests '*ConsentScreenTest*'` + Bold grep + THIRD_PARTY greps + glyph count + licence scan | PASS: AppThemeTest 7/7, ConsentScreenTest 2/2, glyphs=39, `LICENCE-HEADER-SCAN: clean` |
| Plan verification | `scripts/gw check :androidApp:assembleDebug` | BUILD SUCCESSFUL. shared jvmTest 44 tests, 0 failures (incl. TrigramJvmTest 9, TracerE2ETest 3, MigrationTest 1); desktopApp jvmTest 30, 0 failures; Licensee both apps; assembleDebug |
| Button census (UI-SPEC) | `grep -rnE '\b(TextButton\|OutlinedButton)\(' shared/src/commonMain shared/src/jvmCommonMain desktopApp/src androidApp/src` excluding AppTheme.kt | 0 hits |
| Privacy | `scripts/privacy-scan.sh` | `hits=0` |
| CI (`ci.yml`) | runs on PR / push to main only | **pending CI** (no PR exists yet) |

## Decisions Made

See `key-decisions` in the frontmatter. The two that later plans should know about:
- `activeLanguage` adds only the boundary. The hover/focus wash comes from the M3 ripple on the same `interactionSource`, which every M3 clickable already draws. Adding a second wash would double it.
- `deriveVaultState` treats `COMMITTING` as Verifying and `RESOLVING` as Downloading, because neither phase is safe yet.

## Deviations from Plan

None. The plan was executed as written. Notes:
- The plan's file paths `ui/AppTheme.kt` and `ui/Glyphs.kt` were used, not UI-SPEC's `ui/theme/`. Every later plan cites the `ui/` paths.
- `TabularNumbers` is a style fragment (`fontFeatureSettings = "tnum"` only), meant to be merged onto a role (`typography.bodyMedium.merge(TabularNumbers)`). Passing it alone as `style` would lose the role's size.
- The UI-SPEC Glyph Table is unchanged: every Symbols name existed at the pinned commit.

**Total deviations:** 0 auto-fixed.

## Issues Encountered

- The first focus-ring test called `FocusRequester.requestFocus()` from a `LaunchedEffect`, and the node never took focus in the desktop test window. The pixel at the edge was the surface colour. The test now uses ui-test's `requestFocus()` action on the node and passes. This was a test-harness issue, not a source bug: the assertion is unchanged.

## Known Stubs

None. The Glyphs.kt KDoc calls the built-in `Color.Black` fill a "placeholder" because callers tint every glyph through `Icon(tint = …)`. That is intended, not a stub.

## User Setup Required

None.

## Next Phase Readiness

- W2/W3 plans can import `com.markxailabs.markora.ui.{AppTheme, QuietButton, QuietTextButton, Glyphs, VaultStateBadge, vaultStateWord, Space, TabularNumbers}` and `com.markxailabs.markora.vault.{VaultState, deriveVaultState}`.
- `App.kt` still uses a bare `MaterialTheme`. Switching it to `AppTheme` belongs to 02-20 (C-13).
- The UI-SPEC rendered-screen captures (three sizes, both themes, light recession) need real screens, so they belong to the screen plans.

## Self-Check: PASSED

- All 7 created files exist on disk.
- Commits `2099877` and `b620a8b` are on `gsd/phase-02-vault-and-import`. Ledger count from `05b15ef`: 2.
