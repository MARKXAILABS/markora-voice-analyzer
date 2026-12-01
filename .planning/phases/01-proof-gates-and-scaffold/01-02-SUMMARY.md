---
phase: 01-proof-gates-and-scaffold
plan: 02
subsystem: plaud-ingest-probe
status: complete
tags: [plaud, oauth, dcr, pkce, mcp, probe, redaction, sc-1]
requires:
  - 01-01 (pre-commit hooks, C-01 evidence rules)
provides:
  - tools/plaud-probe/probe.py (C-05 CLI; official route, --metadata-only, --attest-session)
  - tools/plaud-probe/test_probe.py (stdlib fake Plaud server, 15 tests, ok <name> lines)
affects: [01-09 (operator runs the probe live), 01-12 (adds --route v4 to this file), 01-14 (CI runs test_probe.py)]
tech-stack:
  added: []
  patterns:
    - "Redactor holds every live secret plus every string under a user-data key; evidence is written only after check() passes, else exit 3 and nothing written"
    - "A 12+ hex run is only written as a sha256= field; anything else becomes [HEX] at write time, and the test fails if [HEX] ever appears"
key-files:
  created:
    - tools/plaud-probe/probe.py
    - tools/plaud-probe/test_probe.py
  modified: []
decisions:
  - "If the token response omits `scope`, cond.scope_file_audio becomes true only after an audio download succeeds, and the evidence says so (RFC 6749 5.1)"
  - "WORKS requires every downloaded recording (up to 2) to pass the duration rule, not just the first"
  - "A step the probe did not expect (unknown response shape) writes PROBE-ERROR with the facts so far and exits 2. It never writes a ROUTE-VERDICT, so a probe bug cannot use up one of the D-02 INCONCLUSIVE tries"
  - "A callback state mismatch exits 2 (local), with nothing exchanged"
metrics:
  duration: ~25 min
  completed: 2026-12-02
plan_head_before: 1190f0c280bc9070cf53641cf346e594776454e8
actuals:
  tokens: 15752
  tasks: 2
  commits: 3
---

# Phase 1 Plan 02: Plaud probe, official route against a fake server Summary

`tools/plaud-probe/probe.py` is a stdlib-only probe for the official MCP route. It registers its own DCR client, runs PKCE S256 with a single-use 127.0.0.1:53682 callback, then the token exchange, MCP over JSON and SSE, a presigned download with no Authorization header, sha256, ffprobe, the D-02 duration rule and one refresh. It writes the D-05 fact table and the operator's ATTESTED rows into evidence only after the redaction self-check passes. A 15-test fake Plaud server proves WORKS, BLOCKED and INCONCLUSIVE offline.

## Tasks

| Task | Name | Commit | Result |
|---|---|---|---|
| 1 (tracer) | Official route end to end against a fake Plaud server | `b9242ab` | Gate exit 0; 8/8 tests ok |
| 2 (tdd) RED | Failing tests for the D-05 table, modes, attestations | `c74b475` | 5 target tests failed on behavior assertions, each `RED_EVIDENCE_OK` |
| 2 (tdd) GREEN | D-05 fact table, metadata-only, attest-session, attestations | `b5afc3b` | Gate exit 0; 15/15 tests ok |

`⚡ Tracer verified end-to-end, expanding`: the Task 1 `<automated>` gate was re-run on the committed code before Task 2 started.

## Verification (all run in this session)

