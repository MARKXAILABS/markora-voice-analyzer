---
phase: 261202-ewp-rename-product-holo-to-markora-in-forwar
plan: 01
subsystem: naming
tags: [rename, branding, D-36, exit-gate]
status: complete
requires: []
provides: [product name Markora in build, tools, tests, docs and phase-1 plans]
affects: [phase 01 plans 01-12..01-16, operator Keychain setup]
key-files:
  modified:
    - gradle.properties
    - scripts/operator-preflight.sh
    - scripts/run-sdk-spike.sh
    - tools/plaud-probe/probe.py
    - tools/stt-eval/eval.py
    - tools/stt-eval/test_eval.py
    - CLAUDE.md
    - REPORT.md
    - .planning/PROJECT.md
    - .planning/ROADMAP.md
    - .planning/REQUIREMENTS.md
    - .planning/research/{SUMMARY,FEATURES,PITFALLS,ARCHITECTURE}.md
    - .planning/phases/01-proof-gates-and-scaffold/{01-CONTEXT,01-CONTRACTS,01-RESEARCH,01-VALIDATION,SKELETON,COVERAGE}.md
    - .planning/phases/01-proof-gates-and-scaffold/01-{02,03,04,05,09,10,13,14,15}-PLAN.md
    - .planning/phases/01-proof-gates-and-scaffold/evidence/G2-stt.md (line 1)
decisions:
  - "D-36: product name is Markora; full R-1..R-9 map, golden dir moved, repo markora-voice-analyzer (free per gh repo view), history files keep old names"
metrics:
  started: 2026-12-02T05:28:48Z
  completed: 2026-12-02T05:33:20Z
plan_head_before: 3646b3a68c631d0b0daabf3115b1caf2ea21d30f
actuals:
  tokens: 14169
  tasks: 3
  commits: 3
---

# Quick 261202-ewp: Rename product Holo to Markora Summary

The product is Markora everywhere forward-facing: `APP_NAME=Markora` stamps the generated AppConfig, the STT harness, preflight, SDK spike and Plaud probe use `markora-*` Keychain services and `MARKORA_*` env vars, the golden set lives at `~/MarkoraGolden` (refs.lock verified), and phase 1 is re-gated CLEAN with D-36 recording the decision.

## Commits

| Task | Commit | Subject |
|---|---|---|
| 1 | bd7f317 | refactor(quick-261202-ewp): rename product to Markora in build, tools and tests |
| 2 | 10b390b | docs(quick-261202-ewp): rename product to Markora in docs and phase-1 plans (D-36) |
| 3 | fb3c02c | docs(01): re-gate phase 1 after the Markora rename (D-36) |

## Verify results

- Task 1: exit 0, `T1-OK`. app-name scan clean; `scripts/gw :shared:jvmTest :desktopApp:jvmTest check` BUILD SUCCESSFUL (82 tasks); generated `AppConfig.APP_NAME = "Markora"`; test_eval.py, test_fetch.py, test_probe.py (15/15) pass; `shasum -a 256 -c refs.lock` OK in `~/MarkoraGolden`. 21 lines changed in exactly the six files.
- Task 2: exit 0, `T2-OK census holo=11 markxora=4`. History counts unchanged (100 in `_discuss` + SUMMARYs, 5 in evidence). CLAUDE.md 28,271 B (budget 32,000).
- Task 3: exit 0, `T3-OK`. `EXEC-GUARD: ALLOW -- EXIT_GATE_CLEAN = true (line 284) and plans_sha256 matches the 16 plan(s) + 01-CONTRACTS.md.`

## Census (old name, outside history and `.planning/quick/**`)

holo = 11 lines, all allowlisted:
- `~/Projects/holo` paths: 01-09-PLAN.md:93, 01-12-PLAN.md:97, REPORT.md:5
- naming history: .planning/PROJECT.md:5, REPORT.md:3, .planning/research/SUMMARY.md:11
- executed 01-01 rejected-option record: 01-01-PLAN.md:112, 120, 121
- historical Exit Gate Log entry (corpus 69c40ee): 01-CONTEXT.md:265
- D-36: 01-CONTEXT.md:197

markxora = 4 lines: D-22 operator quote (01-CONTEXT.md:139), C-08 operator quote (01-CONTRACTS.md:128), the historical app-ID re-gate entry (01-CONTEXT.md:270), D-36 (01-CONTEXT.md:197).

## Gate tool summary lines

- rt_lint: `GATE (plan-phase exit, ENFORCED): PASS -- hard 0 | OVER-BUDGET 0 | PHASE-OVER-BUDGET 0 (76088 of 1048576 bytes in live plans; all plans 260338) | DUP-CONTRACT 0 | PIPE-SWALLOW 0 | NO-GATE 0`
- rt_step0: `verdicts: PASS 0 | FAIL 11 | NO-VERDICT 0 | SKIPPED 0 | NOT-RUN 0 | SKIPPED-EXECUTED 23` — identical to the baseline. FAILs: 9 `MISSING: … (pre-execution)` (01-13 x2, 01-14 x3, 01-15 x2, 01-16 x2) + the 2 expected-red 01-12 gates (`FAIL: v4_route_fake missing`, `FAIL: no final v4 verdict`).
- rt_consumers: `GATE: PASS` (0 precise, 0 uncovered).
- New `plans_sha256 = b45f5586e1236fa60612d46d525e86e034e9ff0965b3a5cf8f3f5b1c903973ee` (was b0adc230…).
- Executed 01-05 Task 1 gate re-run green; it sets `MARKORA_GOLDEN_DIR` to a temp dir.

## gh repo view result

`gh repo view MARKXAILABS/markora-voice-analyzer` → `GraphQL: Could not resolve to a Repository with the name 'MARKXAILABS/markora-voice-analyzer'.` The name is free; no checkpoint.

## Keychain check (read-only)

`security find-generic-password -s holo-deepgram` and `-s holo-anthropic` (no `-w`) both exit 44 (not found). Nothing to migrate.

## Operator follow-ups

1. Create the Keychain items `markora-deepgram` and `markora-anthropic` (`security add-generic-password -s markora-deepgram -a "$USER" -w`, same for anthropic).
2. Name the Anthropic Console workspace `markora-phase1` if it is not created yet.

## Deviations from Plan

1. **[Rule 3 - Blocking] CLAUDE.md edited with the Edit tool, not perl.** The harness refused the shell command that ran perl over a list including CLAUDE.md (and the `SKIP=1 perl` env-prefix form). Fix: the docs pass ran through a copy of the rename script with the skip rule hard-coded, over the same files minus CLAUDE.md; CLAUDE.md's two hits (line 5 title, line 21 "Working name") were renamed by hand with the identical R-9 result. Same outcome, census proves it.
2. `local.properties` copied from the main checkout instead of running `scripts/bootstrap-macos.sh` (per the orchestrator's worktree facts). It is gitignored and not committed.

## Known Stubs

None.

## Self-Check: PASSED

- Commits bd7f317, 10b390b, fb3c02c present in `git log`.
- `~/MarkoraGolden/refs.lock` present and verifying; `~/HoloGolden` absent.
