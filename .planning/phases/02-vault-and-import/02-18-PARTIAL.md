---
phase: 02-vault-and-import
plan: 18
status: partial — Task 1 done; Task 2 waits on the operator (checkpoint:human-action); Task 3 waits on every other plan and phase verification
tasks_done: 1 of 3 (Task 1)
plan_head_before: abf240b28f88383061cb93dc67480d8f998c53de
resume_signal: "devices done"
---

# 02-18 PARTIAL: the JVM render backstop is measured; device proofs and the phase PR are not started

This is not the plan SUMMARY. `02-18-SUMMARY.md` is written only after Task 2 (device proofs) and Task 3 (internal review, phase PR with a green full lane, red-proof draft PR, zero PENDING) are done.

The orchestrator decided (logged in `~/.claude/council/log/holo.md`) to run Task 1 now, because it needs no device and no other plan's output. Task 2 is operator-only. Task 3 needs every other plan finished and phase verification first, and the orchestrator owns PRs: no PR was opened, edited, marked ready or merged, and nothing was pushed.

## Done

| Task | Commit | What |
|---|---|---|
| 1 (render finding, RED) | `dfe87a1` | `PlayerBarUiTest.controlsNeverOverlapAndClusterCentresWhenItFits`, at 200, 320, 400 and 1200 dp. **RED proof:** it failed on the unchanged PlayerBar ("200 dp: controls overlap", and "320 dp" on the first draft). |
| 1 (render finding, GREEN) | `6bff520` | **`fix(02-18)` PlayerBar `ControlsRow`.** The cluster stays centred while it fits beside the trailing speed button. When the centre would collide, it moves left just enough. When the two cannot share a row, the speed button takes its own trailing row. The cluster is a centred `FlowRow`, so it wraps instead of overflowing in a pane narrower than itself. Wide widths are unchanged: Play is centred at 1200 dp. |
| 1 (tracer) | `2c94e27` | **`RenderBackstopTest`** has nine cases: e1MixedScriptRow, e2LongMonthLocale, e2NoSpinner, e3ChipsWrap, e4LongFolderName, e5BannerActionsStack, e6MixedScriptHeading, e7LongEmail, e9SnackbarWraps. Each width (400, 840, 1200 dp) gets its own composition, in a window the size of the frame. **Evidence:** `raw/sc4-render.md` gets two blocks, `SC-4 JVM backstop renders` (tool count 27) and `SC-4 JVM render review (ATTESTED)`. `evidence/README.md` has line 1 `VERDICT: PENDING — roll-up in progress`, the five SC rows (all PENDING, each naming what is still open) and the `## ATTESTED` section. |

### Where the render finding came from

I viewed `e6MixedScriptHeading-400.png` (the multimodal read). In it, the "+15 s" button ran under the "1.0×" speed button.
- **Cause:** the cluster is 258 px (−15 s · Play 56 · +15 s) and is centred in a 368 px bar, while the speed button is pinned to the trailing edge.
- **Where else it happens:** the same collision occurs in the two-pane detail pane, which is the window width minus the 80 dp rail and the 360 dp list. At the Mac minimum window (720 dp) that leaves about 280 dp.
- **How it was fixed:** in the source, as a separate atomic fix commit (project rule). No check was weakened.
- **Re-checked after the fix:** I viewed all three e6 PNGs again.

### Gates (each re-run in this session; counts read from the JUnit XML)

- **Task 1 `<verify>`, as written** (extracted verbatim to `scratchpad/t1-gate.sh`):
  - Exit 0, with no `FAIL:` or `MISSING:` line.
  - RenderBackstopTest: 9 tests, 0 failures, 0 skipped.
  - 27 PNGs under `shared/build/renders/`.
  - The recorded capture count is 27, with `EXIT=0`.
  - The ATTESTED line matches the gate regex.
  - The README has the rows `| SC-1 ` … `| SC-5 ` and `## ATTESTED`.
- **Tracer feedback gate** (auto mode): I re-ran the gate end to end after the commit. On the first attempt the gate exited 1, because Gradle restored `:shared:jvmTest` from the build cache. The test did not run, and no PNG was written. See deviation 3.
  - Fix: after `--rerun` executed the test fresh (XML timestamp 2026-12-05T21:09:24Z), the gate exited 0.
  - The 27 PNG hashes are identical to the set I viewed.
