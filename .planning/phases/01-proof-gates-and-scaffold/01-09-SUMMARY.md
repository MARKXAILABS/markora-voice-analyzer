---
phase: 01-proof-gates-and-scaffold
plan: 09
subsystem: plaud-ingest-gate
status: partial
tags: [plaud, sc-1, evidence, mcp, oauth, checkpoint]
requires:
  - 01-02 (tools/plaud-probe/probe.py, C-05)
provides:
  - .planning/phases/01-proof-gates-and-scaffold/evidence/G1-ingest.md (line 1 VERDICT PENDING + probe-written public metadata)
affects: [01-12 (v4 fallback only if official is BLOCKED), 01-15 (plays the recordings the operator's run downloads), 01-16 (final G1 verdict)]
tech-stack:
  added: []
  patterns:
    - "G1 is written by probe.py itself (C-01 writers table), not by tools/evidence.sh"
key-files:
  created:
    - .planning/phases/01-proof-gates-and-scaffold/evidence/G1-ingest.md
  modified: []
decisions:
  - "The Task 1 gate greps a flat key (FACT metadata.registration_endpoint) that the probe never writes. The probe writes metadata.authorization_server.registration_endpoint, and test_probe.py:398 pins that key. Neither probe.py nor the PLAN was edited; the gate typo is surfaced for the orchestrator to fix"
metrics:
  duration: ~10 min (Task 1 only)
  completed: null
plan_head_before: 3b6ebbde6c28506432986f92994f39e32b66628f
actuals:
  tokens: 2500
  tasks: 1
  commits: 1
---

# Phase 1 Plan 09: Gate 1 ingest evidence Summary (PARTIAL — stopped at Task 2, operator action)

`G1-ingest.md` exists, and its line 1 is `VERDICT: PENDING — official route not yet run by the operator`. Below it is the probe's own record of the live public Plaud OAuth/MCP metadata (exit 0, three unauthenticated GETs). The signed-in official-route run (Task 2) is the operator's to do, in their own Terminal. Task 3 (redaction check and verdict) runs after that.

## Tasks

| Task | Name | Commit | Result |
|---|---|---|---|
| 1 (tracer) | Public metadata recorded by the probe into G1 | `c775896` | probe exit 0. The verbatim gate exits 1 on a plan key typo (see Deviations). The same check run against the key the probe actually writes exits 0. |
| 2 (checkpoint:human-action) | Operator runs the signed-in probe | — | **Awaiting operator** |
| 3 (auto) | Validate redaction and set the G1 verdict | — | Not started; it needs Task 2's output |

## Verification (run in this session)

- `python3 -I tools/plaud-probe/probe.py --metadata-only --evidence .planning/phases/01-proof-gates-and-scaffold/evidence/G1-ingest.md` → `PROBE_EXIT=0` (Python 3.15.0, git `3b6ebbd`, UTC 2026-12-01T22:33:05Z).
- The facts it recorded, live:
  - issuer `https://mcp.plaud.ai/`;
  - authorize, token and revoke endpoints;
  - `registration_endpoint: https://mcp.plaud.ai/register`;
  - PKCE `["S256"]`;
  - token auth methods include `none`;
  - grants `authorization_code` and `refresh_token`;
  - protected resource `https://mcp.plaud.ai/mcp`, bearer in the header only;
  - `/health` HTTP 200, server version 0.3.14.

  All of this matches the curl check in 01-CONTEXT.md (2026-12-02).
- **Task 1 `<automated>` gate, verbatim:** `FAIL: metadata facts absent`, exit 1.
- **The same gate with only the key corrected** (`^FACT metadata\.authorization_server\.registration_endpoint: https://mcp\.plaud\.ai/register`): exit 0. It is just as strict: anchored, with the full URL.
- **Leak scan before commit:**
  - C-01 refusal-pattern grep plus the presigned-URL pattern: 0 hits;
  - `$HOME` literal: 0 hits;
  - e-mail shape: 0 hits;
  - `gitleaks dir --no-banner`: "no leaks found", rc=0;
  - `detect-secrets-hook --baseline .secrets.baseline`: rc=0.
- **Commit hooks** (gitleaks, detect-secrets, large-file, no-audio) all passed on `c775896`.

## Deviations from Plan

**1. [Rule 1 - Gate defect, not fixed here] The Task 1 gate greps a key the probe never writes**
- **Found during:** Task 1.
- **Issue:** the plan's `<automated>` gate and its acceptance criterion expect `FACT metadata.registration_endpoint: …`. The probe (01-02) writes the document name into the key, `FACT metadata.authorization_server.registration_endpoint: …`. Its own test asserts that shape (`tools/plaud-probe/test_probe.py:398`). C-05 says only `FACT metadata.<key>`.
- **Why it isn't fixed here:**
  - Editing probe.py would break its pinned test. It also touches 01-02's file, which 01-12 extends.
  - Editing 01-09-PLAN.md would change the `plans_sha256` that `rt_exec_guard.py` checks for later waves (HASH-MISMATCH).
  - Hand-typing a flat FACT line would be fabricated evidence (C-01).
- **What was done:** the verbatim gate was run and is reported as failing, exit 1. The equally strict corrected check passes, exit 0. The evidence itself is genuine and complete.
- **Orchestrator action:** fix the regex and the acceptance text in 01-09-PLAN.md to the namespaced key, then re-hash through the plan-phase exit gate. The other choice is for 01-16's verifier to accept the namespaced key.
- **Tracer gate:** the verbatim re-run fails, so expansion is halted, as the tracer rule requires. That matches the plan anyway: the next task is the operator checkpoint.

**2. [Process] G1 is written by probe.py directly, not through `tools/evidence.sh`**
- The dispatch said "via tools/evidence.sh". The plan's Task 1 action and the C-01 writers table both name probe.py itself as G1's writer. If the probe were wrapped in evidence.sh and pointed at the same file, it would append a second, duplicate block.
- The probe's real exit code (0) is recorded above.

**3. [Environment] The plan commit ledger was not written to `.git/worktrees/…`**
- The worktree sandbox refuses writes under the git dir. `plan_head_before` is the verified base `3b6ebbd`, and `commits` is measured with `git rev-list --count 3b6ebbd..HEAD`, which gives 1 before this SUMMARY commit.

## Operator-side outputs for 01-15

None yet. The sha256 prefixes and the `~/Holo-private/phase1/ingest/<sha12>.<ext>` names get recorded in Task 3, after the operator's run.

## Known Stubs

None. Line 1 says `VERDICT: PENDING`, which C-01 defines as an interim state. 01-16 fails if it is still PENDING.

## Threat Flags

None. The only network activity was three unauthenticated GETs on `https://mcp.plaud.ai`. No sign-in, token, client registration or download happened in this session.

## Self-Check: PASSED

- FOUND: .planning/phases/01-proof-gates-and-scaffold/evidence/G1-ingest.md
- FOUND: commit c775896
