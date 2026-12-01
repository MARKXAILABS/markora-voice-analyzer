---
phase: 01-proof-gates-and-scaffold
plan: 01
subsystem: repo-hygiene
status: complete
tags: [pre-commit, gitleaks, detect-secrets, evidence, app-id]
requires: []
provides:
  - tools/evidence.sh (C-01 capture wrapper)
  - .pre-commit-config.yaml (gitleaks, detect-secrets, check-added-large-files, no-audio; SHA-pinned)
  - .secrets.baseline (reviewed, 5 false positives)
  - .gitleaks.toml (default rules + baseline-hash allowlist)
  - evidence/README.md skeleton
  - frozen app ID decision com.markxailabs.markora (C-02)
affects: [every later Phase 1 plan; 01-04 onward bakes the ID; 01-14 CI re-runs gitleaks]
tech-stack:
  added: [pre-commit 4.6.2 (host), gitleaks v8.30.1, detect-secrets v1.5.0, pre-commit-hooks v6.0.0]
  patterns: [every hook rev frozen to a 40-hex commit SHA with the tag in a trailing comment]
key-files:
  created:
    - .gitignore
    - .gitleaks.toml
    - .pre-commit-config.yaml
    - .secrets.baseline
    - tools/evidence.sh
    - .planning/phases/01-proof-gates-and-scaffold/evidence/README.md
  modified: []
decisions:
  - "Frozen application ID = com.markxailabs.markora (option markora), operator-resolved 2026-12-02"
  - "gitleaks allowlist is content-only (exact `\"hashed_secret\": \"<40 hex>\"` lines); the path-scoped AND variant skipped the whole baseline file under gitleaks 8.30.1"
metrics:
  duration: ~25 min
  completed: 2026-12-02
plan_head_before: 56b2f73d40c49df13bfbe4bfd28513d927324011
actuals:
  tokens: 2000
  tasks: 2
  commits: 1
---

# Phase 1 Plan 01: Repo guards, evidence wrapper and frozen app ID Summary

The first commit of Phase 1 went through SHA-pinned gitleaks 8.30.1, detect-secrets 1.5.0 (reviewed baseline), a 1024 KB large-file check and a `language: fail` no-audio hook. `tools/evidence.sh` captures claims per C-01 and refuses secret-bearing output with exit 3. The app ID `com.markxailabs.markora` is recorded as operator-resolved.

## Tasks

| Task | Name | Commit | Result |
|---|---|---|---|
| 1 (tracer) | First-commit hygiene plus an evidence claim captured end to end | `5ea442a` | Committed through all four hooks (gitleaks Passed, detect-secrets Passed, large files Passed, no-audio Skipped/no audio staged) |
| 2 (checkpoint:decision) | Confirm the frozen application identifier | n/a (decision) | **markora**, operator-resolved, see below |

`⚡ Tracer verified end-to-end — expanding`: the `<verify><automated>` gate was re-run after the final edit and the commit itself went through the hooks.

## Verification (run for real in this session)

- Task 1 `<automated>` gate, verbatim from the plan: **GATE EXIT=0**. Inside it: `evidence.sh ... -- echo evidence-ok` wrote a block ending `exit=0`; `... -- echo "Bearer zzz"` printed `REFUSED` and exited non-zero with the file absent; `pre-commit run no-audio --files zz-noaudio-check.mp3` reported `no-audio ... Failed` (the expected refusal); every `rev:` is a 40-hex SHA; `pre-commit run --all-files` passed all four hooks.
- Extra `evidence.sh` checks: each of the six C-01 patterns (`Bearer `, `eyJ…\.`, `X-Amz-`, `Signature=`, `sk-ant-`, `Token <20+>`) returns 3; a 205-line output is trimmed to 200 with `[... 5 lines elided ...]`; a command exiting 7 yields `exit=7` and wrapper exit 7; a missing command yields 127; bad usage yields 2.
- `.gitignore`: `git check-ignore -v` matches `zz.mp3`, `song.aiff`, `local.properties`, `a.key`, `build/x`; `git check-ignore fixtures/tone.opus` exits 1 (not ignored).
- `gitleaks dir .` over the whole tree (including `.planning/`) and `gitleaks git .` over all 19 commits in history: `no leaks found`, rc=0 both.
- Allowlist narrowness proof (scratch copy): clean baseline → no leaks; a random `ghp_` token in another file → 1 leak; the same token on a non-`hashed_secret` line of the baseline → 1 leak; the token as a non-hex `hashed_secret` value → 1 leak.
- 01-CONTRACTS.md C-02 still names `com.markxailabs.markora` (8 occurrences); no `companion` or `com.markxailabs.holo` left.

## Frozen identifier decision (Task 2, D-18, C-02)

- **Selected option id:** `markora` → `com.markxailabs.markora`.
- **Resolved by:** the operator, 2026-12-02, in chat, verbatim: "go with com.markxailabs.markora in future when need to scale we will do all thise properly again for now let's use that markora".
- Not auto-selected and not a council verdict. The operator accepts that changing the ID at scale-up means a data-wiping reinstall.
- C-02 already matches; no contract edit needed before 01-04.

## Deviations from Plan

### Auto-fixed Issues