- **Task 1 gate**, verbatim: `GATE1 EXIT=0`, re-run on the final code after Task 2: `GATE1 EXIT=0`.
- **Task 2 gate**, verbatim: `GATE2 EXIT=0`. All 15 lines print as `ok <name>`: pkce_rfc7636, parse_json, parse_sse, duration_boundaries, fake_route_works, evidence_digest_shape, fake_inconclusive_503, fake_blocked_403, d05_fact_rows, metadata_only, custom_scheme, refresh_rotation, planted_leak_exit3, attest_session, limiter.
- **Stdlib only:** an AST import scan of probe.py found 19 modules, and `sys.stdlib_module_names` lists every one as stdlib (0 non-stdlib).
- **Python 3.10 floor:** `ast.parse(..., feature_version=(3, 10))` passes on both files. **MEASUREMENT UNAVAILABLE: a runtime run on 3.10.** Only 3.14 and 3.15 are on this Mac, and installing 3.10 is outside the plan. The local runs used 3.15. CI (01-14) runs ubuntu-latest's python3.
- **The fake server enforces the protocol, not just the replies:** /authorize checks the client, the exact redirect, S256, the exact scopes and the resource. /token recomputes the PKCE challenge from the verifier. Refresh rotates and detects a replayed token. /dl refuses any Authorization header. list_recordings refuses `limit > 20`.
- **Mutation checks** (each mutant runs on a scratch copy and must fail at least one test). Caught:
  - a bare digest written;
  - client_id written;
  - an exclusive duration bound;
  - the download sending Authorization;
  - 5xx classed BLOCKED;
  - the self-check disabled (caught by planted_leak_exit3);
  - attested answers not scrubbed;
  - the custom-scheme client used to authorize;
  - rotation not compared by hash;
  - the RateLimit header filter too broad (the Mcp-Session-Id value was then caught as a leak);
  - metadata-only calling /register;
  - list limit 50.

  One mutant I wrote was a no-op. It was replaced by a real one, which the tests caught.
- **Prohibitions:**
  - Tools called: only `list_recordings`, `get_recording` and `get_current_user` (no mutating tool).
  - SCOPES is exactly `files-all file-sources file-notes file-audio`.
  - The client id always comes from the probe's own `/register` call.
  - No licence names appear in either file (01-11 header scan).
  - No code came from `@plaud-ai/*` or Riffado; the protocol was written from RESEARCH Pattern 5 and C8 only.
- **Hooks:** all three commits went through gitleaks, detect-secrets (the two RFC 7636 vector lines carry `# pragma: allowlist secret`), the large-file check and no-audio. `detect-secrets-hook` and `gitleaks dir` were also run over a sample evidence file (WORKS + BLOCKED + metadata-only fake runs): both rc=0.

## RED evidence (Task 2)

- Command: `python3 -I tools/plaud-probe/test_probe.py`, exit 1, 10/15 passed.
- The failing targets and their messages:
  - `d05_fact_rows`: "D-05 fact account.region_host missing";
  - `metadata_only` and `attest_session`: argparse "unrecognized arguments";
  - `custom_scheme`: "default fake rejects the custom scheme";
  - `refresh_rotation`: the `refresh_rotates: yes` assertion.
- Each target was checked with `gsd-tools check tdd-red-evidence` and returned `RED_EVIDENCE_OK target_test_failed`. The validator parses node TAP, so the same run's `ok`/`FAIL` lines were transcribed mechanically into TAP for it.
- **Unexpected green, investigated:** `planted_leak_exit3` and `limiter` already passed at RED. The plan's Task 1 action already requires the `Limiter` class (item 1) and the pre-write self-check with exit 3 (item 5), so Task 1 built both and Task 2 only adds their tests. The redaction-disabled mutant shows `planted_leak_exit3` is a real test.

## Deviations from Plan

### Auto-fixed Issues

**1. [Rule 2 - Security] Bare hex in server-provided text is rewritten to `[HEX]` at write time**
- **Found during:** Task 1 (C-01 digest shapes).
- **Issue:** server-provided values (error bodies, the /health body, header values) can carry request ids or commit hashes, and those would break the C-01 digest-shape rule in a committed evidence file. A failed commit would then tempt someone to hand-edit evidence, which C-01 forbids.
- **Fix:** `write_evidence` checks the raw text for held secrets and refusal patterns first (exit 3), then rewrites any 12+ hex run not preceded by `sha256=` to `[HEX]`. `evidence_digest_shape` asserts that `[HEX]` never appears in the fake run, so a probe change that writes a digest in the wrong shape still fails the test.
- **Files:** probe.py, test_probe.py. **Commit:** `b9242ab`.

**2. [Rule 2 - Security] Free text is scrubbed: error bodies and operator answers**
- Error bodies (D-02, "passed through the Redactor") and the operator's attested answers go through `Redactor.scrub`. It replaces held secrets and whole C-01 token shapes with `[REDACTED]`, masks e-mails and caps length.
- **Why:** an answer that contains an e-mail must not abort the whole live run with exit 3. The fake run feeds an e-mail into `sign_in_type` and asserts it never reaches the evidence.
- **Commit:** `b5afc3b`.