- **Check mutation proofs:** each source was restored from a byte copy, and `cmp` confirmed the restore. Each mutation turned exactly its case red.

| Mutation | Case that failed | Failure message |
|---|---|---|
| Folder name `Ellipsis` → `Clip` | e4LongFolderName | "400: the name ellipsizes" |
| Banner actions never stack | e5BannerActionsStack | "400: banner body overflows its height" (only after the check was strengthened, see deviation 4) |
| A spinner inside `CalendarMonth` | e2NoSpinner | "400: the calendar has its own spinner (1)" |
| Row title boxed to 14 dp | e1MixedScriptRow | "400: title overflows its height" |
| Chip `FlowRow` `maxLines = 1` | e3ChipsWrap | the chip leaves the frame |
| Account detail `Ellipsis` → `Clip` | e7LongEmail | "400: the e-mail ellipsizes" |
| Snackbar `actionOnNewLine = true` | e9SnackbarWraps | "expected 2 but was 1" |

  e2LongMonthLocale and e6MixedScriptHeading were not mutated on their own. e6 uses the same line-box and ink helpers as e1, which were proven.
- **Determinism:** two consecutive runs gave 27 byte-identical PNGs, compared by md5. The final evidence run matches as well.
- **`scripts/gw check :androidApp:assembleDebug`:** exit 0.

| Part | Result |
|---|---|
| shared jvmTest | 319 tests, 0 failures, 0 skipped (309 before, +9 backstop, +1 player bar) |
| desktopApp jvmTest | 65 tests, 0 failures |
| Android testDebugUnitTest | 37 tests, 0 failures |
| APP-NAME-SCAN | clean |
| LICENCE-HEADER-SCAN | clean |
| no-delete scan | `no-delete: ok (4 allowed hits, 0 pending)` |

- **The 6 Python self-tests** (privacy scan, sdk spike, licence header, ignore rules, evidence tools, no-delete scan): all exit 0.
- **`bash scripts/privacy-scan.sh`:** `PRIVACY-SCAN hits=0`. I re-ran it before the PARTIAL commit.
- **Not yet:** CI on a head containing these commits. **Pending CI.** The orchestrator pushes, and the 02-18 Task 3 phase PR run is the one that counts.

### What "reviewed=27 clipped=0 truncated=0 (ATTESTED)" means

I viewed all 27 PNGs with the Read tool. This is the agent's observation, recorded as ATTESTED. It never stands in for the geometric checks.
- **clipped:** a glyph or matra that is cut off.
- **truncated:** a label that is cut off or overlapped *without* a designed ellipsis.
- **Designed ellipses are not counted:**
  - E8: the compact top-bar title "All recordin…" ellipsizes first.
  - The 60-character folder name.
  - The 64-character e-mail, including at 840 and 1200 dp.
- **Which run each view came from:**
  - The 24 non-e6 PNGs come from the run after the window-sizing change and before the PlayerBar fix. None of those composables draws the PlayerBar.
  - The three e6 PNGs come from after the fix.
  - The final evidence run's 27 hashes equal that post-fix set.
- **Seen and accepted, not defects:**
  - The el-GR month header wraps to 2 lines at 400 dp. UI-SPEC E2 says "wrap rather than clip".
  - "Go to today" stays English under el-GR, because the app copy is English.
  - At 400 dp the drawer sheet is 360 dp, the M3 default.

## Deviations so far (for the SUMMARY)

1. **[Rule 1 - Bug] PlayerBar controls overlapped at 400 dp and in narrow detail panes.** Found by the render review. Fixed in `6bff520`, with its RED test in `dfe87a1`.
   - The fix also covers widths the plan never named (200 and 320 dp). The Mac minimum window puts the detail pane near 280 dp.
   - ⚡ Council-selected (Tier 1, local and reversible): use a layout that never overlaps at any width, rather than a nudge tuned for 400 dp only. This is the Permanence Rule.
