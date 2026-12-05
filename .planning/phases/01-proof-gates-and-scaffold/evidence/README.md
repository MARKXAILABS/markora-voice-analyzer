# Phase 1 evidence

Every claim here is captured by `tools/evidence.sh` (C-01): command, verbatim output, exit code, UTC and git SHA; nothing hand-typed.
Each verdict cell below is copied from the "gate verdicts" capture at the end of this file, which reads line 1 of each gate file.

| SC | Gate file | Verdict |
|---|---|---|
| SC-1 | [`G1-ingest.md`](G1-ingest.md) | GO — official MCP route (own DCR client) downloads audio; see facts |
| SC-2 | [`G2-stt.md`](G2-stt.md) | GO — default C2 (diarize_model=v2&language=multi&language_hint=en&language_hint=hi&mip_opt_out=true&model=nova-3&punctuate=true&smart_format=true&utterances=true) — no challenger beat the default by the rule-3 margin, script policy P1 codemix (Hindi in Devanagari, English in Latin, as emitted) (Hc 99.70%, Ec 98.93%), FULL (7 clips), basis=public-set — public datasets, not Plaud audio: WER likely optimistic; re-score on at least 2 real Plaud recordings (D-07) |
| SC-3 | [`G3-build.md`](G3-build.md) | GO — clean clone builds both targets; consent notice shown on first launch on Mac and Fold8 |
| SC-4 | [`G4-spikes.md`](G4-spikes.md) | NO-GO — S1 anthropic-sdk-android (structured output throws NoSuchMethodError on ART); S2, S3 and S4 are GO |
| SC-5 | [`G5-legal.md`](G5-legal.md) | GO — Licensee default-deny and copyleft header scan run in check; canary and planted header both fail the build |

Phase-1 keys: kept (operator, D-31)

Nothing deleted in Phase 1; tools/plaud-probe/ is deleted when Phase 2's PlaudSource lands; tools/stt-eval/ stays (D-27).

Gate files: [G1-ingest.md](G1-ingest.md), [G2-stt.md](G2-stt.md), [G3-build.md](G3-build.md), [G4-spikes.md](G4-spikes.md), [G5-legal.md](G5-legal.md). Raw captures: [raw/](raw/).

### gate verdicts
- utc: 2026-12-05T08:41:04Z
- git: 77da079

$ bash -c cd .planning/phases/01-proof-gates-and-scaffold/evidence && for f in G1-ingest.md G2-stt.md G3-build.md G4-spikes.md G5-legal.md; do printf "%s: " "$f"; head -1 "$f"; done

```text
G1-ingest.md: VERDICT: GO — official MCP route (own DCR client) downloads audio; see facts
G2-stt.md: VERDICT: GO — default C2 (diarize_model=v2&language=multi&language_hint=en&language_hint=hi&mip_opt_out=true&model=nova-3&punctuate=true&smart_format=true&utterances=true) — no challenger beat the default by the rule-3 margin, script policy P1 codemix (Hindi in Devanagari, English in Latin, as emitted) (Hc 99.70%, Ec 98.93%), FULL (7 clips), basis=public-set — public datasets, not Plaud audio: WER likely optimistic; re-score on at least 2 real Plaud recordings (D-07)
G3-build.md: VERDICT: GO — clean clone builds both targets; consent notice shown on first launch on Mac and Fold8
G4-spikes.md: VERDICT: NO-GO — S1 anthropic-sdk-android (structured output throws NoSuchMethodError on ART); S2, S3 and S4 are GO
G5-legal.md: VERDICT: GO — Licensee default-deny and copyleft header scan run in check; canary and planted header both fail the build
```
exit=0

