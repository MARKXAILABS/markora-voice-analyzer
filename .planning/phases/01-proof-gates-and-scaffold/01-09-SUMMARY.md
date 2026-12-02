---
phase: 01-proof-gates-and-scaffold
plan: 09
subsystem: plaud-ingest-gate
status: complete
tags: [plaud, sc-1, evidence, mcp, oauth]
requires:
  - 01-02 (tools/plaud-probe/probe.py, C-05)
provides:
  - .planning/phases/01-proof-gates-and-scaffold/evidence/G1-ingest.md (line 1 VERDICT GO; ROUTE-VERDICT official WORKS; D-05 facts and attestations)
  - "~/Markora-private/phase1/ingest/bd30a66e545a.ogg and 8f9a1d2cd884.ogg (outside git, input to 01-15)"
affects: [01-12 (not needed: its condition is official BLOCKED), 01-15 (plays the two downloaded recordings), 01-16 (final G1 check), Phase 2 PlaudSource]
tech-stack:
  added: []
  patterns:
    - "G1 is written by probe.py itself (C-01 writers table); Claude edits only line 1 plus one labelled NOTE block"
key-files:
  created:
    - .planning/phases/01-proof-gates-and-scaffold/evidence/G1-ingest.md
  modified:
    - .planning/phases/01-proof-gates-and-scaffold/evidence/G1-ingest.md
decisions:
  - "SC-1 official route WORKS (all eight D-02 conditions true), so G1 line 1 is VERDICT GO and the v4 fallback (01-12) is not needed"
  - "The API-vs-app recording count difference is recorded as a NOTE with its cause marked MEASUREMENT UNAVAILABLE, not explained by guesswork"
metrics:
  duration: ~10 min (Task 1) + operator run (Task 2) + ~10 min (Task 3)
  completed: 2026-12-02
plan_head_before: 3b6ebbde6c28506432986f92994f39e32b66628f
actuals:
  tokens: 3758   # chars/4 over G1 (6116 B) + this SUMMARY (8914 B)
  tasks: 3
  commits: 5
---

# Phase 1 Plan 09: Gate 1 ingest evidence Summary

The official Plaud route works. Markora registered its own MCP client, was granted `file-audio`, listed recordings, downloaded two Ogg/Opus recordings whose ffprobe durations match the API exactly, and saw the refresh token rotate. G1 line 1 is now `VERDICT: GO — official MCP route (own DCR client) downloads audio; see facts`.

## Tasks

| Task | Name | Commit | Result |
|---|---|---|---|
| 1 (tracer) | Public metadata recorded by the probe into G1 | `c775896` | probe exit 0 |
| 2 (checkpoint:human-action) | Operator runs the signed-in probe in their own Terminal | `c041c14` | `ROUTE-VERDICT official: WORKS — all eight D-02 conditions true` |
| 3 (auto) | Validate redaction and set the G1 verdict | `e0b6696` | Redaction gate exit 0; line 1 set to GO |

Other 01-09 commits: `42ccb11` (partial summary), plus this summary's commit.

## Verification (Task 3, run in this session)

- **Plan `<verify><automated>`, verbatim** (from the worktree root): `VERIFY_EXIT=0`. It covers the C-01 refusal-pattern grep (no output), `gitleaks dir --no-banner` ("no leaks found"), the final `ROUTE-VERDICT official: WORKS — ` line and a GO line 1.
- **Extra scans before commit, as counts only:**
  - presigned-URL pattern `https?://[^ ]*(X-Amz|Signature|token=)`, `/Users/` and `@`: 0 hits, both before and after the line-1 edit and the note.
  - `scripts/privacy-scan.sh` does not exist in this tree yet (C-08 names it), so it was not run.
- **Commit hooks** on `e0b6696`: gitleaks, detect-secrets and large-file passed; no-audio skipped (no audio files staged).
- **Downloaded audio against G1:** `shasum -a 256` and `stat -f %z` on both files under `~/Markora-private/phase1/ingest/` match `FACT recording[n].audio` and `FACT recording[n].bytes` exactly. The directory holds no other files, and every name has the `<sha12>.<ext>` shape.

## D-05 rows

