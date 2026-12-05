---
phase: 01-proof-gates-and-scaffold
plan: 16
subsystem: phase close (evidence roll-up, validation contract, licence record)
tags: [SC-1, SC-2, SC-3, SC-4, SC-5, STT-03, LEGAL-01, D-27, D-28, D-31]
status: complete
requires: [01-10, 01-12, 01-14, 01-15]
provides:
  - "evidence/README.md: SC-1..SC-5 mapped to G1..G5, verdict cells copied by script from a captured 'gate verdicts' block"
  - "evidence/README.md: Phase-1 keys: kept (operator, D-31) and the D-27 nothing-deleted note"
  - "01-VALIDATION.md: 40-row per-task map, Wave 0 closed, nyquist_compliant: true, wave_0_complete: true"
  - "THIRD_PARTY.md: records that no MIT source was ported in Phase 1"
affects: [/gsd-verify-work for Phase 1, Phase 2 planning (WIP cap freed)]
key-files:
  created:
    - .planning/phases/01-proof-gates-and-scaffold/01-16-SUMMARY.md
  modified:
    - .planning/phases/01-proof-gates-and-scaffold/evidence/README.md
    - .planning/phases/01-proof-gates-and-scaffold/01-VALIDATION.md
    - THIRD_PARTY.md
    - .planning/phases/01-proof-gates-and-scaffold/evidence/raw/ci-run.md
decisions:
  - "G1 line 1 unchanged: G1 has ROUTE-VERDICT official: WORKS, so the plan's rule keeps VERDICT: GO"
  - "THIRD_PARTY.md gets no section-1 row (01-12 ported no MIT source); the stale sentence promising OpenPlod/plaude-archiver rows is replaced with that fact"
  - "nyquist_compliant and wave_0_complete set true under the plan's own rule: longest run of tasks without an automated verify is 1 (of 40), and every Wave 0 artifact exists"
  - "Sign-off box 'All tasks have <automated> verify or Wave 0 dependencies' left unticked: the six operator checkpoints have no automated verify of their own"
plan_head_before: 77da079810b8e9ab87db595ed3df5e20a2a621ba
actuals:
  tokens: 11415
  tasks: 2
  commits: 1
completed: 2026-12-05
---

# Phase 1 Plan 16: Final gate roll-up, validation contract and licence record Summary

The evidence README now maps SC-1..SC-5 to one verdict each, copied by script from a captured read of each gate file's line 1 (GO, GO, GO, NO-GO, GO). It also records `Phase-1 keys: kept` and the D-27 note. 01-VALIDATION.md has a 40-row per-task map, with each verify block copied verbatim from its plan, and it meets the plan's Nyquist rule. Task 2 is done: PR #1 merged as 3371f1f, local main fast-forwarded, and main CI on the merge commit (run 47501139293) is green and recorded.

## Tasks

| Task | Name | Commit | Result |
|---|---|---|---|
| 1 (tracer) | Final G1 verdict, README roll-up, THIRD_PARTY rows and VALIDATION map | `604e74b` | Verify extracted from the plan by script and run verbatim: `T1_VERIFY_EXIT=0`, before and after the commit |
| 2 (auto) | Push, green CI, merge, fast-forward, and main CI evidence | this commit | Orchestrator. PR CI green (run 46834110169 on 0ee00fd, recorded earlier), `gh pr merge --merge` → 3371f1f, `git merge --ff-only origin/main`, main push run 47501139293 success (secrets, build) recorded in `evidence/raw/ci-run.md` by the C-08 command. Task 2 verify run verbatim: `TASK2-VERIFY-EXIT=0` |

## Task 1 detail

1. **G1 line 1.** `ROUTE-VERDICT official: WORKS — all eight D-02 conditions true`, so line 1 stays `VERDICT: GO — official MCP route (own DCR client) downloads audio; see facts`. Not edited.
2. **THIRD_PARTY.md.** The 01-12 SUMMARY section "MIT sources ported" says "None.", so section 1 gets no row. The sentence that promised OpenPlod and plaude-archiver rows from 01-16 now says that no MIT source was ported and why.
3. **README.** `tools/evidence.sh … "gate verdicts" -- bash -c '…head -1…'` ran with the plan's argv verbatim (exit=0, git 77da079, tree clean). A script then built the SC table from that captured block, so no verdict was typed by hand. Added `Phase-1 keys: kept (operator, D-31)` (from 01-15 SUMMARY "keys: kept"), the D-27 line, and links to G1..G5 and `raw/`.
4. **VALIDATION.md.** A script (`taskmap.py`, scratchpad only) parsed all 16 PLAN.md files. It emitted one row per task with the `<automated>` block verbatim, using `|` escaped for the table and "checkpoint (operator)" for the six checkpoint tasks. Each row's status comes from that plan's SUMMARY. The same script counted the longest run of tasks without an automated verify (1) and checked every `for f in …; do test -f` target. Its 6 MISSING hits were all 01-16-T1's own `$E/$f` names, which exist under `evidence/`, so they are false positives of a path join. The Wave 0 artifacts were checked on disk one by one.

