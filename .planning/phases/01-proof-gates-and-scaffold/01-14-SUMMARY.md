---
phase: 01-proof-gates-and-scaffold
plan: 14
subsystem: publication-gate-and-ci
status: partial
resume_point: "Task 3 runs in the main checkout (orchestrator)"
tags: [privacy, ci, pre-push, github-actions, D-22]
requires: [01-02, 01-03, 01-11, 01-12]
provides:
  - scripts/privacy-scan.sh (publication gate: tree, every rev's tree, messages, identities)
  - scripts/test_privacy_scan.py (nine red/green cases on throwaway repos)
  - privacy-scan pre-push hook (.pre-commit-config.yaml, installed in the shared hooks dir)
  - .github/workflows/ci.yml (jobs secrets, build)
affects: [01-14 Task 3 (scrub, repo, push, PR, CI run), 01-16 (merge on green CI)]
tech-stack:
  added: []
  patterns:
    - "Scanners print class + location only (HIT <class> <rev12|worktree>:<where>:<line>), never the matched text"
    - "Planted test values assembled at run time so the repo never matches its own scan"
key-files:
  created:
    - scripts/privacy-scan.sh
    - scripts/test_privacy_scan.py
    - .github/workflows/ci.yml
  modified:
    - .pre-commit-config.yaml
decisions:
  - "default_install_hook_types placed at the end of .pre-commit-config.yaml so existing lines keep their numbers and .secrets.baseline needs no line-number update"
  - "Existing hooks keep no stages restriction, so at pre-push they also re-run over the pushed range; proven passing over all files at stage pre-push"
  - "Leak scanner binary goes to $RUNNER_TEMP and onto PATH, so the checkout stays clean and the step reads `gitleaks git ...`"
  - "ffmpeg step asserts the libopus encoder (OpusPlayerTest encodes with -c:a libopus and reads ffprobe)"
metrics:
  duration: "~45 min"
  completed: 2026-12-02
  tasks_completed: 2
  tasks_total: 3
  files: 4
actuals:
  tokens: 6500
  tasks: 2
  commits: 2
plan_head_before: 931a8a17483f2a1761e5c0cc6bcc340d1645747f
---

# Phase 1 Plan 14: Privacy scan and CI workflow (Tasks 1-2) Summary

A full-history privacy scan (home path, e-mail, phones, C-01 token values over tree, every commit, messages and identities) with a mutation-checked red/green self-test now guards every push via pre-commit's pre-push hook, and a SHA-pinned, read-only GitHub Actions workflow runs the leak scanner, the privacy scan and the whole Phase 1 suite. Task 3 (scrub, public repo, push, PR, CI) is not started: it must run in the main checkout with one worktree.

## Tasks

| # | Task | Commit | Verify (`<automated>` run verbatim) |
|---|------|--------|------|
| 1 | Privacy scan + self-test + pre-push hook (tracer) | ec8aff6 | exit 0 (nine `ok` lines) |
| 2 | ci.yml authored, pinned, parsed, commands proven locally | 95a6f27 | exit 0 |
| 3 | Scrub, repo, push, PR, CI run | not started | resume point: main checkout (orchestrator) |

## Task 1 detail

- Self-test: `python3 -I scripts/test_privacy_scan.py` prints the nine `ok` lines on Python 3.15 (local) and 3.12 (ubuntu-latest's python3, via uv).
- Mutation check (scratch copies, not committed): dropping the per-rev tree scan turns `home_in_past_commit_fails` red; dropping the message scan turns `home_in_message_fails` red; printing the match text turns the leak assertion red.
- Clean twin of the past-commit case exits 0; the planted case exits 1 with `HIT home <rev1>:notes.txt:2` and no worktree hit.
- The two negative-assertion lines in tools/stt-eval/test_fetch.py (bare `/Users/` followed by a quote) do not match: the current tree scans with 0 worktree hits.
- Pre-push hook: `pre-commit install --hook-type pre-push` wrote the shared hooks dir file (`git rev-parse --git-path hooks/pre-push`); core.hooksPath unset. `pre-commit run --hook-stage pre-push --all-files`: gitleaks, detect-secrets, large-files pass; no-audio skipped; privacy-scan fails on history only (expected until Task 3).

## Privacy scan on this repo (counts and file:line only)

| Scope | Hits | Detail |
|---|---|---|
| Current tracked tree (`worktree`) | 0 | none |
| Full history (101 revs at 95a6f27) | 121, all class `home`, in 13 distinct revs | `_discuss/BRIEF.md` lines 6-12 and 26 (13 revs each, 104), `_discuss/D-ingest-security.md:213` (13), `01-01-SUMMARY.md:100` (4) |
| Messages / identities | 0 | none |

No `email`, `phone-in`, `phone-intl` or `token` hit anywhere, so Task 3 step 1's "non-home hit" stop does not trigger on today's history. The revs are counted from `git rev-list --all`, which in a multi-worktree repo includes other agents' branches and `refs/stash`; Task 3's one-worktree precondition is what makes the count mean "what gets published".

## Task 2 detail

Action pins (latest release tag, resolved read-only with `gh api .../releases/latest` then `.../commits/<tag>`):

| Action | Tag | Commit |
|---|---|---|
| actions/checkout | v7.0.1 | 3d3c42e5aac5ba805825da76410c181273ba90b1 |
| actions/setup-java | v6.3.0 | d1374f8ac74474200d16ef8ecee22c7ae7a51880 |
| gradle/actions/setup-gradle | v6.4.1 | 8da46b539cd8fe6ab27ca75128919a18d757604c |
| astral-sh/setup-uv | v10.4.1 | 2a39bcff78b189a5800d31cfcf0205c7a3e8381e |
| actions/upload-artifact | v7.0.2 | cf430e030ddbb5b0abf93d22962f4752f3646cd9 |

The leak-scanner tarball sha256 comes from the v8.30.1 release's own checksums file, pinned in the C-01 checksum-line shape. Input names used (`fetch-depth`, `distribution`, `java-version`, `name`, `path`, `retention-days`) were confirmed in each action.yml at the pinned SHA.

Local pre-checks (CI is the verdict):

| Command | Exit |
|---|---|
| `scripts/gw check :androidApp:assembleDebug` | 0 (103 tasks, 44 from build cache) |
| uv `test_eval.py` (Python 3.13) | 0 |
| `python3 -I tools/stt-eval/test_fetch.py` | 0 (also 0 on 3.12) |
| `python3 -I tools/plaud-probe/test_probe.py` | 0 (15/15; also 0 on 3.12) |
| `python3 -I scripts/test_privacy_scan.py` | 0 |
| `gitleaks git --no-banner --redact --exit-code 1` | 0 (86 commits, no leaks) |

## Deviations from Plan

1. **[Rule 3 - Blocking] `default_install_hook_types` at the end of `.pre-commit-config.yaml`, not the top.** At the top it shifted the three pinned-rev lines, and detect-secrets rewrote `.secrets.baseline` line numbers on the pre-push run. At the end, the baseline is untouched and all hooks pass. Same semantics. Commit ec8aff6.
2. **[Rule 1 - Bug] Gate literal `gitleaks git`.** The first draft ran the binary by path (`"$RUNNER_TEMP/gitleaks" git`), so the Task 2 gate failed on its `gitleaks git` literal. Fixed in the workflow by exporting `$RUNNER_TEMP` onto PATH; the gate was not touched. Commit 95a6f27.
3. **Plan commit ledger file not written.** The worktree-isolation guard refused the `$(git rev-parse --git-dir)` command form. The base is recorded here as `plan_head_before` (931a8a1, verified at start), and `commits: 2` = `git log --oneline 931a8a1..HEAD` before this docs commit.
4. Not run: Task 3 (by instruction). No repo, remote or push was created.

## Notes for Task 3 (orchestrator)

- Existing hooks have no `stages`, so the pre-push hook also re-runs gitleaks, detect-secrets and large-files over the pushed range. They pass over all files today.
- In CI, `git rev-list --all` also covers `refs/remotes/origin/*` and GitHub's PR merge commit (committer `noreply@github.com` is allow-listed). The PR merge commit's author e-mail is not checked locally; the first CI run will show whether it needs attention.
- `local.properties` was copied for the Gradle pre-check and deleted afterwards (it is gitignored, never committed).

## Known Stubs

None.

## Threat Flags

None. The new surface is the workflow itself (T-14-02, T-14-03), mitigated as planned: SHA pins, checksum-verified binary, `permissions: contents: read`, two triggers, GitHub-hosted runners, no secret reads.

## Self-Check: PASSED

- FOUND: scripts/privacy-scan.sh, scripts/test_privacy_scan.py, .github/workflows/ci.yml, .pre-commit-config.yaml (privacy-scan hook)
- FOUND: commits ec8aff6, 95a6f27
