---
phase: 261202-ewp-rename-product-holo-to-markora-in-forwar
plan: 01
type: execute
wave: 1
depends_on: []
files_modified:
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
  - .planning/research/SUMMARY.md
  - .planning/research/FEATURES.md
  - .planning/research/PITFALLS.md
  - .planning/research/ARCHITECTURE.md
  - .planning/phases/01-proof-gates-and-scaffold/01-CONTEXT.md
  - .planning/phases/01-proof-gates-and-scaffold/01-CONTRACTS.md
  - .planning/phases/01-proof-gates-and-scaffold/01-RESEARCH.md
  - .planning/phases/01-proof-gates-and-scaffold/01-VALIDATION.md
  - .planning/phases/01-proof-gates-and-scaffold/SKELETON.md
  - .planning/phases/01-proof-gates-and-scaffold/COVERAGE.md
  - .planning/phases/01-proof-gates-and-scaffold/01-02-PLAN.md
  - .planning/phases/01-proof-gates-and-scaffold/01-03-PLAN.md
  - .planning/phases/01-proof-gates-and-scaffold/01-04-PLAN.md
  - .planning/phases/01-proof-gates-and-scaffold/01-05-PLAN.md
  - .planning/phases/01-proof-gates-and-scaffold/01-09-PLAN.md
  - .planning/phases/01-proof-gates-and-scaffold/01-10-PLAN.md
  - .planning/phases/01-proof-gates-and-scaffold/01-13-PLAN.md
  - .planning/phases/01-proof-gates-and-scaffold/01-14-PLAN.md
  - .planning/phases/01-proof-gates-and-scaffold/01-15-PLAN.md
  - .planning/phases/01-proof-gates-and-scaffold/evidence/G2-stt.md
autonomous: true
requirements: [QUICK-261202-ewp]

estimate:
  tokens: 90000
  raw_tokens: 90000
  tasks: 3
  confidence: low

must_haves:
  truths:
    - "The build stamps Markora as the product name: generated AppConfig.APP_NAME is \"Markora\", scripts/app-name-scan.sh is clean, `scripts/gw :shared:jvmTest :desktopApp:jvmTest check` is green (D-17, C-02)"
    - "The STT harness, preflight, SDK spike and Plaud probe use the Markora names (Keychain markora-deepgram / markora-anthropic, MARKORA_GOLDEN_DIR, MARKORA_STT_CAP_USD, ~/MarkoraGolden, ~/Markora-private, DCR client_name Markora) and their suites pass"
    - "The 722 MB golden set lives at ~/MarkoraGolden, ~/HoloGolden is gone, and `shasum -a 256 -c refs.lock` passes in the new dir (D-08 refs stay frozen)"
    - "Forward-facing docs and every unexecuted phase-1 plan name Markora; the old-name census prints exactly the 11 allowlisted lines; history files keep the old names as written"
    - "01-CONTEXT.md D-36 records the rename, the full old-to-new map, the repo-name correction and the history policy"
    - "The phase-1 exit gate is re-run on the renamed plans, the new Exit Gate Log entry carries plans_sha256 and EXIT_GATE_CLEAN = true, and rt_exec_guard --check says ALLOW"
  artifacts:
    - path: gradle.properties
      provides: "APP_NAME=Markora, the one product-name value (D-17)"
    - path: tools/stt-eval/eval.py
      provides: "MARKORA_STT_CAP_USD, MARKORA_GOLDEN_DIR, ~/MarkoraGolden default, Keychain markora-deepgram / markora-anthropic"
    - path: .planning/phases/01-proof-gates-and-scaffold/01-CONTEXT.md
      provides: "D-36 and the new Exit Gate Log entry"
  key_links:
    - from: gradle.properties
      to: shared/build/generated/appConfig/commonMain/kotlin/com/markxailabs/markora/AppConfig.kt
      via: "shared/build.gradle.kts genAppConfig (C-02)"
    - from: tools/stt-eval/eval.py
      to: tools/stt-eval/test_eval.py
      via: "the tests assert the env and Keychain names; they rename with the source"
    - from: scripts/operator-preflight.sh
      to: .planning/phases/01-proof-gates-and-scaffold/01-05-PLAN.md
      via: "01-05 Task 1 gate sets MARKORA_GOLDEN_DIR to a temp dir; a half-rename makes it read the real golden dir"
    - from: phase-1 plans + 01-CONTRACTS.md
      to: 01-CONTEXT.md Exit Gate Log
      via: "plans_sha256 checked by rt_exec_guard --check before the next phase-1 wave"