2. **Skiko line metrics.** `TextLayoutResult.getLineTop/getLineBottom` read top == bottom on Skiko. I measured this with a throwaway test that was deleted and never committed.
   - So "line height ≥ 1.2 × font size" is measured two ways instead: the laid-out box height per line, and every baseline-to-baseline step.
   - I also added a pixel check: no glyph ink in the first or last pixel row of the captured text box. That is the measured "no clipped matras" check.
   - **Observation, not changed:** AppTheme's TextStyles set no `lineHeightStyle`, so Compose's default trim applies. A single-line Body box is about 19 px for Latin and 25 px for the mixed Devanagari title, not 24 px. Lines after the first are spaced about 24 px apart, as specified.
   - Changing that would touch every text in the app. It is left for the UI review. No check was relaxed for it: the mixed-script title passes at 25 px ≥ 19.2 px.
3. **The gate's Gradle step can be satisfied from the build cache.** `shared/build/renders` is not a declared jvmTest output. After a cache restore the PNGs are missing, and the gate then correctly fails at the capture floor.
   - Workaround used: `--rerun` before the gate.
   - Lean: declare `outputs.dir(layout.buildDirectory.dir("renders"))` on the jvmTest task. That is a one-line fix, but `shared/build.gradle.kts` is a hub file (C-12), so it was not edited here.
   - Recorded as windows #29.
4. **e5's first draft passed a broken layout.** Its bounds were clipped (`boundsInRoot`), which hid the overflow it was looking for. The mutation proof caught this.
   - All bounds now come from `getUnclippedBoundsInRoot`.
   - e5 also asserts that the banner body renders whole and is at least a third of the frame wide.
5. **Faithful hosts, not a 240 dp column at every width (e4).** At 1200 dp the case uses the 240 dp column; below that it uses the drawer sheet, as the shell does. At 1200 dp the name node is ≤ 240 dp. At every width it stays inside its pane and ellipsizes.
   - e2NoSpinner at 400 dp opens the compact calendar sheet and captures that sheet, because the calendar lives there at 400 dp. At 840 and 1200 dp it captures the whole frame.
   - e5 uses `compact = width < 600`, as the standalone `LibraryScreen` does.
6. **Task 1 landed as one test commit** with its evidence and README, as the orchestrator asked. The render finding added a separate RED commit and a separate fix commit before it. The evidence blocks therefore read `git: 6bff520-dirty`; the uncommitted change was the new test itself. This matches the 02-05 and Phase 1 precedent.
7. **`raw/sc4-render.md` line 1 is left as 02-12 wrote it:** `VERDICT: PENDING — Fold leg captured; O-2 verdict in 02-16`. The Fold leg is not captured yet. The 02-12 continuation owns that line, and Task 2 step 4 sets it to GO.

Windows ledger entries added: #28 (Tasks 2 and 3 not run), #29 (deviation 3).

## What remains

### Before Task 2 (consolidated, not duplicated here)

The device work of the other plans comes first, using their exact steps and resume signals:
1. **02-11 Mac run.** `02-11-PARTIAL.md` "Operator steps (exact)", reply "mac-run done". Claude then captures `SC-1 FACT lines Mac`, `SC-5 secret shapes Mac` and `SC-5 keychain item Mac`.
2. **02-12 Fold run.** `02-12-PARTIAL.md` "Operator steps (exact)", replies "fold connected" then "fold-run done". Claude then captures `SC-1 FACT lines Fold`, the SC-4 media-session, fold-continuity (ATTESTED) and `FACT WINDOW` blocks, `SC-5 secret shapes Fold` and `SC-5 keystore file Fold`.
3. **02-15 Google Cloud setup and D-18 spike.** `02-15-PARTIAL.md` "Operator steps (exact; about 30 minutes)", including step A.6 (the Android OAuth client); reply "spike done". Then the 02-17 continuation builds the `DRIVE-BUILD:` variant (`02-17-PARTIAL.md` "What remains").
4. **02-16 SC-1 roll-up.** `02-16-PARTIAL.md` "Order of work" and "Operator steps for Task 2", reply "sc1 done".

### Task 2: only what is new to 02-18 (operator; Claude runs every command)

Claude first stages the five positive fixtures from `fixtures/audio/`: `aac.m4a`, `cbr.mp3`, `s16.wav`, `vorbis.ogg` and `opus.opus`.
- On the Mac they go to the Desktop folder.
- On the Fold they go to the Download folder, with `adb push`.
- Claude starts the logs:
  - Mac: launches the packaged app from Terminal with stderr to `$TMPDIR/markora-mac-sc2.log`.
  - Fold: runs `adb logcat -c` on the Fold.

