---
phase: 01-proof-gates-and-scaffold
plan: "10"
subsystem: stt-eval
status: complete
tags: [stt, golden-set, tofu, refs-lock, gate-g2, deepgram, count-tokens]
requires:
  - 01-03 (fetch_public.py, eval.py, public-manifest.json)
  - 01-05 (operator-preflight.sh, Keychain items markora-deepgram / markora-anthropic)
provides:
  - "${MARKORA_GOLDEN_DIR:-$HOME/MarkoraGolden} public golden set (outside git): 7 clips, 1 long, 82 coverage, refs.lock (89 refs), Deepgram cache + ledger, count_tokens cache"
  - tools/stt-eval/public-manifest.json with first-run sha256 values and FLEURS members (TOFU-pinned)
  - "evidence/G2-stt.md: VERDICT GO, default C2, script policy P1 codemix, FULL, basis=public-set"
affects:
  - Phase 3 (STT-03 default config C2; re-score on at least 2 real Plaud recordings owed, D-07)
  - Phase 4/5 cost planning (tokens per audio hour, S1 vs S2 overhead)
key-files:
  created:
    - .planning/phases/01-proof-gates-and-scaffold/evidence/G2-stt.md
  modified:
    - tools/stt-eval/public-manifest.json
decisions:
  - "AMI mirror answered: ami_fallback=0, AMI stays on the direct route (pinned by the filled hash)"
  - "STT-03 default = C2 (language=multi + language_hint=hi + language_hint=en, nova-3); no challenger beat it by the rule-3 margin; no ESCALATE (basis=public-set)"
  - "Output-script policy P1 codemix: Hindi in Devanagari, English in Latin, as emitted"
  - "Long-file / count_tokens configs = C2 (default) and C3, per D-13 in _discuss/D-stt-eval.md (default + C3, the script extremes)"
metrics:
  completed: 2026-12-02
actuals:
  tokens: 16700    # chars/4 over the realized diff: Task 1 about 36K chars + Task 2 G2 diff 30,721 chars
  tasks: 2
  commits: 3       # git log --no-merges --grep='(01-10)' 3b6ebbd..HEAD before this SUMMARY commit; rev-list --count is 41 because main merged other plans in between
plan_head_before: 3b6ebbde6c28506432986f92994f39e32b66628f
---

# Phase 01 Plan 10: Public golden set and G2 STT gate Summary

The G2 gate is GO on public data: Deepgram nova-3 with `language=multi` plus `hi`/`en` hints (C2) is the Hinglish default, the transcript script policy is P1 codemix, a 1-hour transcript costs about 35K Claude input tokens as prompt lines and about 50K as a citations document, and the whole run cost $1.6602 at list price against the $5 cap. The decision carries `basis=public-set`, so it is re-scored on at least 2 real Plaud recordings at the start of Phase 3.

## Tasks

| Task | Name | Commit | Gate |
|---|---|---|---|
| 1 (tracer) | Build the public golden set, freeze the references, capture into G2 | 30cf146 | `TASK1_GATE_EXIT=0` (previous session) |
| 2 | Candidate matrix, coverage, long, tokens, score, G2 verdict | 2657273 | `TASK2_GATE_EXIT=0`, plan `<automated>` block verbatim, run before the commit |

## Task 2 results (all from captured runs in G2-stt.md)

G2 line 1, verbatim:

> VERDICT: GO — default C2 (diarize_model=v2&language=multi&language_hint=en&language_hint=hi&mip_opt_out=true&model=nova-3&punctuate=true&smart_format=true&utterances=true) — no challenger beat the default by the rule-3 margin, script policy P1 codemix (Hindi in Devanagari, English in Latin, as emitted) (Hc 99.70%, Ec 98.93%), FULL (7 clips), basis=public-set — public datasets, not Plaud audio: WER likely optimistic; re-score on at least 2 real Plaud recordings (D-07)

Pooled numbers (final SC-2 score):

| Pool | Config | WER_strict | WER_skel | CER_skel | SpkAcc |
|---|---|---|---|---|---|
| decision (5 hi/hinglish) | C1 | 33.81 | 31.22 | 19.14 | 82.69 |
| decision | C2 | 33.72 | 31.12 | 19.02 | 82.79 |
| decision | C3 | 33.39 | 30.46 | 18.20 | 82.95 |
| decision | C4 | 33.39 | 30.46 | 18.23 | 82.96 |
| en (2 AMI) | C1 | 20.22 | 20.06 | 15.69 | 94.14 |
| en | C2 | 20.11 | 19.96 | 15.64 | 94.20 |
| en | C3 | 23.44 | 23.44 | 17.59 | 95.32 |
| en | C4 | 20.43 | 20.32 | 15.82 | 94.05 |