---

<objective>
Rename the product from Holo to Markora in every forward-facing name (operator, verbatim: "first name is markora not holo fix this first then i will give you all"), per the orchestrator's logged decisions 1-7 and recorded as D-36.

Purpose: the product name is one config value (D-17) but the old name also lives in Keychain service names, env vars, the golden-set dir, the private dir, the repo name and the docs. All of them move now, before the operator creates the Keychain items, so nothing has to be renamed twice.
Output: renamed code, scripts and tests (one commit); renamed docs, plans and D-36 (one commit); a clean phase-1 re-gate with a new Exit Gate Log entry (one commit). `~/HoloGolden` is moved to `~/MarkoraGolden`.
</objective>

<execution_context>
@~/.claude/gsd-core/workflows/execute-plan.md
@~/.claude/gsd-core/templates/summary.md
</execution_context>

<context>
@CLAUDE.md
@.planning/STATE.md
@.planning/phases/01-proof-gates-and-scaffold/01-CONTRACTS.md (C-02 naming, C-08 repo; read by anchor)
@scripts/app-name-scan.sh

## Rename map (R-1..R-9, case-sensitive, apply in this order)

| # | Old | New |
|---|-----|-----|
| R-1 | `HOLO_GOLDEN_DIR` | `MARKORA_GOLDEN_DIR` |
| R-2 | `HOLO_STT_CAP_USD` | `MARKORA_STT_CAP_USD` |
| R-3 | `HoloGolden` | `MarkoraGolden` |
| R-4 | `Holo-private` | `Markora-private` |
| R-5 | `holo-deepgram` | `markora-deepgram` |
| R-6 | `holo-anthropic` | `markora-anthropic` |
| R-7 | `HoloSpike` | `MarkoraSpike` |
| R-8 | `markxora-voice-analyzer` | `markora-voice-analyzer` |
| R-9 | word `Holo` (regex `\bHolo\b`) | `Markora` |

R-4 must run before R-9 (`\bHolo\b` also matches inside `Holo-private`). R-9 does not touch `HOLO:` (third-party app name), `HoloLens`, `holographic` or the lowercase `~/Projects/holo` path. `holo-phase1` and `holo-dev` appear only in `_discuss/` history, so they get no edit; D-36 records their new names (`markora-phase1`, `markora-dev`).

Mechanical skip rule (docs only, T2): leave untouched any line that matches `earlier working name` (case-insensitive), contains `HoloLens`, or starts with `Exit gate —` (Exit Gate Log entries are an append-only history).

## Stays as written (decisions 3-5)
- History: every `*-SUMMARY.md`, `_discuss/*.md`, captured output in `evidence/*.md` (only line 1, the authored `VERDICT:` of `evidence/G2-stt.md`, gets R-5/R-6), earlier Exit Gate Log entries.
- `01-01-PLAN.md` (executed): its 3 hits (lines 112, 120, 121) are the record of the rejected `com.markxailabs.holo` ID option. Renaming them would rewrite history. `01-12-PLAN.md` holds only a `~/Projects/holo` path. Neither file is edited.
- `~/Projects/holo` (decision 4), `holographic`, `HoloLens`, `HOLO:`.
- `.planning/STATE.md` has no old-name hits today (measured), so it gets no edit. ROADMAP progress counts and checkboxes are not touched.

## Measured at planning (main @ a611df3)
- App source has no capitalised `Markora`: `APP_NAME=Markora scripts/app-name-scan.sh` already prints `APP-NAME-SCAN: clean`.
- The whole map, rehearsed on a `git archive` copy, changed 136 lines in 31 files. After it, `test_eval.py`, `test_fetch.py`, `test_probe.py` and the executed 01-05 Task 1 gate all passed.
- `~/HoloGolden` holds no text file naming its own path (`grep -rIl` for HoloGolden, Holo and $HOME under it found nothing), so `mv` is safe. `~/Holo-private` does not exist.
- Phase-1 baseline: rt_step0 `PASS 0 | FAIL 11 | NO-VERDICT 0 | SKIPPED 0 | NOT-RUN 0 | SKIPPED-EXECUTED 23`. The 11 FAILs are 9 `MISSING: … (pre-execution)` plus the 2 expected-red gates in 01-12 (`01-12-L80-auto` "FAIL: v4_route_fake missing", `01-12-L120-auto` "FAIL: no final v4 verdict"). rt_lint PASS, rt_consumers PASS, rt_exec_guard ALLOW at `b0adc230…`.
- History hit counts: `_discuss/` + phase `*-SUMMARY.md` = 100 lines, `evidence/` = 6 lines (5 after the G2 line-1 edit).
- No git remote exists yet (01-14 creates it). Nothing in this task pushes, so no CI run applies.
</context>

