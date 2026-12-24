VERDICT: PENDING — roll-up in progress

# Phase 2 evidence roll-up (C-01)

Each verdict below summarises line 1 of its raw files; a verdict is never evidence. The gates in `02-18-PLAN.md` parse the tool-captured blocks through `tools/evidence-block.sh`. 02-18 Task 3 sets every row to GO only when every raw file reads GO; until then a row stays PENDING and says what is still open. No device or CI result is claimed here before it has happened.

| SC | Evidence | Verdict |
|---|---|---|
| SC-1 | raw/sc1-mac.md, raw/sc1-fold.md | PENDING — real-account connect, sync and FACT lines wait on the 02-11 (Mac) and 02-12 (Fold) operator runs; O-2 verdict in 02-16 |
| SC-2 | raw/sc2-import.md, raw/drive-spike.md | PENDING — device imports, plays and the Drive inbox are 02-18 Task 2; the D-18 spike is 02-15 Task 3 (raw/sc2-import.md is not written yet) |
| SC-3 | raw/sc3-red-proof.md, raw/sc3-fold-kill.md | PENDING — the planted-delete red CI run is 02-18 Task 3; the Fold kill mid-download is 02-18 Task 2 (neither file is written yet) |
| SC-4 | raw/sc4-render.md | PENDING — JVM backstop measured (RenderBackstopTest 9/9, 27 captures, tool-counted); the Fold window facts, media session and render review wait on 02-12 Task 3 and 02-18 Task 2 |
| SC-5 | raw/sc5-secrets-mac.md, raw/sc5-secrets-fold.md | PENDING — Keychain / Keystore existence and secret-shape counts wait on the 02-11 and 02-12 operator runs and the 02-18 Task 2 roll-up |

## ATTESTED

Every line in `raw/*.md` that only a person or the agent's eyes observed, verbatim. None of them stands in for a parsed count. 02-18 Task 3 completes this list from every raw file.

- RENDER jvm reviewed=27 clipped=0 truncated=0 (ATTESTED)
