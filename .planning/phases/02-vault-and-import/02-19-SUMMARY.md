---
phase: 02-vault-and-import
plan: 19
subsystem: schema freeze, merge
status: complete
tags: [schema-freeze, merge, ci]
requires:
  - phase: 02-vault-and-import
    provides: "02-18: SC-1..SC-5 at GO, green PR head 928eee8"
provides:
  - "Phase 2 on main (merge commit 9aeb815); Room schema v1 frozen"
  - "Freeze proof: an edit to the frozen 1.json fails schema-freeze-check"
key-files:
  created:
    - .planning/phases/02-vault-and-import/evidence/raw/schema-freeze.md
    - .planning/phases/02-vault-and-import/02-19-SUMMARY.md
  modified:
    - .planning/phases/02-vault-and-import/evidence/raw/ci-run.md
key-decisions:
  - "Operator, 2026-12-28: freeze-v1-now (answered 'freez' after the one-way step was explained in plain words)"
completed: 2026-12-28
---

# 02-19 SUMMARY: Phase 2 merged, schema v1 frozen

The operator chose to freeze. PR 3 was merged with a merge commit (`9aeb815`, second parent `928eee8`, the last green
PR head). In a throwaway worktree of `origin/main`, one space appended to `1.json` made `scripts/schema-freeze-check.sh`
exit 1 (`FREEZE-PROOF exit=1`). The plan's gate exits 0.

## Evidence

- `raw/ci-run.md`: `CI run phase PR` → `RUN success head=928eee8… event=pull_request`; `CI run main push` → `RUN success head=9aeb815… event=push`, three jobs green.
- `raw/schema-freeze.md`: `SCHEMA-FREEZE: FAIL a schema already on main was edited`, `FREEZE-PROOF exit=1`.

## Deviations

1. The push run on the merge commit was green on its second attempt. Attempt 1 failed one test,
   `DriveInboxTest.aDownloadThatBreaksMidBodyIsRetried` (expected needs-attention, got rejected): a real defect that the
   green second attempt hid, see below. `raw/ci-run.md` holds both records; the gate reads the last one.
2. One recording attempt of the main run failed on a network error to api.github.com and was repeated.

## Observed, then diagnosed (corrected 2026-12-28)

The first push run on main failed `DriveInboxTest.aDownloadThatBreaksMidBodyIsRetried` because of a real defect, not a
flaky test. Ktor's `toInputStream()` reports a dropped connection as a clean end of stream, so a Drive download that was
cut off reached the importer as a short or empty file (`import outcome=Refused reason=EMPTY bytes=0` in the CI report)
and was refused for good instead of being retried. An earlier version of this section blamed the test double; that was
wrong. The phase verifier found the cause (02-VERIFICATION.md, gap 1) and commit 1d09654 fixes it: a body shorter than
Drive's listed size is now a network failure and is retried.

## Next

Phase close steps (verification, security record), then Phase 3 discussion.