<tasks>

<task type="tracer">
  <name>Task 1: Markora end-to-end through the build, the tools, their tests and the golden dir</name>
  <files>gradle.properties, scripts/operator-preflight.sh, scripts/run-sdk-spike.sh, tools/plaud-probe/probe.py, tools/stt-eval/eval.py, tools/stt-eval/test_eval.py</files>
  <read_first>gradle.properties (line 3), scripts/operator-preflight.sh (lines 9, 137-138), scripts/run-sdk-spike.sh (lines 23-24), tools/plaud-probe/probe.py (lines 730, 797), tools/stt-eval/eval.py (lines 621, 634, 636, 711, 728), tools/stt-eval/test_eval.py (lines 349-359, 491, 675, 679, 686). Read these line ranges only.</read_first>
  <precondition>`~/HoloGolden/refs.lock` exists and `~/MarkoraGolden` does not; `local.properties` exists (in a fresh worktree run `scripts/bootstrap-macos.sh` first; it writes the gitignored file); the phase-1 SUMMARY set is still 01-01..01-11 (`ls .planning/phases/01-proof-gates-and-scaffold/*-SUMMARY.md | wc -l` = 11). If it is not 11, re-measure the rt_step0 baseline before any edit and use it in Task 3.</precondition>
  <action>