1. **SC-2 imports and plays, on both devices.**
   - **Fold:**
     1. Share one fixture from Files on its own (single share).
     2. Share the other four together (SEND_MULTIPLE).
     3. Import → SAF → pick one more copy from the Google Drive provider. Expect "Already in your library".
   - **Mac:** drag two fixtures onto the window, then Cmd+O the other three.
   - **Drive inbox:** deliver one new audio file through the built variant.
     - INBOX or PICKED-FOLDER: upload it into the watched Drive folder.
     - FALLBACK: use "Import from Drive" on each device.
   - **Play:** on each device, play every imported fixture and the Drive file for about a second each.
   - Then tell Claude which entry point carried which file. Claude records that as `SC-2 entry points (ATTESTED)`.
2. **SC-3: kill the Fold mid-download.**
   1. Keep the Plaud device from uploading during this step.
   2. Start the download of the longest recording. If every recording is already Safe, use "Download audio again" first.
   3. Claude runs `am force-stop` at 30–70 %. Claude pulls the DB and records `SC-3 safe before Fold`.
   4. Reopen the app and wait until that row reads Safe.
   5. Claude force-stops the app again, pulls again, and records `SC-3 safe after Fold` and `SC-3 range resume Fold`.
   6. If anything else turned Safe in between, repeat this step.
3. **SC-4: Fold screenshots.** Take screenshots on both the cover and the inner screen of:
   - the library;
   - the detail of a recording with a mixed Devanagari + Latin title;
   - Settings;
   - any banner.

   Save them to `~/Markora-private/phase2/` (never git). Claude views them and records `SC-4 Fold render review (ATTESTED)`.
4. **SC-5 roll-up (Claude only).** Claude re-runs the 02-11 and 02-12 secret captures with the plan's claims. The logs are the two sc2 logs; the Fold app copy is a fresh tar pull without `files/vault/audio`. Claude sets both line 1s to GO only when the Task 2 gate passes, then deletes every `$TMPDIR` copy.
5. Reply **"devices done"** (or describe what failed). Never paste a title, file name, e-mail, token or file id.

Claude then records the counts (`SC-2 import counts Mac|Fold`) and the play facts (`SC-2 play facts Mac|Fold`) exactly as `02-18-PLAN.md` Task 2 states. It runs the Task 2 `<verify>` verbatim and sets the `raw/sc2-import.md`, `raw/sc3-fold-kill.md`, `raw/sc4-render.md` and both SC-5 line 1s to GO only when that gate exits 0.

### Task 3 (continuation, after every other plan is done and the phase is verified)

Run it exactly as `02-18-PLAN.md` Task 3 states:
1. `/gsd-code-review 02`, with accepted fixes as atomic `fix(02-…)` commits.
2. Push the phase branch (fast-forward only) and open or reuse the phase PR. A draft, MARKXAILABS/markora-voice-analyzer#3, already exists; the orchestrator owns it.
3. Wait for a green full lane on HEAD and record it into `raw/ci-run.md`.
4. Run the C-17 red-proof worktree and its draft PR, and record `SC-3 red proof run` and `SC-3 red proof failed task` (exactly `Task :noDeleteScan FAILED`).
5. Confirm the no-delete scan reports 0 pending.
6. Fill the README's ATTESTED list from every `(ATTESTED)` line in `raw/*.md`, verbatim. Set every verdict to GO and line 1 to `VERDICT: GO — SC-1..SC-5 proven`. Set `nyquist_compliant: true` in 02-VALIDATION.md.
7. Leave the final `CI run phase PR` record uncommitted; 02-19 commits it.

## What the continuation must record (02-18-SUMMARY.md)

- Every commit, including `dfe87a1`, `6bff520` and `2c94e27`. `commits:` is measured from `plan_head_before: abf240b28f88383061cb93dc67480d8f998c53de`.
- The deviations above, plus any from Tasks 2 and 3.
- `actuals` against the 150000-token estimate.
- The phase PR's green run id on the final head, and the red-proof run id with its single failed task.
- Windows: mark #28 fixed when Tasks 2 and 3 are done. Resolve #29 one of two ways: declare the renders output (the hub edit lands with a CI-green head), or record the operator's decision to keep the `--rerun` workaround.
- STATE and ROADMAP updates.
- Do NOT tick SYNC-01, SYNC-02, SYNC-04, SYNC-05, SET-01 or UI-02 until the phase verifier passes. This plan lists all six.
