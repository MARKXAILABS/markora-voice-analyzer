---
phase: 01-proof-gates-and-scaffold
plan: 15
subsystem: desktop player, import (Android share + Mac drop), G4 verdict
tags: [SC-4, LEGAL-01, D-25, D-26]
status: complete
requires: [01-08, 01-09, 01-13]
provides:
  - "evidence/G4-spikes.md S3 opus-player GO on the real G1 Plaud Ogg/Opus file, with the operator's 1.5x ear check attested"
  - "evidence/G4-spikes.md S4 import GO: four IMPORT-CHECK lines sha_match=yes, mime=audio/mpeg on both platforms"
  - "evidence/G4-spikes.md line 1 final: VERDICT: NO-GO — S1 anthropic-sdk-android"
  - "Keys decision for 01-16: keys: kept"
affects: [01-16 (keys kept; phase close reads G4 line 1), Phase 2 import and player code (D-25/D-26 proven on real files), Phase 4 LLM client (S1 NO-GO stands)]
key-files:
  created:
    - .planning/phases/01-proof-gates-and-scaffold/01-15-SUMMARY.md
  modified:
    - .planning/phases/01-proof-gates-and-scaffold/evidence/G4-spikes.md
decisions:
  - "G4 line 1 is NO-GO naming S1 (the plan's rule: FALLBACK only when all four spikes are GO); S2, S3 and S4 are GO"
  - "Council inline (log 2026-12-05T08:20Z): the plaud sha checks use a real Plaud-produced MP3 from the Plaud app's external cache as the source; the Plaud app's direct share is recorded on its own line with sha_match=unverifiable, never yes"
  - "No manifest widening: the Plaud app's share reached the app under the existing audio/* filter (mime=audio/mpeg), so AndroidManifest.xml and MainActivity.kt are unchanged"
  - "Phase-1 keys: kept (operator, 2026-12-05)"
plan_head_before: 0cb647de42b4dba381033e1332fc2cc4b074a345
actuals:
  tokens: 4548
  tasks: 3
  commits: 2
completed: 2026-12-05
---

# Phase 1 Plan 15: Real-file Opus player, real-gesture import on both platforms, and the final G4 verdict Summary

**Status: COMPLETE.** All three tasks are done. G4 line 1 is final: `VERDICT: NO-GO — S1 anthropic-sdk-android (structured output throws NoSuchMethodError on ART); S2, S3 and S4 are GO`. The Task 1 and Task 3 verify commands both exited 0.

## Results

- **S3 opus-player: GO (D-25).** The G1 file (recording[1], 3399.5 s) is Ogg/Opus per ffprobe.
  - `opusCheck` gave a file sha256 equal to the one in G1.
  - It decoded to the end: 3399.480 s against ffprobe's 3399.500 s.
  - All 10 seeks landed within 0.008 ms of target, in under 1 ms each (the bound is ±60 ms in under 300 ms).
  - The 1.5x sample ratio is 0.6666, and decoding ran at 499.977x real time (the bound is ≥ 2x).
  - The synthetic GO from 01-08 still holds.
  - Operator ear check at 1.5x, attested: speech clear, pitch normal, no stutter.
- **S4 import: GO (D-26).** All four required IMPORT-CHECK lines are `sha_match=yes`, `mime=audio/mpeg`:
  - Android synthetic: shared from My Files, `ec458957…`, 160,539 B.
  - Android plaud: `markora-plaud.mp3` shared from My Files, `f75b6590…`, 519,632 B. The plan's newest-non-synthetic selector picks this file, and its on-device sha256 matches.
  - Desktop synthetic and desktop plaud: Mac drag; each IMPORT_OK sha256 equals `shasum -a 256 <` of the source.