1. Keychain check (read-only, never `-w`): `security find-generic-password -s holo-deepgram -a "$USER" >/dev/null 2>&1`, and the same for `holo-anthropic`. Planning found neither item. If either exists now, the operator created it in the meantime. Claude never reads or moves a key (D-31), so record "operator: re-create under markora-deepgram / markora-anthropic, then delete the old item" in the SUMMARY and carry on.
2. Apply R-1..R-9 in order to the six files with one in-place `perl -CSD -i -pe` substitution. The expected edits: `APP_NAME=Markora` (D-17); probe.py's DCR `client_name` default becomes `"Markora"` and its `--out-dir` default becomes `~/Markora-private/phase1/ingest`; eval.py reads `MARKORA_STT_CAP_USD` (cap message included), Keychain `markora-deepgram` / `markora-anthropic` and `MARKORA_GOLDEN_DIR` with the `~/MarkoraGolden` default; operator-preflight.sh reads `${MARKORA_GOLDEN_DIR:-$HOME/MarkoraGolden}` and checks the `markora-*` Keychain services; run-sdk-spike.sh reads and names `markora-anthropic`. test_eval.py asserts these exact names, so it renames with the source. This is a contract rename, not a change that makes a failing test pass; say so in the commit body.
3. Move the golden set (outside git): `mv ~/HoloGolden ~/MarkoraGolden`, then `(cd ~/MarkoraGolden && shasum -a 256 -c refs.lock)` must pass. If `~/Holo-private` exists by now, `mv` it to `~/Markora-private` and keep mode 700.
4. Run the verify block. `scripts/gw … check` rebuilds `:shared` because the `genAppConfig` input changed. If it runs past about 4 minutes, run it in the background and wait on one Monitor.
5. Stage the six files by explicit path and commit as `refactor(quick-261202-ewp): rename product to Markora in build, tools and tests`, with the trailer `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Pre-commit hooks (gitleaks, detect-secrets, no-audio) must pass. Never use --no-verify. If a hook fails, fix the cause and make a new commit.
  </action>
  <!-- planner-discipline-allow: holo -->
  <verify>
    <automated>set -euo pipefail
grep -qx 'APP_NAME=Markora' gradle.properties || { echo "MISSING: APP_NAME=Markora in gradle.properties (pre-execution)"; exit 1; }
test -f "$HOME/MarkoraGolden/refs.lock" || { echo "MISSING: ~/MarkoraGolden/refs.lock (pre-execution)"; exit 1; }
test ! -e "$HOME/HoloGolden" || { echo "FAIL: the old golden dir still exists"; exit 1; }
if git grep -n -i -e holo -- gradle.properties scripts tools shared androidApp desktopApp '*.kts'; then echo "FAIL: old product name left in code (lines above)"; exit 1; fi
bash -n scripts/operator-preflight.sh
bash -n scripts/run-sdk-spike.sh
grep -q 'find-generic-password -s markora-anthropic' scripts/run-sdk-spike.sh || { echo "FAIL: run-sdk-spike.sh does not read markora-anthropic"; exit 1; }
scripts/app-name-scan.sh
scripts/gw :shared:jvmTest :desktopApp:jvmTest check
grep -qxF '    const val APP_NAME = "Markora"' shared/build/generated/appConfig/commonMain/kotlin/com/markxailabs/markora/AppConfig.kt || { echo "FAIL: generated AppConfig.APP_NAME is not Markora"; exit 1; }
uv run --no-project --python 3.13 --with-requirements tools/stt-eval/requirements.txt python -I tools/stt-eval/test_eval.py
python3 -I tools/stt-eval/test_fetch.py
python3 -I tools/plaud-probe/test_probe.py
(cd "$HOME/MarkoraGolden" && shasum -a 256 -c refs.lock)
echo "T1-OK"</automated>
  </verify>
  <done>The verify block prints T1-OK: no old name in code, the app-name scan is clean, `check` is green, the generated AppConfig reads Markora, all three Python suites pass and refs.lock verifies in ~/MarkoraGolden. One commit holds exactly the six files.</done>
</task>

<task type="auto">
  <name>Task 2: Docs and phase-1 plans sweep, plus D-36</name>
  <files>CLAUDE.md, REPORT.md, .planning/PROJECT.md, .planning/ROADMAP.md, .planning/REQUIREMENTS.md, .planning/research/{SUMMARY,FEATURES,PITFALLS,ARCHITECTURE}.md, .planning/phases/01-proof-gates-and-scaffold/{01-CONTEXT,01-CONTRACTS,01-RESEARCH,01-VALIDATION,SKELETON,COVERAGE}.md, .planning/phases/01-proof-gates-and-scaffold/01-{02,03,04,05,09,10,13,14,15}-PLAN.md, .planning/phases/01-proof-gates-and-scaffold/evidence/G2-stt.md (line 1 only)</files>
  <read_first>01-CONTEXT.md lines 120-145 (D-17, D-18, D-22) and 190-200 (end of the decisions block); 01-CONTRACTS.md line 128 (C-08 repo approval); .planning/PROJECT.md line 5; REPORT.md line 3; .planning/research/SUMMARY.md line 11.</read_first>
  <action>
1. Mechanical pass: apply R-1..R-9 with one `perl -CSD -i -pe` over every file in `<files>` except G2-stt.md, using the skip rule from `<context>` (it leaves the three naming-history lines and all Exit Gate Log entries alone). Only the product-name lines change in ROADMAP.md (line 1 title, line 5 opening word); progress counts and checkboxes do not. D-17 now reads `APP_NAME=Markora`; C-02 follows. The executed plans 01-02/03/04/05/09/10 are included (decision 2): their remaining text and gates name the live Keychain items and dirs, and the 01-05 Task 1 gate must match the renamed `operator-preflight.sh`.
2. evidence/G2-stt.md: apply R-5 and R-6 to line 1 only (the authored VERDICT naming the Keychain items the operator must create). Every captured-output line stays.
3. Rewrite the three naming-history lines by hand (decision 5). Each says Markora is the name since 2026-12-02 and Holo was the earlier working name:
   - PROJECT.md line 5 becomes: `> 1. Name **Markora** (operator, 2026-12-02), by MarkX AI Labs. Earlier working names: "MarkX Recall", "Smriti", then "Holo" (2026-12-01, after Tony Stark's holographic workshop). The Holo name clashes (iOS app "HOLO: Productivity Reimagined" by NumoAI, Microsoft HoloLens) no longer apply; check Markora trademarks before public launch.`
   - REPORT.md line 3 becomes: `*Named **Markora** by the operator on 2026-12-02. Earlier working names: "MarkX Recall", "Smriti", then "Holo" (2026-12-01, after Tony Stark's holographic workshop). Made by MarkX AI Labs. The Holo name clashes (iOS app "HOLO: Productivity Reimagined" by NumoAI, Microsoft HoloLens) no longer apply; check Markora trademarks before public launch.*`
   - research/SUMMARY.md line 11 becomes: `> 1. Product renamed **Markora** on 2026-12-02 (earlier working names "MarkX Recall", "Smriti", "Holo").`
4. Repo name: run `gh repo view MARKXAILABS/markora-voice-analyzer` (read-only). "Could not resolve to a Repository" means the name is free. If the repo exists, STOP and return CHECKPOINT REACHED: the operator chooses another name. Keep the operator's verbatim quotes in D-22 (01-CONTEXT.md) and C-08 (01-CONTRACTS.md line 128) unchanged. Right after each quote, add `; spelling corrected to markora per D-36`.
5. Add D-36 as ONE line, the last bullet of the decisions block, directly before `### Claude's Discretion`. It must start with `- **D-36:**` and state:
   - the operator decision of 2026-12-02 with the verbatim quote above;
   - that Holo was the working name from 2026-12-01 to 2026-12-02;
   - the full map: R-1..R-9, the golden-dir move with refs.lock re-verified, Anthropic workspace `holo-phase1` → `markora-phase1`, dev Keychain service `holo-dev` → `markora-dev`, DCR client_name default → Markora;
   - the repo change `MARKXAILABS/markxora-voice-analyzer` → `MARKXAILABS/markora-voice-analyzer`, with the operator asking for "correct spelling" and the `gh repo view` result from step 4 (the line must contain the text `gh repo view`);
   - what stays: the frozen ID `com.markxailabs.markora` (D-18, already Markora), the project folder `~/Projects/holo` (internal; moving it breaks session, worktree and memory paths), and the history files listed in `<context>`, which keep the old names as written; `holographic` and `HoloLens` are other words.
6. Check `wc -c < CLAUDE.md` is at most 32000 (T8; it was 28265).
7. Run the verify block BEFORE committing. Then stage the listed files by path and commit as `docs(quick-261202-ewp): rename product to Markora in docs and phase-1 plans (D-36)` with the Co-Authored-By trailer.
  </action>
  <!-- planner-discipline-allow: holo -->
  <!-- planner-discipline-allow: markxora -->
  <verify>
    <automated>set -euo pipefail
P=.planning/phases/01-proof-gates-and-scaffold; C="$P/01-CONTEXT.md"
grep -q '^- \*\*D-36:\*\*.*gh repo view' "$C" || { echo "MISSING: D-36 with the gh repo view result in 01-CONTEXT.md (pre-execution)"; exit 1; }
case "$(head -n 1 "$P/evidence/G2-stt.md")" in *'markora-deepgram, markora-anthropic'*) ;; *) echo "FAIL: G2 VERDICT line does not name the markora Keychain items"; exit 1 ;; esac
HS=$(mktemp); HE=$(mktemp)
git grep -i holo -- "$P/_discuss" "$P/*-SUMMARY.md" > "$HS" || { echo "FAIL: history census empty (expected 100)"; exit 1; }
n=$(wc -l < "$HS" | tr -d ' '); test "$n" -eq 100 || { echo "FAIL: history hit count $n, expected 100 (history must stay as written)"; exit 1; }
git grep -i holo -- "$P/evidence" > "$HE" || { echo "FAIL: evidence census empty (expected 5)"; exit 1; }
n=$(wc -l < "$HE" | tr -d ' '); test "$n" -eq 5 || { echo "FAIL: evidence hit count $n, expected 5 (only G2 line 1 changes)"; exit 1; }
grep -qx '# Roadmap: Markora' .planning/ROADMAP.md || { echo "FAIL: ROADMAP title not renamed"; exit 1; }
test "$(wc -c < CLAUDE.md)" -le 32000 || { echo "FAIL: CLAUDE.md over the 32000-byte T8 budget"; exit 1; }
EX=(':!**/_discuss/**' ':!**/*-SUMMARY.md' ':!.planning/phases/01-proof-gates-and-scaffold/evidence/**' ':!.planning/quick/**')
H=$(mktemp); M=$(mktemp)
git grep -n -i holo -- "${EX[@]}" > "$H" || { echo "FAIL: holo census empty (expected 11 allowlisted lines)"; exit 1; }
BAD=$(awk '{l=tolower($0)} l ~ /projects\/holo|holographic|hololens|earlier working name/ {next} /^\.planning\/phases\/01-proof-gates-and-scaffold\/01-01-PLAN\.md:/ {next} /^[^:]+:[0-9]+:- \*\*D-36:\*\*/ {next} /^[^:]+:[0-9]+:Exit gate — CLEAN — 2026-12-02 — corpus 69c40ee / {next} {print}' "$H")
test -z "$BAD" || { printf '%s\n' "$BAD"; echo "FAIL: holo lines above are outside the allowlist"; exit 1; }
N=$(wc -l < "$H" | tr -d ' '); test "$N" -eq 11 || { cat "$H"; echo "FAIL: holo census $N lines, expected 11"; exit 1; }
git grep -n -i markxora -- "${EX[@]}" > "$M" || { echo "FAIL: markxora census empty (expected 4)"; exit 1; }
BAD=$(awk '{l=tolower($0)} l ~ /markxora voice anlyser/ {next} /^[^:]+:[0-9]+:- \*\*D-36:\*\*/ {next} /^[^:]+:[0-9]+:Exit gate — CLEAN — 2026-12-02 \(re-gate after operator decisions/ {next} {print}' "$M")
test -z "$BAD" || { printf '%s\n' "$BAD"; echo "FAIL: markxora lines above are outside the allowlist"; exit 1; }
N=$(wc -l < "$M" | tr -d ' '); test "$N" -eq 4 || { cat "$M"; echo "FAIL: markxora census $N lines, expected 4"; exit 1; }
echo "T2-OK census holo=11 markxora=4"</automated>
  </verify>
  <done>The census prints exactly 11 old-name lines, each in the allowlist: (a) `~/Projects/holo` paths: 01-09-PLAN:93, 01-12-PLAN:97, REPORT.md:5; (b)+(c) naming history containing holographic/HoloLens or "earlier working name": PROJECT.md:5, REPORT.md:3, research/SUMMARY.md:11; the executed 01-01 rejected-option record: 01-01-PLAN:112, 120, 121; the historical Exit Gate Log entry (corpus 69c40ee); (d) D-36. The markxora census prints exactly 4: the operator quotes in D-22 and C-08, the historical app-ID re-gate entry, and D-36. History counts are unchanged. One commit. After the orchestrator's docs commit, STATE.md's quick-task row for 261202-ewp is the only allowed addition.</done>