| D-05 row | G1 line(s) | Kind |
|---|---|---|
| account version and region host | `account.version: not exposed`; `account.region_host: ap-southeast-1` | FACT |
| sign-in type and plan | `sign_in_type: Google`; `plan: starter` | ATTESTED |
| API vs app recording count | `recordings.api_count: 9` vs `app_recording_count: 10`, plus a NOTE | FACT + ATTESTED |
| codec and container | `recording[1..2].codec: opus`, `container: ogg`, `file_type: REC` | FACT |
| original vs transcoded audio | **No explicit row.** G1 shows `content_type: AUDIO` and `file_type: REC`, and a byte-identical re-download, but no line saying "original" or "transcoded". | **missing** |
| MB per hour from ≥ 2 recordings | `audio.mb_per_hour: 15.36 (2 recordings …)` | FACT |
| presigned URL lifetime | `presigned.lifetime_s: 3600` | FACT |
| identical re-download | `redownload.identical: yes (same sha256)` | FACT |
| highlight markers | `highlights: none found in list_recordings or get_recording`; `highlight_test_recording_present: yes` | FACT + ATTESTED |
| incremental-change support | `incremental: get_changes exposed (not called)` | FACT |
| paging and rate-limit headers | `paging: cursor_field=next,next_cursor; … pages_read=1`; `ratelimit_headers: none seen` | FACT |
| time zone of timestamps | `timestamps.tz: created_at_ms=epoch-number, updated_at_ms=epoch-number` | FACT |
| custom-scheme (Android) redirect | `custom_scheme_redirect: accepted 201` | FACT |
| phone session still signed in | `phone_signed_in_before: yes`; `phone_signed_in_after: yes` | ATTESTED |

Firmware (D-06): `ATTESTED firmware_version: V1.8.1`; BLE is not read (deferred).

## Recording count: API vs app

- G1 has `FACT recordings.api_count: 9`. It is exact: one page, no next cursor, no page failure.
- G1 has `ATTESTED app_recording_count: 10`. The operator said that was 7 of their own recordings plus 3 Plaud sample recordings that shipped with the app.
- The operator made one more recording while the probe was running, after the probe had already listed recordings. That recording is in neither count, so it does not explain the difference of one.
- The probe does not record where each recording came from. **G1 therefore does not show whether the 3 Plaud sample recordings are in the API list.** The cause of the difference is recorded in G1 as `MEASUREMENT UNAVAILABLE`. Settling it needs a re-list that marks each item as a Plaud sample or the operator's own, or the operator matching the two lists item by item.
- For Phase 2 this matters: a recording visible in the app may be missing from the API list. Phase 2 import should not assume the two lists have the same count.

## Operator-side outputs for 01-15

Both files live outside git under `~/Markora-private/phase1/ingest/` (directory mode 700), and the probe names them by sha256. No titles appear here or in G1.

| File name | sha256 prefix | Bytes | Duration (API = ffprobe) | Codec / container |
|---|---|---|---|---|
| `bd30a66e545a.ogg` | `bd30a66e545a` | 14504960 | 3399.500 s | opus / ogg |
| `8f9a1d2cd884.ogg` | `8f9a1d2cd884` | 1044992 | 244.820 s | opus / ogg |

## 01-12 (v4 fallback)

**Not needed.** 01-12 runs only when the official route is BLOCKED (D-03). The official route WORKS, so 01-12's own condition is false. 01-12 itself was not edited.

## Deviations from Plan

**1. [Resolved] Task 1 gate key typo.** The partial summary reported that the Task 1 gate grepped a flat key the probe never writes. The orchestrator has since corrected the plan: it now uses `FACT metadata.authorization_server.registration_endpoint`. Nothing more to do here.

**2. [Orchestrator-directed] G1 got a NOTE block as well as the line-1 change.** Task 3 step 3 says "edit only line 1". The orchestrator told me to record the operator's count caveat in G1 as a note. It is appended as a separate block headed `### 01-09 Task 3 note (Claude, 2026-12-02; not probe output, no fix applied)`. No probe-written line was changed. It contains no number typed by Claude. The verify gate passes with the note in place.

**3. [Process] G1 is written by probe.py directly, not through `tools/evidence.sh`** (as in the partial summary; the C-01 writers table names the probe).

**4. [Environment] Commit count.** The worktree sandbox refused writes under the git dir, so no plan ledger was written. `git rev-list --count 3b6ebbd..HEAD` gives 42 before this commit. Most of those belong to other plans merged into the branch between Task 1 and Task 3. `actuals.commits: 5` is the measured count of commits touching 01-09's files: `git log --oneline 3b6ebbd..HEAD -- evidence/G1-ingest.md 01-09-SUMMARY.md`, which gave 4 before this summary commit, plus this summary commit.

**5. [Observation, not fixed] `~/Markora-private` is mode 755.** The ingest subdirectory, which holds the audio, is mode 700, as T-09-03 requires. The parent is outside the repo and was left alone.

**6. [Gap] D-05 "original vs transcoded" has no explicit row** (see the table). It is not blocking for the official verdict. The audio is byte-stable across downloads and decodes as Ogg/Opus. Whether it is the device original is not stated.

## Known Stubs

None.

## Threat Flags

None. Task 3 made no network calls. It only read local files and ran local scans.

## Self-Check: PASSED

- FOUND: .planning/phases/01-proof-gates-and-scaffold/evidence/G1-ingest.md (line 1 `VERDICT: GO — …`)
- FOUND: commits c775896, 42ccb11, c041c14, e0b6696
- FOUND: ~/Markora-private/phase1/ingest/bd30a66e545a.ogg, 8f9a1d2cd884.ogg (sha256 and bytes match G1)