- **The Plaud app's own share reaches the app.** It arrived as `IMPORT_OK mime=audio/mpeg bytes=511388 sha256=a8f72b83…`. The app's stored copy, pulled with `run-as`, re-hashes to that same value and is a complete MP3 of 73.08 s. No independent source copy exists, so this is recorded as `sha_match=unverifiable` (see Deviations).
- **MIME the Plaud app sends:** `audio/mpeg`. No `*/*` filter widening was needed, so T-15-02 does not apply and the prohibition stays unexercised.
- **Keys (D-31):** `keys: kept`. 01-16 should not expect the Deepgram or Anthropic keys to be revoked.

## Task Commits

| Task | Name | Commit |
|---|---|---|
| 1 | Real Plaud file through opusCheck; import pre-flight staged | `9c3bc95` |
| 2 | Operator gestures, ear check, keys decision (checkpoint:human-action) | none (operator replied "gestures done", "ear: ok", "keys: kept") |
| 3 | Hash comparisons, MIME, final G4 verdict | `257ebe1` |

## Verification

| Check | Exit |
|---|---|
| Task 1 `<verify>` (verbatim from plan) | 0 |
| Task 3 `<verify>` (verbatim from plan) | 0 |
| every `tools/evidence.sh` capture in Task 1 and Task 3 | 0 |
| pre-commit hooks (gitleaks, detect-secrets, large-file, no-audio) on both commits | passed |
| diff check: home path, device serial | 0 hits |
| `:androidApp:lintDebug :androidApp:testDebugUnitTest` | not run: MainActivity and the manifest are unchanged, so the conditional does not trigger |

## Deviations from Plan

**1. [Operator device constraint, council inline 2026-12-05T08:20Z] Source copy for the android/plaud hash check**
- **Found during:** Task 2 step 2.
- **Issue:** the Plaud app has no "save to phone" option, and its shared export stays in its private storage. Two exports of the same recording are not byte-identical (519,632 B and 511,388 B). So the plan's "export again and save to Download" step cannot give a source copy for the direct share.
- **Fix:** the source for the byte-exact plaud checks is a real Plaud-produced MP3 from the Plaud app's external cache (mp3, 73.08 s, `f75b6590…`). It was staged as `plaud-export.mp3` on the Mac and `Download/markora-plaud.mp3` on the phone, then imported by the operator from My Files and by Mac drag. The direct Plaud-app share is recorded on its own line as `sha_match=unverifiable`. Its regex is deliberately different from the four gate lines, so it is never counted as a match.
- **Added check:** the app's stored copy of the direct share was pulled and re-hashed, and it matches its IMPORT_OK sha256. It was probed as a 73.08 s MP3.
- **Files modified:** `evidence/G4-spikes.md`.
- **Commit:** `257ebe1`.

**2. [Worktree setup] Executor worktree recreated by the coordinator's instruction**
- The first harness worktree branched from `origin/main` (`1de6188`), not from the base `0cb647d`. As instructed by the coordinator, this agent created `.claude/worktrees/agent-01-15` on branch `worktree-agent-01-15` at `0cb647d`. No work was lost; the first worktree had no commits.

## Known gaps (stated, not papered over)

- `MEASUREMENT UNAVAILABLE — OPUS-PLAY underruns count`. The operator's `-Pplay=true` run printed the count to their Terminal, and it was not captured. Live playback quality rests on the attested ear check ("no stutter") plus the 499.977x throughput proxy that 01-08 defined. This gap is recorded in G4.
- The decode delta on the real file is -0.020 s (one 20 ms Opus frame), against -0.006 s on the 01-08 synthetic files. ffprobe reports `initial_padding=0` for this stream. D-25 sets no bound on the delta, and decoding reached the end.
- ffprobe lists a second stream in the G1 Ogg with `codec_name=unknown` (vendor tag `PALUD.AI`). It did not affect decoding.

## Threat Flags

None. No code changed. Evidence holds hashes, sizes, MIME, durations and neutral staged file names only. Audio, the pulled direct-share copy and the desktop log stay under `~/Markora-private/phase1/import/`.

## Self-Check: PASSED

- FOUND: `.planning/phases/01-proof-gates-and-scaffold/evidence/G4-spikes.md` (line 1 final)
- FOUND: commit `9c3bc95`
- FOUND: commit `257ebe1`
