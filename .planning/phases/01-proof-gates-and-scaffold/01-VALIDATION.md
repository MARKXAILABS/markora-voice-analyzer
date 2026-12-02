---
phase: "1"
slug: "proof-gates-and-scaffold"
# status lifecycle: draft (seeded by plan-phase) → validated (set by validate-phase §6)
status: draft
nyquist_compliant: false
wave_0_complete: false
created: "2026-12-02"
---

# Phase 1 — Validation Strategy

> Per-phase validation contract for feedback sampling during execution. Source: `01-RESEARCH.md` § Validation Architecture.

---

## Test Infrastructure

| Property | Value |
|----------|-------|
| **Framework** | kotlin-test + kotlinx-coroutines-test `runTest`; Compose `runComposeUiTest` (`org.jetbrains.compose.ui:ui-test:1.13.0`); AndroidJUnitRunner; Python stdlib asserts for `tools/` |
| **Config file** | none — Wave 0 creates the Gradle build |
| **Quick run command** | `./gradlew :shared:jvmTest :desktopApp:jvmTest` |
| **Full suite command** | `./gradlew check :androidApp:assembleDebug && uv run --no-project --python 3.13 --with-requirements tools/stt-eval/requirements.txt python -I tools/stt-eval/test_eval.py && python3 -I tools/stt-eval/test_fetch.py && python3 -I tools/plaud-probe/test_probe.py && python3 -I scripts/test_privacy_scan.py && scripts/privacy-scan.sh && gitleaks git --no-banner` |
| **Estimated runtime** | ~180 seconds (warm daemon; cold first build is longer) |

---

## Sampling Rate

- **After every task commit:** Run the quick run command (plus `test_eval.py` / `test_fetch.py` / `test_probe.py` when `tools/` changes)
- **After every plan wave:** Run the full suite command locally, then CI green on the PR
- **Before `/gsd-verify-work`:** CI green on `main` + G1..G5 evidence files each with a `VERDICT:` line
- **Max feedback latency:** 300 seconds

---

## Per-Task Verification Map

Filled by the planner per task (each task's `<verify><automated>` command). Gate-level sampling map:

| Gate | Requirement | Behavior | Test Type | Automated Command | Where |
|------|-------------|----------|-----------|-------------------|-------|
| SC-1 unit | — | PKCE S256 vector, SSE/JSON parse, redaction strips tokens/titles | unit | `python3 -I tools/plaud-probe/test_probe.py` | CI |
| SC-1 live | — | DCR → `file-audio` → list ≥1 → download → sha256 → ffprobe → duration → refresh | live probe | `python3 -I tools/plaud-probe/probe.py` | Operator Terminal |
| SC-2 self-check | STT-03 | scoring rules on synthetic text, `score` offline, coverage block | unit | `uv run --no-project --python 3.13 --with-requirements tools/stt-eval/requirements.txt python -I tools/stt-eval/test_eval.py` | CI |
| SC-2 reference converters | STT-03 | codemix-v1 rules per source, tar member guard, TOFU with one sha256 route per source shape, refs.lock writer, manifest public-only in the one-hash-per-line layout | unit | `python3 -I tools/stt-eval/test_fetch.py` | CI |
| SC-2 golden set + references | STT-03 | public set rebuilt offline from `raw/`, refs frozen before any paid call | live fetch + lock check | `python3 -I tools/stt-eval/fetch_public.py --golden ~/MarkoraGolden` then `(cd ~/MarkoraGolden && shasum -a 256 -c refs.lock)` | Mac (G2) |
| SC-2 score | STT-03 | pooled WER/CER/speaker/script + decision rule | offline re-run | `uv run --no-project --python 3.13 --with-requirements tools/stt-eval/requirements.txt python -I tools/stt-eval/eval.py score --golden ~/MarkoraGolden` | Mac |
| SC-3 build | — | clean clone builds both targets | build | clean-clone script (see RESEARCH) | Mac + CI |
| SC-3 consent | LEGAL-01 | notice shown / accepted / hidden | Compose UI | `./gradlew :shared:jvmTest --tests '*Consent*'` | CI |
| SC-3 APP_NAME | — | env override propagates; literal scan | build | `APP_NAME=Foo ./gradlew :androidApp:processDebugMainManifest` + grep; `./gradlew check` | CI + Mac |
| SC-4 FTS | — | trigram Latin/Devanagari/mixed | unit + device | `./gradlew :shared:jvmTest --tests '*Trigram*'` | CI + Fold |
| SC-4 player | — | decode, seek, 1.5x pitch | unit | `./gradlew :desktopApp:jvmTest --tests '*Opus*'` | CI |
| SC-4 SDK | — | stream / struct / cache | instrumented | `adb shell am instrument …` | Fold |
| Publication (D-22) | — | no home path, personal e-mail, phone or token in tree, any commit, message or identity | scan + red/green self-test | `scripts/privacy-scan.sh`; `python3 -I scripts/test_privacy_scan.py` | CI + pre-push hook |
| SC-5 Licensee | LEGAL-01 | default-deny passes | build | `./gradlew :androidApp:licensee :desktopApp:licensee` | CI |
| SC-5 red proof | LEGAL-01 | AGPL canary fails `check` | one-off | `./gradlew :desktopApp:licensee -PlicenceCanary=true` (expect exit≠0) | Mac (G5) |

*Status: ⬜ pending · ✅ green · ❌ red · ⚠️ flaky*

---

## Wave 0 Requirements

- [ ] Gradle scaffold (settings, catalog, daemon-jvm properties, wrapper + checksum)
- [ ] `shared` trigram checks + jvmTest / device runners
- [ ] `shared` ConsentScreenTest
- [ ] `desktopApp` OpusPlayerTest + generated synthetic fixtures under `fixtures/`
- [ ] `tools/stt-eval/test_eval.py`, `tools/stt-eval/test_fetch.py`, `tools/plaud-probe/test_probe.py`
- [ ] `scripts/licence-header-scan.sh`, `scripts/app-name-scan.sh`, root `base` + `check` wiring
- [ ] `scripts/privacy-scan.sh`, `scripts/test_privacy_scan.py`, pre-push hook
- [ ] `.github/workflows/ci.yml` (public repo `MARKXAILABS/markora-voice-analyzer`, approved in D-22)

---

## Manual-Only Verifications

| Behavior | Requirement | Why Manual | Test Instructions |
|----------|-------------|------------|-------------------|
| Plaud sign-in + phone stays signed in | — | operator credentials; Claude never types them | operator runs probe in own Terminal; checks phone app before/after/next day |
| First launch on Fold8 shows consent | LEGAL-01 | real device | `adb logcat` for `CONSENT_SHOWN v1` + screencap (kept out of git) |
| Real Plaud Opus plays at 1.5x on Mac | — | ear check on real audio | run desktop player on a Plaud file |
| Share-sheet / drag-drop import of Plaud MP3 | — | OS UI gesture | compare `shasum -a 256` with app's `IMPORT_OK` hash |

---

## Validation Sign-Off

- [ ] All tasks have `<automated>` verify or Wave 0 dependencies
- [ ] Sampling continuity: no 3 consecutive tasks without automated verify
- [ ] Wave 0 covers all MISSING references
- [ ] No watch-mode flags
- [ ] Feedback latency < 300s
- [ ] `nyquist_compliant: true` set in frontmatter

**Approval:** pending