</task>

<task type="auto">
  <name>Task 3: Re-gate phase 1 on the renamed plans and log it</name>
  <files>.planning/phases/01-proof-gates-and-scaffold/01-CONTEXT.md</files>
  <read_first>01-CONTEXT.md from line 263 to the end (Exit Gate Log: copy the shape of the last entry).</read_first>
  <action>
1. From the repo root, with `PATH=/opt/homebrew/bin:$PATH` (the toolkit needs bash 5; macOS bash 3.2 fails its selftest), run the gate with TK=`~/.claude/custom/red-team-phase/toolkit` and P=`.planning/phases/01-proof-gates-and-scaffold`:
   - `python3 $TK/rt_lint.py --phase-dir $P --phase 01 --repo . --gate`;
   - `python3 $TK/rt_step0.py --phase-dir $P --phase 01 --repo . --run --fail-on-skip`, then classify every FAIL tail from step0.json. Only `MISSING: … (pre-execution)` and the two known expected-red 01-12 gates are allowed. The tally must equal the planning baseline in `<context>` (the rename changes no line count, so the block ids are the same);
   - `python3 $TK/rt_consumers.py --phase-dir $P --phase 01 --repo . --gate --tests '.:**/*Test.kt' --tests '.:**/test_*.py'`;
   - `python3 $TK/rt_exec_guard.py --phase-dir $P --phase 01 --hash`.
   Any other outcome is a STOP: report it and do not write a CLEAN entry.