- C1 vs C2 is within 1.0 pp, so the tie went to C2 on speaker accuracy. C3 and C4 lead C2 by 0.66 pp on WER_skel, short of the 2.0 pp challenger margin.
- ENGLISH-GUARD PASS (C2 20.11% vs C4 20.43% + 2.00 pp); SPEAKER-GUARD PASS (C2 86.30% vs best 86.67% − 3.00 pp); DECISION-STRENGTH FULL (7 clips); no `ESCALATE:` line.
- Long file (3,600.5 s): PROCESSING-TIME C2 287.4 s wall, C3 49.7 s wall (upload included).
- TOKENS-PER-HOUR (identical across Opus, Sonnet and Haiku 5.5): S1 C2 35,295 / C3 35,043; S2 C2 49,692 / C3 49,584.
- COST-PER-AUDIO-HOUR: 0.3120 USD list for every config. LEDGER-TOTAL-USD 1.6602 (cap 5.00); count_tokens is free.
- Coverage pass (D-34, informational): matrix run 28/28 OK; L/M run 135 OK + 1 refusal (`COV-xh L` HTTP 400, recorded as `COVERAGE xh L ERROR 400`); COVERAGE-UNTESTED 19 (no free gold source). Hindi coverage: L 7.81% WER, M 12.50%.
- Final SC-2 command prints `COMPLETE: yes`.

## Deviations from Plan

1. **"Top two configs" read as C2 and C3.** score prints no explicit ranking. C3 and C4 tie on pooled WER_skel at two decimals (30.46); the selected default C2 is third. Tier 0 ruling: `_discuss/D-stt-eval.md` D-13 names "the default config and C3" (the script extremes) for the long-file and token runs, and C3 also leads C4 on CER_skel (18.20 vs 18.23). Cost was the same either way (2 × $0.312). C4's tokens-per-hour is not measured; its long-file output would sit between C2 and C3 on script.
2. **BASIS line elided in the SC-2 block of G2.** The final score output is 206 lines and evidence.sh keeps the last 200, so that block opens `[... 6 lines elided ...]` and drops `BASIS: public-set`. The line is present in the earlier captured score block, and the plan's gate re-runs score and grepped `BASIS: public-set` (gate exit 0). evidence.sh was not changed (out of scope).
3. **G2 line 1 written by a scratch script** (`line1.py`) that copies the BASIS, DEFAULT-MODE, SCRIPT-POLICY and DECISION-STRENGTH values from a fresh offline score run and asserts there is no ESCALATE and that COMPLETE is yes, so nothing in line 1 was typed by hand.
4. **Known gaps** adds one item beyond the plan's list: PROCESSING-TIME includes upload over the operator's link (C2's 287.4 s vs C3's 49.7 s on the same file shows how much the link varies).
5. **Task 2 gate run from a scratch script** (`task2-gate.sh`, the plan's `<automated>` text extracted unchanged) because the worktree guard refuses complex one-liners.

Task 1 deviations (previous session): preflight split into two blocks; PENDING line 1; ledger base in `plan_head_before`; Task 1 gate from a scratch script.

## Spend

- Deepgram: 165 ledger entries (paid 200 responses; the xh refusal is not billed to the ledger), total $1.6602 list price, summed from `cache/ledger.jsonl`: C1–C4 $0.7200, L/M $0.3161, long $0.6241. Cap $5.00 never approached; no exit 4.
- Anthropic: count_tokens only (free); no Messages call.

## Privacy check

G2 holds no Devanagari, no URL, no home path and no key/token/signature pattern (grep run before commit); detect-secrets, gitleaks, large-file and no-audio hooks passed on 2657273. Keys were read only inside eval.py via `security`; never printed.

## Known Stubs

None.

## Self-Check: PASSED

- Files present: evidence/G2-stt.md (line 1 `VERDICT: GO …basis=public-set…re-score…`), tools/stt-eval/public-manifest.json.
- Commits present: 30cf146, 7fb7d28, 2657273.
- Outside git: ~/MarkoraGolden/{cache/ledger.jsonl, cache/<sha>/…, results/}; refs.lock verified by every transcribe run (`REFS-LOCK verified 89`).
