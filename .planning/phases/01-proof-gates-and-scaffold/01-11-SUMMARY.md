---
phase: 01-proof-gates-and-scaffold
plan: 11
subsystem: build / legal
status: complete
tags: [licensee, licence, agpl, legal-01, sc-5, check]
requires:
  - "01-06 (:androidApp module)"
  - "01-07 (:shared runtime deps: room3, sqlite-bundled)"
  - "01-08 (vendored Concentus + Sonic, tools/concentus-provenance.sh)"
provides:
  - "Licensee default-deny on :androidApp and :desktopApp, joined to check"
  - "scripts/licence-header-scan.sh + root :licenceHeaderScan in check"
  - "Gradle property licenceCanary (red-proof only)"
  - "THIRD_PARTY.md (D-29 three sections)"
  - "evidence/G5-legal.md VERDICT: GO"
affects: [01-12 (any port adds THIRD_PARTY rows via 01-16), 01-14 CI (check now runs Licensee + scan; upload licensee reports), 01-16 (OpenPlod/plaude-archiver rows), Phase 4 (anthropic-java/Ktor join the app classpath and Licensee)]
tech-stack:
  added: ["app.cash.licensee 1.14.1 (plugin, already in the catalog)"]
  patterns: ["P2 exit-code translation for git grep scans (0 hit -> 1, 1 none -> 0, other -> 2)", "property-gated red-proof dependency"]
key-files:
  created:
    - scripts/licence-header-scan.sh
    - THIRD_PARTY.md
    - .planning/phases/01-proof-gates-and-scaffold/evidence/G5-legal.md
  modified:
    - build.gradle.kts
    - androidApp/build.gradle.kts
    - desktopApp/build.gradle.kts
decisions:
  - "Licensee needs no allowUrl/allowDependency today: all 144 Android and 104 desktop artifacts map to SPDX Apache-2.0. Concentus is vendored (01-08), so the C6 allowDependency is not needed."
  - "The header scan excludes tools/concentus-provenance.sh as well as itself: both are scanners whose own grep patterns are the trigger words."
metrics:
  duration: "~25 min"
  completed: 2026-12-02
actuals:
  tokens: 7000    # chars/4 over the realized diff (27,829 chars)
  tasks: 2
  commits: 2
plan_head_before: 558a7069bd5be556f6afe8650102e3badf45512d
---

# Phase 1 Plan 11: Licence checks Summary

`check` now fails on copyleft: Licensee 1.14.1 runs default-deny (Apache-2.0, MIT, BSD-2-Clause, BSD-3-Clause, ISC by SPDX id only) on both apps, and a `git grep` header scan rejects AGPL/GPL/LGPL text in code and config. Both red proofs were run and captured: the AGPL canary `com.itextpdf:kernel:9.8.1` fails `:desktopApp:licenseeJvm`, and a planted `GPL-3.0-only` SPDX line makes the scan exit 1. `THIRD_PARTY.md` records Concentus and Sonic provenance, the consulted-not-copied projects and the dependency reports.

## Tasks

| Task | Name | Commit | Verify |
|---|---|---|---|
| 1 | Licensee and the header scan inside check (tracer) | 9bae894 | plan `<automated>` run verbatim: exit 0 (dry run lists `:licenceHeaderScan`, `:appNameScan`, `:androidApp:licensee`, `:desktopApp:licensee`; scan deterministic; `scripts/gw check` BUILD SUCCESSFUL) |
| 2 | THIRD_PARTY.md and the G5 red proofs | 238850e | plan `<automated>` run verbatim: exit 0 |

Tracer gate: Task 1's verify re-ran end-to-end and passed before Task 2 started.

## Measured exit codes (all captured in G5-legal.md by tools/evidence.sh)

| Run | Exit | Note |
|---|---|---|
| (a) `scripts/gw check` | 0 | Licensee on both apps, both scans |
| (b) `scripts/gw check -PlicenceCanary=true` | 1 | `:desktopApp:licenseeJvm` FAILED: `com.itextpdf:kernel:9.8.1` (and `io`, `commons`, `bouncy-castle-connector`) "Unknown license URL ...agpl-3.0.html is NOT allowed" |
| (c) scan with `shared/zz-licence-probe.kt` planted | 1 | names `shared/zz-licence-probe.kt:1` |
| (d) scan on clean tree after deleting the probe | 0 | `LICENCE-HEADER-SCAN: clean` |
| (e) `scripts/gw -q :androidApp:licensee :desktopApp:licensee` + report listing | 0 | three `artifacts.json` |
| scan with `GIT_DIR=/nonexistent` (not in G5, ad hoc) | 2 | `LICENCE-HEADER-SCAN: error 128` |

## Deviations from Plan

**1. [Rule 3 - Blocking] Header scan also excludes `tools/concentus-provenance.sh`**
- **Found during:** Task 1, first scan run.
- **Issue:** the 01-08 provenance script contains the copyleft words as its own `git grep` pattern (line 34), so the scan exited 1 on the clean tree.
- **Fix:** a second pathspec exclusion, with a comment naming both excluded files as scanners. Same reason the plan excludes the scan script itself. No other file is excluded.
- **Files:** scripts/licence-header-scan.sh. **Commit:** 9bae894

**2. [Rule 3 - Blocking, environment only] Copied the gitignored `local.properties` into the worktree**
- Fresh worktrees lack the SDK path, so `check --dry-run` failed on `:androidApp:lintReportDebug` ("SDK location not found"). Copied from the main checkout; it is gitignored and not committed. No repo change.

**3. No Licensee allowances were needed (P3 budget unused).** Every resolved artifact is Apache-2.0 by SPDX. Licensee prints "Allowed SPDX identifier ... is unused" warnings for MIT/BSD/ISC; left as warnings, not silenced.

## Known Stubs

None.

## Threat Flags

None. T-11-01 (SPDX-only allowlist, no copyleft id: verify grep clean), T-11-02 (THIRD_PARTY.md origin/commit/SPDX/path), T-11-03 (canary property-gated, (a) and (e) show the default build green after (b)) mitigated; T-11-04 accepted and recorded in THIRD_PARTY.md section 3.

## Notes for later plans

- **01-14 CI:** `./gradlew check` now runs Licensee (needs network for POM resolution, cached by Gradle) and the header scan. Upload `*/build/reports/licensee/**/artifacts.json`. Never pass `-PlicenceCanary`.
- **Phase 4:** moving anthropic-java/Ktor into the app puts them under Licensee; their POMs say Apache-2.0 (recorded in THIRD_PARTY.md).

## Self-Check: PASSED

- FOUND: scripts/licence-header-scan.sh (mode 755), THIRD_PARTY.md, evidence/G5-legal.md
- FOUND: 9bae894, 238850e in `git log`; `git rev-list --count 558a706..HEAD` = 2 before this SUMMARY commit
- `shared/zz-licence-probe.kt` absent; `git status --porcelain` clean after Task 2
