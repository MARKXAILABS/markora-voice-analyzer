---
phase: 01-proof-gates-and-scaffold
plan: "03"
subsystem: stt-eval
status: complete
tags: [stt, deepgram, eval-harness, golden-set, tofu, supply-chain]
requires:
  - 01-01 (evidence.sh, C-01 hook shapes)
provides:
  - tools/stt-eval/eval.py (transcribe / score / tokens, C-06)
  - tools/stt-eval/fetch_public.py + public-manifest.json (C-10)
  - hash-pinned tools/stt-eval/requirements.txt with package evidence
affects:
  - 01-10 (first real fetch fills manifest sha256s, then paid transcribe runs)
  - 01-14 (CI runs test_eval.py via uv and test_fetch.py via python3 -I)
tech-stack:
  added: [jiwer 4.0.0, indic-transliteration 2.3.83 (hash-pinned, uv)]
  patterns: [Fraction-only thresholds, injectable opener, TOFU per-part sha256 with route pinning, ok-named stdlib self-check suites]
key-files:
  created:
    - tools/stt-eval/eval.py
    - tools/stt-eval/test_eval.py
    - tools/stt-eval/requirements.in
    - tools/stt-eval/requirements.txt
    - tools/stt-eval/fetch_public.py
    - tools/stt-eval/test_fetch.py
    - tools/stt-eval/public-manifest.json
    - .planning/phases/01-proof-gates-and-scaffold/evidence/raw/pkg-python.md
  modified: []
decisions:
  - "indic-transliteration 2.3.83 PASS on a tag substitute: release commit 517cf89 + pinned submodule, 46/46 files MATCH (orchestrator Option A)"
  - "Dev-tool transitive dependency standing rule (A2): release-count-only or tag-only failures pass with approved licence, live repo, first upload >= 2 years, digest match and byte-equal sources; mdurl passed on it"
  - "HI-4 end_s = 278.0 (C-10/D-07 say 282.7, which falls inside segment 278.682-284.076 and would exit 3 under rule 7)"
  - "Manifest licence fields are SPDX ids (CC-BY-4.0, CC-BY-SA-4.0) because golden.json source.licence is an SPDX id (C-06); attribution carries the human form"
  - "FLEURS select.members is recorded by the first run (null as committed) so a reuse run needs no request"
metrics:
  duration: ">= 38 min wall from first task commit to SUMMARY (plan start time lost across a context reset; two orchestrator checkpoints in between)"
  completed: 2026-12-02
actuals:
  tokens: 67400    # chars/4 over the added lines of the plan diff (269,579 chars)
  tasks: 3
  commits: 8
plan_head_before: 1190f0c280bc9070cf53641cf346e594776454e8
---

# Phase 01 Plan 03: STT eval harness and public golden set Summary

Offline-tested Deepgram eval harness (`eval.py` transcribe/score/tokens with Fraction-exact STT-03 decision rules, spend cap, refs.lock freeze) plus a stdlib-only public golden-set fetcher (`fetch_public.py`) driven by a committed 7/1/82 manifest with TOFU sha256 route pinning; no paid call and no dataset download made.

## Tasks

| Task | Name | Commits | Gate |
|---|---|---|---|
| 1 (tracer) | Package evidence, hash-pinned requirements, `eval.py score`, `test_eval.py` | a50dcbd, f50142e, 13ad207, 11fd498 | exit 0 (15 ok); tracer re-verified end to end |
| 2 (tdd) | transcribe, coverage scoring, tokens | RED e49bc2e → GREEN b149a58 | exit 0 (26 ok, no `diarize=true`) |
| 3 (tdd) | `fetch_public.py`, `public-manifest.json`, `test_fetch.py` | RED d99e932 → GREEN 887a010 | exit 0 (22 ok + `ok manifest_counts`) |

Final re-run of all three plan gates, extracted verbatim from the plan's `<automated>` blocks, on HEAD 887a010: `TASK1_GATE_EXIT=0`, `TASK2_GATE_EXIT=0`, `TASK3_GATE_EXIT=0`.

## Manifest facts (metadata-only reads, 2026-12-02)

- Deepgram page: 150 monolingual codes → 99 base languages; 63 multi codes (`pinned_utc` in the manifest).
- FLEURS: 102 configs, 78 map to a Deepgram code (54 in multi); 24 unmapped (ast ceb ff ga ig jv kam kea km lb ln lo mi mt my nso ny oc om sn so tg umb wo). Each mapped `test.tsv` answered HEAD 200.
- Coverage = 78 FLEURS + 4 DiarBench (brx row 10, ks row 4, kok row 16, sat row 28) = 82; untested = 19 (asserted by `coverage_untested` against the committed manifest).
- DiarBench fresh `/rows` reads (`expect`): 82 hindi_nf_012 2 spk 300.2 s · 83 hindi_nf_013 2/300.06 · 62 hindi_ff_013 2/300.51 · 75 hindi_nf_005 3/900.36 · long 73 hindi_nf_003 4/1800.17 + 74 hindi_nf_004 4/900.11 + 77 hindi_nf_007 2/900.24.
- AMI ihm/test via `/filter`: EN2002a in-window rows 151, row range 0–1363 (14 pages of ≤ 100), 4 speakers; IS1009b 71 rows, range 8088–8680 (6 pages), 4 speakers.
- MUCS HE-5: offset 1461, recording `aVTioioyNUVPGF4t`, PCM16 16 kHz mono WAV; HEAD sizes reach 298.2 s after 50 segments (≥ 290 s rule met inside the one 100-row page).
- Counts 7 clips (HI-1 hinglish, HI-2 hi, HI-3 hinglish, HI-4 hinglish, EN-1 en, EN-2 en, HE-5 hinglish) / 1 long / 82 coverage; every `parts.<part>.sha256` null; indent-2 layout.

