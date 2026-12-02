---
phase: 01-proof-gates-and-scaffold
plan: 05
subsystem: operator-inputs
status: complete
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
  completed: 2026-12-02
plan_head_before: 1190f0c280bc9070cf53641cf346e594776454e8
actuals:
  tokens: 1500
  tasks: 2
  commits: 1
---

# Phase 1 Plan 05: Operator preflight Summary (complete: Task 2 operator inputs closed 2026-12-02)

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

## Task 2 closed (2026-12-02)

The operator stored both keys through `security`'s own prompt, under the D-36 names `markora-deepgram` and `markora-anthropic`. The Anthropic key is in workspace `markora-phase1` with a $5 limit, as the operator was told to set it up.

Verification, run by Claude on main @ 25f1ec8:
```
$ scripts/operator-preflight.sh --only deepgram-key,anthropic-key
READY deepgram-key Keychain item markora-deepgram present (value not read)
READY anthropic-key Keychain item markora-anthropic present (value not read)
```

Incident, contained before any use: the operator's first entry under `markora-deepgram` was their macOS login password instead of the API key. No script had read the item and nothing was sent anywhere. The operator deleted it (`security delete-generic-password`), and preflight showed MISSING before the real key was stored. To stop a repeat from reaching Deepgram, Claude ran a one-off format check outside preflight. It read each value inside a pipe and printed only `SHAPE OK` (Deepgram: 40 lowercase hex; Anthropic: `sk-ant-` prefix); no value was printed or written. Both keys returned SHAPE OK. Preflight itself still never uses `-w` (T-05-01).

Still open from the instruction list, owned by later plans: Plaud test recording and the probe run (01-09), Fold8 USB debugging (01-13), and the optional keyterms.txt (not provided; C5 stays off).

## Checkpoint (Task 2, as originally written; names before D-36)

Operator must: store `holo-deepgram` and `holo-anthropic` in the Keychain via `security`'s own prompt (Anthropic key in a $5-limit workspace); optionally write `~/HoloGolden/keyterms.txt`; Plaud app signed in plus one test recording with two highlight presses; Fold8 USB debugging on. Resume when `scripts/operator-preflight.sh --only deepgram-key,anthropic-key` prints two READY rows.

## Known Stubs

None.

## Self-Check: PASSED

- FOUND: scripts/operator-preflight.sh (mode 755)
- FOUND: ad678a8