2. rt_step0 never runs executed plans, so run the executed 01-05 Task 1 gate yourself. It is the only `<automated>` block in 01-05-PLAN.md; the verify block extracts and runs it. It proves the preflight script and the plan agree on `MARKORA_GOLDEN_DIR`.
3. Append the entry at the END of 01-CONTEXT.md, in the same shape as the earlier entries. Its first line starts with `Exit gate — CLEAN — 2026-12-02 — re-gate after the Markora rename (D-36` and names: quick task 261202-ewp; name tokens changed only, in 9 plans (01-02, 01-03, 01-04, 01-05, 01-09, 01-10, 01-13, 01-14, 01-15) and 01-CONTRACTS.md; the checker was not re-run (a mechanical rename, the same rule as the app-ID re-gate); the lint numbers; the step0 tally with "identical to the pre-rename baseline"; consumers PASS with the same `--tests` args; the 01-05 Task 1 gate re-run green. Then add `plans_sha256 = <hex from --hash>` and `EXIT_GATE_CLEAN = true` as the last line. The three new lines must not contain either old name.
4. Run the verify block, then commit `docs(01): re-gate phase 1 after the Markora rename (D-36)` with the Co-Authored-By trailer.
  </action>
  <verify>
    <automated>set -euo pipefail
P=.planning/phases/01-proof-gates-and-scaffold; C="$P/01-CONTEXT.md"; TK="$HOME/.claude/custom/red-team-phase/toolkit"
grep -q '^Exit gate — CLEAN — 2026-12-02 — re-gate after the Markora rename (D-36' "$C" || { echo "MISSING: Markora re-gate entry in the Exit Gate Log (pre-execution)"; exit 1; }
test "$(tail -n 1 "$C")" = "EXIT_GATE_CLEAN = true" || { echo "FAIL: 01-CONTEXT.md does not end with EXIT_GATE_CLEAN = true"; exit 1; }
if tail -n 3 "$C" | grep -i -q -e holo -e markxora; then echo "FAIL: the new Exit Gate Log entry names an old name"; exit 1; fi
export PATH="/opt/homebrew/bin:$PATH"
python3 "$TK/rt_exec_guard.py" --phase-dir "$P" --phase 01 --check
python3 "$TK/rt_lint.py" --phase-dir "$P" --phase 01 --repo . --gate --out "$(mktemp -d)"
python3 "$TK/rt_consumers.py" --phase-dir "$P" --phase 01 --repo . --gate --tests '.:**/*Test.kt' --tests '.:**/test_*.py' --out "$(mktemp -d)"
O=$(mktemp -d)
python3 "$TK/rt_step0.py" --phase-dir "$P" --phase 01 --repo . --run --fail-on-skip --timeout 120 --out "$O"
python3 - "$O/step0.json" <<'PY'
import json, sys
d = json.load(open(sys.argv[1]))
want = {"PASS": 0, "FAIL": 11, "NO-VERDICT": 0, "SKIPPED": 0, "NOT-RUN": 0, "SKIPPED-EXECUTED": 23}
assert d["counts"] == want, d["counts"]
red = {"01-12-L80-auto": "FAIL: v4_route_fake missing", "01-12-L120-auto": "FAIL: no final v4 verdict"}
for b in d["blocks"]:
    if b["verdict"] != "FAIL":
        continue
    tail = b["run"]["tail"]
    if b["id"] in red:
        assert red[b["id"]] in tail, (b["id"], tail)
    else:
        assert "MISSING: " in tail and "(pre-execution)" in tail, (b["id"], tail)
