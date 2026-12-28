VERDICT: GO — SC-1..SC-5 proven

# Phase 2 evidence roll-up (C-01)

Each verdict below summarises line 1 of its raw files; a verdict is never evidence. The gates in `02-18-PLAN.md` parse the tool-captured blocks through `tools/evidence-block.sh`. 02-18 Task 3 set every row to GO on 2026-12-28, after every raw file read GO. No device or CI result was claimed here before it had happened.

| SC | Evidence | Verdict |
|---|---|---|
| SC-1 | raw/sc1-mac.md, raw/sc1-fold.md | GO — Mac and Fold both list the same 21 Plaud recordings, no gap |
| SC-2 | raw/sc2-import.md, raw/drive-spike.md | GO — four formats and a Drive file imported and played on Mac and Fold; D-18 spike measured |
| SC-3 | raw/sc3-red-proof.md, raw/sc3-fold-kill.md | GO — a planted delete turned CI red at noDeleteScan alone; a Fold download killed at 56 % resumed by Range |
| SC-4 | raw/sc4-render.md | GO — JVM backstop renders and six Fold screens reviewed on the final build, nothing clipped |
| SC-5 | raw/sc5-secrets-mac.md, raw/sc5-secrets-fold.md | GO — no secret shapes in logs or app data on either device; grants live in the Keychain / Keystore |

## ATTESTED

Every line in `raw/*.md` that only a person or the agent's eyes observed, verbatim. None of them stands in for a parsed count. 02-18 Task 3 completes this list from every raw file.

- RENDER jvm reviewed=27 clipped=0 truncated=0 (ATTESTED)
- FACT O-2 app_total: 21 (ATTESTED)
- RENDER fold reviewed=6 clipped=0 truncated=0 (ATTESTED)
- audio continued across fold and unfold (ATTESTED)
- TRAY visible dark (ATTESTED, operator 2026-12-07); light appearance set but menu bar stayed dark (black wallpaper) — template image, light render UNOBSERVED (WINDOWS #46)
