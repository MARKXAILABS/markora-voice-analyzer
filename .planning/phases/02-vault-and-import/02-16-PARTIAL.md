---
phase: 02-vault-and-import
plan: 16
status: partial — blocked (Task 1 precondition unmet; Task 2 checkpoint:human-action)
tasks_done: 0 of 2
plan_head_before: 1e1493354b6293607b0fd220364fd0dea9f73ae2
blocked_on: ["02-11 mac-run done", "02-12 fold-run done"]
resume_signals: ["mac-run done", "fold-run done", "sc1 done"]
---

# 02-16 PARTIAL — nothing can run until the 02-11 and 02-12 device runs are captured

This is not the plan SUMMARY. `02-16-SUMMARY.md` is written only after both task gates exit 0 and CI is green on a head containing Task 1.

## Done

| Task | Commit | What |
|---|---|---|
| 1 (tracer) | none | **Not started, on purpose.** Its `<precondition>` is unmet (below). D-11 / D-32 retire the Python probe only after the Kotlin client has passed the real-account run on both devices. Deleting it now would break that order. |
| 2 (human-action) | none | Operator-only. It also needs the 02-11 / 02-12 runs first. |

Evidence, re-run in this session (2026-12-05T20:07Z):
- `tools/evidence-block.sh raw/sc1-mac.md "SC-1 FACT lines Mac"` → rc=1, "no complete block for that claim".
- `tools/evidence-block.sh raw/sc1-fold.md "SC-1 FACT lines Fold"` → rc=1, same.
- The Task 1 `<verify>`, run verbatim, stops at `FAIL: precondition block 'SC-1 FACT lines Mac' absent` (exit 1).
- Both files hold only their PENDING line 1 (commits `7ced086` and `24999af`).

Checked read-only, ready for the continuation:
- The producer exists. `SyncEngine.kt:155` writes `FACT O-2 list_total`, and `SyncReconcileTest` asserts the line. Android logs under tag `markora`.
- Probe references outside `.planning/` are only `tools/plaud-probe/**` itself and `.github/workflows/ci.yml:81-82` (the "plaud-probe self-test" step: a name line plus a run line). Task 1 is one `git rm -r tools/plaud-probe` plus deleting those 2 lines, in one commit. The `stt-eval self-test` step stays.
- No code was changed in this run, so no Gradle run was needed. The tree is the 02-14 head (`1e14933`).

## Order of work

1. **02-11 operator run** (steps in `02-11-PARTIAL.md`, resume signal "mac-run done"). Claude captures `SC-1 FACT lines Mac` into `raw/sc1-mac.md`.
2. **02-12 operator run** (steps in `02-12-PARTIAL.md`, resume signals "fold connected" / "fold-run done"). Claude captures `SC-1 FACT lines Fold` into `raw/sc1-fold.md`.
3. **02-16 Task 1, Claude only, no operator.** Re-run the Task 1 `<verify>` precondition part. It must find both blocks, each with a `FACT O-2 list_total: <n>` line. Then:
   ```bash
   git rm -r tools/plaud-probe
   # delete ci.yml lines "      - name: plaud-probe self-test" and "        run: python3 -I tools/plaud-probe/test_probe.py"
   ```
   Commit both changes together as `chore(02-16): retire the Python Plaud probe and its CI step (D-11, D-32)`. Then run the Task 1 `<verify>` verbatim; it must exit 0. `ci.yml` is a hub file, so Task 1 counts as done only once the 02-18 phase PR's full CI lane is green on a head containing the commit (C-12 / C-17). Record that as "pending CI" until then.
4. **02-16 Task 2, operator steps (below).**

## Operator steps for Task 2 (exact; after step 3 above)

From the repo root in Terminal (`cd ~/Projects/holo`):

```bash
mkdir -p ~/Markora-private/phase2
"desktopApp/build/compose/binaries/main/app/Markora.app/Contents/MacOS/Markora" 2> ~/Markora-private/phase2/markora-mac-sc1.log
```

1. Tell Claude "sc1 start". Claude runs `adb logcat -c` so the Fold's log buffer holds only this session.
2. Open Markora on the Fold. Press **"Sync now"** on the Mac and on the Fold. On each, wait until the strip shows a new "Last synced" time.
3. Open the Plaud app and read its recording count.
4. Compare the Markora list with the Plaud app list item by item, sorted by date. Give each difference a **category only**, for example: in Plaud trash, still uploading, shared with me, other.
5. Reply **"sc1 done"** with the Plaud app count and the category (or "no gap"). If the two Markora totals differ, describe that instead. Never paste a title, file id, folder name or e-mail.

## Claude's capture commands (after "sc1 done")

```bash
E=.planning/phases/02-vault-and-import/evidence/raw
P="$HOME/Markora-private/phase2"
tools/evidence.sh "$E/sc1-mac.md" "SC-1 same-session Mac" -- grep -E "^FACT O-2" "$P/markora-mac-sc1.log"
adb logcat -d -s markora:I -v raw > "$P/markora-fold-sc1.log"
tools/evidence.sh "$E/sc1-fold.md" "SC-1 same-session Fold" -- grep -E "^FACT O-2" "$P/markora-fold-sc1.log"
tools/evidence.sh "$E/sc1-mac.md" "O-2 attested" -- printf '%s\n' \
  "FACT O-2 app_total: <n> (ATTESTED)" \
  "FACT O-2 gap_explained: yes|no — <category>" \
  "FACT O-3 get_changes: MEASUREMENT UNAVAILABLE — not built (D-05)"
```

Line 1 of both files then becomes either `VERDICT: GO — both devices list <n>; gap <category>` or `VERDICT: NO-GO — <reason>`. Write NO-GO when the two device totals differ, or when the device total differs from the Plaud app count and the gap is not explained. A NO-GO stops the phase for the operator. After that, run the Task 2 `<verify>` verbatim, then `bash scripts/privacy-scan.sh` (must be hits=0).

## Deviations planned for the continuation (record in the SUMMARY)

1. **[Rule 1] Mac log path.** The plan writes `$TMPDIR/markora-mac-sc1.log`. The operator's Terminal and the agent shell have different TMPDIRs, so Claude could not find that file (02-11 PARTIAL deviation 8). Both logs go under `~/Markora-private/phase2/` instead, outside the repo, in C-01's private directory.
2. **[Rule 1] Fold log freshness.** The plan says both logs are "fresh files". A new file does not make a fresh buffer: `adb logcat -d` dumps the whole ring buffer, which can still hold O-2 facts from the 02-12 run. The `adb logcat -c` in operator step 1 makes the Fold capture hold this session only. (The gate reads the *last* `list_total` in the block, so a stale line could not win, but the evidence should hold only this session.)

## What the continuation must record

- Task 1: its commit sha, the Task 1 `<verify>` exit 0, and "CI: pending (02-18 phase PR)" until that run is green.
- Task 2: the three blocks above, both VERDICT lines, the Task 2 `<verify>` exit 0, and privacy scan hits=0.
- `02-16-SUMMARY.md` with `commits:` measured from `plan_head_before` above, and the two planned deviations.
- REQUIREMENTS: SYNC-01 / SYNC-05 are not ticked by this plan. The phase verifier decides at phase end.
- ROADMAP: the 02-16 box stays unticked until the SUMMARY exists.