print("STEP0 matches the pre-rename baseline")
PY
G=$(mktemp)
python3 -c 'import re,sys; o="<"+"automated>"; c="</"+"automated>"; open(sys.argv[2],"w").write(re.findall(re.escape(o)+"(.*?)"+re.escape(c), open(sys.argv[1]).read(), re.S)[0])' "$P/01-05-PLAN.md" "$G"
grep -q 'MARKORA_GOLDEN_DIR=' "$G" || { echo "FAIL: the 01-05 gate does not set MARKORA_GOLDEN_DIR"; exit 1; }
bash "$G"
echo "T3-OK"</automated>
  </verify>
  <done>rt_exec_guard --check says ALLOW on the new plans_sha256. lint and consumers PASS. The step0 tally and FAIL tails equal the pre-rename baseline. The executed 01-05 Task 1 gate passes against the renamed preflight. The Exit Gate Log ends with the new entry and `EXIT_GATE_CLEAN = true`. One commit.</done>
</task>

</tasks>

<threat_model>
## Trust Boundaries

| Boundary | Description |
|----------|-------------|
| macOS Keychain → stt-eval / preflight / SDK spike | API keys are read by service name at run time; a name mismatch means a missing key, never a leaked one |
| ~/MarkoraGolden (outside git) → evidence (git, future public repo) | only hashes and aggregate metrics may cross (D-35) |
| Plaud DCR client_name → Plaud consent screen | the name the operator sees when approving access |