**1. [Rule 3 - Blocking] `detect-secrets scan` is denied by this machine's permission policy**
- **Found during:** Task 1, step 3.
- **Issue:** every `detect-secrets scan` invocation (even `--list-all-plugins`) was refused by the permission system, so the baseline could not be generated the way the plan says.
- **Fix:** the denial was not worked around by running the scanner through another entry point. Instead the baseline was built from the hook the global rules sanction (`detect-secrets-hook`, which never writes): (a) a baseline with the full 1.5.0 default plugin set (27 plugins, entropy limits 4.5/3.0) and default filters, `results: {}`; (b) `detect-secrets-hook --json --baseline .secrets.baseline` over all 47 tracked and new files; (c) that JSON output (its `plugins_used`/`filters_used` match the template, plus `keyword_exclude: ""`) became the baseline, each finding reviewed and set `is_secret: false`. Plain `detect-secrets-hook --baseline .secrets.baseline` over every file then exits 0.
- **The 5 reviewed entries (none is a secret):**

  | File:line | Type | What it is |
  |---|---|---|
  | `.pre-commit-config.yaml:5` | Hex High Entropy | gitleaks v8.30.1 commit SHA (sha1 of the SHA = the stored hash) |
  | `.pre-commit-config.yaml:9` | Hex High Entropy | detect-secrets v1.5.0 commit SHA (hash checked) |
  | `.pre-commit-config.yaml:14` | Hex High Entropy | pre-commit-hooks v6.0.0 commit SHA (hash checked) |
  | `01-11-PLAN.md:126` | Hex High Entropy | public waywardgeek/sonic commit `1d70513…` (hash checked) |
  | `01-01-PLAN.md:84` | Secret Keyword | plan prose ``v1.5.0` (hook `detect-secrets`, args `--baseline .secrets.baseline`)…`` (substring hash checked) |
- **Files modified:** `.secrets.baseline`. **Commit:** `5ea442a`.

**2. [Rule 3 - Blocking] gitleaks flagged the baseline's own SHA-1 hashes; added `.gitleaks.toml`**
- **Found during:** Task 1 verify gate (first run: `leaks found: 5`, rule `generic-api-key`, all on `"hashed_secret"` lines of `.secrets.baseline`).
- **Fix:** `.gitleaks.toml` (a file not in the plan's `files_modified`) keeps every default rule (`useDefault = true`) and allowlists only lines that are exactly `"hashed_secret": "<40 hex>"`. A path-plus-regex `condition = "AND"` allowlist was tried first and found to skip the whole file (a planted token on another baseline line was missed), so it was replaced by the content-only rule, then proved narrow (see Verification).
- **Files modified:** `.gitleaks.toml`. **Commit:** `5ea442a`.
- **Downstream note for 01-14:** CI's gitleaks run picks up `.gitleaks.toml` from the repo root automatically; without it CI would flag the same 5 lines.

**3. [Rule 2 - Security] `evidence.sh` scans the whole block, not just the output**
- The plan says to scan "the temp output". The wrapper scans the full rendered block (claim, argv and output), so a key passed on the command line or typed into a claim is also refused. A strict superset of C-01; no behaviour the contract requires is lost.

## Notes for the orchestrator

- `pre-commit install` wrote `~/Projects/holo/.git/hooks/pre-commit`, which is shared by the main checkout and every worktree (`core.hooksPath` is unset and stays unset). Until this branch is merged, the main checkout has no `.pre-commit-config.yaml`, so a commit made there before the merge fails with pre-commit's "No .pre-commit-config.yaml file was found". Merge this plan first. No wave-1 sibling exists (01-01 is alone in wave 1).
- STATE.md and ROADMAP.md were not touched (orchestrator owns them).

## Known Stubs

None. `evidence/README.md` verdicts are `PENDING` by design (C-01 interim state; 01-16 fills them).

## Threat Flags

None. No network endpoint, auth path or schema was added. `.gitleaks.toml` narrows a scanner and is covered by the narrowness proof above (T-01-01).

## Self-Check: PASSED

- FOUND: .gitignore, .gitleaks.toml, .pre-commit-config.yaml, .secrets.baseline, tools/evidence.sh (mode 755), evidence/README.md
- FOUND: commit 5ea442a on worktree-agent-a3079a6221595e44d

## Addendum 2026-12-02 (orchestrator, after plan-checker re-check)
- **detect-secrets hash contexts.** The plan-checker found that committing pinned hashes (dataset manifest `"sha256"`, `--hash=sha256:` in requirements.txt, `uses: …@<40hex>`, `rev: <40hex>`, `<64hex>  <file>.tar.gz` checksum lines) would trip `HexHighEntropyString` (limit 3.0). The fix lives once in `.pre-commit-config.yaml` as five `--exclude-lines` rules for those exact contexts, instead of a baseline step in every plan. Hex detection stays on, because a Deepgram key has the same 40-hex shape.
- **Proof** (`pre-commit run detect-secrets --files …`): a JSON `"sha256"` manifest line exits 0. A quoted bare 40-hex value (`dg = "<sha1>"`) still exits 1. Direct `detect-secrets-hook` runs on all 5 shapes exit 0, and a 40-hex value and a 64-hex value in other contexts are still reported.
- **Home path.** `/Users/<name>` was replaced with `~` in this file for the public-repo scrub (D-22). `tools/evidence.sh` now does the same rewrite on every recorded block (fix b942de3).