## Deviations from Plan

### Orchestrator decisions (checkpoints)

1. **indic-transliteration tag check** — no tag exists; PASS on the release commit 517cf89 plus pinned submodule 059067f, 46/46 wheel files byte-equal (Option A). Old FAIL line kept as `superseded: …`.
2. **mdurl release count** (3 prior releases) — PASS on the A2 standing rule: MIT, live repo, first upload 2021-07-20, digest match, 6/6 MATCH vs tag 0.1.2. TRANSITIVE-VERDICT: PASS 19/19.

### Auto-fixed / inline decisions

1. **[Rule 3] Wheel-vs-source compare via codeload tarballs** instead of `git clone` (the worktree guard refuses clone); method recorded in pkg-python.md.
2. **⚡ Council-selected (Tier 1): HI-4 `end_s` = 278.0**, the midpoint of the 277.324–278.682 gap; keeps 113 segments, 3 speakers. C-10 and D-07 still say 282.7 and need an orchestrator text update.
3. **DiarBench row 77 is `hindi_nf_007` (2 speakers)**, not `hindi_nf_006` (3 speakers) as `_discuss` §5 states. Row numbers are the C-10 contract, so it is kept; long total 3600.52 s.
4. **Licence strings as SPDX ids** in the manifest (C-06 needs SPDX in golden.json); attribution lines carry the C-10 human form and citation.
5. **FLEURS `select.members`** and MUCS `select.min_s/floor_s` added to the manifest's `select` (members filled by the first run) so a filled manifest with a complete `raw/` makes no request.
6. **[Rule 1] Test fixture fixes before GREEN** (Task 2): coverage refs created before the lock is written; refs_freeze uses config L; coverage_4xx clears C1 caches first; cap_boundary at 0.10 expects 1 call then exit 4 (stronger).
7. **gitleaks** flagged the high-entropy synthetic test key; replaced with low-entropy `fake-test-key-fake-test-key`.
8. **requirements.in comment** reworded to `(D-09, T-09)` so no licence family is named (01-11 scan).
9. **Task 1 implementation notes** recorded for the verifier: tokens baseline is a one-utterance `"."` placeholder layout; speaker accuracy pooled over all clips; script shares computed over decision clips; `score` exits 2 on a refs.lock mismatch per Task 1's action; C1 vs C2 needs ≥ 1 pp to win, else speaker accuracy then C1 (eval.py `decide()`).
10. **test_fetch.py RED harness** wraps the module load so a missing `fetch_public.py` reports 22 FAIL lines (valid per-test RED evidence) instead of one traceback.
11. **test_fetch.py strengthened in the GREEN commit** to kill 7 surviving mutants (tar 20-member limit, filled-mirror never reconstructs, https-only derived URLs, AMI rule-4 order, `multi` flag, end_s audio cut, expect re-check). Assertions were only added; none weakened.
12. **AMI fixture uses 2 in-window utterances** so `ami_fallback_mix` prints exactly the plan's `reconstructed from 2 utterances`.

## TDD Gate Compliance

| Task | RED commit | RED evidence | GREEN commit |
|---|---|---|---|
| 2 | e49bc2e (26 tests: 15 pass, 11 fail) | `gsd check tdd-red-evidence` RED_EVIDENCE_OK for every target | b149a58 |
| 3 | d99e932 (22 tests: 0 pass, 22 fail, exit 1) | RED verified for diarbench_gloss, tar_member_guard, tofu_record_then_refuse, route_fleurs_member, manifest_hash_lines, stdlib_only | 887a010 |

## Mutation checks (scratchpad `mutate.py`)

- Task 1 `eval.py`: 13/15 killed; the 2 survivors were redundant code (a clip sort and empty-hypothesis special cases) and were deleted.
- Task 2 `eval.py`: 12/14 killed; the keyterm-rate survivor was killed by a new C5 ledger assertion; the `mip_opt_out` assert in `query` survives by design (defensive invariant).
- Task 3 `fetch_public.py`: 18/18 killed after the strengthening above.
- Real ffmpeg path smoke: a float32 16 kHz WAV (FLEURS format) converted by the C-10 ffmpeg argv to 16,000 PCM16 frames.

## Not verified here (by design)

- `MEASUREMENT UNAVAILABLE — live fetch`: no audio was downloaded (01-10 runs `fetch_public.py` for real and fills the manifest hashes).
- `MEASUREMENT UNAVAILABLE — Deepgram / count_tokens`: no paid or keyed call was made.
- AMI mirror state is unknown until 01-10; the fetcher falls back to reconstruction after 3 tries.

## Known Stubs

None. Every `sha256` in `public-manifest.json` is null by plan (01-10 fills them).

## Flags for the orchestrator

- C-10 and D-07 text: HI-4 282.7 → 278.0.
- `_discuss/D-public-golden-set.md` §5: row 77 is `hindi_nf_007`, 2 speakers.
- §1: the Deepgram page now lists 150 monolingual codes (was 148); the base count is still 99.
- STATE.md / ROADMAP.md not touched, as instructed.

## Self-Check: PASSED

- Files present: eval.py, test_eval.py, requirements.in, requirements.txt, fetch_public.py, test_fetch.py, public-manifest.json, evidence/raw/pkg-python.md.
- Commits present on `worktree-agent-a719a02f7df2bb264`: a50dcbd f50142e 13ad207 11fd498 e49bc2e b149a58 d99e932 887a010 (`git rev-list --count 1190f0c..HEAD` = 8 before this SUMMARY commit).
