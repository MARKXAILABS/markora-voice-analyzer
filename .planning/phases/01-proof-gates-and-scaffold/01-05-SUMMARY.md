---
phase: 01-proof-gates-and-scaffold
plan: 05
subsystem: operator-inputs
status: partial
tags: [preflight, keychain, golden-set, adb]
requires: [01-01]
provides:
  - scripts/operator-preflight.sh (C-07 readiness check, never reads a secret)
affects: [01-09, 01-10, 01-13]
tech-stack:
  added: []
  patterns: [golden.json parsed by `python3 -I -c` from a path argument; Fraction duration compare; Keychain presence-only check]
key-files:
  created:
    - scripts/operator-preflight.sh
  modified: []
decisions:
  - "Clip and long-file paths in golden.json must resolve inside the golden dir (realpath containment); anything else is a MISSING row (T-05-02)"
  - "Unknown --only names exit 2 before any row is printed"
metrics:
  duration: ~15 min
  completed: null
plan_head_before: 1190f0c280bc9070cf53641cf346e594776454e8
actuals:
  tokens: 1500
  tasks: 1
  commits: 1
---

# Phase 1 Plan 05: Operator preflight Summary (PARTIAL: stopped at the Task 2 human-action checkpoint)

`scripts/operator-preflight.sh` checks every Phase 1 operator input (two Keychain keys, golden dir, long file, Fold over adb) and prints one READY/MISSING row per input with the fix command. It never reads a key value.

## Tasks

| Task | Name | Status | Commit |
|---|---|---|---|
| 1 | Preflight script proven on synthetic golden dirs (tracer) | done | ad678a8 |
| 2 | Operator inputs, all in one message (checkpoint:human-action, gate=blocking) | AWAITING OPERATOR | none |

## Verification (run in this session)

- Task 1 `<automated>` gate, verbatim: **exit 0**. Rows seen: `READY golden 3 clips … DECISION-STRENGTH WEAKER` (240/240/360 s); `long` at 240 s and 3539.9 s MISSING; 3540.0 s READY; a 360.1 s clip MISSING with `clip c` named; empty dir MISSING naming `fetch_public.py`; no `find-generic-password … -w` in the script.
- Tracer feedback gate (auto mode): gate re-run end-to-end, exit 0.
- Extra checks beyond the gate (must_haves): a 239.9 s clip prints `clip a: 239.9 s outside [240, 360] s`; a `../../etc/passwd` clip path is refused as outside the golden dir; malformed golden.json gives MISSING for both rows; `--only bogus` exits 2. Exit 0.
- Read-only preflight on this Mac, all inputs (2026-12-02): exit 1, every row MISSING: `deepgram-key`, `anthropic-key` (Keychain items absent), `golden`, `long` (`~/HoloGolden/golden.json` absent; built by fetch_public.py in 01-10, not an operator input), `fold` (0 authorised adb devices).

## Deviations from Plan

**1. [Rule 2 - Security] Golden-dir path containment** — Found during Task 1. golden.json is fetch-written from downloaded data; a `file` like `../../x` would have been ffprobed outside the dir. Fix: realpath must sit under the golden dir, else a MISSING row. Files: scripts/operator-preflight.sh. Commit: ad678a8.

## Checkpoint (Task 2, open)

Operator must: store `holo-deepgram` and `holo-anthropic` in the Keychain via `security`'s own prompt (Anthropic key in a $5-limit workspace); optionally write `~/HoloGolden/keyterms.txt`; Plaud app signed in plus one test recording with two highlight presses; Fold8 USB debugging on. Resume when `scripts/operator-preflight.sh --only deepgram-key,anthropic-key` prints two READY rows.

## Known Stubs

None.

## Self-Check: PASSED

- FOUND: scripts/operator-preflight.sh (mode 755)
- FOUND: ad678a8
