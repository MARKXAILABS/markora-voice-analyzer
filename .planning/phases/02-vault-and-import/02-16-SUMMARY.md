---
phase: 02-vault-and-import
plan: 16
subsystem: Plaud client / SC-1 evidence
status: complete
tags: [plaud, probe-retired, sc-1, same-session, evidence, ci]
requires:
  - phase: 02-vault-and-import
    provides: "02-11 Mac run and 02-12 Fold run (SC-1 FACT lines on both devices)"
provides:
  - "One Plaud client: the Kotlin one. tools/plaud-probe and its CI step are gone"
  - "SC-1 same-session totals on both devices, verdict GO, in raw/sc1-mac.md and raw/sc1-fold.md"
affects: [02-18, 02-19]
tech-stack:
  added: []
  patterns: ["same-session device logs under ~/Markora-private/phase2, never $TMPDIR"]
key-files:
  created:
    - .planning/phases/02-vault-and-import/02-16-SUMMARY.md
  modified:
    - .github/workflows/ci.yml
    - .planning/phases/02-vault-and-import/evidence/raw/sc1-mac.md
    - .planning/phases/02-vault-and-import/evidence/raw/sc1-fold.md
  deleted:
    - tools/plaud-probe/probe.py
    - tools/plaud-probe/test_probe.py
key-decisions:
  - "Both device logs live under ~/Markora-private/phase2 (the operator's Terminal and the agent shell have different TMPDIRs)"
  - "The agent launched the packaged Mac app with stderr to the log; the operator did the account and sync steps"
requirements-completed: [SYNC-01]
duration: one operator session (2026-12-23)
completed: 2026-12-23
---

# 02-16 SUMMARY: Python probe retired; SC-1 totals equal on both devices

The Python Plaud probe and its CI self-test are removed. In one session on 2026-12-23 the packaged Mac app and the Fold app each listed 21 recordings, and the operator read 21 in the Plaud app. There is no gap to explain. Both task gates, run verbatim, exit 0, and CI is green on a head containing both commits.

`requirements-completed` lists what this plan demonstrated. REQUIREMENTS.md stays Pending until the phase verifier passes.

## Task commits

| Task | Commit | What |
|---|---|---|
| 1 (tracer) | `74e1576` | `git rm -r tools/plaud-probe` (1,351 lines) and the two-line "plaud-probe self-test" step removed from `ci.yml`; no other CI line changed |
| 2 (evidence) | `1df6b68` | `SC-1 same-session Mac`, `SC-1 same-session Fold`, `O-2 attested`; line 1 of both files set to `VERDICT: GO — both devices list 21; gap none` |

## Evidence

| Claim | Result | File |
|---|---|---|
| SC-1 same-session Mac | `FACT O-2 list_total: 21`, exit 0 | raw/sc1-mac.md |
| SC-1 same-session Fold | `FACT O-2 list_total: 21`, exit 0 | raw/sc1-fold.md |
| O-2 attested | `app_total: 21 (ATTESTED)`; `gap_explained: no — no gap`; O-3 `MEASUREMENT UNAVAILABLE — not built (D-05)` | raw/sc1-mac.md |

## Gates

- Task 1 `<verify>`, extracted verbatim: exit 0 (run before the commit and again after Task 2).
- Task 2 `<verify>`, extracted verbatim: exit 0, `PRIVACY-SCAN hits=0 revs=362`.
- CI: run 51286793357 on head `1df6b68`, conclusion success; jobs `secrets`, `build`, `desktop-macos` all success. This is the phase PR (#3) lane on a head containing `74e1576`, which the hub rule for `ci.yml` requires.

## Deviations

1. **[Rule 1] Log paths.** Both logs are under `~/Markora-private/phase2/` (`markora-mac-sc1.log`, `markora-fold-sc1.log`), not `$TMPDIR`, as planned in `02-16-PARTIAL.md`.
2. **[Rule 1] Fold log freshness.** `adb logcat -c` ran before the session, so the Fold capture holds this session only.
3. **The agent launched the Mac app**, not the operator, with stderr redirected to the log. After the operator's Plaud reconnect a second, unlogged copy of the app was running (parent launchd, stderr `/dev/null`); the agent quit it through AppleScript and relaunched it with the log appended. The sign-in survived the relaunch, and the same-session totals come from the logged copy.
4. **The Mac app was rebuilt at the current head** with `-Pcompose.desktop.packaging.checkJdkVendor=false`, the Homebrew-JDK flag already recorded as WINDOWS #45. Without the flag `:desktopApp:checkRuntime` fails on this Mac.
5. **The first Fold capture was empty.** The operator's first "done" came before the Fold had synced; the block was captured after the second reply.

## Observed, not diagnosed

- The Mac's Plaud grant from 2026-12-07 also read `NEEDS_RECONNECT` on 2026-12-23, as the Fold's did (02-12 SUMMARY). During the reconnect the Mac logged `plaud.auth revoke=500` before `register=201`. Two devices idle for about 15 days both lost their grant, which points at a server-side lifetime for an unused refresh token. Not established; worth a WINDOWS entry and a check in Phase 3.

## Next

02-18 Task 2 (device proofs SC-2 to SC-5) and Task 3 (review, phase PR, red proof), then 02-19.
