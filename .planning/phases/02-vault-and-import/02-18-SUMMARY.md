---
phase: 02-vault-and-import
plan: 18
subsystem: phase evidence roll-up, review, red proof
status: complete
tags: [evidence, review, red-proof, ci, fold, render-backstop]
requires:
  - phase: 02-vault-and-import
    provides: "02-11, 02-12, 02-16 device runs and every earlier plan's code"
provides:
  - "SC-1..SC-5 evidence, every raw file and the README at GO"
  - "02-REVIEW.md: 8 distinct critical and 62 warning findings fixed on the phase branch"
  - "Red proof: a planted delete fails CI at noDeleteScan alone"
affects: [02-19]
key-files:
  created:
    - .planning/phases/02-vault-and-import/02-REVIEW.md
    - .planning/phases/02-vault-and-import/02-18-SUMMARY.md
    - .planning/phases/02-vault-and-import/evidence/raw/sc2-import.md
    - .planning/phases/02-vault-and-import/evidence/raw/sc3-red-proof.md
    - .planning/phases/02-vault-and-import/evidence/raw/sc3-fold-kill.md
    - .planning/phases/02-vault-and-import/evidence/raw/ci-run.md
  modified:
    - .planning/phases/02-vault-and-import/evidence/README.md
    - .planning/phases/02-vault-and-import/02-VALIDATION.md
    - .planning/phases/02-vault-and-import/02-CONTEXT.md
    - .planning/phases/02-vault-and-import/02-CONTRACTS.md
    - .planning/phases/02-vault-and-import/02-UI-SPEC.md
    - scripts/no-delete-scan.sh
    - tools/secret-shape-count.sh
    - tools/evidence-block.sh
    - .github/workflows/ci.yml
key-decisions:
  - "Operator, 2026-12-24: every review warning is fixed before the phase closes (62 of 62)"
  - "D-07 amended: a verify-failed download is re-queued by sync only after 24 h"
  - "The File details dialog is registered in the dialog census (non-destructive)"
  - "Operator, 2026-12-28: build first, polish later; no further recordings are requested"
duration: 2026-12-23 to 2026-12-28
completed: 2026-12-28
---

# 02-18 SUMMARY: Phase 2 evidence at GO, review fixed, red proof recorded

Every success criterion of Phase 2 has tool-captured evidence at GO. A five-reviewer code review found 9 critical
(8 distinct), 62 warning and 32 info findings; the criticals and all 62 warnings are fixed on the phase branch, the
info findings are not. A draft PR with one planted `delete()` failed CI at exactly `Task :noDeleteScan FAILED` and was
closed unmerged.

## What was done

| Task | Result |
|---|---|
| 1 Render backstop | `RenderBackstopTest` green; 27 JVM captures reviewed |
| 2 Device roll-up | SC-2, SC-3 (Fold kill), SC-4 (Fold screens), SC-5 (both devices) recorded; gate exit 0 |
| 3 Review, PR, red proof | 02-REVIEW.md; about 100 `fix(02-18)` / `test(02-18)` commits; red proof PR 4; README GO; nyquist flag |

## Evidence

- `raw/ci-run.md`: green PR runs, the last one on the final head (recorded after this commit, committed by 02-19).
- `raw/sc3-red-proof.md`: `RUN failure … event=pull_request`, `JOB failure build`, one failed task `Task :noDeleteScan FAILED`.
- `raw/sc4-render.md`: `RENDER fold reviewed=6 clipped=0 truncated=0 (ATTESTED)`, re-reviewed on 2026-12-28 on the build of `7bfc89e`.
- `scripts/no-delete-scan.sh`: `no-delete: ok (11 allowed hits, 0 pending)`.

## Deviations

1. Device logs and screenshots live in `~/Markora-private/phase2/` (outside git; the repository is public), not `$TMPDIR`.
2. The review ran as five parallel reviewers by area and was merged by hand into one 02-REVIEW.md.
3. The Fold's cover screen was reached with `cmd device_state state 0` and reset afterwards; the operator folded it by hand only for the audio-continuity check.
4. In the kill test the download was started with a Sync-now tap.
5. The scan and evidence tools were hardened during the plan (review P4-CR-03, P4-CR-04, P4-WR-08) with self-tests that were red on the old scripts.
6. CI gained two checks: the exported schema must equal the committed one, and tracked fixtures must match `SHA256SUMS`. They have only been seen green.
7. Two real recordings were played aloud on the Fold by a mistaken tap during Task 2. Nothing was changed or deleted.
8. One CI run was cancelled at its 45-minute limit while GitHub's runner installed `ffmpeg`; the re-run reached the tests.
9. Two tests failed only on the Linux runner and were corrected in the tests: teardowns closed the database before a cancelled live query finished, and the snackbar line count at the new 360 dp case depends on the font (the spec's 400 dp assertion is unchanged).
10. Since 2026-12-24 local test runs are hidden (`-Dapple.awt.UIElement=true`) and the window, focus and real-audio tests run on CI only, at the operator's request.
11. UI-SPEC and CONTRACTS were amended where a fix changed the contract: Import is word-only on narrow panes; a stored, present file reads Safe first; Keystore failure classes (C-09).

## Not proven on a device

The review fixes are covered by JVM unit and end-to-end tests and by CI. These were not exercised on hardware:
the Mac player's close and end-of-file fixes on real audio; the Android worker under WorkManager's real limit;
headphone disconnect; Keystore failure classes; Drive disconnect offline and the picker timeout; consent gating on a
clean install; the keyboard shortcuts in a real Mac window. The packaged Mac app was not rebuilt at the final head.

## Known limits left as they are

- Preferences are written in place; a power cut mid-write can mix old and new lines (an atomic write needs a move, which the no-delete scan bans).
- A non-Ogg download with a multipart ETag restarts from zero instead of resuming.
- The sync strip's status text ellipsizes on both Fold screens ("Synced just …").
- 32 info-level findings are open, including P4-IN-06 (the disconnect flag is never written, so a different Plaud account is refused after a disconnect) and P4-IN-07 (`findBySource` has no order). Neither needs a schema change.

## Wording for the operator

New or improvised strings are listed in `~/.claude/council/morning.md` (2026-12-24): "Show fewer alerts",
"Retry playback", the File details labels, "{name} (2)", and five situations that reuse the nearest existing line.

## Next

02-19: the operator's one-way decision to freeze schema v1, merge of the green phase PR, the freeze proof and the main CI run.