## STRIDE Threat Register

| Threat ID | Category | Component | Severity | Disposition | Mitigation Plan |
|-----------|----------|-----------|----------|-------------|-----------------|
| T-ewp-01 | Information disclosure | Keychain items | high | mitigate | Task 1 step 1 checks for the old items without `-w`; Claude never reads, copies or moves a key; the operator re-creates under the new names (D-31) |
| T-ewp-02 | Tampering | golden set refs (D-08 frozen) | medium | mitigate | `shasum -a 256 -c refs.lock` after the `mv`, in Task 1's verify |
| T-ewp-03 | Tampering | half-renamed env var | medium | mitigate | the executed 01-05 Task 1 gate re-run in Task 3: if the script and the plan disagree, the gate reads the real golden dir and fails |
| T-ewp-04 | Repudiation | phase-1 gate state | low | mitigate | new Exit Gate Log entry with plans_sha256; rt_exec_guard --check ALLOW |
| T-ewp-05 | Spoofing | Plaud DCR client_name | low | accept | the default becomes the real product name; APP_NAME env still overrides (C-05) |
| T-ewp-06 | Information disclosure | public repo name | low | accept | `gh repo view` is read-only; the repo is created only by 01-14 after its privacy scrub (D-22) |
</threat_model>

<verification>
- Task 1, 2 and 3 verify blocks print T1-OK, T2-OK and T3-OK, each run before its own commit.
- Census allowlist (executor proves the count, Task 2): `git grep -n -i holo -- ':!**/_discuss/**' ':!**/*-SUMMARY.md' ':!.planning/phases/01-proof-gates-and-scaffold/evidence/**' ':!.planning/quick/**'` prints exactly 11 lines, all in (a) `Projects/holo` paths, (b) holographic/HoloLens, (c) naming history (including the executed 01-01 rejected-option record and the historical corpus-69c40ee Exit Gate Log entry), or (d) D-36. The `.planning/quick/**` exclusion covers this task's own PLAN and SUMMARY, whose text has to name the old name. The orchestrator's command did not have this exclusion.
- Suites named for rt_consumers: tools/stt-eval/test_eval.py, tools/stt-eval/test_fetch.py and tools/plaud-probe/test_probe.py (Task 1 verify), the Kotlin `jvmTest` suites via `scripts/gw … check` (Task 1 verify), and the 01-05 Task 1 gate (Task 3 verify).
- `androidApp/src/androidTest/kotlin/com/markxailabs/markora/spike/AnthropicSdkSpikeTest.kt` consumes `scripts/run-sdk-spike.sh`. It only receives the key as the `anthropicKey` instrumentation argument and never sees the Keychain service name. It needs the Fold and the operator's key, so it runs live in 01-13 through `scripts/run-sdk-spike.sh`, which will then read `markora-anthropic`. Here, Task 1 checks the script with `bash -n` and a check that it reads `markora-anthropic`.
</verification>

<success_criteria>
- Every forward-facing name is Markora per R-1..R-9 and D-36; history is unchanged (counts 100 and 5).
- `check` is green, AppConfig reads Markora, and the three Python suites pass.
- ~/MarkoraGolden verifies against refs.lock, and ~/HoloGolden no longer exists.
- Phase 1 is re-gated CLEAN with a new plans_sha256, and rt_exec_guard says ALLOW.
- 3 atomic commits with hooks passing; nothing pushed (no remote exists until 01-14).
</success_criteria>

<output>
Create `.planning/quick/261202-ewp-rename-product-holo-to-markora-in-forwar/261202-ewp-SUMMARY.md` with `status: complete`. It must include the census output, the three tool summary lines, the new plans_sha256 and the `gh repo view` result. It must also list the operator follow-ups: create the Keychain items `markora-deepgram` and `markora-anthropic`, and name the Anthropic workspace `markora-phase1` if not yet created. Do not commit the SUMMARY, STATE.md or this PLAN (the orchestrator does).
</output>