### Nyquist decision

- The rule in 01-16 step 4 is no three consecutive tasks without an automated verify, and every MISSING reference closed. Both hold. The longest run is 1, and each checkpoint (01-01-T2, 01-05-T2, 01-09-T2, 01-12-T2, 01-13-T2, 01-15-T2) sits between automated tasks. Every Wave 0 artifact exists: the Gradle scaffold with its wrapper checksum, Trigram jvm/common/device tests, ConsentScreenTest, OpusPlayerTest, the three Python suites, both scans plus the `check` wiring, the privacy scan with its self-test and pre-push hook, and `ci.yml`. So `nyquist_compliant: true` and `wave_0_complete: true`.
- One Wave 0 item was delivered differently. It said "synthetic fixtures under `fixtures/`", but OpusPlayerTest generates them with ffmpeg into a temp dir at test time and commits nothing (D-31). It is ticked with that note.
- Sign-off boxes ticked: sampling continuity, Wave 0, no watch-mode flags (the only `-t` in any verify is ffmpeg's duration flag), and the latency box. For latency, `scripts/gw :shared:jvmTest :desktopApp:jvmTest` exited 0 in 6 s on a warm Gradle cache today; a cold build is longer. The "All tasks have `<automated>` verify" box is left unticked, because the six operator checkpoints have none of their own. `status: draft` and "Approval: pending" are left for validate-phase.

## Verification

- `bash t1verify.sh` (the 01-16 Task 1 `<automated>` block extracted from the PLAN by script): `T1_VERIFY_EXIT=0` on the working tree and again on the committed tree.
- Pre-commit hooks ran on the commit: gitleaks Passed, detect-secrets Passed, large files Passed, no-audio Skipped (no audio).
- `scripts/privacy-scan.sh` (read-only): `PRIVACY-SCAN hits=0 revs=124`.

## Deviations from Plan

1. **[Rule 3 - Blocking] Worktree reset hash.** The brief said `git reset --hard 77da079f`, which git rejects ("Not a valid object name"). The commit's full hash is `77da079810b8…`, so the `f` was a typo. The reset used the full hash, and `git log --oneline -1` shows 77da079.
2. **[Rule 3 - Blocking] detect-secrets false positive.** The 01-11-T2 row holds Sonic's public upstream git SHA (the same one in THIRD_PARTY.md), which the hook flagged as a Hex High Entropy String. Fix: an inline `<!-- pragma: allowlist secret (public upstream git SHA) -->` in that row's status cell, which does not render. The verify command text is unchanged.
3. **[Rule 1 - Doc accuracy] THIRD_PARTY.md sentence.** The plan only adds rows when MIT sources were ported. The existing text promised 01-16 rows for OpenPlod and plaude-archiver, which would have stayed false, so it was replaced with the actual fact.
4. **Ledger file not written.** The worktree guard blocked writing `gsd-plan-head-before-01-16` into the git dir. `plan_head_before` comes from the reset hash, and `commits: 1` was measured with `git rev-list --count 77da079…..HEAD`.

## Known Stubs

None.

## Task 2 detail

- No force push and no hook bypass. The merge is a merge commit, so local main fast-forwarded cleanly.
- Before the merge, the 01-14 PR-check gate was narrowed past CodeRabbit's 100-file skip (operator option B; see 01-14-SUMMARY "Task 3 detail").
- Main CI: `RUN success head=3371f1fdcb9a0e9925c90dc331337dc81549f643 event=push`, `JOB success secrets`, `JOB success build`.
- Per the plan, this evidence commit stays local and reaches the remote with the next phase's PR.

## Next

Phase close steps: code review, verification, security, then mark phase 1 done in ROADMAP. After that, Phase 2 can be planned (WIP cap).