**3. [Rule 2 - Security] `--base-url` must be https (http only for loopback); download URLs must be https unless the base is loopback**
- This keeps tokens and audio off plaintext.
- **Commit:** `b9242ab`.

**4. [Rule 1 - Bug] Test runs left `tools/plaud-probe/__pycache__/` untracked**
- **Fix:** `sys.dont_write_bytecode = True` before the probe module loads.
- **Commit:** `b5afc3b`.

**5. [Rule 2] Extra facts beyond the D-05 list, for 01-09 to interpret**
- The extra facts: `mcp.tools`, `mcp.protocol_version`, `token.scope_granted`, `account.fields` (key names only), `recording[n].content_types`, `recording[n].content_type` (original vs transcoded) and `recording[n].file_type`.
- **Why:** the `get_current_user` and highlight schemas are not documented (RESEARCH lists none), so key names are recorded instead of guessing values.
- **Commit:** `b5afc3b`.

None of these changes the C-05 CLI or the exit codes.

## Assumptions the live run (01-09) will test

These shapes are inferred, not verified at source:

- **Account facts:** the `get_current_user` fields are picked by key-name pattern (region/host/domain/server, version, *mail*, user_id/uid/id). `account.fields` lists every key, so a wrong pick shows up in the evidence.
- **Highlights:** detected by key names matching `highlight|mark|bookmark` in list_recordings and get_recording, as counts only. `read_content` is not called, to keep transcript content out of the run.
- **MCP:** requests protocol `2025-06-18` and echoes what the server returns. It also sends `notifications/initialized`, which is one extra call.
- **Presigned URL:** `download_expires_at` can be ISO-8601 or an epoch in seconds or milliseconds. Anything else gives `MEASUREMENT UNAVAILABLE`.
- **HTTP budget:** the fake WORKS run made 17 requests (measured from the fake server's log: /mcp 8, /dl 3, /register 2, /token 2, discovery 1, /authorize 1, with 2 list pages). Live, the browser makes the authorize request, so the probe itself makes 15 to 17 calls for 1 to 3 list pages, under the cap of 30. Spacing is 1 s, so about 15 to 20 s plus the sign-in.

## Notes for the orchestrator

- **detect-secrets is not a reliable digest-shape guard for evidence `.md` files (measured).**
  - In a one-line `.md` file, `FACT recording[9].audio: <64 hex>` is rejected (rc=1).
  - The same line appended to a real probe evidence block is not flagged (rc=0). A suffix bisect shows that adding the `- git: <sha>` header line plus the lines after it turns detection off; no single line does.
  - The likely cause is that detect-secrets' eager file parsers re-read the file. That is inferred, not checked in its source.
  - C-01's hook-shape claims hold for the one-line probes they were measured on. They do not guarantee that a wrong-shape digest inside evidence is caught at commit.
  - For probe evidence, the probe's write-time guard plus `evidence_digest_shape` is the real enforcement.
  - 01-09 and 01-16 should not rely on the hook alone for other G-files. `scripts/privacy-scan.sh` (01-14) could add a `(?<!sha256=)(?<!head=)[0-9a-f]{12,}` grep over `evidence/`.
  - Not changed here: the hook config is 01-01's and must not be weakened.
- **The scratchpad is shared with sibling executors.** During this run another session overwrote a helper file of mine with the same name (`mutate.py`). My `bisect.py` sat in that folder for a few minutes and could have shadowed the stdlib `bisect` for any script run from there without `-I`. It is renamed. Helpers now live in `scratchpad/x0102/`.
- STATE.md and ROADMAP.md were not touched, as instructed.

## Known Stubs

None. `--route v4` is not a stub: 01-12 adds it only if the official route is BLOCKED.

## Threat Flags

None beyond the plan's register. The only new network surface is the loopback listener (T-02-01: 127.0.0.1 only, single use, constant-time `state` check, PKCE S256, 180 s timeout). The probe makes outbound calls only to `--base-url` and the presigned host.

## Self-Check: PASSED

- FOUND: tools/plaud-probe/probe.py, tools/plaud-probe/test_probe.py
- FOUND: commits b9242ab, c74b475, b5afc3b (`git rev-list --count 1190f0c..HEAD` = 3 before this SUMMARY commit)
